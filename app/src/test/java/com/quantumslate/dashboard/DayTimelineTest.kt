package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.EntryStatus
import com.quantumslate.dashboard.domain.day.TimelineEvent
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The calendar timeline: today and tomorrow, the event to count down to, and the countdown text. */
class DayTimelineTest {

    private val zone = TimeZone.getTimeZone("UTC")
    private fun at(day: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(2026, 8, day, h, m) }.timeInMillis
    private val minute = 60_000L

    private fun event(id: String, start: Long, end: Long, allDay: Boolean = false) = TimelineEvent(id, id, start, end, allDay)

    @Test
    fun `events split into today and tomorrow, all-day first then by time`() {
        val now = at(14, 10)
        val t = DayTimelineBuilder.build(
            listOf(
                event("lunch", at(14, 12), at(14, 13)),
                event("holiday", at(14, 0), at(15, 0), allDay = true),
                event("standup", at(14, 9), at(14, 9, 15)),
                event("dentist", at(15, 8), at(15, 9)),
                event("next week", at(21, 8), at(21, 9))
            ),
            now, zone
        )
        assertThat(t.today.map { it.id }).containsExactly("holiday", "standup", "lunch").inOrder()
        assertThat(t.tomorrow.map { it.id }).containsExactly("dentist")
        assertThat(t.today.first { it.id == "standup" }.status).isEqualTo(EntryStatus.PAST)
    }

    @Test
    fun `an event in progress is the focus, ahead of the next one`() {
        val now = at(14, 12, 30)
        val t = DayTimelineBuilder.build(listOf(event("lunch", at(14, 12), at(14, 13)), event("call", at(14, 14), at(14, 15))), now, zone)
        assertThat(t.focus?.id).isEqualTo("lunch")
        assertThat(DayTimelineBuilder.countdown(t.focus!!, now)).isEqualTo("now · 30 min left")
    }

    @Test
    fun `the focus is never an all-day event, and can be tomorrow`() {
        val now = at(14, 22)
        val t = DayTimelineBuilder.build(listOf(event("holiday", at(14, 0), at(15, 0), allDay = true), event("dentist", at(15, 8), at(15, 9))), now, zone)
        assertThat(t.focus?.id).isEqualTo("dentist")
        assertThat(DayTimelineBuilder.countdown(t.focus!!, now)).isEqualTo("in 10 h")
    }

    @Test
    fun `countdowns round up and read naturally`() {
        val e = DayTimelineBuilder.build(listOf(event("call", at(14, 11, 20), at(14, 12))), at(14, 10), zone).focus!!
        assertThat(DayTimelineBuilder.countdown(e, at(14, 10))).isEqualTo("in 1 h 20 min")
        assertThat(DayTimelineBuilder.countdown(e, at(14, 11, 20) - 30_000)).isEqualTo("in 1 min")
        assertThat(DayTimelineBuilder.countdownClock(e, at(14, 10))).isEqualTo("T-01:20")
        assertThat(DayTimelineBuilder.countdownClock(e, at(14, 11, 30))).isEqualTo("T+00:10")
    }

    @Test
    fun `nothing coming up means no focus`() {
        val t = DayTimelineBuilder.build(listOf(event("done", at(14, 8), at(14, 9))), at(14, 20), zone)
        assertThat(t.focus).isNull()
    }
}
