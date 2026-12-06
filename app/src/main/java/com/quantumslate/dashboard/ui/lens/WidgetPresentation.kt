package com.quantumslate.dashboard.ui.lens

import androidx.compose.runtime.Immutable

/**
 * The resolved state of one widget, ready to render.
 *
 * Every widget in the app is in exactly one of these states, and the rules for deciding which
 * are written once in [WidgetPresenter] rather than re-derived inside each dashboard. A
 * composable that receives this has no branching left to get wrong: it renders content, or it
 * hands the other cases to a shared frame.
 */
sealed interface WidgetPresentation<out T> {

    /** Data to show. [isStale] means it is cached and past its expiry, not that it is wrong. */
    data class Content<T>(
        val value: T,
        val lastUpdated: Long? = null,
        val isStale: Boolean = false
    ) : WidgetPresentation<T>

    /** A fetch is in flight and nothing cached is available to show meanwhile. */
    data object Loading : WidgetPresentation<Nothing>

    /** Configured correctly, but there is genuinely nothing to show. */
    data class Empty(
        val message: String,
        val actionLabel: String? = null
    ) : WidgetPresentation<Nothing>

    /** A fetch failed and no cached value survives. */
    data class Failed(val message: String) : WidgetPresentation<Nothing>

    /** Blocked on a runtime permission the user can grant from here. */
    data class NeedsPermission(
        val message: String,
        val actionLabel: String
    ) : WidgetPresentation<Nothing>
}

// ---------------------------------------------------------------- Presented widget contents

/**
 * A weather reading, with the mode's framing already applied.
 *
 * [observing] is populated only for modes that ask for it, and is derived from cloud cover and
 * humidity the forecast call already returns — no second request.
 */
/** Immutable: `hourly` and `daily` are fresh lists from the mappers. See DashboardUiState. */
@Immutable
data class WeatherView(
    val temperature: Double,
    val condition: String,
    val highTemp: Double,
    val lowTemp: Double,
    val location: String,
    val humidity: Int,
    val windSpeed: Double,
    val iconUrl: String?,
    val observing: ObservingConditions?,
    /**
     * Cloud cover, sunrise and sunset as first-class fields.
     *
     * They were reachable only through [observing], which is populated for the cosmic lens
     * alone - so a conventional mode asking for sunset had no way to get it through the lens
     * and had to read `uiState.weather` directly, which is exactly the bypass this layer
     * exists to remove.
     */
    val cloudCoverPercent: Int,
    val sunrise: Long?,
    val sunset: Long?,
    val weatherCode: Int? = null,
    val apparentTemperature: Double? = null,
    val rainChanceToday: Int? = null,
    val uvIndexMax: Double? = null,
    val hourly: List<com.quantumslate.dashboard.domain.model.HourlyForecast> = emptyList(),
    val daily: List<com.quantumslate.dashboard.domain.model.DailyForecast> = emptyList(),
    val airQuality: com.quantumslate.dashboard.domain.model.AirQuality? = null
)

/**
 * How good the sky is for looking at, derived from real measurements.
 *
 * This is a re-presentation of cloud cover and humidity, not a new claim: the [summary] says
 * what the numbers mean for an observer, and the numbers themselves are unchanged.
 */
data class ObservingConditions(
    val cloudCoverPercent: Int,
    val quality: SeeingQuality,
    val summary: String,
    val sunrise: Long?,
    val sunset: Long?
)

enum class SeeingQuality(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor"),
    OVERCAST("Overcast")
}

/** One calendar entry, framed by the mode but carrying the event's real fields. */
data class EventView(
    val id: String,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val calendarName: String,
    val color: Int,
    val isAllDay: Boolean
)

data class HeadlineView(
    val guid: String,
    val title: String,
    val source: String,
    val publishedAt: Long,
    val link: String
)

/**
 * One tracked flight.
 *
 * [departureLabel] and [arrivalLabel] come from the mode's vocabulary — "Departs" or "Launch
 * window" — while every other field is the carrier's own data, unaltered. A mode may rename
 * the row; it may not restate it.
 */
data class FlightView(
    val flightNumber: String,
    val airline: String,
    val departureAirport: String,
    val arrivalAirport: String,
    val scheduledDeparture: Long,
    val scheduledArrival: Long,
    val estimatedDeparture: Long?,
    val estimatedArrival: Long?,
    val status: String,
    val gate: String?,
    val terminal: String?,
    val departureLabel: String,
    val arrivalLabel: String
)

/**
 * What is playing, from any app on the device. [track] carries the live position; render
 * `track.positionAt(SystemClock.elapsedRealtime())` on a ticker rather than a frozen number.
 */
/** Immutable: a snapshot of one media session, replaced rather than edited. */
@Immutable
data class NowPlayingView(
    val title: String,
    /** Blank for sources that give none, such as many radio streams. */
    val artist: String,
    val album: String,
    val art: android.graphics.Bitmap?,
    val isPlaying: Boolean,
    val isLive: Boolean,
    val durationMs: Long,
    /** "Spotify", "BBC Sounds", "Radio Garden" — so the user knows where to change it. */
    val sourceLabel: String,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean,
    val track: com.quantumslate.dashboard.data.media.NowPlaying
)

/**
 * Which *kind* of state this is, ignoring the data inside it.
 *
 * [WidgetFrame] animates between states and must not animate between two readings of the same
 * state. Keying the transition on the presentation itself would crossfade the weather panel
 * every time the temperature arrived, which is precisely the blink that the precedence rules in
 * [WidgetPresenter] exist to prevent - a dashboard on display for hours must not twitch on each
 * sync. So two different [WidgetPresentation.Content] values share a key, and the five kinds
 * have five distinct ones. Both halves of that are pinned by a test.
 *
 * The `when` is exhaustive over the sealed interface, so a sixth state cannot be added without
 * deciding what it is called here.
 */
val WidgetPresentation<*>.stateKey: String
    get() = when (this) {
        is WidgetPresentation.Content -> "content"
        is WidgetPresentation.Loading -> "loading"
        is WidgetPresentation.Empty -> "empty"
        is WidgetPresentation.Failed -> "failed"
        is WidgetPresentation.NeedsPermission -> "permission"
    }
