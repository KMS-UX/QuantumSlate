package com.quantumslate.dashboard.screensaver

import android.app.Application
import android.service.dreams.DreamService
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.local.CacheExpiry
import com.quantumslate.dashboard.data.local.CacheManager
import com.quantumslate.dashboard.data.local.DeviceLocationProvider
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.media.NowPlayingRepository
import com.quantumslate.dashboard.data.repository.CalendarRepository
import com.quantumslate.dashboard.data.repository.EphemerisRepository
import com.quantumslate.dashboard.data.repository.FlightRepository
import com.quantumslate.dashboard.data.repository.MascotRepository
import com.quantumslate.dashboard.data.repository.NewsRepository
import com.quantumslate.dashboard.data.repository.WeatherLocationResolver
import com.quantumslate.dashboard.data.repository.WeatherRepository
import com.quantumslate.dashboard.ui.LocalViewModelFactoryOverride
import com.quantumslate.dashboard.ui.components.DashboardViewModel
import com.quantumslate.dashboard.ui.components.PhotoFrame
import com.quantumslate.dashboard.ui.components.PhotoLook
import com.quantumslate.dashboard.ui.components.TimeDateViewModel
import com.quantumslate.dashboard.ui.components.WeatherViewModel
import com.quantumslate.dashboard.ui.components.rememberNow
import com.quantumslate.dashboard.ui.cosmic.CosmicViewModel
import com.quantumslate.dashboard.ui.navigation.DASHBOARD_MODES
import com.quantumslate.dashboard.ui.navigation.DashboardPager
import com.quantumslate.dashboard.ui.presence.AutoModeEffect
import com.quantumslate.dashboard.ui.presence.DisplayPresenceHost
import com.quantumslate.dashboard.ui.presence.rememberAutoModeController
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * The dashboard as an Android screen saver ("Display → Screen saver" in system settings), so it
 * appears on its own when the tablet is docked or charging.
 *
 * A screen saver is a service, not an activity, and Hilt only builds ViewModels for
 * activities — `hiltViewModel()` throws here. The dashboards ask through `dashboardViewModel()`,
 * which uses the factory in [LocalViewModelFactoryOverride] when one is provided; this service
 * provides one that builds the four ViewModels the dashboards use from injected dependencies.
 *
 * Non-interactive: any touch ends the screen saver, as users expect, and opens the tablet.
 */
@AndroidEntryPoint
class DashboardDreamService :
    DreamService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner,
    HasDefaultViewModelProviderFactory {

    @Inject lateinit var preferencesManager: PreferencesManager
    @Inject lateinit var weatherRepository: WeatherRepository
    @Inject lateinit var newsRepository: NewsRepository
    @Inject lateinit var flightRepository: FlightRepository
    @Inject lateinit var nowPlayingRepository: NowPlayingRepository
    @Inject lateinit var calendarRepository: CalendarRepository
    @Inject lateinit var cacheExpiry: CacheExpiry
    @Inject lateinit var deviceLocationProvider: DeviceLocationProvider
    @Inject lateinit var weatherLocationResolver: WeatherLocationResolver
    @Inject lateinit var mascotRepository: MascotRepository
    @Inject lateinit var cacheManager: CacheManager
    @Inject lateinit var ephemerisRepository: EphemerisRepository
    @Inject lateinit var insightProvider: ChainedInsightProvider

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
            DashboardViewModel::class.java -> DashboardViewModel(
                weatherRepository, newsRepository, flightRepository, nowPlayingRepository,
                calendarRepository, cacheExpiry, deviceLocationProvider, weatherLocationResolver,
                mascotRepository, preferencesManager, cacheManager
            )
            CosmicViewModel::class.java -> CosmicViewModel(ephemerisRepository, deviceLocationProvider, insightProvider)
            WeatherViewModel::class.java -> WeatherViewModel(weatherRepository, weatherLocationResolver, preferencesManager)
            TimeDateViewModel::class.java -> TimeDateViewModel(application as Application, preferencesManager)
            else -> throw IllegalArgumentException(
                "${modelClass.simpleName} is not available in the screen saver; add it to DashboardDreamService."
            )
        } as T
    }

    /**
     * Dashboards set up permission requests, which need an activity-result registry. A screen
     * saver has no activity and takes no touches, so requests are never launched from here.
     */
    private val inertResultRegistry = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) = Unit
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@DashboardDreamService)
            setViewTreeViewModelStoreOwner(this@DashboardDreamService)
            setViewTreeSavedStateRegistryOwner(this@DashboardDreamService)
            setContent {
                CompositionLocalProvider(
                    LocalViewModelFactoryOverride provides defaultViewModelProviderFactory,
                    LocalActivityResultRegistryOwner provides inertResultRegistry
                ) {
                    DisplayPresenceHost(preferencesManager) {
                        ScreenSaverContent(preferencesManager)
                    }
                }
            }
        }
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        setContentView(view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        nowPlayingRepository.refresh()
    }

    override fun onDreamingStopped() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDetachedFromWindow()
    }
}

/** The same dashboard, following the time-of-day theme and page rotation; touches end the screen saver. */
@Composable
private fun ScreenSaverContent(preferences: PreferencesManager) {
    var mode by remember {
        mutableIntStateOf(DASHBOARD_MODES.indexOf(preferences.getDefaultUiMode()).coerceAtLeast(0))
    }
    val autoMode = rememberAutoModeController()
    AutoModeEffect(controller = autoMode, modes = DASHBOARD_MODES, currentMode = mode, onAutoChange = { mode = it })
    if (preferences.isScreenSaverPhotos() && preferences.getPhotoFolder() != null) {
        PhotoScreenSaver()
    } else {
        DashboardPager(currentMode = mode, onModeChange = { mode = it }, onNavigateToSettings = {})
    }
}

/** A full-screen slideshow with a small clock that drifts, so the clock never burns in either. */
@Composable
private fun PhotoScreenSaver() {
    val now = rememberNow(periodMs = 20_000)
    val step = (now / 60_000 % 4).toInt()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PhotoFrame(look = PhotoLook.PLAIN)
        Text(
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 44.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier
                .align(listOf(Alignment.BottomStart, Alignment.BottomEnd, Alignment.TopEnd, Alignment.TopStart)[step])
                .padding(32.dp)
        )
    }
}
