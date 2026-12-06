package com.quantumslate.dashboard.ui.lens

import com.quantumslate.dashboard.ui.components.DashboardUiState

/**
 * Turns canonical dashboard state into per-mode presentations.
 *
 * Pure functions: no I/O, no Android types, no Compose. That is the point — the rules for
 * "loading or empty or failed or stale" are the ones most often got subtly wrong, they were
 * previously written once per dashboard, and here they are testable without an emulator.
 *
 * Precedence is the same for every widget, and it is deliberate:
 *
 *  1. **Content wins over loading.** A cached value with a refresh in flight shows the value,
 *     not a spinner — the dashboard is on display for hours and must not blink on every sync.
 *  2. **Content wins over failure.** A failed refresh over good cached data is a staleness
 *     signal, not an error screen.
 *  3. **Permission beats emptiness.** "No events" is a lie when the truth is "not allowed to
 *     look".
 */
object WidgetPresenter {

    fun weather(
        state: DashboardUiState,
        vocabulary: ModeVocabulary
    ): WidgetPresentation<WeatherView> {
        if (state.locationPermissionMissing && state.weather == null) {
            return WidgetPresentation.NeedsPermission(
                message = "Location access is off, so conditions cannot be resolved for here.",
                actionLabel = "Grant access"
            )
        }

        val weather = state.weather
            ?: return when {
                state.isWeatherLoading -> WidgetPresentation.Loading
                state.weatherError != null -> WidgetPresentation.Failed(state.weatherError)
                else -> WidgetPresentation.Empty(
                    vocabulary.weather.emptyMessage,
                    vocabulary.weather.addActionLabel
                )
            }

        return WidgetPresentation.Content(
            value = WeatherView(
                temperature = weather.temperature,
                condition = weather.condition,
                highTemp = weather.highTemp,
                lowTemp = weather.lowTemp,
                location = weather.location,
                humidity = weather.humidity,
                windSpeed = weather.windSpeed,
                iconUrl = weather.iconUrl,
                cloudCoverPercent = weather.cloudCoverPercent,
                sunrise = weather.sunrise,
                sunset = weather.sunset,
                observing = if (vocabulary.showObservingConditions) {
                    observingConditions(
                        cloudCoverPercent = weather.cloudCoverPercent,
                        humidity = weather.humidity,
                        sunrise = weather.sunrise,
                        sunset = weather.sunset
                    )
                } else {
                    null
                },
                weatherCode = weather.weatherCode,
                apparentTemperature = weather.apparentTemperature,
                rainChanceToday = weather.rainChanceToday,
                uvIndexMax = weather.uvIndexMax,
                hourly = weather.hourly,
                daily = weather.daily,
                airQuality = weather.airQuality
            ),
            lastUpdated = state.weatherLastUpdated,
            isStale = state.weatherError != null
        )
    }

    /**
     * Observing quality from cloud cover, with humidity as a tiebreak.
     *
     * Cloud cover dominates: no amount of dry air helps under overcast. Humidity only
     * separates an otherwise-clear sky into steady and murky, which is why it can demote by
     * one grade but never promote.
     */
    fun observingConditions(
        cloudCoverPercent: Int,
        humidity: Int,
        sunrise: Long?,
        sunset: Long?
    ): ObservingConditions {
        val quality = when {
            cloudCoverPercent >= 88 -> SeeingQuality.OVERCAST
            cloudCoverPercent >= 60 -> SeeingQuality.POOR
            cloudCoverPercent >= 35 -> SeeingQuality.FAIR
            cloudCoverPercent >= 12 -> if (humidity >= 85) SeeingQuality.FAIR else SeeingQuality.GOOD
            else -> if (humidity >= 85) SeeingQuality.GOOD else SeeingQuality.EXCELLENT
        }

        val summary = when (quality) {
            SeeingQuality.EXCELLENT -> "Clear and dry — faint objects within reach."
            SeeingQuality.GOOD -> "Mostly clear; brighter objects will hold detail."
            SeeingQuality.FAIR -> "Broken cloud — expect to wait for gaps."
            SeeingQuality.POOR -> "Heavy cloud; only the Moon and planets will cut through."
            SeeingQuality.OVERCAST -> "Overcast. Nothing to be seen tonight."
        }

        return ObservingConditions(
            cloudCoverPercent = cloudCoverPercent,
            quality = quality,
            summary = summary,
            sunrise = sunrise,
            sunset = sunset
        )
    }

    fun calendar(
        state: DashboardUiState,
        vocabulary: ModeVocabulary
    ): WidgetPresentation<List<EventView>> {
        if (state.calendarPermissionMissing) {
            return WidgetPresentation.NeedsPermission(
                message = "Calendar access is off, so events on this device cannot be read.",
                actionLabel = "Grant access"
            )
        }

        if (state.calendarEvents.isEmpty()) {
            return when {
                state.isCalendarLoading -> WidgetPresentation.Loading
                state.calendarError != null -> WidgetPresentation.Failed(state.calendarError)
                else -> WidgetPresentation.Empty(vocabulary.calendar.emptyMessage)
            }
        }

        return WidgetPresentation.Content(
            value = state.calendarEvents
                .sortedBy { it.startTime }
                .take(vocabulary.calendarLimit)
                .map {
                    EventView(
                        id = it.id,
                        title = it.title,
                        startTime = it.startTime,
                        endTime = it.endTime,
                        calendarName = it.calendarName,
                        color = it.color,
                        isAllDay = it.isAllDay
                    )
                },
            lastUpdated = state.calendarLastUpdated,
            isStale = state.calendarError != null
        )
    }

    fun news(
        state: DashboardUiState,
        vocabulary: ModeVocabulary
    ): WidgetPresentation<List<HeadlineView>> {
        if (state.newsArticles.isEmpty()) {
            return when {
                state.isNewsLoading -> WidgetPresentation.Loading
                state.newsError != null -> WidgetPresentation.Failed(state.newsError)
                else -> WidgetPresentation.Empty(
                    vocabulary.news.emptyMessage,
                    vocabulary.news.addActionLabel
                )
            }
        }

        return WidgetPresentation.Content(
            value = state.newsArticles
                .sortedByDescending { it.pubDate }
                .take(vocabulary.newsLimit)
                .map {
                    HeadlineView(
                        guid = it.guid,
                        title = it.title,
                        source = it.source,
                        publishedAt = it.pubDate,
                        link = it.link
                    )
                },
            lastUpdated = state.newsLastUpdated,
            isStale = state.newsError != null
        )
    }

    /**
     * Tracked flights, renamed but never restated.
     *
     * The vocabulary supplies only [FlightView.departureLabel] and
     * [FlightView.arrivalLabel]; carrier, number, times, gate and status pass through
     * untouched in every mode. See MERGE_PLAN.md §4.
     */
    fun flights(
        state: DashboardUiState,
        vocabulary: ModeVocabulary
    ): WidgetPresentation<List<FlightView>> {
        if (state.flights.isEmpty()) {
            return when {
                state.isFlightsLoading -> WidgetPresentation.Loading
                state.flightsError != null -> WidgetPresentation.Failed(state.flightsError)
                else -> WidgetPresentation.Empty(
                    vocabulary.flights.emptyMessage,
                    vocabulary.flights.addActionLabel
                )
            }
        }

        return WidgetPresentation.Content(
            value = state.flights
                .sortedBy { it.scheduledDeparture }
                .take(vocabulary.flightLimit)
                .map {
                    FlightView(
                        flightNumber = it.flightNumber,
                        airline = it.airline,
                        departureAirport = it.departureAirport,
                        arrivalAirport = it.arrivalAirport,
                        scheduledDeparture = it.scheduledDeparture,
                        scheduledArrival = it.scheduledArrival,
                        estimatedDeparture = it.estimatedDeparture,
                        estimatedArrival = it.estimatedArrival,
                        status = it.status,
                        gate = it.gate,
                        terminal = it.terminal,
                        departureLabel = vocabulary.departureLabel,
                        arrivalLabel = vocabulary.arrivalLabel
                    )
                },
            lastUpdated = state.flightsLastUpdated,
            isStale = state.flightsError != null
        )
    }

    fun nowPlaying(
        state: DashboardUiState,
        vocabulary: ModeVocabulary
    ): WidgetPresentation<NowPlayingView> {
        if (!state.nowPlayingAccess) {
            return WidgetPresentation.NeedsPermission(
                message = NOW_PLAYING_ACCESS_MESSAGE,
                actionLabel = "Open Settings"
            )
        }
        val track = state.nowPlaying
            ?: return WidgetPresentation.Empty(vocabulary.spotify.emptyMessage)

        // Live data straight from the session: never loading, never stale.
        return WidgetPresentation.Content(
            value = NowPlayingView(
                title = track.title,
                artist = track.artist,
                album = track.album,
                art = track.art,
                isPlaying = track.isPlaying,
                isLive = track.isLive,
                durationMs = track.durationMs,
                sourceLabel = track.sourceLabel,
                canSkipNext = track.canSkipNext,
                canSkipPrevious = track.canSkipPrevious,
                track = track
            )
        )
    }

    const val NOW_PLAYING_ACCESS_MESSAGE =
        "Grant notification access in Settings to show what is playing on this device."
}
