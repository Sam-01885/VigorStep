package com.vigorstep.data

import retrofit2.http.GET
import retrofit2.http.Query

data class WeatherResponse(
    val current: WeatherCurrent
)

data class WeatherCurrent(
    val temperature_2m: Double,
    val apparent_temperature: Double
)

interface WeatherApi {
    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double = 51.5072,
        @Query("longitude") longitude: Double = -0.1276,
        @Query("current") current: String = "temperature_2m,apparent_temperature"
    ): WeatherResponse
}
