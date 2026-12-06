package com.quantumslate.dashboard.domain.display

/**
 * The rules for what changes on screen without a touch: which page shows, and which theme.
 * Pure, so the timing is unit-tested rather than waited for.
 */
object PageRotation {

    /** Offered in Settings. */
    val INTERVAL_CHOICES_MINUTES = listOf(1, 2, 5, 10, 15)
    const val DEFAULT_INTERVAL_MINUTES = 5

    /**
     * Advance once a full interval has passed since both the last touch and the last change,
     * so a page the user just looked at, or just arrived on, is never snatched away.
     */
    fun shouldAdvance(now: Long, lastInteraction: Long, lastAdvance: Long, intervalMs: Long, blocked: Boolean): Boolean =
        !blocked && intervalMs > 0 && now - maxOf(lastInteraction, lastAdvance) >= intervalMs

    fun next(current: Int, count: Int): Int = if (count <= 1) 0 else (current + 1) % count
}

/** The three parts of a day the themes are assigned to. */
enum class DaySlot { MORNING, AFTERNOON, NIGHT }

object ModeSchedule {

    const val NOON = 12 * 60

    /** Assume a person who walks up to the tablet is looking at it; do not switch under them. */
    const val MIN_IDLE_MS = 60_000L

    /** Used when neither a location nor a cached forecast can give real sun times. */
    const val FALLBACK_SUNRISE = 6 * 60 + 30
    const val FALLBACK_SUNSET = 18 * 60 + 30

    /**
     * Sunrise to noon is morning, noon to sunset afternoon, the rest night. Where the sun sets
     * before noon or rises after it (far north in winter), the empty slot simply never occurs.
     */
    fun slotAt(minuteOfDay: Int, sunriseMinute: Int, sunsetMinute: Int): DaySlot = when {
        minuteOfDay < sunriseMinute || minuteOfDay >= sunsetMinute -> DaySlot.NIGHT
        minuteOfDay < NOON -> DaySlot.MORNING
        else -> DaySlot.AFTERNOON
    }

    /**
     * Switch only at a slot boundary the user has not already answered. A manual swipe
     * "acknowledges" the current slot, so the user's choice holds until the next boundary.
     */
    fun shouldSwitch(enabled: Boolean, slot: DaySlot, acknowledged: DaySlot?, idleMs: Long, blocked: Boolean): Boolean =
        enabled && !blocked && slot != acknowledged && idleMs >= MIN_IDLE_MS
}
