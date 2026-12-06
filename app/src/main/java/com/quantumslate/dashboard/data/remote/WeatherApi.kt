package com.quantumslate.dashboard.data.remote

import com.quantumslate.dashboard.domain.model.Weather
import org.w3c.dom.Document
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Url

// WeatherApiService (OpenWeatherMap) was removed 2026-09-14; weather comes from Open-Meteo
// (data/remote/openmeteo).

interface FlightApiService {
    companion object {
        const val BASE_URL_AVIATION_EDGE = "https://aviation-edge.com/v2/public/"
        const val BASE_URL_FLIGHT_AWARE = "https://aeroapi.flightaware.com/aeroapi/"
    }

    @GET("flightStatus")
    suspend fun getFlightStatus(
        @Query("flightNumber") flightNumber: String,
        @Query("key") apiKey: String
    ): FlightStatusResponse

    @GET("timetable")
    suspend fun getTimetable(
        @Query("type") type: String,
        @Query("iataCode") iataCode: String,
        @Query("key") apiKey: String
    ): TimetableResponse
}

interface RssApiService {
    // @GET must carry no path when @Url supplies the full address; Retrofit rejects
    // the combination at call time otherwise.
    @GET
    suspend fun getRssFeed(
        @Url url: String
    ): Document
}

// ==================== FLIGHT MODELS ====================

data class FlightStatusResponse(
    val flightNumber: String?,
    val airline: AirlineInfo?,
    val departure: AirportInfo?,
    val arrival: AirportInfo?,
    val status: String?,
    val live: LiveFlightData?
)

data class AirlineInfo(
    val name: String?,
    val code: CodeInfo?
)

data class CodeInfo(
    val iata: String?,
    val icao: String?
)

data class AirportInfo(
    val name: String?,
    val code: CodeInfo?,
    val scheduledTime: String?,
    val estimatedTime: String?,
    val actualTime: String?,
    val terminal: String?,
    val gate: String?
)

data class LiveFlightData(
    val latitude: Double?,
    val longitude: Double?,
    val altitude: Double?,
    val speed: Double?,
    val heading: Int?
)

data class TimetableResponse(
    val timetable: List<FlightEntry>
)

data class FlightEntry(
    val flightNumber: String?,
    val departure: AirportInfo?,
    val arrival: AirportInfo?,
    val status: String?
)

