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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumslate.dashboard.data.local.DashboardWidget
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.cacheLevelFor
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.data.remote.openmeteo.WeatherCodes
import com.quantumslate.dashboard.domain.day.DayTimelineBuilder
import com.quantumslate.dashboard.domain.day.EntryStatus
import com.quantumslate.dashboard.domain.day.TimelineEntry
import com.quantumslate.dashboard.ui.dashboardViewModel
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.lens.WidgetFrame
import com.quantumslate.dashboard.ui.lens.WidgetPresentation
import com.quantumslate.dashboard.ui.lens.WidgetPresenter
import com.quantumslate.dashboard.ui.news.LocalNewsReader
import com.quantumslate.dashboard.ui.news.relativeTime
import com.quantumslate.dashboard.ui.pages.PagedDashboard
import com.quantumslate.dashboard.ui.pages.page
import com.quantumslate.dashboard.ui.permissions.rememberCalendarPermissionRequester
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Quantum Daily, the 1950s newspaper.
 *
 * Three pages (2026-09-14), set as the paper's sections: A — Front Page, B — Weather & Almanac,
 * C — Reading Room. The full masthead leads section A; the others carry a slim running head,
 * as inside pages of a paper do.
 */
@Composable
fun RetroNewspaperDashboard(
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {}
) {
    QuantumSlateTheme(uiMode = PreferencesManager.UiMode.QUANTUM_DAILY) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val dashboardViewModel: DashboardViewModel = dashboardViewModel()
            val uiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
            val requestCalendarPermission = rememberCalendarPermissionRequester { granted ->
                if (granted) dashboardViewModel.onCalendarPermissionGranted()
            }
            val layout = uiState.widgetLayout
            val vocabulary = ModeVocabulary.forMode(PreferencesManager.UiMode.QUANTUM_DAILY)
            val refreshWeather = { dashboardViewModel.refreshWidget(DashboardWidget.WEATHER) }
            val refreshCalendar = { dashboardViewModel.refreshWidget(DashboardWidget.CALENDAR) }
            val refreshFlights = { dashboardViewModel.refreshWidget(DashboardWidget.FLIGHTS) }
            val refreshNews = { dashboardViewModel.refreshWidget(DashboardWidget.NEWS) }

            val pages = listOf(
                page("Front Page") {
                    full { NewspaperEdition(uiState) }
                    left { TimeBox() }
                    if (layout.isEnabled(DashboardWidget.WEATHER)) left {
                        WeatherBox(uiState, vocabulary, detailed = false, onRetry = refreshWeather, onOpenSettings = onNavigateToSettings)
                    }
                    if (layout.isEnabled(DashboardWidget.MASCOT)) right { MascotBox(uiState) }
                    if (layout.isEnabled(DashboardWidget.CALENDAR)) right {
                        SocialCalendar(uiState, vocabulary, compact = true, onGrant = requestCalendarPermission, onRetry = refreshCalendar)
                    }
                    if (layout.isEnabled(DashboardWidget.NEWS)) full {
                        Headlines(uiState, vocabulary, limit = 3, onRefresh = refreshNews, onOpenSettings = onNavigateToSettings)
                    }
                },
                page("Weather & Almanac") {
                    if (layout.isEnabled(DashboardWidget.WEATHER)) left {
                        WeatherBox(uiState, vocabulary, detailed = true, onRetry = refreshWeather, onOpenSettings = onNavigateToSettings)
                    }
                    left { NewspaperDeviceReport() }
                    if (layout.isEnabled(DashboardWidget.CALENDAR)) right {
                        SocialCalendar(uiState, vocabulary, compact = false, onGrant = requestCalendarPermission, onRetry = refreshCalendar)
                    }
                    if (layout.isEnabled(DashboardWidget.FLIGHTS)) right {
                        ArrivalsAndDepartures(uiState, vocabulary, onRetry = refreshFlights)
                    }
                },
                page("Reading Room") {
                    full {
                        PhotoFrame(look = PhotoLook.NEWSPRINT, height = 320.dp, header = {
                            Text(
                                text = "From the Photo Desk",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        })
                    }
                    if (layout.isEnabled(DashboardWidget.NEWS)) full {
                        Headlines(uiState, vocabulary, limit = 6, onRefresh = refreshNews, onOpenSettings = onNavigateToSettings)
                    }
                    full { WirelessColumn(vocabulary, onNavigateToSettings = onNavigateToSettings) }
                }
            )

            PagedDashboard(
                pages = pages,
                header = { index ->
                    if (index == 0) Masthead(onNavigateToSettings) else RunningHead(index, pages[index].title, onNavigateToSettings)
                },
                contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 24.dp, bottom = 24.dp),
                spacing = 16.dp,
                indicatorActive = MaterialTheme.colorScheme.onBackground,
                indicatorInactive = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)
            )
        }
    }
}

@Composable
private fun Masthead(onNavigateToSettings: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "The Daily Quantum",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Thin rule directly under the masthead, as on a period front page.
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(0.72f)
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Folio line: edition marker, date, price - the newspaper convention.
                Row(
                    modifier = Modifier.fillMaxWidth(0.72f),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "VOL. I",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                    )
                    Text(
                        text = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date()).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "5¢",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                    )
                }
            }

            // Gear sits in the masthead's top-right corner (Bible §3).
            IconButton(
                onClick = onNavigateToSettings,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        DoubleRule()
    }
}

/** Inside pages: paper name, section letter and title, and the date, on one line. */
@Composable
private fun RunningHead(index: Int, title: String, onNavigateToSettings: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "The Daily Quantum",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "SECTION ${'A' + index} — ${title.uppercase()}  ·  " +
                        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onNavigateToSettings) {
                Icon(Icons.Default.Settings, "Settings", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        DoubleRule()
    }
}

@Composable
private fun DoubleRule() {
    Column {
        HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f))
        Spacer(modifier = Modifier.height(2.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f))
    }
}

@Composable
private fun PaperBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f), shape = MaterialTheme.shapes.small)
            .padding(14.dp)
    ) { content() }
}

@Composable
private fun TimeBox() {
    // Ticks on its own; before pages, this clock only moved when other data happened to change.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    val alarm = rememberNextAlarmPhrase()
    PaperBox {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(now)),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            alarm?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
private fun WeatherBox(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    detailed: Boolean,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val heading = if (detailed) "Weather & Almanac" else "Weather Forecast"
    PaperBox {
        val ink = MaterialTheme.colorScheme.onSurface
        // The lens decides loading / empty / failed / permission-blocked and whether the
        // reading on show is stale. Before this, a null reading printed `weatherError ?: "Forecast
        // unavailable"`, which told the reader "unavailable" while a fetch was still in flight and
        // said nothing at all when the real problem was location access being off.
        WidgetFrame(
            presentation = WidgetPresenter.weather(uiState, vocabulary),
            title = heading,
            onRetry = onRetry,
            onAction = onOpenSettings,
            header = {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink
                )
            }
        ) { weather ->
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = "${weather.temperature.roundToInt()}°C — ${weather.condition}",
                    style = if (detailed) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge,
                    color = ink
                )
                Text(
                    text = buildString {
                        append("High ${weather.highTemp.roundToInt()}° · Low ${weather.lowTemp.roundToInt()}°")
                        weather.rainChanceToday?.let { append(" · Rain $it%") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ink.copy(alpha = 0.7f)
                )
                if (detailed) {
                    Text(
                        text = buildString {
                            weather.apparentTemperature?.let { append("Feels like ${it.roundToInt()}°. ") }
                            append("Humidity ${weather.humidity}%, winds ${"%.1f".format(weather.windSpeed)} m/s.")
                            weather.uvIndexMax?.let { append(" UV ${it.roundToInt()} (${WeatherCodes.uvLabel(it).lowercase()}).") }
                            weather.sunrise?.let { append(" Sunrise ${clockLabel(it)},") }
                            weather.sunset?.let { append(" sunset ${clockLabel(it)}.") }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ink.copy(alpha = 0.85f)
                    )
                    weather.airQuality?.let { air ->
                        air.europeanAqi?.let { aqi ->
                            Text(
                                text = "The air is ${WeatherCodes.airQualityLabel(aqi).lowercase()} (index $aqi" +
                                    (air.pm25?.let { ", fine particles ${"%.1f".format(it)} µg/m³" } ?: "") + ").",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ink.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (weather.hourly.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = ink.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))
                        Text("By the Hour", style = MaterialTheme.typography.labelLarge, color = ink)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            weather.hourly.everyThirdHour(6).forEach { h ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(hourLabel(h), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.6f))
                                    Text("${h.temperature.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = ink)
                                    Text("${h.rainChance ?: 0}%", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                    if (weather.daily.size > 1) {
                        HorizontalDivider(thickness = 1.dp, color = ink.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))
                        Text("The Week Ahead", style = MaterialTheme.typography.labelLarge, color = ink)
                        weather.daily.take(5).forEachIndexed { i, d ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(dayLabel(d, i), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.width(76.dp))
                                Text(WeatherCodes.describe(d.weatherCode), style = MaterialTheme.typography.bodySmall, color = ink, modifier = Modifier.weight(1f))
                                Text(
                                    "${d.high.roundToInt()}° / ${d.low.roundToInt()}°" + (d.rainChance?.let { "  ·  $it%" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ink.copy(alpha = 0.75f)
                                )
                            }
                        }
                    }
                    Text(OpenMeteo.ATTRIBUTION, style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.45f))
                }
            }
        }
    }
}

@Composable
private fun MascotBox(uiState: DashboardUiState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.3f), shape = MaterialTheme.shapes.small)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        MascotWidget(
            mascotState = uiState.mascotState,
            size = 120,
            animationsEnabled = uiState.mascotAnimationsEnabled,
            musicPlaying = uiState.nowPlaying?.isPlaying == true
        )
    }
}

/**
 * The social calendar as a timeline: the next engagement with its countdown, then today and
 * tomorrow in running order. [compact] keeps only the next engagement and a few after it.
 */
@Composable
private fun SocialCalendar(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    compact: Boolean,
    onGrant: () -> Unit,
    onRetry: () -> Unit
) {
    val now = rememberNow()
    val timeline = rememberTimeline(uiState.calendarEvents, now)
    val ink = MaterialTheme.colorScheme.onSurface
    PaperBox {
        WidgetFrame(
            presentation = WidgetPresenter.calendar(uiState, vocabulary),
            title = "Social Calendar",
            modifier = Modifier.fillMaxWidth(),
            onRetry = onRetry,
            onAction = onGrant,
            header = {
                Text(
                    text = "Social Calendar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink
                )
            }
        ) { _ ->
            // The presenter settles permission, loading, failure and "no events at all"; the
            // timeline needs every cached event, not the presenter's truncated list, so it reads
            // uiState directly - as the cosmic mode's Transits does.
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                if (timeline.today.isEmpty() && timeline.tomorrow.isEmpty()) {
                    // Events exist, but none of them fall today or tomorrow.
                    Text(
                        text = "Nothing on the calendar today or tomorrow.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ink.copy(alpha = 0.5f)
                    )
                } else {
                    timeline.focus?.let { next ->
                        Text(
                            text = (if (next.status == EntryStatus.NOW) "Now: " else "Next: ") + next.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = ink
                        )
                        Text(
                            text = "${clockLabel(next.start)} — ${DayTimelineBuilder.countdown(next, now)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (compact) {
                        (timeline.today + timeline.tomorrow)
                            .filter { it.status == EntryStatus.UPCOMING && it.id != timeline.focus?.id }
                            .take(2)
                            .forEach { TimelineLine(it, ink) }
                    } else {
                        TimelineDay("Today", timeline.today, ink)
                        TimelineDay("Tomorrow", timeline.tomorrow, ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineDay(label: String, entries: List<TimelineEntry>, ink: androidx.compose.ui.graphics.Color) {
    HorizontalDivider(thickness = 1.dp, color = ink.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
    if (entries.isEmpty()) {
        Text("Nothing scheduled.", style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.5f))
    } else {
        entries.forEach { TimelineLine(it, ink) }
    }
}

@Composable
private fun TimelineLine(entry: TimelineEntry, ink: androidx.compose.ui.graphics.Color) {
    val faded = entry.status == EntryStatus.PAST
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (entry.isAllDay) "All day" else clockLabel(entry.start),
            style = MaterialTheme.typography.bodySmall,
            color = ink.copy(alpha = if (faded) 0.35f else 0.7f),
            modifier = Modifier.width(64.dp)
        )
        Text(
            text = entry.title + if (entry.status == EntryStatus.NOW && !entry.isAllDay) "  (under way)" else "",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (entry.status == EntryStatus.NOW) FontWeight.Bold else FontWeight.Normal,
            color = ink.copy(alpha = if (faded) 0.4f else 1f),
            textDecoration = if (faded) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ArrivalsAndDepartures(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    onRetry: () -> Unit
) {
    PaperBox {
        val ink = MaterialTheme.colorScheme.onSurface
        WidgetFrame(
            presentation = WidgetPresenter.flights(uiState, vocabulary),
            title = "Arrivals & Departures",
            onRetry = onRetry,
            header = {
                Text(
                    text = "Arrivals & Departures",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink
                )
            }
        ) { flights ->
            val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                flights.forEach { flight ->
                    Text(
                        text = "${flight.flightNumber}: ${flight.departureAirport} to " +
                            "${flight.arrivalAirport} — ${flight.status}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = ink
                    )
                    if (flight.scheduledDeparture > 0) {
                        Text(
                            text = "${flight.departureLabel} ${clock.format(Date(flight.scheduledDeparture))}" +
                                if (flight.scheduledArrival > 0) {
                                    ", ${flight.arrivalLabel.lowercase()} ${clock.format(Date(flight.scheduledArrival))}"
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.labelSmall,
                            color = ink.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Headlines(
    uiState: DashboardUiState,
    vocabulary: ModeVocabulary,
    limit: Int,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f))
        Spacer(modifier = Modifier.height(8.dp))
        // The page decides how many headlines it has room for, so the limit overrides the
        // mode's default rather than the widget re-truncating a list the presenter already cut.
        WidgetFrame(
            presentation = WidgetPresenter.news(uiState, vocabulary.copy(newsLimit = limit)),
            title = "Latest Headlines",
            onRetry = onRefresh,
            onAction = onOpenSettings,
            header = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Latest Headlines",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.newsLastUpdated?.let { updated ->
                            StaleDataIndicator(
                                lastUpdated = updated,
                                cacheLevel = cacheLevelFor(updated, 2 * 60 * 60 * 1000)
                            )
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh News",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        ) { headlines ->
            Column(modifier = Modifier.padding(top = 8.dp)) {
                val reader = LocalNewsReader.current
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
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = "• ${headline.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = headline.source,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )
                            Text(
                                text = relativeTime(headline.publishedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
                if (reader != null) {
                    Text(
                        text = "All ${uiState.newsArticles.size} headlines ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClickLabel = "Open every headline", role = Role.Button) { reader.openList() }
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * "On the Wireless": what is playing on the tablet, set as a small newspaper column.
 *
 * The heading names the period's word for radio, since radio apps are exactly what this now
 * covers. Cover art is printed in monochrome, as newsprint would carry it.
 */
@Composable
private fun WirelessColumn(vocabulary: ModeVocabulary, onNavigateToSettings: () -> Unit) {
    val dashboardViewModel: DashboardViewModel = dashboardViewModel()
    val uiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    if (!uiState.widgetLayout.isEnabled(DashboardWidget.SPOTIFY)) return
    val context = LocalContext.current
    val presentation = WidgetPresenter.nowPlaying(uiState, vocabulary)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)
        )
        Text(
            text = "On the Wireless",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        when (presentation) {
            is WidgetPresentation.Content -> {
                val track = presentation.value
                Row(verticalAlignment = Alignment.CenterVertically) {
                    track.art?.let {
                        NowPlayingArt(art = it, size = 72.dp, monochrome = true)
                        Spacer(modifier = Modifier.width(12.dp))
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
                            text = "“${track.title}”",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val byline = listOf(track.artist, track.sourceLabel).filter { it.isNotBlank() }
                        Text(
                            text = (if (track.isLive) "Broadcasting live — " else "") +
                                byline.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!track.isLive) {
                            val position = rememberPlaybackPosition(track.track)
                            Text(
                                text = "${formatPlaybackTime(position)} of ${formatPlaybackTime(track.durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )
                        }
                    }
                    TransportControls(
                        view = track,
                        tint = MaterialTheme.colorScheme.onBackground,
                        onPrevious = dashboardViewModel::skipPrevious,
                        onPlayPause = dashboardViewModel::playPause,
                        onNext = dashboardViewModel::skipNext
                    )
                }
            }
            is WidgetPresentation.NeedsPermission -> Text(
                text = "To print what is on the wireless, grant notification access in Settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.clickable(
                    onClickLabel = "Open settings",
                    role = Role.Button,
                    onClick = onNavigateToSettings
                )
            )
            // On its own page now, the column says the set is quiet rather than vanishing.
            is WidgetPresentation.Empty -> Text(
                text = "The wireless is quiet. Start music or a radio station and it will be noted here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
            else -> Unit
        }
    }
}

/** Event time in the newspaper's register, e.g. "Today, 14:30" or "Fri 12 Sep — all day". */
private fun retroEventTime(startTime: Long, isAllDay: Boolean): String {
    val start = Date(startTime)
    val today = SimpleDateFormat("yyyyDDD", Locale.getDefault())
    val isToday = today.format(start) == today.format(Date())
    val dayLabel = if (isToday) {
        "Today"
    } else {
        SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(start)
    }
    return if (isAllDay) {
        "$dayLabel — all day"
    } else {
        "$dayLabel, " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(start)
    }
}
