package com.quantumslate.dashboard.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.quantumslate.dashboard.data.local.CalendarEventEntity
import com.quantumslate.dashboard.domain.day.DayTimeline
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.TimelineEvent
import com.quantumslate.dashboard.domain.model.DailyForecast
import com.quantumslate.dashboard.domain.model.HourlyForecast
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The current time, advancing every [periodMs]. For countdowns and anything else that must tick. */
@Composable
fun rememberNow(periodMs: Long = 30_000): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** Today and tomorrow from the cached events, rebuilt as the clock moves. */
@Composable
fun rememberTimeline(events: List<CalendarEventEntity>, now: Long): DayTimeline {
    val mapped = remember(events) { events.map { TimelineEvent(it.id, it.title, it.startTime, it.endTime, it.isAllDay) } }
    // Minute resolution is enough for statuses; avoids rebuilding on every tick of a seconds clock.
    val minute = now / 60_000
    return remember(mapped, minute) { DayTimelineBuilder.build(mapped, now) }
}

fun clockLabel(millis: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

/** "15:00". */
fun hourLabel(forecast: HourlyForecast): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(forecast.time))

/**
 * "Today", "Tomorrow", else "Wed", by position in the forecast (which always starts today).
 *
 * Not by comparing dates: the forecast's days start at midnight *where the forecast is for*,
 * which in a city other than the tablet's own time zone is the previous evening locally — the
 * first entry read as "Sat" on a Sunday. The weekday is read at that day's noon for the same reason.
 */
fun dayLabel(forecast: DailyForecast, index: Int): String = when (index) {
    0 -> "Today"
    1 -> "Tomorrow"
    else -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(forecast.date + 12 * 3_600_000L))
}

/** Every third hour of the next day, so a strip shows the shape of the day without crowding. */
fun List<HourlyForecast>.everyThirdHour(count: Int = 8): List<HourlyForecast> =
    filterIndexed { i, _ -> i % 3 == 0 }.take(count)
