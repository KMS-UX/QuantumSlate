package com.quantumslate.dashboard.data.device

import android.app.AlarmManager
import android.content.Context

/**
 * The user's next alarm, as set in any clock app. [AlarmManager.getNextAlarmClock] needs no
 * permission; it only sees alarms apps register as user-visible alarm clocks, which is what
 * clock apps do.
 */
object NextAlarm {

    fun triggerTime(context: Context): Long? =
        runCatching { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime }.getOrNull()

    /** "Wake in 7 h 20 min" within a day, "Next alarm Tue 06:30" beyond it, null in the past. */
    fun phrase(trigger: Long, now: Long, clock: String, weekday: String): String? {
        val diff = trigger - now
        if (diff <= 0) return null
        if (diff > 24 * 3_600_000L) return "Next alarm $weekday $clock"
        val minutes = (diff + 59_999) / 60_000
        val h = minutes / 60
        val m = minutes % 60
        val span = when {
            h == 0L -> "$m min"
            m == 0L -> "$h h"
            else -> "$h h $m min"
        }
        return "Alarm $clock · wake in $span"
    }
}
