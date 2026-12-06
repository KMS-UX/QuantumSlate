package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.domain.display.KeepScreenOn
import com.quantumslate.dashboard.domain.display.NightWindow
import com.quantumslate.dashboard.domain.display.isDimmed
import org.junit.Test

/** The dashboard is always on display, so when it sleeps and when it dims are pinned here. */
class DisplayPolicyTest {

    private fun at(h: Int, m: Int = 0) = h * 60 + m

    @Test
    fun `keep on while charging follows the charger`() {
        assertThat(KeepScreenOn.WHILE_CHARGING.shouldKeepOn(charging = true)).isTrue()
        assertThat(KeepScreenOn.WHILE_CHARGING.shouldKeepOn(charging = false)).isFalse()
        assertThat(KeepScreenOn.ALWAYS.shouldKeepOn(charging = false)).isTrue()
        assertThat(KeepScreenOn.NEVER.shouldKeepOn(charging = true)).isFalse()
    }

    @Test
    fun `a night crossing midnight covers late evening and early morning only`() {
        val night = NightWindow(at(22), at(7))
        assertThat(night.contains(at(23, 30))).isTrue()
        assertThat(night.contains(at(3))).isTrue()
        assertThat(night.contains(at(7))).isFalse() // the end is exclusive
        assertThat(night.contains(at(12))).isFalse()
        assertThat(night.contains(at(21, 59))).isFalse()
    }

    @Test
    fun `a same-day window and an empty window`() {
        assertThat(NightWindow(at(1), at(5)).contains(at(3))).isTrue()
        assertThat(NightWindow(at(1), at(5)).contains(at(6))).isFalse()
        assertThat(NightWindow(at(8), at(8)).contains(at(8))).isFalse()
    }

    @Test
    fun `a tap wakes the dimmed screen until the wake time passes`() {
        val night = NightWindow.DEFAULT
        assertThat(isDimmed(true, night, at(23), now = 1_000, wokenUntil = 5_000)).isFalse()
        assertThat(isDimmed(true, night, at(23), now = 6_000, wokenUntil = 5_000)).isTrue()
        assertThat(isDimmed(false, night, at(23), now = 6_000, wokenUntil = 0)).isFalse()
    }

    @Test
    fun `stored times parse, and malformed ones fall back`() {
        assertThat(NightWindow.parse("22:30", 0)).isEqualTo(at(22, 30))
        assertThat(NightWindow.parse("25:00", 99)).isEqualTo(99)
        assertThat(NightWindow.parse("soon", 99)).isEqualTo(99)
        assertThat(NightWindow.parse(null, 99)).isEqualTo(99)
        assertThat(NightWindow.format(at(7, 5))).isEqualTo("07:05")
    }
}
