package com.quantumslate.dashboard.domain.model

data class Weather(
    val temperature: Double,
    val condition: String,
    val highTemp: Double,
    val lowTemp: Double,
    val location: String,
    val timestamp: Long,
    val iconUrl: String? = null,
    val humidity: Int = 0,
    val windSpeed: Double = 0.0,
    /** Percentage of sky covered, 0-100. Drives the cosmic mode's observing conditions. */
    val cloudCoverPercent: Int = 0,
    val sunrise: Long? = null,
    val sunset: Long? = null,
    // ---- Open-Meteo (2026-09-14) ----
    /** WMO weather interpretation code; [condition] is its description. */
    val weatherCode: Int? = null,
    val isDay: Boolean = true,
    /** "Feels like". */
    val apparentTemperature: Double? = null,
    /** Highest chance of precipitation today, 0–100. */
    val rainChanceToday: Int? = null,
    val uvIndexMax: Double? = null,
    /** The next 24 hours, starting with the current hour. */
    val hourly: List<HourlyForecast> = emptyList(),
    /** Today first, then the following days. */
    val daily: List<DailyForecast> = emptyList(),
    val airQuality: AirQuality? = null
)

data class HourlyForecast(
    val time: Long,
    val temperature: Double,
    val rainChance: Int?,
    val weatherCode: Int,
    val isDay: Boolean
)

data class DailyForecast(
    /** Local midnight of the day, epoch millis. */
    val date: Long,
    val weatherCode: Int,
    val high: Double,
    val low: Double,
    val rainChance: Int?,
    val uvIndexMax: Double?,
    val sunrise: Long?,
    val sunset: Long?
)

data class AirQuality(
    /** European Air Quality Index (0 = clean; above 100 extremely poor). */
    val europeanAqi: Int?,
    val usAqi: Int?,
    /** Fine particles, µg/m³. */
    val pm25: Double?,
    val pm10: Double?
)

data class CalendarEvent(
    val id: String,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val calendarName: String,
    val color: Int,
    val isAllDay: Boolean = false
)

data class NewsArticle(
    val guid: String,
    val title: String,
    val description: String?,
    val link: String,
    val pubDate: Long,
    val source: String,
    val imageUrl: String? = null
)

data class FlightStatus(
    val flightNumber: String,
    val airline: String,
    val departureAirport: String,
    val arrivalAirport: String,
    val scheduledDeparture: Long,
    val scheduledArrival: Long,
    val estimatedDeparture: Long?,
    val estimatedArrival: Long?,
    val status: String,
    val gate: String?,
    val terminal: String?
)

data class SpotifyTrack(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtUrl: String?,
    val isPlaying: Boolean,
    val progressMs: Long,
    val durationMs: Long
)

enum class MascotMood {
    HAPPY,
    NEUTRAL,
    CONCERNED,
    EXCITED,
    SLEEPY
}

data class MascotState(
    val mood: MascotMood,
    val character: String,
    val animation: String,
    val accessories: List<String> = emptyList()
)
