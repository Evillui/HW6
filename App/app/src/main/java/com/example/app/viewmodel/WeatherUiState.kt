package com.example.app.viewmodel

import com.example.app.data.model.Location
import com.example.app.data.model.WeatherDetail

data class WeatherUiState(
    val isLoading: Boolean = false,
    val locations: List<Location> = emptyList(),
    val favorites: List<Location> = emptyList(),
    val favoriteIds: Set<Int> = emptySet(),
    val error: String? = null,
    val searchQuery: String = "",
    val searchMode: SearchMode = SearchMode.ALL,
    val isEmpty: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val weatherDetail: WeatherDetail? = null,
    val errorDetail: String? = null,
    val selectedLocation: Location? = null
)