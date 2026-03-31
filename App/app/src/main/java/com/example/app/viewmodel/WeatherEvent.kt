package com.example.app.viewmodel

import com.example.app.data.model.Location

sealed class WeatherEvent {
    data class QueryChanged(val query: String) : WeatherEvent()
    data class ModeChanged(val mode: SearchMode) : WeatherEvent()
    data class OpenDetail(val id: Int) : WeatherEvent()
    data class ToggleFavorite(val location: Location) : WeatherEvent()

    object RefreshSearch : WeatherEvent()
    object RetrySearch : WeatherEvent()
    object ClearSearch : WeatherEvent()
}