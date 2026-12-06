package com.quantumslate.dashboard.ui.screens.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumslate.dashboard.data.galaxy.GalaxyNewsRepository
import com.quantumslate.dashboard.data.illustration.GeminiIllustrator
import com.quantumslate.dashboard.data.illustration.WireIllustrationRepository
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.local.AppDatabase
import com.quantumslate.dashboard.data.local.DeviceLocationProvider
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.media.NowPlayingRepository
import com.quantumslate.dashboard.data.photos.PhotoLibrary
import com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource
import com.quantumslate.dashboard.data.repository.CalendarRepository
import com.quantumslate.dashboard.data.repository.DaySchedule
import com.quantumslate.dashboard.data.repository.FlightRepository
import com.quantumslate.dashboard.data.repository.WeatherLocationResolver
import com.quantumslate.dashboard.domain.display.KeepScreenOn
import com.quantumslate.dashboard.domain.display.ModeSchedule
import com.quantumslate.dashboard.domain.display.NightWindow
import com.quantumslate.dashboard.domain.display.PageRotation
import com.quantumslate.dashboard.work.UpdateScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Immutable for the same reason as DashboardUiState - read the promise there before
 * breaking it. Eleven of the thirty-two composables that could not be skipped took this
 * one class.
 */
@Immutable
data class SettingsUiState(
    // Keys — only whether each is set is exposed; values never reach the UI.
    val flightKeySet: Boolean = false,
    val geminiKeySet: Boolean = false,

    // Now Playing
    val mediaAccess: Boolean = false,
    /** Label of the app playing right now, or null. */
    val playingFrom: String? = null,
    val playingTitle: String? = null,

    // Weather location
    val useDeviceLocation: Boolean = true,
    val city: String = "",
    val locationPermission: Boolean = false,

    val calendarPermission: Boolean = false,

    // Managed lists
    val trackedFlights: List<String> = emptyList(),
    val flightProvider: String = "aviationstack",
    // Photo frame
    val photoFolderName: String? = null,
    val photoFolderAccess: Boolean = false,
    val photoCount: Int? = null,
    val photoIntervalSeconds: Int = 30,
    val screenSaverPhotos: Boolean = false,
    val aeroDataBoxMarketplace: AeroDataBoxDataSource.Marketplace = AeroDataBoxDataSource.Marketplace.API_MARKET,
    val flightRequestsRemaining: Int? = null,
    /** Most recent first, with what triggered each request. */
    val recentFlightRequests: List<String> = emptyList(),
    val feeds: List<String> = emptyList(),

    // Cosmic insight
    val localLlmEndpoint: String = "",
    val localLlmModel: String = "llama3.2",
    val insightPolicy: InsightPolicy = InsightPolicy.AUTO,

    // Galactic Wire pictures
    val comfyUiEndpoint: String = "",
    val comfyUiCheckpoint: String = "",
    val geminiImages: Boolean = false,
    val geminiImageCap: Int = 10,
    val geminiImagesUsed: Int = 0,
    /** Where today's picture came from and why better tiers were skipped; null before one is drawn. */
    val wireArtStatus: String? = null,
    val wireArtRunning: Boolean = false,

    // Appearance and updates
    val defaultUiMode: PreferencesManager.UiMode = PreferencesManager.UiMode.default,
    val mascotAnimationsEnabled: Boolean = true,
    val fullScreen: Boolean = true,
    val keepScreenOn: KeepScreenOn = KeepScreenOn.WHILE_CHARGING,
    val nightDim: Boolean = true,
    val nightFace: Boolean = true,
    val nightWindow: NightWindow = NightWindow.DEFAULT,
    val pageRotation: Boolean = true,
    val pageRotationMinutes: Int = PageRotation.DEFAULT_INTERVAL_MINUTES,
    val autoMode: Boolean = true,
    /** Today's theme timetable, e.g. "Quantum Daily 06:12–12:00 · …", once sun times are known. */
    val autoModeSchedule: String? = null,
    val updateMode: PreferencesManager.UpdateMode = PreferencesManager.UpdateMode.DAILY,
    val dailyHour: Int = 8,
    val dailyMinute: Int = 0,

    // Storage health, surfaced rather than hidden
    val credentialsWereReset: Boolean = false,
    val credentialsStoredUnencrypted: Boolean = false,

    /** Result of the last "Test" on the weather card, or null if not run. */
    val weatherTest: WeatherTest? = null,
    /** Transient confirmation for destructive actions. */
    val notice: String? = null
) {
    val sources: List<SourceStatus>
        get() = SourceStatusCalculator.calculate(
            SourceInputs(
                useDeviceLocation = useDeviceLocation,
                locationPermission = locationPermission,
                city = city,
                calendarPermission = calendarPermission,
                flightKeySet = flightKeySet,
                trackedFlights = trackedFlights.size,
                flightRequestsRemaining = flightRequestsRemaining,
                feeds = feeds.size,
                mediaAccess = mediaAccess,
                playingFrom = playingFrom
            )
        )
}

sealed interface WeatherTest {
    data object Running : WeatherTest
    data class Passed(val summary: String) : WeatherTest
    data class Failed(val reason: String) : WeatherTest
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesManager: PreferencesManager,
    private val nowPlayingRepository: NowPlayingRepository,
    private val flightRepository: FlightRepository,
    private val calendarRepository: CalendarRepository,
    private val deviceLocationProvider: DeviceLocationProvider,
    private val weatherLocationResolver: WeatherLocationResolver,
    private val updateScheduler: UpdateScheduler,
    private val daySchedule: DaySchedule,
    private val photoLibrary: PhotoLibrary,
    private val galaxyNews: GalaxyNewsRepository,
    private val wireIllustrations: WireIllustrationRepository,
    private val geminiIllustrator: GeminiIllustrator,
    private val database: AppDatabase
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        reload()
        observeNowPlaying()
        loadSchedule()
        countPhotos()
    }

    private fun loadSchedule() {
        viewModelScope.launch {
            val today = runCatching { daySchedule.today() }.getOrNull() ?: return@launch
            val f: (Int) -> String = { NightWindow.format(it) }
            _state.value = _state.value.copy(
                autoModeSchedule = "Quantum Daily ${f(today.sunriseMinute)}–${f(ModeSchedule.NOON)} · " +
                    "QuantumEffect ${f(ModeSchedule.NOON)}–${f(today.sunsetMinute)} · " +
                    "Cosmic after ${f(today.sunsetMinute)} (sun times ${today.source.label})."
            )
        }
    }

    /** Access and playback change outside Settings; follow them live. */
    private fun observeNowPlaying() {
        viewModelScope.launch {
            combine(nowPlayingRepository.access, nowPlayingRepository.nowPlaying) { access, track ->
                access to track
            }.collect { (access, track) ->
                _state.value = _state.value.copy(
                    mediaAccess = access,
                    playingFrom = track?.sourceLabel,
                    playingTitle = track?.title
                )
            }
        }
    }

    /**
     * Re-reads everything. Called on creation and whenever the screen resumes, because
     * permissions and notification access change outside this screen, in system dialogs
     * and system settings.
     *
     * Every read is inside one guard. Settings is the screen a user needs in order to
     * recover from a broken state, so it must never be the screen that crashes on one.
     */
    fun reload() {
        _state.value = try {
            val (hour, minute) = UpdateScheduler.parseDailyTime(preferencesManager.getAutoUpdateTime())
            _state.value.copy(
                flightKeySet = !preferencesManager.getFlightApiKey().isNullOrBlank(),
                geminiKeySet = !preferencesManager.getGeminiApiKey().isNullOrBlank(),
                mediaAccess = nowPlayingRepository.hasAccess(),
                useDeviceLocation = preferencesManager.getLocationEnabled(),
                city = preferencesManager.getLocation().orEmpty(),
                locationPermission = deviceLocationProvider.hasPermission(),
                calendarPermission = calendarRepository.hasPermission(),
                trackedFlights = preferencesManager.getTrackedFlights(),
                flightProvider = preferencesManager.getFlightProvider(),
                photoFolderName = photoLibrary.folderName(),
                photoFolderAccess = photoLibrary.hasAccess(),
                photoIntervalSeconds = preferencesManager.getPhotoIntervalSeconds(),
                screenSaverPhotos = preferencesManager.isScreenSaverPhotos(),
                aeroDataBoxMarketplace = preferencesManager.getAeroDataBoxMarketplace(),
                flightRequestsRemaining = flightRepository.remainingRequests(),
                recentFlightRequests = flightRepository.recentRequests(),
                feeds = preferencesManager.getRssFeeds(),
                localLlmEndpoint = preferencesManager.getLocalLlmEndpoint().orEmpty(),
                localLlmModel = preferencesManager.getLocalLlmModel(),
                insightPolicy = preferencesManager.getInsightPolicy(),
                comfyUiEndpoint = preferencesManager.getComfyUiEndpoint().orEmpty(),
                comfyUiCheckpoint = preferencesManager.getComfyUiCheckpoint().orEmpty(),
                geminiImages = preferencesManager.isGeminiImagesEnabled(),
                geminiImageCap = preferencesManager.getGeminiImageMonthlyCap(),
                geminiImagesUsed = geminiIllustrator.usedThisMonth(),
                wireArtStatus = _state.value.wireArtStatus ?: wireIllustrations.cached()?.let { "Today's picture: ${it.tier.label}." },
                defaultUiMode = preferencesManager.getDefaultUiMode(),
                mascotAnimationsEnabled = preferencesManager.areMascotAnimationsEnabled(),
                fullScreen = preferencesManager.isFullScreen(),
                keepScreenOn = preferencesManager.getKeepScreenOn(),
                nightDim = preferencesManager.isNightDimEnabled(),
                nightFace = preferencesManager.isNightFace(),
                nightWindow = preferencesManager.getNightWindow(),
                pageRotation = preferencesManager.isPageRotation(),
                pageRotationMinutes = preferencesManager.getPageRotationMinutes(),
                autoMode = preferencesManager.isAutoMode(),
                updateMode = preferencesManager.getUpdateMode(),
                dailyHour = hour,
                dailyMinute = minute,
                credentialsWereReset = preferencesManager.credentialsWereReset,
                credentialsStoredUnencrypted = preferencesManager.credentialsStoredUnencrypted
            )
        } catch (e: Exception) {
            _state.value.copy(notice = "Some settings could not be read.")
        }
    }

    private fun update(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            _state.value = _state.value.copy(notice = "That change could not be saved.")
        }
        reload()
    }

    // ==================== Keys ====================

    fun saveFlightKey(key: String) = update {
        preferencesManager.saveFlightApiKey(key.trim())
        // A failure recorded under the old key says nothing about the new one.
        flightRepository.clearRetryBackoff()
    }
    // ==================== Photo frame ====================

    fun choosePhotoFolder(uri: android.net.Uri) = update {
        photoLibrary.choose(uri)
        countPhotos()
    }

    fun clearPhotoFolder() = update { photoLibrary.clear() }
    fun setPhotoInterval(seconds: Int) = update { preferencesManager.savePhotoIntervalSeconds(seconds) }
    fun setScreenSaverPhotos(enabled: Boolean) = update { preferencesManager.saveScreenSaverPhotos(enabled) }

    fun countPhotos() {
        viewModelScope.launch {
            val n = runCatching { photoLibrary.photos().size }.getOrNull()
            _state.value = _state.value.copy(photoCount = n)
        }
    }

    /** A different provider has a different key and allowance; old failures say nothing about it. */
    fun setFlightProvider(id: String) = update {
        preferencesManager.saveFlightProvider(id)
        flightRepository.clearRetryBackoff()
    }

    fun setAeroDataBoxMarketplace(value: AeroDataBoxDataSource.Marketplace) = update {
        preferencesManager.saveAeroDataBoxMarketplace(value)
        flightRepository.clearRetryBackoff()
    }

    fun saveGeminiKey(key: String) = update { preferencesManager.saveGeminiApiKey(key.trim()) }

    // ==================== Galactic Wire pictures ====================

    fun saveComfyUiEndpoint(url: String) = update { preferencesManager.saveComfyUiEndpoint(url.trim()) }
    fun saveComfyUiCheckpoint(name: String) = update { preferencesManager.saveComfyUiCheckpoint(name.trim()) }
    fun setGeminiImages(enabled: Boolean) = update { preferencesManager.setGeminiImagesEnabled(enabled) }
    fun setGeminiImageCap(cap: Int) = update { preferencesManager.saveGeminiImageMonthlyCap(cap) }

    /** Draws today's picture again through the chain and reports which tier made it, and why others did not. */
    fun redrawWireArt() {
        if (_state.value.wireArtRunning) return
        _state.value = _state.value.copy(wireArtRunning = true, wireArtStatus = "Drawing… a PC model can take a minute or two.")
        viewModelScope.launch {
            val status = runCatching {
                val lead = galaxyNews.today().stories.first()
                val art = wireIllustrations.today(lead, force = true)
                val skipped = wireIllustrations.lastSkipped.joinToString(" ") { (tier, reason) -> "${tier.label}: $reason." }
                "Drawn by ${art.tier.label}." + if (skipped.isNotEmpty()) " Skipped — $skipped" else ""
            }.getOrElse { "Could not draw a picture (${it.message})." }
            _state.value = _state.value.copy(wireArtRunning = false, wireArtStatus = status)
            reload()
        }
    }

    fun dismissCredentialsNotice() {
        _state.value = _state.value.copy(credentialsWereReset = false)
    }

    // ==================== Weather ====================

    fun setUseDeviceLocation(enabled: Boolean) = update {
        preferencesManager.saveLocationEnabled(enabled)
    }

    fun saveCity(city: String) = update {
        preferencesManager.saveLocation(city.trim())
        _state.value = _state.value.copy(weatherTest = null)
    }

    /**
     * Runs one real weather lookup through the same resolver the dashboard uses, so a pass
     * here means the dashboard will work — not just that the key has the right length.
     */
    fun testWeather() {
        _state.value = _state.value.copy(weatherTest = WeatherTest.Running)
        viewModelScope.launch {
            val result = try {
                weatherLocationResolver.fetchForCurrentLocation()
            } catch (e: Exception) {
                Result.failure(e)
            }
            _state.value = _state.value.copy(
                weatherTest = result.fold(
                    onSuccess = { w ->
                        WeatherTest.Passed(
                            "${w.temperature.toInt()}° and ${w.condition}" +
                                (w.location.takeIf { it.isNotBlank() }?.let { " in $it" } ?: "")
                        )
                    },
                    onFailure = { WeatherTest.Failed(explainWeatherFailure(it)) }
                )
            )
        }
    }

    /** Turns transport-level failures into something a person can act on. */
    private fun explainWeatherFailure(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            "could not be found" in msg -> msg
            msg.contains("Unable to resolve host", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Open-Meteo could not be reached. Check the connection and try again."
            msg.isNotBlank() -> msg
            else -> "The lookup failed. Check your connection and try again."
        }
    }

    // ==================== Flights & news ====================

    fun addFlight(flightNumber: String) = update {
        val current = preferencesManager.getTrackedFlights()
        if (current.none { it.equals(flightNumber, ignoreCase = true) }) {
            // Bible §2E tracks one or two flights; keeping two protects the request budget.
            preferencesManager.saveTrackedFlights((current + flightNumber).takeLast(2))
        }
    }

    fun removeFlight(flightNumber: String) = update {
        preferencesManager.saveTrackedFlights(
            preferencesManager.getTrackedFlights().filterNot { it.equals(flightNumber, ignoreCase = true) }
        )
    }

    fun addFeed(url: String) = update {
        val current = preferencesManager.getRssFeeds()
        if (url !in current) preferencesManager.saveRssFeeds(current + url)
    }

    fun removeFeed(url: String) = update {
        preferencesManager.saveRssFeeds(preferencesManager.getRssFeeds() - url)
    }

    // ==================== Now Playing ====================

    /** Called on resume, so returning from the system's access screen updates at once. */
    fun refreshNowPlaying() = nowPlayingRepository.refresh()

    // ==================== Cosmic insight ====================

    fun saveInsightPolicy(policy: InsightPolicy) = update { preferencesManager.saveInsightPolicy(policy) }
    fun saveLocalLlmEndpoint(url: String) = update { preferencesManager.saveLocalLlmEndpoint(url.trim()) }
    fun saveLocalLlmModel(model: String) = update { preferencesManager.saveLocalLlmModel(model.trim()) }

    // ==================== Appearance & updates ====================

    fun saveDefaultUiMode(mode: PreferencesManager.UiMode) = update {
        if (mode.isShipping) preferencesManager.saveDefaultUiMode(mode)
    }

    fun setMascotAnimations(enabled: Boolean) = update {
        preferencesManager.saveMascotAnimationsEnabled(enabled)
    }

    fun setFullScreen(enabled: Boolean) = update { preferencesManager.saveFullScreen(enabled) }
    fun setKeepScreenOn(mode: KeepScreenOn) = update { preferencesManager.saveKeepScreenOn(mode) }
    fun setPageRotation(enabled: Boolean) = update { preferencesManager.savePageRotation(enabled) }
    fun setPageRotationMinutes(minutes: Int) = update { preferencesManager.savePageRotationMinutes(minutes) }
    fun setAutoMode(enabled: Boolean) = update { preferencesManager.saveAutoMode(enabled) }
    fun setNightFace(enabled: Boolean) = update { preferencesManager.saveNightFace(enabled) }
    fun setNightDim(enabled: Boolean) = update { preferencesManager.saveNightDimEnabled(enabled) }
    fun setNightWindow(window: NightWindow) = update { preferencesManager.saveNightWindow(window) }

    /** Saving the mode now actually applies it — this path had never called the scheduler. */
    fun saveUpdateMode(mode: PreferencesManager.UpdateMode) = update {
        preferencesManager.saveUpdateMode(mode)
        updateScheduler.reschedule()
    }

    fun saveDailyTime(hour: Int, minute: Int) = update {
        preferencesManager.saveAutoUpdateTime(UpdateScheduler.formatDailyTime(hour, minute))
        updateScheduler.reschedule()
    }

    // ==================== About ====================

    fun clearCachedData() {
        viewModelScope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) { database.clearAllTables() }
            }.isSuccess
            _state.value = _state.value.copy(
                notice = if (ok) "Cached data cleared. Pull to refresh on the dashboard."
                else "Cached data could not be cleared."
            )
        }
    }

    fun resetAllKeys() = update {
        preferencesManager.clearAllCredentials()
        _state.value = _state.value.copy(
            weatherTest = null,
            notice = "All keys and tokens removed."
        )
    }

    fun dismissNotice() {
        _state.value = _state.value.copy(notice = null)
    }
}
