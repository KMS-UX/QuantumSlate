package com.quantumslate.dashboard.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumslate.dashboard.BuildConfig
import com.quantumslate.dashboard.data.illustration.GeminiIllustrator
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.data.media.MediaNotificationListener
import com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.domain.display.KeepScreenOn
import com.quantumslate.dashboard.domain.display.NightWindow
import com.quantumslate.dashboard.domain.display.PageRotation
import com.quantumslate.dashboard.ui.FullScreen
import com.quantumslate.dashboard.ui.FullScreen.findActivity
import com.quantumslate.dashboard.ui.components.AddFeedDialog
import com.quantumslate.dashboard.ui.components.AddFlightDialog
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.permissions.rememberCalendarPermissionRequester
import com.quantumslate.dashboard.ui.permissions.rememberLocationPermissionRequester
import com.quantumslate.dashboard.ui.permissions.rememberNotificationPermissionRequester
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme
import kotlinx.coroutines.launch

/** Stable keys for the list, so a status row can scroll to its card. */
private enum class Section { NOTICES, SOURCES, WEATHER, CALENDAR, FLIGHTS, NEWS, NOW_PLAYING, PHOTOS, INSIGHT, PICTURES, APPEARANCE, DISPLAY, UPDATES, ABOUT }

private fun Source.section(): Section = when (this) {
    Source.WEATHER -> Section.WEATHER
    Source.CALENDAR -> Section.CALENDAR
    Source.FLIGHTS -> Section.FLIGHTS
    Source.NEWS -> Section.NEWS
    Source.NOW_PLAYING -> Section.NOW_PLAYING
}

/**
 * Settings, organised around "why isn't this widget working, and how do I fix it?".
 *
 * Opens in the style of [mode], the dashboard it was reached from. Redesigned 2026-09-13;
 * see progress.md for the review that motivated it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    mode: UiMode,
    onNavigateBack: () -> Unit,
    onSettingsChanged: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    QuantumSlateTheme(uiMode = mode) {
        CompositionLocalProvider(LocalSettingsStyle provides settingsStyleFor(mode)) {
            SettingsContent(
                mode = mode,
                viewModel = viewModel,
                onNavigateBack = onNavigateBack,
                onSettingsChanged = onSettingsChanged
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    mode: UiMode,
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val vocabulary = remember(mode) { ModeVocabulary.forMode(mode) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sections = Section.entries

    // Permissions and notification access change outside this screen, so re-read on every
    // return to it.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.reload()
                viewModel.refreshNowPlaying()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Every change that affects fetched data also invalidates the dashboard's cache.
    fun changed(action: () -> Unit) {
        action()
        onSettingsChanged()
    }

    val requestLocation = rememberLocationPermissionRequester { changed { viewModel.reload() } }
    val requestCalendar = rememberCalendarPermissionRequester { changed { viewModel.reload() } }
    // The service posts its notice when it starts, which is before the user has answered
    // the dialog. Android does not re-show a notice posted while the permission was denied,
    // so re-apply the mode once it is granted; that re-runs startForeground.
    val requestNotifications = rememberNotificationPermissionRequester { granted ->
        if (granted && viewModel.state.value.updateMode == PreferencesManager.UpdateMode.REAL_TIME) {
            viewModel.saveUpdateMode(PreferencesManager.UpdateMode.REAL_TIME)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.headlineMedium) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = Section.NOTICES) {
                Notices(
                    state = state,
                    onDismissReset = viewModel::dismissCredentialsNotice,
                    onDismissNotice = viewModel::dismissNotice
                )
            }

            item(key = Section.SOURCES) {
                SourcesSummary(
                    statuses = state.sources,
                    titleFor = { source -> vocabulary.titleFor(source) },
                    onOpen = { source ->
                        scope.launch { listState.animateScrollToItem(sections.indexOf(source.section())) }
                    }
                )
            }

            item(key = Section.WEATHER) {
                WeatherCard(
                    title = vocabulary.weather.title,
                    state = state,
                    onUseDeviceLocation = { useDevice ->
                        changed { viewModel.setUseDeviceLocation(useDevice) }
                        if (useDevice && !state.locationPermission) requestLocation()
                    },
                    onRequestLocation = requestLocation,
                    onSaveCity = { changed { viewModel.saveCity(it) } },
                    onTest = viewModel::testWeather
                )
            }

            item(key = Section.CALENDAR) {
                CalendarCard(
                    title = vocabulary.calendar.title,
                    granted = state.calendarPermission,
                    onGrant = requestCalendar
                )
            }

            item(key = Section.FLIGHTS) {
                FlightsCard(
                    title = vocabulary.flights.title,
                    state = state,
                    onSaveKey = { changed { viewModel.saveFlightKey(it) } },
                    onProvider = { changed { viewModel.setFlightProvider(it) } },
                    onMarketplace = { changed { viewModel.setAeroDataBoxMarketplace(it) } },
                    onAdd = { changed { viewModel.addFlight(it) } },
                    onRemove = { changed { viewModel.removeFlight(it) } }
                )
            }

            item(key = Section.NEWS) {
                NewsCard(
                    title = vocabulary.news.title,
                    feeds = state.feeds,
                    onAdd = { changed { viewModel.addFeed(it) } },
                    onRemove = { changed { viewModel.removeFeed(it) } }
                )
            }

            item(key = Section.PHOTOS) {
                PhotoFrameCard(
                    state = state,
                    onChoose = { changed { viewModel.choosePhotoFolder(it) } },
                    onClear = { changed { viewModel.clearPhotoFolder() } },
                    onInterval = viewModel::setPhotoInterval,
                    onScreenSaverPhotos = viewModel::setScreenSaverPhotos
                )
            }

            item(key = Section.NOW_PLAYING) {
                NowPlayingCard(title = vocabulary.spotify.title, state = state)
            }

            item(key = Section.INSIGHT) {
                InsightCard(
                    state = state,
                    onPolicy = { changed { viewModel.saveInsightPolicy(it) } },
                    onSaveGeminiKey = { changed { viewModel.saveGeminiKey(it) } },
                    onSaveEndpoint = { changed { viewModel.saveLocalLlmEndpoint(it) } },
                    onSaveModel = { changed { viewModel.saveLocalLlmModel(it) } }
                )
            }

            item(key = Section.PICTURES) {
                WirePicturesCard(
                    state = state,
                    onSaveEndpoint = { changed { viewModel.saveComfyUiEndpoint(it) } },
                    onSaveCheckpoint = { changed { viewModel.saveComfyUiCheckpoint(it) } },
                    onGeminiImages = { changed { viewModel.setGeminiImages(it) } },
                    onCap = { changed { viewModel.setGeminiImageCap(it) } },
                    onRedraw = viewModel::redrawWireArt
                )
            }

            item(key = Section.APPEARANCE) {
                AppearanceCard(
                    state = state,
                    onStartMode = viewModel::saveDefaultUiMode,
                    onAnimations = { changed { viewModel.setMascotAnimations(it) } }
                )
            }

            item(key = Section.DISPLAY) {
                val context = LocalContext.current
                DisplayCard(
                    state = state,
                    onFullScreen = { enabled ->
                        viewModel.setFullScreen(enabled)
                        context.findActivity()?.let { FullScreen.apply(it, enabled) }
                    },
                    onKeepScreenOn = viewModel::setKeepScreenOn,
                    onPageRotation = viewModel::setPageRotation,
                    onPageRotationMinutes = viewModel::setPageRotationMinutes,
                    onAutoMode = viewModel::setAutoMode,
                    onNightDim = viewModel::setNightDim,
                    onNightFace = viewModel::setNightFace,
                    onNightWindow = viewModel::setNightWindow
                )
            }

            item(key = Section.UPDATES) {
                UpdatesCard(
                    state = state,
                    onMode = { updateMode ->
                        viewModel.saveUpdateMode(updateMode)
                        // Real-time shows a permanent battery-cost notice (Bible §4). On
                        // Android 13+ it stays hidden without this permission, so ask at the
                        // moment it becomes relevant rather than at install.
                        if (updateMode == PreferencesManager.UpdateMode.REAL_TIME) requestNotifications()
                    },
                    onTime = viewModel::saveDailyTime
                )
            }

            item(key = Section.ABOUT) {
                AboutCard(
                    state = state,
                    onClearCache = { changed { viewModel.clearCachedData() } },
                    onResetKeys = { changed { viewModel.resetAllKeys() } }
                )
            }
        }
    }
}

private fun ModeVocabulary.titleFor(source: Source): String = when (source) {
    Source.WEATHER -> weather.title
    Source.CALENDAR -> calendar.title
    Source.FLIGHTS -> flights.title
    Source.NEWS -> news.title
    Source.NOW_PLAYING -> spotify.title
}

// ============================================================================
// Sections
// ============================================================================

@Composable
private fun Notices(
    state: SettingsUiState,
    onDismissReset: () -> Unit,
    onDismissNotice: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.credentialsWereReset) {
            NoticeBanner(
                text = "Your saved keys couldn't be read on this install, so they were cleared. " +
                    "This usually happens after reinstalling. Please enter them again below.",
                onDismiss = onDismissReset
            )
        }
        if (state.credentialsStoredUnencrypted) {
            NoticeBanner(
                text = "This device's secure key storage is unavailable, so keys are being " +
                    "kept in ordinary app storage instead of encrypted storage.",
                onDismiss = null
            )
        }
        state.notice?.let { NoticeBanner(text = it, onDismiss = onDismissNotice) }
    }
}

@Composable
private fun NoticeBanner(text: String, onDismiss: (() -> Unit)?) {
    val style = LocalSettingsStyle.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = style.attention,
            modifier = Modifier.weight(1f)
        )
        if (onDismiss != null) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss")
            }
        }
    }
}

@Composable
private fun SourcesSummary(
    statuses: List<SourceStatus>,
    titleFor: (Source) -> String,
    onOpen: (Source) -> Unit
) {
    SettingsCard(title = "Sources") {
        Text(
            text = SourceStatusCalculator.headline(statuses),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        statuses.forEach { status ->
            val title = titleFor(status.source)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onOpen(status.source) }
                    .semantics { contentDescription = "$title: ${status.summary}. Opens its settings." },
                verticalAlignment = Alignment.CenterVertically
            ) {
                HealthDot(status.health)
                Spacer(Modifier.width(12.dp))
                // Titles win the space; the summary truncates. Cosmic names such as
                // "Terrestrial Transits" are long enough to crowd a narrow phone otherwise.
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = status.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                Text("  ›", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun WeatherCard(
    title: String,
    state: SettingsUiState,
    onUseDeviceLocation: (Boolean) -> Unit,
    onRequestLocation: () -> Unit,
    onSaveCity: (String) -> Unit,
    onTest: () -> Unit
) {
    SettingsCard(title = title) {
        Hint("Forecasts, rain chance and air quality come from Open-Meteo. No key or account needed.")
        FieldLabel("Location")
        ChoiceRow(
            selected = state.useDeviceLocation,
            title = "Device location",
            subtitle = "Falls back to the city below when location is unavailable.",
            onClick = { onUseDeviceLocation(true) }
        )
        ChoiceRow(
            selected = !state.useDeviceLocation,
            title = "City only",
            subtitle = "Never uses location.",
            onClick = { onUseDeviceLocation(false) }
        )
        if (state.useDeviceLocation && !state.locationPermission) {
            PermissionActions(
                message = "Location permission is off.",
                onGrant = onRequestLocation
            )
        }
        TextSetting(
            label = "City",
            value = state.city,
            placeholder = "e.g. Edinburgh",
            onSave = onSaveCity
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentButton(
                text = "Test",
                onClick = onTest,
                enabled = state.weatherTest != WeatherTest.Running
            )
            Spacer(Modifier.width(12.dp))
            when (val t = state.weatherTest) {
                WeatherTest.Running -> Hint("Checking…")
                is WeatherTest.Passed -> Text(
                    text = "Working: ${t.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.ready
                )
                is WeatherTest.Failed -> Text(
                    text = t.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.attention
                )
                null -> Unit
            }
        }
        // CC BY 4.0 requires attribution wherever the data is used.
        Hint(OpenMeteo.ATTRIBUTION)
    }
}

@Composable
private fun CalendarCard(title: String, granted: Boolean, onGrant: () -> Unit) {
    SettingsCard(title = title) {
        if (granted) {
            Hint("Reading the calendars already on this device, including Google calendars. " +
                "No account setup is needed.")
        } else {
            PermissionActions(
                message = "Calendar permission is off, so no events can be shown.",
                onGrant = onGrant
            )
        }
    }
}

@Composable
private fun FlightsCard(
    title: String,
    state: SettingsUiState,
    onSaveKey: (String) -> Unit,
    onProvider: (String) -> Unit,
    onMarketplace: (AeroDataBoxDataSource.Marketplace) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    val adb = state.flightProvider == AeroDataBoxDataSource.ID
    SettingsCard(title = title) {
        FieldLabel("Provider")
        ChoiceRow(
            selected = !adb,
            title = "aviationstack",
            subtitle = "100 lookups a month free. Status and times.",
            onClick = { onProvider("aviationstack") }
        )
        ChoiceRow(
            selected = adb,
            title = "AeroDataBox",
            subtitle = "About 200 lookups a month free (400 units, 2 per lookup), with gates, terminals and revised times. Personal use; free sign-up.",
            onClick = { onProvider(AeroDataBoxDataSource.ID) }
        )
        if (adb) {
            FieldLabel("AeroDataBox key from")
            AeroDataBoxDataSource.Marketplace.entries.forEach { market ->
                ChoiceRow(
                    selected = state.aeroDataBoxMarketplace == market,
                    title = market.label,
                    subtitle = when (market) {
                        AeroDataBoxDataSource.Marketplace.API_MARKET -> "apimarket.aerodatabox.com — the Basic plan is free with no trial end."
                        AeroDataBoxDataSource.Marketplace.RAPIDAPI -> "rapidapi.com/aedbx-aedbx/api/aerodatabox — subscribe to the Basic plan."
                    },
                    onClick = { onMarketplace(market) }
                )
            }
        }
        SecretSetting(
            label = if (adb) "AeroDataBox key (${state.aeroDataBoxMarketplace.label})" else "aviationstack access key",
            isSet = state.flightKeySet,
            onSave = onSaveKey
        )
        state.flightRequestsRemaining?.let {
            Hint(
                if (adb) "$it lookups left this month on AeroDataBox."
                else "$it requests left this month. The free tier allows 100; a whole flight costs about 20."
            )
        }

        FieldLabel("Tracked (up to 2)")
        if (state.trackedFlights.isEmpty()) Hint("None yet.")
        state.trackedFlights.forEach { flight ->
            RemovableRow(text = flight, removeLabel = "Stop tracking $flight", onRemove = { onRemove(flight) })
        }
        AccentButton(text = "Track a flight", onClick = { adding = true })

        // Shows what caused each request, so a quota that drops faster than expected can be
        // traced to a specific action rather than guessed at.
        if (state.recentFlightRequests.isNotEmpty()) {
            FieldLabel("Recent requests")
            state.recentFlightRequests.take(5).forEach { Hint(it) }
        }
    }
    if (adding) {
        AddFlightDialog(
            onDismiss = { adding = false },
            onConfirm = { onAdd(it); adding = false },
            existingFlights = state.trackedFlights
        )
    }
}

@Composable
private fun NewsCard(
    title: String,
    feeds: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    SettingsCard(title = title) {
        if (feeds.isEmpty()) Hint("No feeds. Add any RSS or Atom feed URL.")
        feeds.forEach { url ->
            RemovableRow(
                text = url.removePrefix("https://").removePrefix("www."),
                removeLabel = "Remove feed $url",
                onRemove = { onRemove(url) }
            )
        }
        AccentButton(text = "Add a feed", onClick = { adding = true })
    }
    if (adding) {
        AddFeedDialog(
            onDismiss = { adding = false },
            onConfirm = { onAdd(it); adding = false },
            existingFeeds = feeds
        )
    }
}

/**
 * Now Playing reads the device's media sessions, which Android exposes only to apps holding
 * Notification access. Replaced the Spotify sign-in on 2026-09-13: Spotify stopped accepting
 * app-scheme redirects, so that sign-in could never complete — and this covers radio too.
 */
/**
 * A folder of the user's own photos, shown on each theme's third page and optionally as the
 * screen saver. The system picker grants access to that folder only; no storage permission.
 */
@Composable
private fun PhotoFrameCard(
    state: SettingsUiState,
    onChoose: (android.net.Uri) -> Unit,
    onClear: () -> Unit,
    onInterval: (Int) -> Unit,
    onScreenSaverPhotos: (Boolean) -> Unit
) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(onChoose)
    }
    SettingsCard(title = "Photo frame") {
        val folder = state.photoFolderName
        if (folder == null) {
            Hint("Show photos from a folder on this tablet. Only that folder is opened; nothing leaves the device.")
            AccentButton(text = "Choose a folder", onClick = { pick.launch(null) })
        } else {
            ValueRow(label = "Folder", value = folder, onClick = { pick.launch(null) })
            if (!state.photoFolderAccess) {
                Text(
                    "Access to this folder was lost. Choose it again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.attention
                )
            } else {
                Hint(
                    when (state.photoCount) {
                        null -> "Counting photos…"
                        0 -> "No photos found in this folder or its subfolders."
                        else -> "${state.photoCount} photos."
                    }
                )
            }
            FieldLabel("Next photo every")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(15, 30, 60, 300).forEach { seconds ->
                    val selected = state.photoIntervalSeconds == seconds
                    TextButton(onClick = { onInterval(seconds) }) {
                        Text(
                            text = if (seconds < 60) "$seconds s" else "${seconds / 60} min",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            SwitchRow(
                label = "Photos as the screen saver",
                subtitle = "When the screen saver starts, show a slideshow with a small clock instead of the dashboard.",
                checked = state.screenSaverPhotos,
                onChange = onScreenSaverPhotos
            )
            AccentButton(text = "Remove folder", destructive = true, onClick = onClear)
        }
    }
}

@Composable
private fun NowPlayingCard(title: String, state: SettingsUiState) {
    val context = LocalContext.current
    SettingsCard(title = title) {
        ValueRow(
            label = "Notification access",
            value = if (state.mediaAccess) "On" else "Off",
            onClick = { openNotificationAccess(context) }
        )
        if (state.mediaAccess) {
            Hint(
                if (state.playingFrom != null) {
                    "Showing \u201C${state.playingTitle.orEmpty()}\u201D from ${state.playingFrom}."
                } else {
                    "Nothing is playing. Start music, a podcast or a radio app and it appears on the dashboard."
                }
            )
            Hint("Spotify playing on another speaker shows here when the Spotify app on this tablet is in control.")
        } else {
            Hint(
                "Shows what any app on this tablet is playing \u2014 music, podcasts, radio \u2014 " +
                    "with play, pause and skip. No account or key needed."
            )
            Hint(
                "Android grants this only through Notification access, and its warning covers " +
                    "all notifications. QuantumSlate reads media sessions only; it does not read or keep your notifications."
            )
            AccentButton(text = "Grant notification access", onClick = { openNotificationAccess(context) })
            Hint(
                "Switch greyed out? Android 13 and later restrict this for sideloaded apps. " +
                    "Open App info, tap \u22EE, choose \u201CAllow restricted settings\u201D, then try again."
            )
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text("App info") }
        }
    }
}

/**
 * Opens the system's Notification access screen — straight to QuantumSlate's own switch where
 * Android supports it (11+), else the full list. Some OEM builds lack the detail screen.
 */
private fun openNotificationAccess(context: android.content.Context) {
    val component = android.content.ComponentName(context, MediaNotificationListener::class.java)
    val intents = buildList {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            add(
                Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
            )
        }
        add(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    for (intent in intents) {
        val opened = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (opened) return
    }
}

@Composable
private fun InsightCard(
    state: SettingsUiState,
    onPolicy: (InsightPolicy) -> Unit,
    onSaveGeminiKey: (String) -> Unit,
    onSaveEndpoint: (String) -> Unit,
    onSaveModel: (String) -> Unit
) {
    SettingsCard(title = "Cosmic insight") {
        Hint("The cosmic mode works fully without any of these. They only decide who interprets the chart.")
        InsightPolicy.entries.forEach { policy ->
            ChoiceRow(
                selected = state.insightPolicy == policy,
                title = policy.label,
                subtitle = when (policy) {
                    InsightPolicy.AUTO -> "Cloud, then your local model, then this device."
                    InsightPolicy.CLOUD_ONLY -> "Never contacts a machine on your network."
                    InsightPolicy.LOCAL_ONLY -> "Nothing leaves your network."
                    InsightPolicy.OFF -> "No model is ever contacted. Readings are composed here."
                },
                onClick = { onPolicy(policy) }
            )
        }
        SecretSetting(label = "Gemini API key", isSet = state.geminiKeySet, onSave = onSaveGeminiKey)
        TextSetting(
            label = "Local model endpoint",
            value = state.localLlmEndpoint,
            placeholder = "http://192.168.1.20:11434",
            keyboardType = KeyboardType.Uri,
            onSave = onSaveEndpoint
        )
        TextSetting(
            label = "Local model name",
            value = state.localLlmModel,
            placeholder = "llama3.2",
            onSave = onSaveModel
        )
    }
}

/** The Galactic Wire's lead picture: your PC first, Gemini only if paid for, the device always. */
@Composable
private fun WirePicturesCard(
    state: SettingsUiState,
    onSaveEndpoint: (String) -> Unit,
    onSaveCheckpoint: (String) -> Unit,
    onGeminiImages: (Boolean) -> Unit,
    onCap: (Int) -> Unit,
    onRedraw: () -> Unit
) {
    SettingsCard(title = "Galactic Wire pictures") {
        Hint("One picture a day for the lead story. Tried in order: ComfyUI on your PC, then Gemini if you allow it, then a pixel scene drawn on this tablet. The Cosmic insight choice above applies here too.")
        TextSetting(
            label = "ComfyUI address",
            value = state.comfyUiEndpoint,
            placeholder = "http://192.168.1.20:8188",
            keyboardType = KeyboardType.Uri,
            onSave = onSaveEndpoint
        )
        Hint("Start ComfyUI with --listen so the tablet can reach it. Needs an SD 1.5 or SDXL checkpoint.")
        TextSetting(
            label = "Checkpoint (blank picks one)",
            value = state.comfyUiCheckpoint,
            placeholder = "sd_xl_base_1.0.safetensors",
            onSave = onSaveCheckpoint
        )
        SwitchRow(
            label = "Allow paid Gemini pictures",
            subtitle = "About US$0.04 per picture, billed to your Gemini key; Google has no free tier for images. Used only when your PC is unavailable.",
            checked = state.geminiImages,
            onChange = onGeminiImages
        )
        if (state.geminiImages) {
            FieldLabel("At most, per month")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GeminiIllustrator.CAP_CHOICES.forEach { cap ->
                    val selected = state.geminiImageCap == cap
                    TextButton(onClick = { onCap(cap) }) {
                        Text(
                            text = "$cap",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Hint("${state.geminiImagesUsed} of ${state.geminiImageCap} used this month.")
        }
        state.wireArtStatus?.let { Hint(it) }
        AccentButton(text = if (state.wireArtRunning) "Drawing…" else "Draw today's picture again", enabled = !state.wireArtRunning, onClick = onRedraw)
    }
}

@Composable
private fun AppearanceCard(
    state: SettingsUiState,
    onStartMode: (UiMode) -> Unit,
    onAnimations: (Boolean) -> Unit
) {
    SettingsCard(title = "Appearance") {
        FieldLabel("Open the app in")
        UiMode.shipping.forEach { mode ->
            ChoiceRow(
                selected = state.defaultUiMode == mode,
                title = mode.displayName,
                subtitle = null,
                onClick = { onStartMode(mode) }
            )
        }
        SwitchRow(
            label = "Mascot animations",
            subtitle = "Quantum Boy only moves when his mood changes either way.",
            checked = state.mascotAnimationsEnabled,
            onChange = onAnimations
        )
    }
}

/** How the tablet behaves as a screen that is always there: bars, sleep, and night. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisplayCard(
    state: SettingsUiState,
    onFullScreen: (Boolean) -> Unit,
    onKeepScreenOn: (KeepScreenOn) -> Unit,
    onPageRotation: (Boolean) -> Unit,
    onPageRotationMinutes: (Int) -> Unit,
    onAutoMode: (Boolean) -> Unit,
    onNightDim: (Boolean) -> Unit,
    onNightFace: (Boolean) -> Unit,
    onNightWindow: (NightWindow) -> Unit
) {
    val context = LocalContext.current
    // Which end of the night window is being edited, if any.
    var editing by remember { mutableStateOf<Boolean?>(null) }
    SettingsCard(title = "Display") {
        SwitchRow(
            label = "Full screen",
            subtitle = "Hides the status bar and navigation buttons. Swipe in from an edge to show them briefly.",
            checked = state.fullScreen,
            onChange = onFullScreen
        )
        FieldLabel("Keep the screen on")
        KeepScreenOn.entries.forEach { mode ->
            ChoiceRow(
                selected = state.keepScreenOn == mode,
                title = mode.label,
                subtitle = mode.detail,
                onClick = { onKeepScreenOn(mode) }
            )
        }
        SwitchRow(
            label = "Cycle pages",
            subtitle = "Each theme has three pages. When nobody touches the screen, they take turns, so no layout sits still for hours (burn-in protection).",
            checked = state.pageRotation,
            onChange = onPageRotation
        )
        if (state.pageRotation) {
            FieldLabel("Change page every")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PageRotation.INTERVAL_CHOICES_MINUTES.forEach { minutes ->
                    val selected = state.pageRotationMinutes == minutes
                    TextButton(onClick = { onPageRotationMinutes(minutes) }) {
                        Text(
                            text = "$minutes min",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        SwitchRow(
            label = "Theme by time of day",
            subtitle = "Switches at sunrise, noon and sunset, only while the screen is idle. Swiping to another theme keeps your choice until the next change.",
            checked = state.autoMode,
            onChange = onAutoMode
        )
        if (state.autoMode) state.autoModeSchedule?.let { Hint(it) }
        ValueRow(
            label = "Screen saver",
            value = "Set up",
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )
        Hint("Choose QuantumSlate as the screen saver and set it to start while charging or docked, so the dashboard appears on its own.")
        SwitchRow(
            label = "Night dim",
            subtitle = "Dims the dashboard during the hours below. Tap to brighten it for two minutes.",
            checked = state.nightDim,
            onChange = onNightDim
        )
        if (state.nightDim) {
            SwitchRow(
                label = "Night face",
                subtitle = "Instead of a dimmed dashboard, show only a dim clock and your next alarm on black.",
                checked = state.nightFace,
                onChange = onNightFace
            )
            ValueRow(label = "Night starts", value = NightWindow.format(state.nightWindow.startMinute), onClick = { editing = true })
            ValueRow(label = "Night ends", value = NightWindow.format(state.nightWindow.endMinute), onClick = { editing = false })
        }
    }
    editing?.let { isStart ->
        val current = if (isStart) state.nightWindow.startMinute else state.nightWindow.endMinute
        val picker = rememberTimePickerState(initialHour = current / 60, initialMinute = current % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (isStart) "Night starts" else "Night ends") },
            text = { TimePicker(state = picker) },
            confirmButton = {
                TextButton(onClick = {
                    val minute = picker.hour * 60 + picker.minute
                    onNightWindow(
                        if (isStart) state.nightWindow.copy(startMinute = minute)
                        else state.nightWindow.copy(endMinute = minute)
                    )
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdatesCard(
    state: SettingsUiState,
    onMode: (PreferencesManager.UpdateMode) -> Unit,
    onTime: (Int, Int) -> Unit
) {
    var pickingTime by remember { mutableStateOf(false) }
    SettingsCard(title = "Updates") {
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.DAILY,
            title = "Once a day",
            subtitle = "At the time below. Lowest battery use.",
            onClick = { onMode(PreferencesManager.UpdateMode.DAILY) }
        )
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.AMBIENT,
            title = "Every 30 minutes",
            subtitle = "Moderate battery use.",
            onClick = { onMode(PreferencesManager.UpdateMode.AMBIENT) }
        )
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.REAL_TIME,
            title = "Every minute",
            subtitle = "Shows a permanent notification and uses noticeably more battery. " +
                "Flights still follow their own schedule to protect your quota.",
            onClick = { onMode(PreferencesManager.UpdateMode.REAL_TIME) }
        )
        if (state.updateMode == PreferencesManager.UpdateMode.DAILY) {
            ValueRow(
                label = "Daily update time",
                value = "%02d:%02d".format(state.dailyHour, state.dailyMinute),
                onClick = { pickingTime = true }
            )
        }
    }
    if (pickingTime) {
        val picker = rememberTimePickerState(
            initialHour = state.dailyHour,
            initialMinute = state.dailyMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("Daily update time") },
            text = { TimePicker(state = picker) },
            confirmButton = {
                TextButton(onClick = {
                    onTime(picker.hour, picker.minute)
                    pickingTime = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AboutCard(
    state: SettingsUiState,
    onClearCache: () -> Unit,
    onResetKeys: () -> Unit
) {
    var confirm by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmText by remember { mutableStateOf("") }

    SettingsCard(title = "About") {
        ValueRow(label = "Version", value = BuildConfig.VERSION_NAME, onClick = null)
        state.flightRequestsRemaining?.let {
            ValueRow(label = "Flight requests left", value = "$it this month", onClick = null)
        }
        Spacer(Modifier.width(8.dp))
        AccentButton(text = "Clear cached data", onClick = {
            confirmText = "Delete cached weather, news, events and flights? They will be fetched again."
            confirm = onClearCache
        })
        AccentButton(text = "Remove all keys", destructive = true, onClick = {
            confirmText = "Remove every API key? You will need to enter them again."
            confirm = onResetKeys
        })
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(confirmText) },
            confirmButton = {
                TextButton(onClick = { action(); confirm = null }) {
                    Text("Confirm", color = destructiveColor())
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
}

// ============================================================================
// Controls — written once, themed by QuantumSlateTheme and LocalSettingsStyle
// ============================================================================

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    )
}

@Composable
private fun ValueRow(label: String, value: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (onClick != null) LocalSettingsStyle.current.accent
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun ChoiceRow(selected: Boolean, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            subtitle?.let { Hint(it) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            subtitle?.let { Hint(it) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RemovableRow(text: String, removeLabel: String, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, contentDescription = removeLabel, tint = destructiveColor())
        }
    }
}

@Composable
private fun AccentButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    OutlinedButton(onClick = onClick, enabled = enabled) {
        // bodyMedium, not the button default labelLarge: the mode typographies do not all
        // define labelLarge, and the fallback is the system font.
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (destructive) destructiveColor() else LocalSettingsStyle.current.accent
        )
    }
}

/**
 * A permission prompt with a second route to the system settings page.
 *
 * Once a user has denied a permission twice, Android stops showing the dialog and the
 * request silently does nothing — so a lone "Grant" button becomes a dead control.
 */
@Composable
private fun PermissionActions(message: String, onGrant: () -> Unit) {
    val context = LocalContext.current
    Text(message, style = MaterialTheme.typography.bodySmall, color = LocalSettingsStyle.current.attention)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccentButton(text = "Grant access", onClick = onGrant)
        TextButton(onClick = {
            context.startActivity(
                Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }) { Text("Android settings") }
    }
}

/** A key or token: shows only whether it is set, and edits in a masked field. */
@Composable
private fun SecretSetting(label: String, isSet: Boolean, onSave: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    ValueRow(label = label, value = if (isSet) "Set" else "Not set", onClick = { editing = true })
    if (editing) {
        EditDialog(
            title = label,
            initial = "",
            placeholder = if (isSet) "Enter a new key to replace it" else "Paste your key",
            secret = true,
            keyboardType = KeyboardType.Password,
            onSave = { onSave(it); editing = false },
            onDismiss = { editing = false }
        )
    }
}

/** A non-secret value, shown in full. */
@Composable
private fun TextSetting(
    label: String,
    value: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onSave: (String) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    ValueRow(label = label, value = value.ifBlank { "Not set" }, onClick = { editing = true })
    if (editing) {
        EditDialog(
            title = label,
            initial = value,
            placeholder = placeholder,
            secret = false,
            keyboardType = keyboardType,
            onSave = { onSave(it); editing = false },
            onDismiss = { editing = false }
        )
    }
}

@Composable
private fun EditDialog(
    title: String,
    initial: String,
    placeholder: String,
    secret: Boolean,
    keyboardType: KeyboardType,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    var reveal by remember { mutableStateOf(false) }
    // Open straight into typing: the dialog exists only to edit this one value.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                trailingIcon = if (secret) {
                    {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (reveal) "Hide" else "Show"
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = !secret || text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
