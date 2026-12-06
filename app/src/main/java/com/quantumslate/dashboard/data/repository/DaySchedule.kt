package com.quantumslate.dashboard.data.repository

import com.quantumslate.dashboard.data.astro.SunTimes
import com.quantumslate.dashboard.data.local.DeviceLocationProvider
import com.quantumslate.dashboard.domain.display.ModeSchedule
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Today's sunrise and sunset, for switching the theme by time of day.
 *
 * Best source first: computed from the device's location; else the times in the last weather
 * reading (which knows the configured city); else fixed defaults, so the feature always works.
 */
@Singleton
class DaySchedule @Inject constructor(
    private val locationProvider: DeviceLocationProvider,
    private val weatherRepository: WeatherRepository
) {
    data class Today(val sunriseMinute: Int, val sunsetMinute: Int, val source: Source)

    enum class Source(val label: String) {
        LOCATION("from your location"),
        WEATHER("from the weather forecast"),
        DEFAULT("approximate — no location or forecast yet")
    }

    suspend fun today(now: Long = System.currentTimeMillis()): Today {
        val noon = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        runCatching { locationProvider.lastKnownLocation() }.getOrNull()?.let { fix ->
            SunTimes.compute(noon, fix.latitude, fix.longitude)?.let {
                return Today(minuteOfDay(it.sunriseMillis), minuteOfDay(it.sunsetMillis), Source.LOCATION)
            }
        }

        runCatching { weatherRepository.getCachedWeather() }.getOrNull()?.let { weather ->
            val rise = weather.sunrise
            val set = weather.sunset
            if (rise != null && set != null) {
                return Today(minuteOfDay(rise), minuteOfDay(set), Source.WEATHER)
            }
        }

        return Today(ModeSchedule.FALLBACK_SUNRISE, ModeSchedule.FALLBACK_SUNSET, Source.DEFAULT)
    }

    companion object {
        fun minuteOfDay(millis: Long): Int = Calendar.getInstance().apply { timeInMillis = millis }
            .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
    }
}
