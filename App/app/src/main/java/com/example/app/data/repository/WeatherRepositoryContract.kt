package com.example.app.data.repository

import com.example.app.data.api.ApiResult
import com.example.app.data.model.Location
import com.example.app.data.model.WeatherDetail
import kotlinx.coroutines.flow.Flow

interface WeatherRepositoryContract {
    suspend fun searchLocations(query: String): ApiResult<List<Location>>
    suspend fun getWeather(location: Location): ApiResult<WeatherDetail>
    fun observeFavorites(): Flow<List<Location>>
    suspend fun toggleFavorite(location: Location)
}