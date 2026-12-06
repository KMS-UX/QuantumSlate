package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.astro.SunTimes
import com.quantumslate.dashboard.data.device.DeviceVitals
import com.quantumslate.dashboard.domain.display.DaySlot
import com.quantumslate.dashboard.domain.display.ModeSchedule
import com.quantumslate.dashboard.domain.display.PageRotation
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/** Page rotation, theme-by-time-of-day, sun times and device vitals formatting. */
class ScheduleTest {

    private fun at(h: Int, m: Int = 0) = h * 60 + m
    private val minute = 60_000L

    // ---- Page rotation ----

    @Test
    fun `a page advances only after a full quiet interval since the last touch or change`() {
        val interval = 5 * minute
        assertThat(PageRotation.shouldAdvance(now = 10 * minute, lastInteraction = 6 * minute, lastAdvance = 0, intervalMs = interval, blocked = false)).isFalse()
        assertThat(PageRotation.shouldAdvance(now = 11 * minute, lastInteraction = 6 * minute, lastAdvance = 0, intervalMs = interval, blocked = false)).isTrue()
        assertThat(PageRotation.shouldAdvance(now = 11 * minute, lastInteraction = 0, lastAdvance = 8 * minute, intervalMs = interval, blocked = false)).isFalse()
    }

    @Test
    fun `nothing rotates while blocked, such as with the news reader open`() {
        assertThat(PageRotation.shouldAdvance(now = 60 * minute, lastInteraction = 0, lastAdvance = 0, intervalMs = minute, blocked = true)).isFalse()
    }

    @Test
    fun `pages wrap around to the first`() {
        assertThat(PageRotation.next(0, 3)).isEqualTo(1)
        assertThat(PageRotation.next(2, 3)).isEqualTo(0)
        assertThat(PageRotation.next(0, 1)).isEqualTo(0)
    }

    // ---- Theme by time of day ----

    @Test
    fun `sunrise to noon is morning, noon to sunset afternoon, the rest night`() {
        val sunrise = at(6, 10); val sunset = at(19, 40)
        assertThat(ModeSchedule.slotAt(at(5), sunrise, sunset)).isEqualTo(DaySlot.NIGHT)
        assertThat(ModeSchedule.slotAt(at(6, 10), sunrise, sunset)).isEqualTo(DaySlot.MORNING)
        assertThat(ModeSchedule.slotAt(at(12), sunrise, sunset)).isEqualTo(DaySlot.AFTERNOON)
        assertThat(ModeSchedule.slotAt(at(19, 40), sunrise, sunset)).isEqualTo(DaySlot.NIGHT)
    }

    @Test
    fun `a winter sunset before noon leaves no afternoon`() {
        assertThat(ModeSchedule.slotAt(at(11, 30), at(10), at(11))).isEqualTo(DaySlot.NIGHT)
    }

    @Test
    fun `a manual choice holds until the next boundary, and nothing switches under a user`() {
        assertThat(ModeSchedule.shouldSwitch(true, DaySlot.NIGHT, acknowledged = DaySlot.NIGHT, idleMs = 10 * minute, blocked = false)).isFalse()
        assertThat(ModeSchedule.shouldSwitch(true, DaySlot.NIGHT, acknowledged = DaySlot.AFTERNOON, idleMs = 10 * minute, blocked = false)).isTrue()
        assertThat(ModeSchedule.shouldSwitch(true, DaySlot.NIGHT, acknowledged = DaySlot.AFTERNOON, idleMs = 5_000, blocked = false)).isFalse()
        assertThat(ModeSchedule.shouldSwitch(false, DaySlot.NIGHT, acknowledged = DaySlot.AFTERNOON, idleMs = 10 * minute, blocked = false)).isFalse()
    }

    // ---- Sun times ----

    private fun utcMillis(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(y, mo - 1, d, h, mi) }.timeInMillis

    @Test
    fun `london midsummer sunrise and sunset are within a few minutes of the almanac`() {
        // Almanac: 21 Jun 2026, sunrise 03:43 UTC, sunset 20:21 UTC.
        val result = SunTimes.compute(utcMillis(2026, 6, 21, 12), 51.5074, -0.1278)!!
        assertThat(abs(result.sunriseMillis - utcMillis(2026, 6, 21, 3, 43))).isLessThan(5 * minute)
        assertThat(abs(result.sunsetMillis - utcMillis(2026, 6, 21, 20, 21))).isLessThan(5 * minute)
    }

    @Test
    fun `polar day has no sunrise`() {
        assertThat(SunTimes.compute(utcMillis(2026, 6, 21, 12), 78.22, 15.65)).isNull() // Longyearbyen
    }

    // ---- Device vitals ----

    @Test
    fun `signal strength maps to bars`() {
        assertThat(DeviceVitals.signalBars(-50)).isEqualTo(4)
        assertThat(DeviceVitals.signalBars(-70)).isEqualTo(2)
        assertThat(DeviceVitals.signalBars(-95)).isEqualTo(0)
    }

    @Test
    fun `storage and uptime read naturally`() {
        assertThat(DeviceVitals.formatBytes(41_234_000_000)).isEqualTo("41.2 GB")
        assertThat(DeviceVitals.formatBytes(812_000_000)).isEqualTo("812 MB")
        assertThat(DeviceVitals.formatUptime((3 * 24 * 60 + 4 * 60) * minute)).isEqualTo("3 d 4 h")
        assertThat(DeviceVitals.formatUptime(18 * minute)).isEqualTo("18 m")
    }
}
