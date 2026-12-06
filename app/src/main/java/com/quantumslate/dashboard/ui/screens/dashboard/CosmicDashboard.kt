package com.quantumslate.dashboard.ui.screens.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.local.DashboardWidget
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.data.remote.openmeteo.WeatherCodes
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.EntryStatus
import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign
import com.quantumslate.dashboard.ui.components.CosmicAlmanac
import com.quantumslate.dashboard.ui.components.CosmicInstrumentStatus
import com.quantumslate.dashboard.ui.components.DashboardUiState
import com.quantumslate.dashboard.ui.components.DashboardViewModel
import com.quantumslate.dashboard.ui.components.MascotWidget
import com.quantumslate.dashboard.ui.components.NowPlayingArt
import com.quantumslate.dashboard.ui.components.PhotoFrame
import com.quantumslate.dashboard.ui.components.PhotoLook
import com.quantumslate.dashboard.ui.components.TransportControls
import com.quantumslate.dashboard.ui.components.dayLabel
import com.quantumslate.dashboard.ui.components.everyThirdHour
import com.quantumslate.dashboard.ui.components.formatPlaybackTime
import com.quantumslate.dashboard.ui.components.hourLabel
import com.quantumslate.dashboard.ui.components.rememberNextAlarmPhrase
import com.quantumslate.dashboard.ui.components.rememberNow
import com.quantumslate.dashboard.ui.components.rememberPlaybackPosition
import com.quantumslate.dashboard.ui.components.rememberTimeline
import com.quantumslate.dashboard.ui.cosmic.CelestialZodiacWheel
import com.quantumslate.dashboard.ui.cosmic.CosmicUiState
import com.quantumslate.dashboard.ui.cosmic.CosmicViewModel
import com.quantumslate.dashboard.ui.cosmic.MoonPhaseVisualizer
import com.quantumslate.dashboard.ui.cosmic.OracleDialog
import com.quantumslate.dashboard.ui.cosmic.TierBadge
import com.quantumslate.dashboard.ui.dashboardViewModel
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.lens.ReadingRow
import com.quantumslate.dashboard.ui.lens.WidgetFrame
import com.quantumslate.dashboard.ui.lens.WidgetPresenter
import com.quantumslate.dashboard.ui.news.LocalNewsReader
import com.quantumslate.dashboard.ui.pages.PagedDashboard
import com.quantumslate.dashboard.ui.pages.page
import com.quantumslate.dashboard.ui.permissions.rememberCalendarPermissionRequester
import com.quantumslate.dashboard.ui.permissions.rememberLocationPermissionRequester
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The cosmic mode.
 *
 * Three pages (2026-09-14). **Sky** is the computed sky — zodiac wheel, moon phase, aspects —
 * which needs no network, no key and no AI, and is therefore the part that always works.
 * **Readings & Day** holds the sign readings and the app's ordinary day widgets through the
 * cosmic lens; **Dispatches & Audio** the news and Now Playing. Renamed, never restated
 * (MERGE_PLAN.md §4).
 *
 * Built on the lens layer: it contains no empty, error, loading or permission branch of its
 * own. Every one of those is [WidgetFrame]'s.
 */
@Composable
fun CosmicDashboard(
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {}
) {
    QuantumSlateTheme(uiMode = PreferencesManager.UiMode.COSMIC) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val dashboardViewModel: DashboardViewModel = dashboardViewModel()
            val cosmicViewModel: CosmicViewModel = dashboardViewModel()
            val uiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
            val cosmicState by cosmicViewModel.state.collectAsStateWithLifecycle()
            val sky = cosmicState.sky

            // "Grant access" has to launch the real permission dialog. Previously this
            // widget's action only re-ran the load, which re-detected the same missing
            // permission and changed nothing on screen.
            val requestCalendarPermission = rememberCalendarPermissionRequester { granted ->
                if (granted) dashboardViewModel.onCalendarPermissionGranted()
            }
            val requestLocationPermission = rememberLocationPermissionRequester { granted ->
                if (granted) dashboardViewModel.onLocationPermissionGranted()
            }

            val vocabulary = ModeVocabulary.Cosmic
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            val formatTime: (Long) -> String = { timeFormat.format(Date(it)) }
            val layout = uiState.widgetLayout

            val pages = listOf(
                page("Sky") {
                    left {
                        // Capped, or on a landscape tablet the square wheel outgrows the screen height.
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CelestialZodiacWheel(
                                positions = sky.positions,
                                aspects = sky.aspects,
                                modifier = Modifier.widthIn(max = 440.dp)
                            )
                        }
                    }
                    right { MoonPhaseVisualizer(moon = sky.moon, formatTime = formatTime) }
                    right { AspectSummary(sky = sky) }
                },
                page("Readings & Day") {
                    full { CosmicAlmanac(uiState) }
                    left {
                        HoroscopeSection(
                            state = cosmicState,
                            onSelectSign = cosmicViewModel::selectSign,
                            onOpenOracle = cosmicViewModel::openOracle
                        )
                    }
                    if (layout.isEnabled(DashboardWidget.WEATHER)) right {
                        ObservingConditions(uiState, vocabulary, formatTime,
                            onRetry = { dashboardViewModel.refreshWidget(DashboardWidget.WEATHER) },
                            // Blocked on the permission -> ask for it. Blocked on a missing key ->
                            // Settings. WidgetFrame passes one action, so choose by which state.
                            onAction = {
                                if (uiState.locationPermissionMissing && uiState.weather == null) {
                                    requestLocationPermission()
                                } else {
                                    onNavigateToSettings()
                                }
                            }
                        )
                    }
                    if (layout.isEnabled(DashboardWidget.CALENDAR)) right {
                        Transits(uiState, vocabulary, formatTime,
                            onRetry = { dashboardViewModel.refreshWidget(DashboardWidget.CALENDAR) },
                            onAction = requestCalendarPermission
                        )
                    }
                    if (layout.isEnabled(DashboardWidget.FLIGHTS)) left {
                        Missions(uiState, vocabulary, formatTime,
                            onRetry = { dashboardViewModel.refreshWidget(DashboardWidget.FLIGHTS) }
                        )
                    }
                    left { CosmicInstrumentStatus() }
                },
                page("Dispatches & Audio") {
                    full {
                        PhotoFrame(
                            look = PhotoLook.PLAIN,
                            height = 300.dp,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                            header = {
                                Text(
                                    text = "OBSERVATIONS",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                    }
                    if (layout.isEnabled(DashboardWidget.SPOTIFY)) full {
                        CosmicAudio(uiState, vocabulary, dashboardViewModel, onNavigateToSettings)
                    }
                    if (layout.isEnabled(DashboardWidget.NEWS)) full {
                        Dispatches(uiState, vocabulary,
                            onRetry = { dashboardViewModel.refreshWidget(DashboardWidget.NEWS) }
                        )
                    }
                }
            )

            PagedDashboard(
                pages = pages,
                header = { index ->
                    CosmicHeader(
                        sky = sky,
                        section = pages[index].title,
                        showMascot = layout.isEnabled(DashboardWidget.MASCOT),
                        uiState = uiState,
                        onNavigateToSettings = onNavigateToSettings
                    )
                },
                contentPadding = PaddingValues(start = 20.dp, end = 28.dp, top = 16.dp, bottom = 16.dp),
                spacing = 20.dp,
                indicatorActive = MaterialTheme.colorScheme.primary,
                indicatorInactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            )

            if (cosmicState.showOracle) {
                OracleDialog(
                    question = cosmicState.oracleQuestion,
                    answer = cosmicState.oracleAnswer,
                    isLoading = cosmicState.isOracleLoading,
                    availableTier = cosmicState.oracleAnswer?.tier ?: InsightTier.DETERMINISTIC,
                    onQuestionChanged = cosmicViewModel::onOracleQuestionChanged,
                    onSubmit = cosmicViewModel::askOracle,
                    onDismiss = cosmicViewModel::closeOracle
                )
            }
        }
    }
}

@Composable
private fun ObservingConditions(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    formatTime: (Long) -> String,
    onRetry: () -> Unit,
    onAction: () -> Unit
) {
    WidgetFrame(
        presentation = WidgetPresenter.weather(uiState, vocabulary),
        title = vocabulary.weather.title,
        onRetry = onRetry,
        onAction = onAction
    ) { weather ->
        Column {
            Text(
                text = "${weather.temperature.roundToInt()}° ${weather.condition}",
                style = MaterialTheme.typography.headlineMedium
            )
            weather.observing?.let { observing ->
                Text(
                    text = observing.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                ReadingRow("Seeing", observing.quality.label)
                ReadingRow("Cloud cover", "${observing.cloudCoverPercent}%")
                ReadingRow("Humidity", "${weather.humidity}%")
                observing.sunset?.let { ReadingRow("Sunset", formatTime(it)) }
                observing.sunrise?.let { ReadingRow("Sunrise", formatTime(it)) }
            }
            weather.rainChanceToday?.let { ReadingRow("Chance of rain today", "$it%") }
            weather.apparentTemperature?.let { ReadingRow("Feels like", "${it.roundToInt()}°") }
            weather.uvIndexMax?.let { ReadingRow("UV index", "${it.roundToInt()} · ${WeatherCodes.uvLabel(it)}") }
            weather.airQuality?.europeanAqi?.let { aqi ->
                ReadingRow("Air quality", "${WeatherCodes.airQualityLabel(aqi)} · $aqi")
            }
            if (weather.hourly.isNotEmpty()) {
                Text(
                    text = "NEXT HOURS",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
                weather.hourly.everyThirdHour(6).forEach { h ->
                    ReadingRow(
                        label = "${hourLabel(h)} · ${WeatherCodes.describe(h.weatherCode)}",
                        value = "${h.temperature.roundToInt()}° · ${h.rainChance ?: 0}%"
                    )
                }
            }
            if (weather.daily.size > 1) {
                Text(
                    text = "COMING NIGHTS",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
                weather.daily.take(5).forEachIndexed { i, d ->
                    ReadingRow(
                        label = "${dayLabel(d, i)} · ${WeatherCodes.describe(d.weatherCode)}",
                        value = "${d.high.roundToInt()}°/${d.low.roundToInt()}° · ${d.rainChance ?: 0}%"
                    )
                }
            }
            Text(
                text = OpenMeteo.ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun Transits(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    formatTime: (Long) -> String,
    onRetry: () -> Unit,
    onAction: () -> Unit
) {
    WidgetFrame(
        presentation = WidgetPresenter.calendar(uiState, vocabulary),
        title = vocabulary.calendar.title,
        onRetry = onRetry,
        onAction = onAction
    ) { _ ->
        // The presenter decides permission/empty/failed; the timeline uses every cached event.
        val now = rememberNow()
        val timeline = rememberTimeline(uiState.calendarEvents, now)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            timeline.focus?.let { next ->
                Text(
                    text = next.title,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = (if (next.status == EntryStatus.NOW) "In transit — " else "Next transit ") +
                        DayTimelineBuilder.countdown(next, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            listOf("Today" to timeline.today, "Tomorrow" to timeline.tomorrow).forEach { (label, entries) ->
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (entries.isEmpty()) {
                    Text("No transits.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                entries.forEach { entry ->
                    ReadingRow(
                        label = (if (entry.status == EntryStatus.PAST) "· " else "") + entry.title,
                        value = if (entry.isAllDay) "All day" else formatTime(entry.start)
                    )
                }
            }
        }
    }
}

@Composable
private fun Missions(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    formatTime: (Long) -> String,
    onRetry: () -> Unit
) {
    WidgetFrame(
        presentation = WidgetPresenter.flights(uiState, vocabulary),
        title = vocabulary.flights.title,
        onRetry = onRetry
    ) { flights ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            flights.forEach { flight ->
                Column {
                    // The carrier's own identifiers and status, unaltered.
                    Text(
                        text = "${flight.airline} ${flight.flightNumber} · " + flight.status.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ReadingRow(
                        label = "${flight.departureLabel} · " + flight.departureAirport,
                        value = formatTime(flight.scheduledDeparture)
                    )
                    ReadingRow(
                        label = "${flight.arrivalLabel} · " + flight.arrivalAirport,
                        value = formatTime(flight.scheduledArrival)
                    )
                }
            }
        }
    }
}

@Composable
private fun Dispatches(uiState: DashboardUiState, vocabulary: ModeVocabulary, onRetry: () -> Unit) {
    WidgetFrame(
        presentation = WidgetPresenter.news(uiState, vocabulary),
        title = vocabulary.news.title,
        onRetry = onRetry
    ) { headlines ->
        val reader = LocalNewsReader.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            headlines.forEach { headline ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                        enabled = reader != null,
                        onClickLabel = "Read this article",
                        role = Role.Button
                    ) {
                            uiState.newsArticles.firstOrNull { it.guid == headline.guid }
                                ?.let { reader?.openArticle(it) }
                        }
                ) {
                    Text(text = headline.title, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = headline.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (reader != null) {
                TextButton(onClick = { reader.openList() }) {
                    Text("All ${uiState.newsArticles.size} dispatches ›")
                }
            }
        }
    }
}

@Composable
private fun CosmicAudio(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    dashboardViewModel: DashboardViewModel,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    WidgetFrame(
        presentation = WidgetPresenter.nowPlaying(uiState, vocabulary),
        title = vocabulary.spotify.title,
        onRetry = { dashboardViewModel.refreshWidget(DashboardWidget.SPOTIFY) },
        onAction = onNavigateToSettings
    ) { track ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                track.art?.let {
                    NowPlayingArt(art = it, size = 80.dp)
                    Spacer(modifier = Modifier.size(12.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "Open the app that is playing", role = Role.Button) {
                            dashboardViewModel.nowPlayingSourceIntent()?.let {
                                runCatching { context.startActivity(it) }
                            }
                        }
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.artist.isNotBlank()) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (track.isLive) "Live · ${track.sourceLabel}" else "via ${track.sourceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TransportControls(
                    view = track,
                    tint = MaterialTheme.colorScheme.primary,
                    onPrevious = dashboardViewModel::skipPrevious,
                    onPlayPause = dashboardViewModel::playPause,
                    onNext = dashboardViewModel::skipNext
                )
            }
            if (!track.isLive) {
                val position = rememberPlaybackPosition(track.track)
                LinearProgressIndicator(
                    progress = { (position.toFloat() / track.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
                ReadingRow(
                    label = formatPlaybackTime(position),
                    value = formatPlaybackTime(track.durationMs)
                )
            }
        }
    }
}

/**
 * A sign's reading, from whichever tier could supply one.
 *
 * The twelve signs are always selectable and a reading is always produced: with no key, no
 * local server and no network, the deterministic tier composes one from the chart on screen.
 * There is deliberately no disabled state and no "AI unavailable" message anywhere in here.
 */
@Composable
private fun HoroscopeSection(
    state: CosmicUiState,
    onSelectSign: (ZodiacSign) -> Unit,
    onOpenOracle: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "READINGS",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onOpenOracle) { Text("Ask the sky") }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ZodiacSign.entries.forEach { sign ->
                val selected = state.selectedSign == sign
                TextButton(onClick = { onSelectSign(sign) }) {
                    Text(
                        text = "${sign.symbol} ${sign.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        when {
            state.isReadingLoading -> Text(
                text = "Reading the chart…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.reading != null -> Column {
                Text(
                    text = state.reading.text,
                    style = MaterialTheme.typography.bodyLarge
                )
                TierBadge(tier = state.reading.tier, modifier = Modifier.padding(top = 8.dp))
            }

            else -> Text(
                text = "Choose a sign for today's reading.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Local civil time alongside the two clocks an observer actually plans by.
 *
 * Julian Day is the continuous count astronomy uses instead of a calendar; sidereal time says
 * which part of the sky is overhead now. Both are computed, neither is fetched.
 */
@Composable
private fun CosmicHeader(
    sky: SkySnapshot,
    section: String,
    showMascot: Boolean,
    uiState: DashboardUiState,
    onNavigateToSettings: () -> Unit
) {
    val dateFormat = SimpleDateFormat("EEEE d MMMM", Locale.getDefault())
    val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = clockFormat.format(Date(sky.timestamp)),
                style = MaterialTheme.typography.displayLarge
            )
            Text(
                text = dateFormat.format(Date(sky.timestamp)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "JD %.4f  ·  ${section.uppercase()}".format(sky.julianDay),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            rememberNextAlarmPhrase()?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (showMascot) {
            MascotWidget(
                mascotState = uiState.mascotState,
                animationsEnabled = uiState.mascotAnimationsEnabled,
                musicPlaying = uiState.nowPlaying?.isPlaying == true
            )
        }

        IconButton(onClick = onNavigateToSettings) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Settings",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The tightest active aspects, which is the part of a chart that actually reads. */
@Composable
private fun AspectSummary(sky: SkySnapshot) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "ACTIVE ASPECTS",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        if (sky.aspects.isEmpty()) {
            Text(
                text = "No aspects within orb — an unusually quiet sky.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            sky.aspects.take(5).forEach { aspect ->
                ReadingRow(
                    label = "${aspect.first.symbol} ${aspect.type.symbol} ${aspect.second.symbol}" +
                        "  ${aspect.type.displayName}",
                    value = "%.1f°".format(aspect.orb)
                )
            }
        }

        Text(
            text = "Dominant: ${sky.balance.dominantElement.name.lowercase()
                .replaceFirstChar { it.uppercase() }} · " +
                sky.balance.dominantModality.name.lowercase()
                    .replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
