package com.quantumslate.dashboard.domain.display

/**
 * When the dashboard stays awake and when it dims — pure rules, so they are unit-tested
 * without a device clock or a battery.
 */
enum class KeepScreenOn(val label: String, val detail: String) {
    WHILE_CHARGING("While charging", "Stays on when plugged in or docked; sleeps normally on battery."),
    ALWAYS("Always", "Never sleeps while the app is open. Drains the battery when unplugged."),
    NEVER("Never", "Follows the tablet's own screen timeout.");

    fun shouldKeepOn(charging: Boolean): Boolean = when (this) {
        WHILE_CHARGING -> charging
        ALWAYS -> true
        NEVER -> false
    }
}

/** A daily time range in minutes after midnight; may cross midnight (22:00–07:00). */
data class NightWindow(val startMinute: Int, val endMinute: Int) {

    fun contains(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }

    companion object {
        val DEFAULT = NightWindow(22 * 60, 7 * 60)

        fun format(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

        /** "22:00" → 1320; anything malformed → [fallback]. */
        fun parse(raw: String?, fallback: Int): Int {
            val parts = raw?.split(":") ?: return fallback
            val h = parts.getOrNull(0)?.toIntOrNull() ?: return fallback
            val m = parts.getOrNull(1)?.toIntOrNull() ?: return fallback
            return if (h in 0..23 && m in 0..59) h * 60 + m else fallback
        }
    }
}

/**
 * Whether the night dim applies right now. A touch during the night "wakes" the dashboard for a
 * short while, so the tablet stays usable at 2 a.m. without switching the feature off.
 */
fun isDimmed(enabled: Boolean, window: NightWindow, minuteOfDay: Int, now: Long, wokenUntil: Long): Boolean =
    enabled && window.contains(minuteOfDay) && now >= wokenUntil
