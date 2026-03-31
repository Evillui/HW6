package com.example.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.app.data.api.ApiResult
import com.example.app.data.model.Location
import com.example.app.data.model.WeatherDetail
import com.example.app.data.repository.WeatherRepositoryContract
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class WeatherViewModel @Inject constructor(
    private val repository: WeatherRepositoryContract
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val modeFlow = MutableStateFlow(SearchMode.ALL)

    private val searchActions = MutableSharedFlow<SearchAction>(
        extraBufferCapacity = 1
    )

    private val detailState = MutableStateFlow(WeatherDetailUiState())

    private val favoritesFlow = repository.observeFavorites()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val automaticSearchRequests = combine(
        queryFlow
            .map { it.trim() }
            .debounce(400)
            .distinctUntilChanged(),
        modeFlow
    ) { query, mode ->
        SearchRequest(query = query, mode = mode)
    }

    private val manualSearchRequests = searchActions.map {
        SearchRequest(
            query = queryFlow.value.trim(),
            mode = modeFlow.value
        )
    }

    private val remoteSearchFlow: StateFlow<RemoteSearchState> =
        merge(automaticSearchRequests, manualSearchRequests)
            .flatMapLatest { request ->
                buildRemoteSearchFlow(request)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = RemoteSearchState.Idle
            )

    val uiState: StateFlow<WeatherUiState> = combine(
        queryFlow,
        modeFlow,
        favoritesFlow,
        remoteSearchFlow,
        detailState
    ) { query, mode, favorites, remoteState, detailUiState ->

        val favoriteIds = favorites.map { it.id }.toSet()

        val visibleLocations = when (mode) {
            SearchMode.FAVORITES -> {
                favorites.filter { location ->
                    query.isBlank() || location.matchesQuery(query)
                }
            }

            SearchMode.ALL -> {
                when (remoteState) {
                    is RemoteSearchState.Success -> remoteState.locations
                    else -> emptyList()
                }
            }
        }

        WeatherUiState(
            searchQuery = query,
            searchMode = mode,
            locations = visibleLocations,
            favorites = favorites,
            favoriteIds = favoriteIds,

            isLoading = mode == SearchMode.ALL && remoteState is RemoteSearchState.Loading,
            error = (remoteState as? RemoteSearchState.Error)?.message,
            isEmpty = when (mode) {
                SearchMode.ALL -> remoteState is RemoteSearchState.Success && visibleLocations.isEmpty()
                SearchMode.FAVORITES -> visibleLocations.isEmpty()
            },

            isLoadingDetail = detailUiState.isLoading,
            weatherDetail = detailUiState.weatherDetail,
            errorDetail = detailUiState.error,
            selectedLocation = detailUiState.selectedLocation
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WeatherUiState()
    )

    fun onEvent(event: WeatherEvent) {
        when (event) {
            is WeatherEvent.QueryChanged -> {
                queryFlow.value = event.query
            }

            is WeatherEvent.ModeChanged -> {
                modeFlow.value = event.mode
            }

            WeatherEvent.RefreshSearch -> {
                searchActions.tryEmit(SearchAction.Refresh)
            }

            WeatherEvent.RetrySearch -> {
                searchActions.tryEmit(SearchAction.Retry)
            }

            WeatherEvent.ClearSearch -> {
                queryFlow.value = ""
            }

            is WeatherEvent.OpenDetail -> {
                openDetail(event.id)
            }

            is WeatherEvent.ToggleFavorite -> {
                toggleFavorite(event.location)
            }
        }
    }

    private fun buildRemoteSearchFlow(request: SearchRequest): Flow<RemoteSearchState> {
        return flow {
            if (request.mode == SearchMode.FAVORITES) {
                emit(RemoteSearchState.Idle)
                return@flow
            }

            if (request.query.length < 2) {
                emit(RemoteSearchState.Idle)
                return@flow
            }

            emit(RemoteSearchState.Loading)

            when (val result = repository.searchLocations(request.query)) {
                is ApiResult.Success -> emit(RemoteSearchState.Success(result.data))
                is ApiResult.Error -> emit(RemoteSearchState.Error(result.message))
                ApiResult.Loading -> emit(RemoteSearchState.Loading)
            }
        }.catch { e ->
            emit(RemoteSearchState.Error(e.message ?: "Unknown error"))
        }
    }

    private fun openDetail(id: Int) {
        val currentState = uiState.value
        val location = currentState.locations.firstOrNull { it.id == id }
            ?: currentState.favorites.firstOrNull { it.id == id }

        if (location == null) {
            detailState.value = WeatherDetailUiState(
                isLoading = false,
                weatherDetail = null,
                error = "Location not found",
                selectedLocation = null
            )
            return
        }

        viewModelScope.launch {
            detailState.value = WeatherDetailUiState(
                isLoading = true,
                weatherDetail = null,
                error = null,
                selectedLocation = location
            )

            when (val result = repository.getWeather(location)) {
                is ApiResult.Success -> {
                    detailState.value = WeatherDetailUiState(
                        isLoading = false,
                        weatherDetail = result.data,
                        error = null,
                        selectedLocation = location
                    )
                }

                is ApiResult.Error -> {
                    detailState.value = WeatherDetailUiState(
                        isLoading = false,
                        weatherDetail = null,
                        error = result.message,
                        selectedLocation = location
                    )
                }

                ApiResult.Loading -> Unit
            }
        }
    }

    private fun toggleFavorite(location: Location) {
        viewModelScope.launch {
            repository.toggleFavorite(location)
        }
    }
}

private data class SearchRequest(
    val query: String,
    val mode: SearchMode
)

private sealed class SearchAction {
    object Refresh : SearchAction()
    object Retry : SearchAction()
}

private sealed class RemoteSearchState {
    object Idle : RemoteSearchState()
    object Loading : RemoteSearchState()
    data class Success(val locations: List<Location>) : RemoteSearchState()
    data class Error(val message: String) : RemoteSearchState()
}

private data class WeatherDetailUiState(
    val isLoading: Boolean = false,
    val weatherDetail: WeatherDetail? = null,
    val error: String? = null,
    val selectedLocation: Location? = null
)

private fun Location.matchesQuery(query: String): Boolean {
    val normalized = query.trim()
    return name.contains(normalized, ignoreCase = true) ||
            country.contains(normalized, ignoreCase = true) ||
            (region?.contains(normalized, ignoreCase = true) == true)
}