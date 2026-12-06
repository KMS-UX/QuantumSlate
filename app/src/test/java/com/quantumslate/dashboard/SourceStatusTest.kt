package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.ui.screens.settings.Source
import com.quantumslate.dashboard.ui.screens.settings.SourceHealth
import com.quantumslate.dashboard.ui.screens.settings.SourceInputs
import com.quantumslate.dashboard.ui.screens.settings.SourceStatusCalculator
import com.quantumslate.dashboard.work.UpdateScheduler
import org.junit.Test

/**
 * The status rows at the top of Settings answer "why is this widget empty?". A row that
 * says Ready for a source that cannot load is worse than no row, so these pin each branch.
 */
class SourceStatusTest {

    private val allReady = SourceInputs(
        useDeviceLocation = true,
        locationPermission = true,
        city = null,
        calendarPermission = true,
        flightKeySet = true,
        trackedFlights = 1,
        flightRequestsRemaining = 80,
        feeds = 2,
        mediaAccess = true,
        playingFrom = "Radio Garden"
    )

    private fun status(inputs: SourceInputs, source: Source) =
        SourceStatusCalculator.calculate(inputs).single { it.source == source }

    @Test
    fun `everything configured reads as all ready`() {
        val statuses = SourceStatusCalculator.calculate(allReady)
        assertThat(statuses.map { it.health }).containsExactlyElementsIn(List(5) { SourceHealth.READY })
        assertThat(SourceStatusCalculator.headline(statuses)).isEqualTo("All sources ready")
    }

    @Test
    fun `statuses come out in card order`() {
        assertThat(SourceStatusCalculator.calculate(allReady).map { it.source })
            .containsExactly(Source.WEATHER, Source.CALENDAR, Source.FLIGHTS, Source.NEWS, Source.NOW_PLAYING)
            .inOrder()
    }

    // ---- Weather must mirror WeatherLocationResolver ----

    @Test
    fun `weather needs no key since Open-Meteo`() {
        assertThat(status(allReady, Source.WEATHER).health).isEqualTo(SourceHealth.READY)
    }

    @Test
    fun `device location with permission is ready`() {
        assertThat(status(allReady, Source.WEATHER).summary).isEqualTo("Using device location")
    }

    @Test
    fun `permission off but a city set falls back to the city, as the resolver does`() {
        val s = status(allReady.copy(locationPermission = false, city = "Edinburgh"), Source.WEATHER)
        assertThat(s.health).isEqualTo(SourceHealth.READY)
        assertThat(s.summary).isEqualTo("Using Edinburgh")
    }

    @Test
    fun `permission off with no city needs attention`() {
        val s = status(allReady.copy(locationPermission = false, city = ""), Source.WEATHER)
        assertThat(s.health).isEqualTo(SourceHealth.NEEDS_ATTENTION)
        assertThat(s.summary).isEqualTo("Location permission off")
    }

    @Test
    fun `city only mode with a blank city asks for a city, not a permission`() {
        val s = status(allReady.copy(useDeviceLocation = false, city = "   "), Source.WEATHER)
        assertThat(s.summary).isEqualTo("Needs a city")
    }

    @Test
    fun `city only mode ignores an available location permission`() {
        val s = status(allReady.copy(useDeviceLocation = false, city = "Tokyo"), Source.WEATHER)
        assertThat(s.summary).isEqualTo("Using Tokyo")
    }

    // ---- Flights ----

    @Test
    fun `unused flights are not set up, not a fault`() {
        val s = status(allReady.copy(flightKeySet = false, trackedFlights = 0), Source.FLIGHTS)
        assertThat(s.health).isEqualTo(SourceHealth.NOT_SET_UP)
    }

    @Test
    fun `tracked flights without a key need attention`() {
        val s = status(allReady.copy(flightKeySet = false), Source.FLIGHTS)
        assertThat(s.summary).isEqualTo("Needs API key")
    }

    @Test
    fun `an exhausted budget is flagged even with flights and a key`() {
        val s = status(allReady.copy(flightRequestsRemaining = 0), Source.FLIGHTS)
        assertThat(s.health).isEqualTo(SourceHealth.NEEDS_ATTENTION)
        assertThat(s.summary).isEqualTo("Monthly budget used up")
    }

    @Test
    fun `ready flights show count and remaining budget`() {
        assertThat(status(allReady, Source.FLIGHTS).summary).isEqualTo("1 flight · 80 requests left")
        assertThat(status(allReady.copy(trackedFlights = 2), Source.FLIGHTS).summary)
            .isEqualTo("2 flights · 80 requests left")
    }

    // ---- Now Playing, news, calendar ----

    @Test
    fun `now playing without notification access is optional, not a fault`() {
        val s = status(allReady.copy(mediaAccess = false), Source.NOW_PLAYING)
        assertThat(s.health).isEqualTo(SourceHealth.NOT_SET_UP)
        assertThat(s.summary).isEqualTo("Needs notification access")
    }

    @Test
    fun `now playing names the app that is playing`() {
        assertThat(status(allReady, Source.NOW_PLAYING).summary).isEqualTo("Playing from Radio Garden")
    }

    @Test
    fun `now playing with access and silence is still ready`() {
        val s = status(allReady.copy(playingFrom = null), Source.NOW_PLAYING)
        assertThat(s.health).isEqualTo(SourceHealth.READY)
    }

    @Test
    fun `no feeds is not set up and one feed is singular`() {
        assertThat(status(allReady.copy(feeds = 0), Source.NEWS).health).isEqualTo(SourceHealth.NOT_SET_UP)
        assertThat(status(allReady.copy(feeds = 1), Source.NEWS).summary).isEqualTo("1 feed")
    }

    @Test
    fun `calendar without permission needs attention`() {
        assertThat(status(allReady.copy(calendarPermission = false), Source.CALENDAR).health)
            .isEqualTo(SourceHealth.NEEDS_ATTENTION)
    }

    @Test
    fun `headline counts only attention, not unused sources`() {
        val two = SourceStatusCalculator.calculate(
            allReady.copy(useDeviceLocation = false, city = "", calendarPermission = false, feeds = 0)
        )
        assertThat(SourceStatusCalculator.headline(two)).isEqualTo("2 need attention")
    }

    // ---- Daily time parsing: the old parser crashed on these ----

    @Test
    fun `valid daily times parse`() {
        assertThat(UpdateScheduler.parseDailyTime("06:30")).isEqualTo(6 to 30)
        assertThat(UpdateScheduler.parseDailyTime("23:59")).isEqualTo(23 to 59)
    }

    @Test
    fun `malformed daily times fall back instead of crashing`() {
        listOf("8", "8am", "", null, "25:00", "12:60", "12:30:00", "ab:cd").forEach { raw ->
            assertThat(UpdateScheduler.parseDailyTime(raw)).isEqualTo(8 to 0)
        }
    }

    @Test
    fun `formatted times round-trip through the parser`() {
        val formatted = UpdateScheduler.formatDailyTime(7, 5)
        assertThat(formatted).isEqualTo("07:05")
        assertThat(UpdateScheduler.parseDailyTime(formatted)).isEqualTo(7 to 5)
    }

    @Test
    fun `next occurrence is always within the coming day`() {
        val now = 1_800_000_000_000L
        val delay = UpdateScheduler.millisUntil(6, 0, now)
        assertThat(delay).isGreaterThan(0L)
        assertThat(delay).isAtMost(24L * 60 * 60 * 1000)
    }
}
