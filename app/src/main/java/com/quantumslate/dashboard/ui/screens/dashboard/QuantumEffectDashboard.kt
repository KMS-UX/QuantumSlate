package com.quantumslate.dashboard.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.data.local.DashboardWidget
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.data.remote.openmeteo.WeatherCodes
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.EntryStatus
import com.quantumslate.dashboard.domain.day.TimelineEntry
import com.quantumslate.dashboard.ui.dashboardViewModel
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.lens.WidgetPresentation
import com.quantumslate.dashboard.ui.lens.WidgetPresenter
import com.quantumslate.dashboard.ui.news.LocalNewsReader
import com.quantumslate.dashboard.ui.pages.PagedDashboard
import com.quantumslate.dashboard.ui.pages.page
import com.quantumslate.dashboard.ui.permissions.rememberCalendarPermissionRequester
import com.quantumslate.dashboard.ui.theme.QeAlertRed
import com.quantumslate.dashboard.ui.theme.QeAtomGold
import com.quantumslate.dashboard.ui.theme.QeBarTrack
import com.quantumslate.dashboard.ui.theme.QeElectricBlue
import com.quantumslate.dashboard.ui.theme.QeFg2
import com.quantumslate.dashboard.ui.theme.QeQuantumPurple
import com.quantumslate.dashboard.ui.theme.QeSuccessGreen
import com.quantumslate.dashboard.ui.theme.QeTeal
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Mode D — QuantumEffect.
 *
 * A HUD read of the same data the other modes show, built from the Quantum Effect Design
 * System's own primitives (QePanel, QeStatBar) and palette. Each widget becomes a
 * corner-ticked panel with an accent drawn from the source system's semantic roles:
 * gold for headings, teal for sections, purple for brand, red for alerts.
 *
 * Three pages (2026-09-14): Overview · Operations · Comms & Audio. They rotate when idle, and pair
 * into two columns on a wide screen.
 */
@Composable
fun QuantumEffectDashboard(
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {}
) {
    QuantumSlateTheme(uiMode = PreferencesManager.UiMode.QUANTUM_EFFECT) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val vm: DashboardViewModel = dashboardViewModel()
            val uiState by vm.uiState.collectAsState()

            var showAddFlight by remember { mutableStateOf(false) }
            var showAddFeed by remember { mutableStateOf(false) }
            val requestCalendarPermission = rememberCalendarPermissionRequester { granted ->
                if (granted) vm.onCalendarPermissionGranted()
            }

            if (showAddFlight) {
                AddFlightDialog(
                    onDismiss = { showAddFlight = false },
                    onConfirm = { vm.addTrackedFlight(it); showAddFlight = false },
                    existingFlights = vm.trackedFlights
                )
            }
            if (showAddFeed) {
                AddFeedDialog(
                    onDismiss = { showAddFeed = false },
                    onConfirm = { vm.addRssFeed(it); showAddFeed = false },
                    existingFeeds = vm.rssFeeds
                )
            }

            val layout = uiState.widgetLayout
            val pages = listOf(
                page("Overview") {
                    full { QeBriefing(uiState) }
                    left { QeChrono() }
                    if (layout.isEnabled(DashboardWidget.WEATHER)) right { QeAtmos(uiState, detailed = false) }
                    if (layout.isEnabled(DashboardWidget.CALENDAR)) left { QeMissionLog(uiState, compact = true, onGrant = requestCalendarPermission) }
                    if (layout.isEnabled(DashboardWidget.NEWS)) right { QeComms(uiState, limit = 3, onAddFeed = { showAddFeed = true }) }
                },
                page("Operations") {
                    if (layout.isEnabled(DashboardWidget.WEATHER)) left { QeAtmos(uiState, detailed = true) }
                    right { QeSystemsPanel() }
                    if (layout.isEnabled(DashboardWidget.CALENDAR)) left { QeMissionLog(uiState, compact = false, onGrant = requestCalendarPermission) }
                    if (layout.isEnabled(DashboardWidget.FLIGHTS)) right { QeTransit(uiState, onAddFlight = { showAddFlight = true }) }
                },
                page("Comms & Audio") {
                    full {
                        PhotoFrame(look = PhotoLook.PLAIN, height = 300.dp, header = {
                            Text("VISUAL FEED", style = MaterialTheme.typography.labelSmall, color = QeTeal)
                        })
                    }
                    if (layout.isEnabled(DashboardWidget.SPOTIFY)) full { QeAudio(uiState, vm, onNavigateToSettings) }
                    if (layout.isEnabled(DashboardWidget.NEWS)) full { QeComms(uiState, limit = 8, onAddFeed = { showAddFeed = true }) }
                    full { QeGalacticWire() }
                }
            )

            PagedDashboard(
                pages = pages,
                header = { index ->
                    QeHeader(
                        uiState = uiState,
                        section = pages[index].title,
                        onRefresh = vm::refreshAll,
                        onNavigateToSettings = onNavigateToSettings
                    )
                },
                contentPadding = PaddingValues(start = 16.dp, end = 28.dp, top = 20.dp, bottom = 20.dp),
                spacing = 14.dp,
                indicatorActive = QeTeal,
                indicatorInactive = QeFg2.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun QeHeader(
    uiState: DashboardUiState,
    section: String,
    onRefresh: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "QUANTUMSLATE",
                style = MaterialTheme.typography.headlineLarge,
                color = QeAtomGold,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = SimpleDateFormat("EEEE dd MMM yyyy", Locale.getDefault()).format(Date()).uppercase() +
                    "  ·  " + section.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = QeFg2
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (uiState.widgetLayout.isEnabled(DashboardWidget.MASCOT)) {
                MascotWidget(
                    mascotState = uiState.mascotState,
                    size = 72,
                    animationsEnabled = uiState.mascotAnimationsEnabled,
                    musicPlaying = uiState.nowPlaying?.isPlaying == true
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, "Refresh", tint = QeTeal)
            }
            IconButton(onClick = onNavigateToSettings) {
                Icon(Icons.Default.Settings, "Settings", tint = QeTeal)
            }
        }
    }
}

@Composable
private fun QeChrono() {
    QePanel(title = "Chrono", accent = QeElectricBlue, modifier = Modifier.fillMaxWidth()) {
        TimeDateWidget()
        rememberNextAlarmPhrase()?.let {
            Text(it.uppercase(), style = MaterialTheme.typography.labelSmall, color = QeAtomGold)
        }
    }
}

@Composable
private fun QeAtmos(uiState: DashboardUiState, detailed: Boolean) {
    QePanel(title = "Atmos", accent = QeTeal, modifier = Modifier.fillMaxWidth()) {
        val w = uiState.weather
        if (w == null) {
            Text(
                text = uiState.weatherError ?: "NO SIGNAL",
                style = MaterialTheme.typography.bodySmall,
                color = QeFg2
            )
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${w.temperature.roundToInt()}°",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(w.condition.uppercase(), style = MaterialTheme.typography.bodySmall, color = QeFg2)
                    Text(
                        text = "H ${w.highTemp.roundToInt()}°  L ${w.lowTemp.roundToInt()}°" +
                            (w.apparentTemperature?.let { "  FEELS ${it.roundToInt()}°" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = QeTeal
                    )
                }
            }
            w.rainChanceToday?.let {
                QeStatBar(label = "Precip chance", value = it.toFloat(), max = 100f, to = QeElectricBlue)
            }
            if (detailed) {
                QeStatBar(label = "Humidity", value = w.humidity.toFloat(), max = 100f, to = QeElectricBlue)
                QeStatBar(label = "Cloud cover", value = w.cloudCoverPercent.toFloat(), max = 100f, to = QeFg2)
                w.uvIndexMax?.let { uv ->
                    QeStatBar(
                        label = "UV · ${WeatherCodes.uvLabel(uv)}",
                        value = uv.toFloat(),
                        max = 11f,
                        to = if (uv >= 6) QeAlertRed else QeAtomGold,
                        showValue = false
                    )
                }
                w.airQuality?.europeanAqi?.let { aqi ->
                    QeStatBar(
                        label = "Air · ${WeatherCodes.airQualityLabel(aqi)}" + (w.airQuality?.pm25?.let { " · PM2.5 ${"%.1f".format(it)}" } ?: ""),
                        value = aqi.toFloat(),
                        max = 100f,
                        to = if (aqi > 60) QeAlertRed else QeSuccessGreen,
                        showValue = false
                    )
                }
                if (w.hourly.isNotEmpty()) {
                    Text("FORECAST · NEXT 24H", style = MaterialTheme.typography.labelSmall, color = QeFg2, modifier = Modifier.padding(top = 6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        w.hourly.everyThirdHour(8).forEach { h ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${h.temperature.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                // Rain chance as a column that fills upwards.
                                Box(Modifier.width(10.dp).height(28.dp).background(QeBarTrack), contentAlignment = Alignment.BottomCenter) {
                                    Box(Modifier.width(10.dp).height((28 * (h.rainChance ?: 0) / 100).dp).background(QeElectricBlue))
                                }
                                Text(hourLabel(h).take(2), style = MaterialTheme.typography.labelSmall, color = QeFg2)
                            }
                        }
                    }
                }
                w.daily.take(5).forEachIndexed { i, d ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(dayLabel(d, i).take(3).uppercase(), style = MaterialTheme.typography.labelSmall, color = QeTeal, modifier = Modifier.width(44.dp))
                        Text(WeatherCodes.short(d.weatherCode).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Text("${d.high.roundToInt()}°/${d.low.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(64.dp))
                        Text("${d.rainChance ?: 0}%", style = MaterialTheme.typography.labelSmall, color = QeElectricBlue)
                    }
                }
                Text(OpenMeteo.ATTRIBUTION.uppercase(), style = MaterialTheme.typography.labelSmall, color = QeFg2.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun QeMissionLog(uiState: DashboardUiState, compact: Boolean, onGrant: () -> Unit) {
    val now = rememberNow()
    val timeline = rememberTimeline(uiState.calendarEvents, now)
    QePanel(title = "Mission Log", accent = QeQuantumPurple, modifier = Modifier.fillMaxWidth()) {
        when {
            uiState.calendarPermissionMissing -> {
                Text(
                    text = "CALENDAR ACCESS REQUIRED — TAP + TO GRANT",
                    style = MaterialTheme.typography.bodySmall,
                    color = QeAtomGold,
                    modifier = Modifier.fillMaxWidth()
                )
                IconButton(onClick = onGrant) {
                    Icon(Icons.Default.Add, "Grant calendar access", tint = QeAtomGold)
                }
            }
            timeline.today.isEmpty() && timeline.tomorrow.isEmpty() -> Text(
                text = "NO OBJECTIVES IN RANGE",
                style = MaterialTheme.typography.bodySmall,
                color = QeFg2
            )
            else -> {
                timeline.focus?.let { next ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = DayTimelineBuilder.countdownClock(next, now),
                            style = MaterialTheme.typography.headlineLarge,
                            color = QeAtomGold
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            text = next.title.uppercase(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val rows = if (compact) {
                    (timeline.today + timeline.tomorrow).filter { it.status != EntryStatus.PAST && it.id != timeline.focus?.id }.take(3)
                } else null
                if (rows != null) {
                    rows.forEach { QeTimelineRow(it) }
                } else {
                    Text("TODAY", style = MaterialTheme.typography.labelSmall, color = QeFg2, modifier = Modifier.padding(top = 4.dp))
                    if (timeline.today.isEmpty()) Text("—", color = QeFg2)
                    timeline.today.forEach { QeTimelineRow(it) }
                    Text("TOMORROW", style = MaterialTheme.typography.labelSmall, color = QeFg2, modifier = Modifier.padding(top = 4.dp))
                    if (timeline.tomorrow.isEmpty()) Text("—", color = QeFg2)
                    timeline.tomorrow.forEach { QeTimelineRow(it) }
                }
            }
        }
    }
}

@Composable
private fun QeTimelineRow(entry: TimelineEntry) {
    val color = when (entry.status) {
        EntryStatus.PAST -> QeFg2.copy(alpha = 0.5f)
        EntryStatus.NOW -> QeSuccessGreen
        EntryStatus.UPCOMING -> MaterialTheme.colorScheme.onSurface
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (entry.isAllDay) "ALL DAY" else clockLabel(entry.start),
            style = MaterialTheme.typography.labelSmall,
            color = if (entry.status == EntryStatus.PAST) color else QeTeal,
            modifier = Modifier.width(64.dp)
        )
        Text(
            text = (if (entry.status == EntryStatus.NOW) "● " else "▸ ") + entry.title,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QeTransit(uiState: DashboardUiState, onAddFlight: () -> Unit) {
    QePanel(title = "Transit", accent = QeAtomGold, modifier = Modifier.fillMaxWidth()) {
        if (uiState.flights.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NO VESSELS TRACKED",
                    style = MaterialTheme.typography.bodySmall,
                    color = QeFg2
                )
                IconButton(onClick = onAddFlight) {
                    Icon(Icons.Default.Add, "Track a flight", tint = QeAtomGold)
                }
            }
        } else {
            uiState.flights.forEach { f ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = f.flightNumber,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${f.departureAirport}→${f.arrivalAirport}",
                        style = MaterialTheme.typography.bodySmall,
                        color = QeFg2
                    )
                    Text(
                        text = f.status.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(f.status)
                    )
                }
            }
        }

        // The free flight tier is small enough that the remaining allowance is
        // genuinely operational information, so it gets a HUD meter.
        uiState.flightRequestsRemaining?.let { left ->
            Spacer(modifier = Modifier.height(4.dp))
            QeStatBar(
                label = "API Budget",
                value = left.toFloat(),
                max = 95f,
                to = if (left < 15) QeAlertRed else QeSuccessGreen
            )
        }
    }
}

@Composable
private fun QeComms(uiState: DashboardUiState, limit: Int, onAddFeed: () -> Unit) {
    QePanel(title = "Comms", accent = QeTeal, modifier = Modifier.fillMaxWidth()) {
        if (uiState.newsArticles.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NO INCOMING TRANSMISSIONS",
                    style = MaterialTheme.typography.bodySmall,
                    color = QeFg2
                )
                IconButton(onClick = onAddFeed) {
                    Icon(Icons.Default.Add, "Add news feed", tint = QeTeal)
                }
            }
        } else {
            val reader = LocalNewsReader.current
            uiState.newsArticles.take(limit).forEach { a ->
                Text(
                    text = "▸ ${a.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = reader != null) { reader?.openArticle(a) }
                        .padding(vertical = 2.dp)
                )
            }
            if (reader != null) {
                Text(
                    text = "OPEN ALL ${uiState.newsArticles.size} TRANSMISSIONS ▸",
                    style = MaterialTheme.typography.labelSmall,
                    color = QeTeal,
                    modifier = Modifier
                        .clickable { reader.openList() }
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

/** Now Playing: any app on the device, radio included. */
@Composable
private fun QeAudio(uiState: DashboardUiState, vm: DashboardViewModel, onNavigateToSettings: () -> Unit) {
    val context = LocalContext.current
    val vocabulary = ModeVocabulary.forMode(PreferencesManager.UiMode.QUANTUM_EFFECT)
    QePanel(title = "Audio", accent = QeSuccessGreen, modifier = Modifier.fillMaxWidth()) {
        when (val audio = WidgetPresenter.nowPlaying(uiState, vocabulary)) {
            is WidgetPresentation.Content -> {
                val t = audio.value
                Row(verticalAlignment = Alignment.CenterVertically) {
                    t.art?.let {
                        NowPlayingArt(art = it, size = 72.dp, pixelated = true)
                        Spacer(modifier = Modifier.size(12.dp))
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                // Opens the playing app, to change station or playlist.
                                vm.nowPlayingSourceIntent()?.let {
                                    runCatching { context.startActivity(it) }
                                }
                            }
                    ) {
                        Text(
                            text = t.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = listOf(t.artist, t.sourceLabel)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                                .uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = QeFg2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TransportControls(
                        view = t,
                        tint = QeSuccessGreen,
                        onPrevious = vm::skipPrevious,
                        onPlayPause = vm::playPause,
                        onNext = vm::skipNext
                    )
                }
                if (t.isLive) {
                    Text(
                        text = if (t.isPlaying) "● LIVE SIGNAL" else "○ SIGNAL HELD",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (t.isPlaying) QeAlertRed else QeFg2
                    )
                } else {
                    val position = rememberPlaybackPosition(t.track)
                    QeStatBar(
                        label = "${formatPlaybackTime(position)} / ${formatPlaybackTime(t.durationMs)}",
                        value = position.toFloat(),
                        max = t.durationMs.toFloat(),
                        to = QeSuccessGreen,
                        showValue = false
                    )
                }
            }
            is WidgetPresentation.NeedsPermission -> {
                Text(
                    text = audio.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = QeFg2
                )
                TextButton(onClick = onNavigateToSettings) {
                    Text(audio.actionLabel.uppercase(), color = QeTeal)
                }
            }
            is WidgetPresentation.Empty -> Text(
                text = audio.message.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = QeFg2
            )
            else -> Unit
        }
    }
}

/** Maps a flight status onto the source system's hazard colour scale. */
private fun statusColor(status: String) = when {
    status.contains("cancel", true) || status.contains("divert", true) -> QeAlertRed
    status.contains("delay", true) -> QeAtomGold
    status.contains("land", true) || status.contains("active", true) ||
        status.contains("en route", true) || status.contains("departed", true) || status.contains("approach", true) -> QeSuccessGreen
    else -> QeFg2
}
