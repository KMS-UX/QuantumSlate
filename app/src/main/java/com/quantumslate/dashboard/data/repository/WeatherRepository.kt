package com.quantumslate.dashboard.data.repository

import android.content.Context
import android.location.Geocoder
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.WeatherDao
import com.quantumslate.dashboard.data.local.WeatherEntity
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteoMapper
import com.quantumslate.dashboard.domain.model.AirQuality
import com.quantumslate.dashboard.domain.model.DailyForecast
import com.quantumslate.dashboard.domain.model.HourlyForecast
import com.quantumslate.dashboard.domain.model.Weather
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Weather from Open-Meteo: current conditions, 24 hours, six days and air quality, cached as one
 * reading. No API key.
 */
@Singleton
class WeatherRepository @Inject constructor(
    private val weatherDao: WeatherDao,
    private val preferencesManager: PreferencesManager,
    @ApplicationContext private val context: Context
) {
    private val gson = Gson()

    val weather: Flow<Weather?> = weatherDao.getWeather().map { it?.toDomainModel() }.flowOn(Dispatchers.IO)

    /**
     * @param label the place name to show; resolved from the coordinates when null
     */
    suspend fun fetchAndCacheWeather(lat: Double, lon: Double, label: String? = null): Result<Weather> =
        withContext(Dispatchers.IO) {
            try {
                val weather = coroutineScope {
                    val forecast = async { OpenMeteo.forecast.forecast(lat, lon) }
                    // Air quality is a nice-to-have: its failure must not cost the forecast.
                    val air = async { runCatching { OpenMeteo.air.airQuality(lat, lon) }.getOrNull() }
                    val name = label ?: placeName(lat, lon)
                    OpenMeteoMapper.toWeather(forecast.await(), air.await(), name, System.currentTimeMillis())
                }
                weatherDao.insertWeather(weather.toEntity())
                Result.success(weather)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** A typed city: resolved once with Open-Meteo's place search, then reused. */
    suspend fun fetchWeatherByLocationName(locationName: String): Result<Weather> = withContext(Dispatchers.IO) {
        val query = locationName.trim()
        try {
            val cached = preferencesManager.getCityGeocode()?.split("|")
                ?.takeIf { it.size == 4 && it[0].equals(query, ignoreCase = true) }
            val (lat, lon, label) = if (cached != null) {
                Triple(cached[1].toDouble(), cached[2].toDouble(), cached[3])
            } else {
                val place = OpenMeteo.geocoding.search(query).results?.firstOrNull()
                    ?: return@withContext Result.failure(Exception("“$query” could not be found. Try the city name alone."))
                preferencesManager.saveCityGeocode("$query|${place.latitude}|${place.longitude}|${place.label}")
                Triple(place.latitude, place.longitude, place.label)
            }
            fetchAndCacheWeather(lat, lon, label)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCachedWeather(): Weather? = withContext(Dispatchers.IO) {
        weatherDao.getWeatherOnce()?.toDomainModel()
    }

    /** The town for a device fix, via the platform geocoder; "Your location" when it has none. */
    @Suppress("DEPRECATION")
    private fun placeName(lat: Double, lon: Double): String = runCatching {
        Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let {
            it.locality ?: it.subAdminArea ?: it.adminArea
        }
    }.getOrNull() ?: "Your location"

    private fun Weather.toEntity() = WeatherEntity(
        id = 0,
        temperature = temperature,
        condition = condition,
        highTemp = highTemp,
        lowTemp = lowTemp,
        location = location,
        timestamp = timestamp,
        iconUrl = iconUrl,
        humidity = humidity,
        windSpeed = windSpeed,
        cloudCoverPercent = cloudCoverPercent,
        sunrise = sunrise,
        sunset = sunset,
        weatherCode = weatherCode,
        isDay = isDay,
        apparentTemperature = apparentTemperature,
        rainChanceToday = rainChanceToday,
        uvIndexMax = uvIndexMax,
        hourlyJson = gson.toJson(hourly),
        dailyJson = gson.toJson(daily),
        airQualityJson = airQuality?.let { gson.toJson(it) }
    )

    fun WeatherEntity.toDomainModel(): Weather {
        return Weather(
            temperature = temperature,
            condition = condition,
            highTemp = highTemp,
            lowTemp = lowTemp,
            location = location,
            timestamp = timestamp,
            iconUrl = iconUrl,
            // Previously dropped on the way out of the cache, so humidity and wind read as
            // zero for every cached render even though both were being stored.
            humidity = humidity,
            windSpeed = windSpeed,
            cloudCoverPercent = cloudCoverPercent,
            sunrise = sunrise,
            sunset = sunset,
            weatherCode = weatherCode,
            isDay = isDay,
            apparentTemperature = apparentTemperature,
            rainChanceToday = rainChanceToday,
            uvIndexMax = uvIndexMax,
            hourly = hourlyJson.decodeList<HourlyForecast>(),
            daily = dailyJson.decodeList<DailyForecast>(),
            airQuality = airQualityJson?.let { runCatching { gson.fromJson(it, AirQuality::class.java) }.getOrNull() }
        )
    }

    private inline fun <reified T> String?.decodeList(): List<T> = this?.let {
        runCatching { gson.fromJson<List<T>>(it, object : TypeToken<List<T>>() {}.type) }.getOrNull()
    }.orEmpty()
}
