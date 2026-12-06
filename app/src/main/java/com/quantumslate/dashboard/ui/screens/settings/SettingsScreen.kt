package com.quantumslate.dashboard.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.ui.FullScreen
import com.quantumslate.dashboard.ui.FullScreen.findActivity
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.permissions.rememberCalendarPermissionRequester
import com.quantumslate.dashboard.ui.permissions.rememberLocationPermissionRequester
import com.quantumslate.dashboard.ui.permissions.rememberNotificationPermissionRequester
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme
import kotlinx.coroutines.launch

/**
 * The settings screen: scaffolding, ordering and routing.
 *
 * The cards live next door - SettingsSourceCards for the data sources, SettingsAppCards for the
 * app's own settings, SettingsControls for the rows and fields they are built from. This file
 * was 1,330 lines doing all four jobs; the split follows the section banners that were already
 * in it, which is to say seams the file had drawn itself.
 */
/** Stable keys for the list, so a status row can scroll to its card. */
internal enum class Section { NOTICES, SOURCES, WEATHER, CALENDAR, FLIGHTS, NEWS, NOW_PLAYING, PHOTOS, INSIGHT, PICTURES, APPEARANCE, DISPLAY, UPDATES, ABOUT }

internal fun Source.section(): Section = when (this) {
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
internal fun SettingsContent(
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

internal fun ModeVocabulary.titleFor(source: Source): String = when (source) {
    Source.WEATHER -> weather.title
    Source.CALENDAR -> calendar.title
    Source.FLIGHTS -> flights.title
    Source.NEWS -> news.title
    Source.NOW_PLAYING -> spotify.title
}
