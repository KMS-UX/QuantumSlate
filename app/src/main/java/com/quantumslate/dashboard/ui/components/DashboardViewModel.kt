package com.quantumslate.dashboard.ui.components

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumslate.dashboard.data.local.CacheExpiry
import com.quantumslate.dashboard.data.local.CacheLevel
import com.quantumslate.dashboard.data.local.CacheManager
import com.quantumslate.dashboard.data.local.CalendarEventEntity
import com.quantumslate.dashboard.data.local.DashboardWidget
import com.quantumslate.dashboard.data.local.DeviceLocationProvider
import com.quantumslate.dashboard.data.local.FlightEntity
import com.quantumslate.dashboard.data.local.MascotStateEntity
import com.quantumslate.dashboard.data.local.NewsArticleEntity
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.WidgetLayout
import com.quantumslate.dashboard.data.media.NowPlaying
import com.quantumslate.dashboard.data.media.NowPlayingRepository
import com.quantumslate.dashboard.data.repository.CalendarRepository
import com.quantumslate.dashboard.data.repository.FlightRepository
import com.quantumslate.dashboard.data.repository.MascotRepository
import com.quantumslate.dashboard.data.repository.NewsRepository
import com.quantumslate.dashboard.data.repository.WeatherLocationResolver
import com.quantumslate.dashboard.data.repository.WeatherRepository
import com.quantumslate.dashboard.domain.model.Weather
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Comprehensive UI state for the entire dashboard
 */
/**
 * `@Immutable` is a promise, and this is the one place to read before breaking it.
 *
 * Compose treats `List<T>` as unstable whatever T is, because the interface could be a mutable
 * list someone edits in place. That inference is what made every widget in every mode recompose
 * on every state change: a weather refresh redrew the headlines, the flights, the calendar and
 * the mascot, because a composable taking an unstable parameter can never be skipped. Measured
 * before this annotation: 279 of 517 composables skippable.
 *
 * The promise holds here because of how the state is produced, not by luck. The view model only
 * ever replaces this object with `copy()`, every field is a `val`, and the collections come from
 * Room queries and the `data/` mappers as fresh lists that nothing retains a mutable handle to.
 *
 * What would break it: handing a `MutableList` in and then adding to it, or mutating an entity
 * after it is in the state. Compose would not see the change and the panel would show stale
 * content with no error anywhere - so if you ever need in-place mutation, remove the annotation
 * rather than working around it.
 */
@Immutable
data class DashboardUiState(
    // Weather
    val weather: Weather? = null,
    val isWeatherLoading: Boolean = false,
    val weatherError: String? = null,
    val weatherLastUpdated: Long? = null,
    
    // News
    val newsArticles: List<NewsArticleEntity> = emptyList(),
    val isNewsLoading: Boolean = false,
    val newsError: String? = null,
    val newsLastUpdated: Long? = null,
    
    // Flights
    val flights: List<FlightEntity> = emptyList(),
    val isFlightsLoading: Boolean = false,
    val flightsError: String? = null,
    val flightsLastUpdated: Long? = null,
    
    // Now Playing — live from the device's media sessions, never cached
    val nowPlaying: NowPlaying? = null,
    /** False until the user grants Notification access, which media sessions require. */
    val nowPlayingAccess: Boolean = false,
    
    // Calendar
    val calendarEvents: List<CalendarEventEntity> = emptyList(),
    val isCalendarLoading: Boolean = false,
    val calendarError: String? = null,
    val calendarLastUpdated: Long? = null,
    val calendarPermissionMissing: Boolean = false,

    // Flight request allowance
    val flightRequestsRemaining: Int? = null,

    /** True when weather is blocked purely on the location permission. */
    val locationPermissionMissing: Boolean = false,

    // Mascot
    val mascotState: MascotStateEntity? = null,
    val mascotAnimationsEnabled: Boolean = true,

    // Which widgets are shown, and in what order (Bible §5)
    val widgetLayout: WidgetLayout = WidgetLayout(),
    
    // Global
    val isRefreshing: Boolean = false
) {
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val weatherRepository: WeatherRepository,
    private val newsRepository: NewsRepository,
    private val flightRepository: FlightRepository,
    private val nowPlayingRepository: NowPlayingRepository,
    private val calendarRepository: CalendarRepository,
    private val cacheExpiry: CacheExpiry,
    private val deviceLocationProvider: DeviceLocationProvider,
    private val weatherLocationResolver: WeatherLocationResolver,
    private val mascotRepository: MascotRepository,
    private val preferencesManager: PreferencesManager,
    private val cacheManager: CacheManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _cacheStatus = MutableStateFlow<Map<String, CacheManager.CacheInfo>>(emptyMap())

    init {
        _uiState.value = _uiState.value.copy(
            widgetLayout = preferencesManager.getWidgetLayout()
        )
        viewModelScope.launch { cacheExpiry.purgeExpired() }
        loadAllData()
        observeCacheStatus()
        observeNowPlaying()
        updateMascotMood()
    }

    /**
     * Load all dashboard data initially
     */
    fun loadAllData() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true)
            
            // Each loader launches its own coroutine and tracks its own loading flag,
            // so these all run concurrently.
            loadWeather()
            loadNews()
            loadCalendar()
            loadFlights()
            loadNowPlaying()
            loadMascot()

            _uiState.value = _uiState.value.copy(isRefreshing = false)
        }
    }

    /**
     * Refresh specific widget data
     */
    fun refreshWidget(widget: DashboardWidget) {
        when (widget) {
            DashboardWidget.WEATHER -> loadWeather()
            DashboardWidget.CALENDAR -> loadCalendar()
            DashboardWidget.NEWS -> loadNews()
            DashboardWidget.FLIGHTS -> loadFlights(force = true)
            DashboardWidget.SPOTIFY -> loadNowPlaying()
            DashboardWidget.MASCOT -> loadMascot()
            // The clock reads the system time on every recomposition; there is nothing to fetch.
            DashboardWidget.TIME -> Unit
        }
    }

    /**
     * Refresh all widgets
     */
    fun refreshAll() {
        loadAllData()
    }

    // ==================== WEATHER ====================

    private fun loadWeather() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isWeatherLoading = true)
            
            try {
                val result = weatherLocationResolver.fetchForCurrentLocation()

                result.onSuccess { weather ->
                    _uiState.value = _uiState.value.copy(
                        weather = weather,
                        isWeatherLoading = false,
                        weatherError = null,
                        weatherLastUpdated = System.currentTimeMillis()
                    )
                    updateMascotMood()
                }.onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isWeatherLoading = false,
                        weatherError = error.message ?: "Failed to fetch weather",
                        locationPermissionMissing = weatherLocationResolver.isBlockedOnPermission()
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isWeatherLoading = false,
                    weatherError = e.message ?: "Unknown error"
                )
            }
        }
    }

    // ==================== NEWS ====================

    private fun loadNews() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isNewsLoading = true)
            
            try {
                val result = newsRepository.fetchAndCacheNews()
                result.onSuccess { articles ->
                    _uiState.value = _uiState.value.copy(
                        newsArticles = articles,
                        isNewsLoading = false,
                        newsError = null,
                        newsLastUpdated = System.currentTimeMillis()
                    )
                }.onFailure { error ->
                    // Try to load cached data on error
                    val cached = newsRepository.getCachedNews()
                    _uiState.value = _uiState.value.copy(
                        newsArticles = cached,
                        isNewsLoading = false,
                        newsError = if (cached.isEmpty()) error.message else null,
                        newsLastUpdated = cacheManager.getLastUpdateTime("news")
                    )
                }
            } catch (e: Exception) {
                val cached = newsRepository.getCachedNews()
                _uiState.value = _uiState.value.copy(
                    newsArticles = cached,
                    isNewsLoading = false,
                    newsError = e.message,
                    newsLastUpdated = cacheManager.getLastUpdateTime("news")
                )
            }
        }
    }

    // ==================== FLIGHTS ====================

    private fun loadFlights(force: Boolean = false) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isFlightsLoading = true)
            
            try {
                val result = flightRepository.fetchAllTrackedFlights(
                    force = force,
                    trigger = if (force) "flight refresh button" else "dashboard refresh"
                )
                result.onSuccess { flights ->
                    _uiState.value = _uiState.value.copy(
                        flights = flights,
                        isFlightsLoading = false,
                        flightsError = null,
                        flightsLastUpdated = System.currentTimeMillis(),
                        flightRequestsRemaining = flightRepository.remainingRequests()
                    )
                    updateMascotMood()
                }.onFailure { error ->
                    val cached = flightRepository.getCachedFlights()
                    _uiState.value = _uiState.value.copy(
                        flights = cached,
                        isFlightsLoading = false,
                        flightsError = if (cached.isEmpty()) error.message else null,
                        flightsLastUpdated = cacheManager.getLastUpdateTime("flights")
                    )
                }
            } catch (e: Exception) {
                val cached = flightRepository.getCachedFlights()
                _uiState.value = _uiState.value.copy(
                    flights = cached,
                    isFlightsLoading = false,
                    flightsError = e.message,
                    flightsLastUpdated = cacheManager.getLastUpdateTime("flights")
                )
            }
        }
    }

    // ==================== NOW PLAYING ====================

    /**
     * Media sessions push their own changes, so this only re-checks access and re-reads the
     * sessions — useful after the user returns from granting Notification access.
     */
    private fun loadNowPlaying() = nowPlayingRepository.refresh()

    private fun observeNowPlaying() {
        viewModelScope.launch {
            combine(nowPlayingRepository.nowPlaying, nowPlayingRepository.access) { track, access ->
                track to access
            }.collect { (track, access) ->
                val wasPlaying = _uiState.value.nowPlaying?.isPlaying == true
                _uiState.value = _uiState.value.copy(nowPlaying = track, nowPlayingAccess = access)
                if (wasPlaying != (track?.isPlaying == true)) updateMascotMood()
            }
        }
    }

    fun playPause() = nowPlayingRepository.playPause()
    fun skipNext() = nowPlayingRepository.skipNext()
    fun skipPrevious() = nowPlayingRepository.skipPrevious()

    /** The playing app's launcher intent, or null if it has none. */
    fun nowPlayingSourceIntent(): android.content.Intent? = nowPlayingRepository.sourceLaunchIntent()

    // ==================== TRACKED ITEMS ====================

    /** Flight numbers the user has chosen to track (Bible §5). */
    val trackedFlights: List<String>
        get() = preferencesManager.getTrackedFlights()

    /** RSS/Atom feed URLs the user has configured. */
    val rssFeeds: List<String>
        get() = preferencesManager.getRssFeeds()

    fun addTrackedFlight(flightNumber: String) {
        viewModelScope.launch {
            val current = preferencesManager.getTrackedFlights()
            if (flightNumber.isBlank() || current.any { it.equals(flightNumber, true) }) return@launch
            // Bible §2E tracks 1-2 flights; keep the most recent two so the free-tier
            // request budget stays predictable.
            preferencesManager.saveTrackedFlights((current + flightNumber).takeLast(2))
            loadFlights()
        }
    }

    fun removeTrackedFlight(flightNumber: String) {
        viewModelScope.launch {
            preferencesManager.saveTrackedFlights(
                preferencesManager.getTrackedFlights().filterNot { it.equals(flightNumber, true) }
            )
            loadFlights()
        }
    }

    fun addRssFeed(url: String) {
        viewModelScope.launch {
            val current = preferencesManager.getRssFeeds()
            if (url.isBlank() || url in current) return@launch
            preferencesManager.saveRssFeeds(current + url)
            loadNews()
        }
    }

    fun removeRssFeed(url: String) {
        viewModelScope.launch {
            preferencesManager.saveRssFeeds(preferencesManager.getRssFeeds() - url)
            loadNews()
        }
    }

    /** Re-reads the calendar after the user grants permission. */
    fun onCalendarPermissionGranted() {
        loadCalendar()
    }

    /** Re-runs the weather lookup once the user grants location access. */
    fun onLocationPermissionGranted() {
        _uiState.value = _uiState.value.copy(locationPermissionMissing = false)
        loadWeather()
    }

    // ==================== WIDGET LAYOUT ====================

    fun toggleWidget(widget: DashboardWidget) {
        val next = _uiState.value.widgetLayout.toggled(widget)
        preferencesManager.saveWidgetLayout(next)
        _uiState.value = _uiState.value.copy(widgetLayout = next)
    }

    fun moveWidget(widget: DashboardWidget, up: Boolean) {
        val next = _uiState.value.widgetLayout.moved(widget, up)
        preferencesManager.saveWidgetLayout(next)
        _uiState.value = _uiState.value.copy(widgetLayout = next)
    }

    // ==================== CALENDAR ====================

    private fun loadCalendar() {
        viewModelScope.launch {
            // Absence of permission is a distinct state from an error: the widget should
            // offer a "grant access" action rather than a "retry" that can never succeed.
            if (!calendarRepository.hasPermission()) {
                _uiState.value = _uiState.value.copy(
                    isCalendarLoading = false,
                    calendarPermissionMissing = true,
                    calendarError = null
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                isCalendarLoading = true,
                calendarPermissionMissing = false
            )

            calendarRepository.fetchAndCacheEvents()
                .onSuccess { events ->
                    _uiState.value = _uiState.value.copy(
                        calendarEvents = events,
                        isCalendarLoading = false,
                        calendarError = null,
                        calendarLastUpdated = System.currentTimeMillis()
                    )
                    updateMascotMood()
                }
                .onFailure { error ->
                    val cached = calendarRepository.getCachedEvents()
                    _uiState.value = _uiState.value.copy(
                        calendarEvents = cached,
                        isCalendarLoading = false,
                        calendarError = if (cached.isEmpty()) error.message else null
                    )
                }
        }
    }

    // ==================== MASCOT ====================

    private fun loadMascot() {
        viewModelScope.launch {
            try {
                val mascotState = mascotRepository.getCachedMascotState()
                _uiState.value = _uiState.value.copy(
                    mascotState = mascotState,
                    mascotAnimationsEnabled = preferencesManager.areMascotAnimationsEnabled()
                )
            } catch (e: Exception) {
                // Use default mascot state on error
                _uiState.value = _uiState.value.copy(
                    mascotState = MascotStateEntity(
                        character = "robot",
                        mood = "neutral",
                        animation = "robot_idle",
                        lastUpdate = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    /**
     * Update mascot mood based on current dashboard data
     */
    private fun updateMascotMood() {
        viewModelScope.launch {
            val currentState = _uiState.value
            val newMood = calculateMascotMood(currentState)
            
            val currentMascot = currentState.mascotState ?: MascotStateEntity(
                character = "robot",
                mood = "neutral",
                animation = "robot_idle",
                lastUpdate = System.currentTimeMillis()
            )
            
            if (currentMascot.mood != newMood) {
                val updatedMascot = currentMascot.copy(
                    mood = newMood,
                    lastUpdate = System.currentTimeMillis()
                )
                mascotRepository.updateMascotState(updatedMascot)
                _uiState.value = currentState.copy(mascotState = updatedMascot)
            }
        }
    }

    /**
     * Calculate mascot mood based on various factors
     */
    private fun calculateMascotMood(state: DashboardUiState): String {
        // Check for concerning conditions
        val hasFlightIssues = state.flights.any { 
            it.status.lowercase().contains("delayed") || 
            it.status.lowercase().contains("cancelled") 
        }
        
        val hasBadWeather = state.weather?.let { weather ->
            weather.condition.lowercase() in listOf("storm", "thunderstorm", "heavy rain", "snow")
        } ?: false
        
        val hasErrors = listOf(
            state.weatherError,
            state.newsError,
            state.flightsError
        ).any { it != null }
        
        // Check for exciting conditions
        val isPlayingMusic = state.nowPlaying?.isPlaying == true
        val hasGoodWeather = state.weather?.let { weather ->
            weather.condition.lowercase() in listOf("clear", "sunny", "partly cloudy")
        } ?: false
        
        // Determine mood
        return when {
            hasFlightIssues || hasBadWeather || hasErrors -> "concerned"
            isPlayingMusic && hasGoodWeather -> "excited"
            isPlayingMusic || hasGoodWeather -> "happy"
            else -> "neutral"
        }
    }

    // ==================== CACHE STATUS ====================

    private fun observeCacheStatus() {
        viewModelScope.launch {
            cacheManager.globalCacheStatus.collect { statusMap ->
                _cacheStatus.value = statusMap
            }
        }
    }

    /**
     * Get human-readable time since last update for a widget
     */
    fun getTimeSinceUpdate(widget: DashboardWidget): String {
        val timestamp = when (widget) {
            DashboardWidget.WEATHER -> _uiState.value.weatherLastUpdated
            DashboardWidget.NEWS -> _uiState.value.newsLastUpdated
            DashboardWidget.FLIGHTS -> _uiState.value.flightsLastUpdated
            // Live, not fetched: always current.
            DashboardWidget.SPOTIFY -> System.currentTimeMillis()
            DashboardWidget.CALENDAR -> _uiState.value.calendarLastUpdated
            DashboardWidget.MASCOT -> _uiState.value.mascotState?.lastUpdate
            DashboardWidget.TIME -> System.currentTimeMillis()
        }
        
        return timestamp?.let { cacheManager.getHumanReadableTime(it) } ?: "Never"
    }

    /**
     * Check if a specific widget's data is stale
     */
    fun isWidgetStale(widget: DashboardWidget): Boolean {
        val cacheInfo = when (widget) {
            DashboardWidget.WEATHER -> _cacheStatus.value["weather"]
            DashboardWidget.CALENDAR -> _cacheStatus.value["calendar"]
            DashboardWidget.NEWS -> _cacheStatus.value["news"]
            DashboardWidget.FLIGHTS -> _cacheStatus.value["flights"]
            DashboardWidget.SPOTIFY -> null
            DashboardWidget.MASCOT -> null
            // Never stale: it is not cached.
            DashboardWidget.TIME -> null
        }
        
        return cacheInfo?.level in listOf(
            CacheLevel.STALE,
            CacheLevel.EXPIRED,
            CacheLevel.VERY_OLD
        )
    }
}
