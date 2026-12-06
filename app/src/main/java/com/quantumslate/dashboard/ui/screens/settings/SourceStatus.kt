package com.quantumslate.dashboard.ui.screens.settings

/**
 * The data sources Settings configures, in the order their cards appear.
 *
 * Settings is organised around one question — "why is this widget empty, and how do I fix
 * it?" — so each source gets a status row at the top and a card below that holds everything
 * it needs. Before the 2026-09-13 redesign the same concerns were split across eight
 * sections in the order they were built, and nothing said *why* a widget was empty.
 */
enum class Source { WEATHER, CALENDAR, FLIGHTS, NEWS, NOW_PLAYING }

enum class SourceHealth {
    /** Configured and able to fetch. */
    READY,

    /** The user has started using this source but something blocks it. */
    NEEDS_ATTENTION,

    /** Not in use. Not a problem — every source is optional. */
    NOT_SET_UP
}

data class SourceStatus(
    val source: Source,
    val health: SourceHealth,
    /** One short line for the status row, e.g. "Needs API key". */
    val summary: String
)

/**
 * Everything the status calculation reads. Plain values, so the logic is testable without
 * Android, preferences, or permissions.
 */
data class SourceInputs(
    val useDeviceLocation: Boolean,
    val locationPermission: Boolean,
    val city: String?,
    val calendarPermission: Boolean,
    val flightKeySet: Boolean,
    val trackedFlights: Int,
    /** Null when the provider publishes no allowance. */
    val flightRequestsRemaining: Int?,
    val feeds: Int,
    /** Notification access, which Android requires before it lists media sessions. */
    val mediaAccess: Boolean,
    /** Label of the app currently playing, or null when nothing is. */
    val playingFrom: String?
)

object SourceStatusCalculator {

    fun calculate(inputs: SourceInputs): List<SourceStatus> = listOf(
        weather(inputs),
        calendar(inputs),
        flights(inputs),
        news(inputs),
        nowPlaying(inputs)
    )

    /**
     * Mirrors `WeatherLocationResolver` exactly: device location when opted in *and*
     * granted, otherwise the typed city, otherwise nothing. If the two ever disagree, this
     * row would report "Ready" for weather that cannot load — so keep them in step.
     */
    private fun weather(i: SourceInputs): SourceStatus {
        val city = i.city?.trim().orEmpty()
        return when {
            i.useDeviceLocation && i.locationPermission ->
                SourceStatus(Source.WEATHER, SourceHealth.READY, "Using device location")
            city.isNotEmpty() ->
                SourceStatus(Source.WEATHER, SourceHealth.READY, "Using $city")
            i.useDeviceLocation ->
                SourceStatus(Source.WEATHER, SourceHealth.NEEDS_ATTENTION, "Location permission off")
            else ->
                SourceStatus(Source.WEATHER, SourceHealth.NEEDS_ATTENTION, "Needs a city")
        }
    }

    private fun calendar(i: SourceInputs): SourceStatus =
        if (i.calendarPermission) {
            SourceStatus(Source.CALENDAR, SourceHealth.READY, "Reading device calendars")
        } else {
            SourceStatus(Source.CALENDAR, SourceHealth.NEEDS_ATTENTION, "Permission off")
        }

    private fun flights(i: SourceInputs): SourceStatus {
        val tracked = pluralise(i.trackedFlights, "flight")
        return when {
            i.trackedFlights == 0 && !i.flightKeySet ->
                SourceStatus(Source.FLIGHTS, SourceHealth.NOT_SET_UP, "Not set up")
            !i.flightKeySet ->
                SourceStatus(Source.FLIGHTS, SourceHealth.NEEDS_ATTENTION, "Needs API key")
            i.flightRequestsRemaining == 0 ->
                SourceStatus(Source.FLIGHTS, SourceHealth.NEEDS_ATTENTION, "Monthly budget used up")
            i.trackedFlights == 0 ->
                SourceStatus(Source.FLIGHTS, SourceHealth.NOT_SET_UP, "No flights tracked")
            i.flightRequestsRemaining != null ->
                SourceStatus(
                    Source.FLIGHTS,
                    SourceHealth.READY,
                    "$tracked · ${i.flightRequestsRemaining} requests left"
                )
            else -> SourceStatus(Source.FLIGHTS, SourceHealth.READY, tracked)
        }
    }

    private fun news(i: SourceInputs): SourceStatus =
        if (i.feeds == 0) {
            SourceStatus(Source.NEWS, SourceHealth.NOT_SET_UP, "No feeds")
        } else {
            SourceStatus(Source.NEWS, SourceHealth.READY, pluralise(i.feeds, "feed"))
        }

    /**
     * Optional, so missing access is "not set up" rather than a fault. With access granted the
     * row says which app is playing, which doubles as proof that sessions are being read.
     */
    private fun nowPlaying(i: SourceInputs): SourceStatus = when {
        !i.mediaAccess ->
            SourceStatus(Source.NOW_PLAYING, SourceHealth.NOT_SET_UP, "Needs notification access")
        i.playingFrom != null ->
            SourceStatus(Source.NOW_PLAYING, SourceHealth.READY, "Playing from ${i.playingFrom}")
        else ->
            SourceStatus(Source.NOW_PLAYING, SourceHealth.READY, "Ready · nothing playing")
    }

    /**
     * The header line. Optional sources that are simply unused do not count against the
     * total — "3 of 5 ready" would read as a fault when two sources were never wanted.
     */
    fun headline(statuses: List<SourceStatus>): String {
        val attention = statuses.count { it.health == SourceHealth.NEEDS_ATTENTION }
        return when {
            attention == 0 -> "All sources ready"
            attention == 1 -> "1 needs attention"
            else -> "$attention need attention"
        }
    }

    private fun pluralise(n: Int, noun: String) = if (n == 1) "1 $noun" else "$n ${noun}s"
}
