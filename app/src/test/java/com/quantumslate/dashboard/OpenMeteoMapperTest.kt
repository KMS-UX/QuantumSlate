package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.quantumslate.dashboard.data.remote.openmeteo.AirQualityResponse
import com.quantumslate.dashboard.data.remote.openmeteo.ForecastResponse
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteoMapper
import com.quantumslate.dashboard.data.remote.openmeteo.WeatherCodes
import org.junit.Test

/**
 * Pins the Open-Meteo mapping to real responses. The fixtures were captured from the live API
 * for London on 2026-09-14 (unixtime format, metres per second), so a change in the shape the
 * app expects fails here rather than as a blank widget on the tablet.
 */
class OpenMeteoMapperTest {

    private val gson = Gson()
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val forecast = gson.fromJson(resource("open_meteo_forecast_london.json"), ForecastResponse::class.java)
    private val air = gson.fromJson(resource("open_meteo_air_london.json"), AirQualityResponse::class.java)
    private val weather = OpenMeteoMapper.toWeather(forecast, air, "London", now = 0)

    @Test
    fun `current conditions map, with the WMO code described`() {
        assertThat(weather.temperature).isEqualTo(21.0)
        assertThat(weather.humidity).isEqualTo(85)
        assertThat(weather.apparentTemperature).isEqualTo(22.7)
        assertThat(weather.weatherCode).isEqualTo(3)
        assertThat(weather.condition).isEqualTo("Overcast")
        assertThat(weather.cloudCoverPercent).isEqualTo(100)
        assertThat(weather.location).isEqualTo("London")
    }

    @Test
    fun `seconds become millis everywhere`() {
        assertThat(weather.timestamp).isEqualTo(1789318800L * 1000)
        assertThat(weather.sunrise).isEqualTo(1789277526L * 1000)
        assertThat(weather.daily.first().date).isEqualTo(1789254000L * 1000)
    }

    @Test
    fun `today's high, low, rain chance and uv come from the first daily entry`() {
        assertThat(weather.highTemp).isEqualTo(22.4)
        assertThat(weather.lowTemp).isEqualTo(18.3)
        assertThat(weather.rainChanceToday).isEqualTo(77)
        assertThat(weather.uvIndexMax).isEqualTo(2.45)
    }

    @Test
    fun `a day of hours and six days of forecast`() {
        assertThat(weather.hourly).hasSize(24)
        assertThat(weather.hourly.first().rainChance).isEqualTo(77)
        assertThat(weather.hourly.first().weatherCode).isEqualTo(51)
        assertThat(weather.daily).hasSize(6)
    }

    @Test
    fun `air quality is attached when the second call succeeded`() {
        assertThat(weather.airQuality?.europeanAqi).isEqualTo(23)
        assertThat(weather.airQuality?.pm25).isEqualTo(3.3)
        assertThat(OpenMeteoMapper.toWeather(forecast, null, "London", 0).airQuality).isNull()
    }

    @Test(expected = IllegalStateException::class)
    fun `a forecast without current conditions is an error, not zeros`() {
        OpenMeteoMapper.toWeather(ForecastResponse(), null, "X", 0)
    }

    @Test
    fun `codes and bands read as words`() {
        assertThat(WeatherCodes.describe(95)).isEqualTo("Thunderstorm")
        assertThat(WeatherCodes.describe(1234)).isEqualTo("Unknown")
        assertThat(WeatherCodes.short(63)).isEqualTo("Rain")
        assertThat(WeatherCodes.airQualityLabel(23)).isEqualTo("Fair")
        assertThat(WeatherCodes.airQualityLabel(120)).isEqualTo("Extremely poor")
        assertThat(WeatherCodes.uvLabel(2.45)).isEqualTo("Low")
        assertThat(WeatherCodes.uvLabel(7.0)).isEqualTo("High")
    }
}
