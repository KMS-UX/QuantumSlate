package com.quantumslate.dashboard.domain.day

import java.util.Calendar
import java.util.TimeZone

enum class EntryStatus { PAST, NOW, UPCOMING }

data class TimelineEntry(
    val id: String,
    val title: String,
    val start: Long,
    val end: Long,
    val isAllDay: Boolean,
    val status: EntryStatus
)

/** Today and tomorrow, each in running order, plus the one event worth counting down to. */
data class DayTimeline(
    val today: List<TimelineEntry>,
    val tomorrow: List<TimelineEntry>,
    /** The event in progress, else the next to start; all-day events are never "next". */
    val focus: TimelineEntry?
)

/** Minimal shape of a calendar event, so this stays free of Room and Android types. */
data class TimelineEvent(val id: String, val title: String, val start: Long, val end: Long, val isAllDay: Boolean)

object DayTimelineBuilder {

    fun build(events: List<TimelineEvent>, now: Long, zone: TimeZone = TimeZone.getDefault()): DayTimeline {
        val todayStart = startOfDay(now, zone)
        val tomorrowStart = startOfDay(todayStart + DAY + HOUR * 2, zone) // +2 h survives a DST day
        val dayAfterStart = startOfDay(tomorrowStart + DAY + HOUR * 2, zone)

        fun entriesFor(dayStart: Long, dayEnd: Long) = events
            .filter { it.start < dayEnd && it.end > dayStart }
            .sortedWith(compareByDescending<TimelineEvent> { it.isAllDay }.thenBy { it.start })
            .map { e ->
                TimelineEntry(
                    id = e.id,
                    title = e.title,
                    start = e.start,
                    end = e.end,
                    isAllDay = e.isAllDay,
                    status = when {
                        e.end <= now -> EntryStatus.PAST
                        e.start <= now -> EntryStatus.NOW
                        else -> EntryStatus.UPCOMING
                    }
                )
            }

        val today = entriesFor(todayStart, tomorrowStart)
        val tomorrow = entriesFor(tomorrowStart, dayAfterStart)
        val timed = (today + tomorrow).filter { !it.isAllDay }
        val focus = timed.firstOrNull { it.status == EntryStatus.NOW }
            ?: timed.filter { it.status == EntryStatus.UPCOMING }.minByOrNull { it.start }

        return DayTimeline(today, tomorrow, focus)
    }

    /**
     * "in 45 min", "in 2 h 10 min", "now · 25 min left", or for a day away "tomorrow".
     * Rounded up to the minute, so "in 0 min" never appears before an event starts.
     */
    fun countdown(entry: TimelineEntry, now: Long): String {
        if (entry.start <= now) {
            val left = minutesUp(entry.end - now)
            return "now · ${duration(left)} left"
        }
        val until = minutesUp(entry.start - now)
        return if (until >= 24 * 60) "tomorrow" else "in ${duration(until)}"
    }

    /** HUD form: "T-01:20", or "T+00:10" once it has started. */
    fun countdownClock(entry: TimelineEntry, now: Long): String {
        val started = entry.start <= now
        val minutes = if (started) (now - entry.start) / 60_000 else minutesUp(entry.start - now)
        return "T${if (started) "+" else "-"}%02d:%02d".format(minutes / 60, minutes % 60)
    }

    private fun minutesUp(ms: Long): Long = (ms + 59_999) / 60_000

    private fun duration(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "$m min"
            m == 0L -> "$h h"
            else -> "$h h $m min"
        }
    }

    private fun startOfDay(millis: Long, zone: TimeZone): Long = Calendar.getInstance(zone).apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
}
