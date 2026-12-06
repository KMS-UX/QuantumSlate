package com.quantumslate.dashboard.data.remote.openmeteo

import com.google.gson.annotations.SerializedName
import com.quantumslate.dashboard.BuildConfig
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import com.quantumslate.dashboard.data.remote.RedactingLogInterceptor
import com.quantumslate.dashboard.domain.model.AirQuality
import com.quantumslate.dashboard.domain.model.DailyForecast
import com.quantumslate.dashboard.domain.model.HourlyForecast
import com.quantumslate.dashboard.domain.model.Weather
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * Open-Meteo: forecast, air quality and place search. No key, HTTPS, free for non-commercial
 * use under CC BY 4.0 — the attribution line is shown wherever its data is.
 *
 * Replaced OpenWeatherMap on 2026-09-14: OWM's free tier has no hourly forecast (3-hour steps)
 * and needs a key; Open-Meteo gives hourly, daily, rain probability, UV and air quality.
 */
object OpenMeteo {

    const val ATTRIBUTION = "Weather data by Open-Meteo.com (CC BY 4.0)"

    interface ForecastApi {
        @GET("v1/forecast")
        suspend fun forecast(
            @Query("latitude") latitude: Double,
            @Query("longitude") longitude: Double,
            @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,cloud_cover,wind_speed_10m,is_day",
            @Query("hourly") hourly: String = "temperature_2m,precipitation_probability,weather_code,is_day",
            @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max",
            @Query("forecast_days") days: Int = 6,
            @Query("forecast_hours") hours: Int = 24,
            @Query("timezone") timezone: String = "auto",
            @Query("timeformat") timeFormat: String = "unixtime",
            @Query("wind_speed_unit") windUnit: String = "ms"
        ): ForecastResponse
    }

    interface AirQualityApi {
        @GET("v1/air-quality")
        suspend fun airQuality(
            @Query("latitude") latitude: Double,
            @Query("longitude") longitude: Double,
            @Query("current") current: String = "european_aqi,us_aqi,pm2_5,pm10",
            @Query("timeformat") timeFormat: String = "unixtime"
        ): AirQualityResponse
    }

    interface GeocodingApi {
        @GET("v1/search")
        suspend fun search(
            @Query("name") name: String,
            @Query("count") count: Int = 1,
            @Query("language") language: String = "en",
            @Query("format") format: String = "json"
        ): GeocodingResponse
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(LocalCleartextGuard())
            .addInterceptor(RedactingLogInterceptor(enabled = BuildConfig.DEBUG))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun retrofit(baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val forecast: ForecastApi by lazy { retrofit("https://api.open-meteo.com/").create(ForecastApi::class.java) }
    val air: AirQualityApi by lazy { retrofit("https://air-quality-api.open-meteo.com/").create(AirQualityApi::class.java) }
    val geocoding: GeocodingApi by lazy { retrofit("https://geocoding-api.open-meteo.com/").create(GeocodingApi::class.java) }
}

// ---------------------------------------------------------------- Response shapes

data class ForecastResponse(
    @SerializedName("current") val current: Current? = null,
    @SerializedName("hourly") val hourly: Hourly? = null,
    @SerializedName("daily") val daily: Daily? = null
) {
    data class Current(
        @SerializedName("time") val time: Long = 0,
        @SerializedName("temperature_2m") val temperature: Double? = null,
        @SerializedName("relative_humidity_2m") val humidity: Int? = null,
        @SerializedName("apparent_temperature") val apparentTemperature: Double? = null,
        @SerializedName("weather_code") val weatherCode: Int? = null,
        @SerializedName("cloud_cover") val cloudCover: Int? = null,
        @SerializedName("wind_speed_10m") val windSpeed: Double? = null,
        @SerializedName("is_day") val isDay: Int? = null
    )

    data class Hourly(
        @SerializedName("time") val time: List<Long> = emptyList(),
        @SerializedName("temperature_2m") val temperature: List<Double?> = emptyList(),
        @SerializedName("precipitation_probability") val rainChance: List<Int?> = emptyList(),
        @SerializedName("weather_code") val weatherCode: List<Int?> = emptyList(),
        @SerializedName("is_day") val isDay: List<Int?> = emptyList()
    )

    data class Daily(
        @SerializedName("time") val time: List<Long> = emptyList(),
        @SerializedName("weather_code") val weatherCode: List<Int?> = emptyList(),
        @SerializedName("temperature_2m_max") val high: List<Double?> = emptyList(),
        @SerializedName("temperature_2m_min") val low: List<Double?> = emptyList(),
        @SerializedName("precipitation_probability_max") val rainChance: List<Int?> = emptyList(),
        @SerializedName("sunrise") val sunrise: List<Long?> = emptyList(),
        @SerializedName("sunset") val sunset: List<Long?> = emptyList(),
        @SerializedName("uv_index_max") val uvIndexMax: List<Double?> = emptyList()
    )
}

data class AirQualityResponse(@SerializedName("current") val current: Current? = null) {
    data class Current(
        @SerializedName("european_aqi") val europeanAqi: Int? = null,
        @SerializedName("us_aqi") val usAqi: Int? = null,
        @SerializedName("pm2_5") val pm25: Double? = null,
        @SerializedName("pm10") val pm10: Double? = null
    )
}

data class GeocodingResponse(@SerializedName("results") val results: List<Place>? = null) {
    data class Place(
        @SerializedName("name") val name: String = "",
        @SerializedName("latitude") val latitude: Double = 0.0,
        @SerializedName("longitude") val longitude: Double = 0.0,
        @SerializedName("country") val country: String? = null,
        @SerializedName("country_code") val countryCode: String? = null,
        @SerializedName("admin1") val region: String? = null
    ) {
        /** "Hong Kong, HK" or "Springfield, Illinois". */
        val label: String get() = listOfNotNull(name, region?.takeIf { it != name } ?: countryCode).joinToString(", ")
    }
}

// ---------------------------------------------------------------- Mapping

object OpenMeteoMapper {

    /**
     * One [Weather] from a forecast and an optional air-quality reading. Open-Meteo reports
     * times in seconds; the app works in millis. A missing current block is an error, since there
     * is nothing honest to show.
     */
    fun toWeather(forecast: ForecastResponse, air: AirQualityResponse?, location: String, now: Long): Weather {
        val current = forecast.current ?: throw IllegalStateException("The forecast had no current conditions")
        val hourly = forecast.hourly
        val daily = forecast.daily

        val hours = hourly?.time.orEmpty().mapIndexedNotNull { i, t ->
            val temp = hourly?.temperature?.getOrNull(i) ?: return@mapIndexedNotNull null
            HourlyForecast(
                time = t * 1000,
                temperature = temp,
                rainChance = hourly.rainChance.getOrNull(i),
                weatherCode = hourly.weatherCode.getOrNull(i) ?: 0,
                isDay = (hourly.isDay.getOrNull(i) ?: 1) == 1
            )
        }

        val days = daily?.time.orEmpty().mapIndexedNotNull { i, t ->
            val high = daily?.high?.getOrNull(i) ?: return@mapIndexedNotNull null
            val low = daily.low.getOrNull(i) ?: return@mapIndexedNotNull null
            DailyForecast(
                date = t * 1000,
                weatherCode = daily.weatherCode.getOrNull(i) ?: 0,
                high = high,
                low = low,
                rainChance = daily.rainChance.getOrNull(i),
                uvIndexMax = daily.uvIndexMax.getOrNull(i),
                sunrise = daily.sunrise.getOrNull(i)?.times(1000),
                sunset = daily.sunset.getOrNull(i)?.times(1000)
            )
        }
        val today = days.firstOrNull()
        val code = current.weatherCode ?: 0
        val temperature = current.temperature ?: 0.0

        return Weather(
            temperature = temperature,
            condition = WeatherCodes.describe(code),
            highTemp = today?.high ?: temperature,
            lowTemp = today?.low ?: temperature,
            location = location,
            timestamp = if (current.time > 0) current.time * 1000 else now,
            humidity = current.humidity ?: 0,
            windSpeed = current.windSpeed ?: 0.0,
            cloudCoverPercent = current.cloudCover ?: 0,
            sunrise = today?.sunrise,
            sunset = today?.sunset,
            weatherCode = code,
            isDay = (current.isDay ?: 1) == 1,
            apparentTemperature = current.apparentTemperature,
            rainChanceToday = today?.rainChance,
            uvIndexMax = today?.uvIndexMax,
            hourly = hours,
            daily = days,
            airQuality = air?.current?.let { AirQuality(it.europeanAqi, it.usAqi, it.pm25, it.pm10) }
        )
    }
}

/** WMO weather interpretation codes, as Open-Meteo documents them. */
object WeatherCodes {

    fun describe(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51 -> "Light drizzle"
        53 -> "Drizzle"
        55 -> "Heavy drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80 -> "Light showers"
        81 -> "Showers"
        82 -> "Violent showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Unknown"
    }

    /** A short word for tight spaces: an hourly strip, a HUD cell. */
    fun short(code: Int): String = when (code) {
        0, 1 -> "Clear"
        2 -> "Partly"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain"
        in 71..77, 85, 86 -> "Snow"
        in 95..99 -> "Storm"
        else -> "—"
    }

    /** European AQI bands. */
    fun airQualityLabel(europeanAqi: Int): String = when {
        europeanAqi <= 20 -> "Good"
        europeanAqi <= 40 -> "Fair"
        europeanAqi <= 60 -> "Moderate"
        europeanAqi <= 80 -> "Poor"
        europeanAqi <= 100 -> "Very poor"
        else -> "Extremely poor"
    }

    /** WHO UV index bands. */
    fun uvLabel(uv: Double): String = when {
        uv < 3 -> "Low"
        uv < 6 -> "Moderate"
        uv < 8 -> "High"
        uv < 11 -> "Very high"
        else -> "Extreme"
    }
}
