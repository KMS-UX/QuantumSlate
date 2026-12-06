package com.quantumslate.dashboard.data.repository

import android.content.Context
import com.quantumslate.dashboard.data.local.FlightDao
import com.quantumslate.dashboard.data.local.FlightEntity
import com.quantumslate.dashboard.data.local.MascotStateDao
import com.quantumslate.dashboard.data.local.MascotStateEntity
import com.quantumslate.dashboard.data.local.NewsDao
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.media.NowPlayingRepository
import com.quantumslate.dashboard.data.remote.ApiClient
import com.quantumslate.dashboard.data.remote.FeedFetcher
import com.quantumslate.dashboard.data.remote.FeedParser
import com.quantumslate.dashboard.data.remote.FlightEntry
import com.quantumslate.dashboard.data.remote.FlightStatusResponse
import com.quantumslate.dashboard.data.remote.flight.FlightAuthFailed
import com.quantumslate.dashboard.data.remote.flight.FlightDataSource
import com.quantumslate.dashboard.data.remote.flight.FlightNotFound
import com.quantumslate.dashboard.data.remote.flight.FlightPollingPolicy
import com.quantumslate.dashboard.data.remote.flight.FlightQuotaExhausted
import com.quantumslate.dashboard.data.remote.flight.FlightRequestBudget
import com.quantumslate.dashboard.domain.model.MascotMood
import com.quantumslate.dashboard.domain.model.MascotState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

// ==================== RSS NEWS REPOSITORY ====================

@Singleton
class NewsRepository @Inject constructor(
    private val newsDao: NewsDao,
    private val preferencesManager: PreferencesManager
) {
    val newsArticles = newsDao.getNewsArticles().flowOn(Dispatchers.IO)

    /**
     * Fetch and cache news from all configured RSS feeds
     */
    suspend fun fetchAndCacheNews(): Result<List<com.quantumslate.dashboard.data.local.NewsArticleEntity>> {
        return withContext(Dispatchers.IO) {
            try {
                val feedUrls = preferencesManager.getRssFeeds()
                if (feedUrls.isEmpty()) {
                    return@withContext Result.success(emptyList())
                }
                
                // Failures used to be dropped here (only onSuccess was handled), which is
                // how every feed could fail while the widget reported nothing at all.
                val failures = mutableListOf<String>()
                feedUrls.forEach { feedUrl ->
                    fetchAndCacheRssFeed(feedUrl).onFailure { e ->
                        val host = runCatching { java.net.URI(feedUrl).host?.removePrefix("www.") }
                            .getOrNull() ?: feedUrl
                        failures += "$host: ${e.message ?: "could not be loaded"}"
                    }
                }

                val allArticles = getCachedNews()
                if (allArticles.isEmpty() && failures.isNotEmpty()) {
                    // Nothing to show and a reason we know: say it, rather than "no headlines".
                    Result.failure(Exception(failures.joinToString(separator = "; ")))
                } else {
                    Result.success(allArticles)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun fetchAndCacheRssFeed(feedUrl: String): Result<Int> {
        return withContext(Dispatchers.IO) {
            try {
                val document = FeedFetcher.fetchDocument(feedUrl)
                
                // Parse RSS XML manually (simplified approach)
                val articles = parseRssDocument(document, feedUrl)
                
                if (articles.isEmpty()) {
                    return@withContext Result.failure(
                        Exception("No entries found - is this a valid RSS or Atom feed?")
                    )
                }
                
                newsDao.insertArticles(articles)
                Result.success(articles.size)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun parseRssDocument(
        document: Document,
        sourceUrl: String
    ): List<com.quantumslate.dashboard.data.local.NewsArticleEntity> {
        val sourceName = runCatching {
            java.net.URI(sourceUrl).host?.removePrefix("www.")
        }.getOrNull() ?: sourceUrl

        return FeedParser.parse(document).map { item ->
            com.quantumslate.dashboard.data.local.NewsArticleEntity(
                guid = item.guid,
                title = item.title,
                description = item.description,
                link = item.link,
                pubDate = item.publishedAt,
                source = sourceName,
                imageUrl = item.imageUrl
            )
        }
    }

    suspend fun getCachedNews(): List<com.quantumslate.dashboard.data.local.NewsArticleEntity> {
        return withContext(Dispatchers.IO) {
            newsDao.getNewsArticlesOnce()
        }
    }
}

// ==================== FLIGHT STATUS REPOSITORY ====================

@Singleton
class FlightRepository @Inject constructor(
    private val flightDao: FlightDao,
    private val preferencesManager: PreferencesManager,
    private val dataSource: FlightDataSource,
    private val requestBudget: FlightRequestBudget
) {
    val trackedFlights: Flow<List<FlightEntity>> = flightDao.getTrackedFlights().flowOn(Dispatchers.IO)

    /** Most recent first: "Sep 13 07:12 · BA2490 · pull to refresh". */
    fun recentRequests(): List<String> = requestBudget.recentRequests()

    /** A new key invalidates any failure recorded under the old one. */
    fun clearRetryBackoff() = requestBudget.clearAllBackoff()

    /** Requests left in this month's allowance, or null if the provider publishes no limit. */
    fun remainingRequests(): Int? = requestBudget.remaining(dataSource.freeTierMonthlyRequests)

    /**
     * Fetches one flight, spending a request from the budget.
     *
     * [force] bypasses the polling interval and the failure backoff (used for an explicit
     * refresh) but never bypasses the budget — the quota is a hard ceiling regardless of who
     * asked.
     *
     * @param trigger what caused this lookup, recorded in the request log shown in Settings
     */
    suspend fun fetchAndCacheFlightStatus(
        flightNumber: String,
        force: Boolean = false,
        trigger: String = "refresh"
    ): Result<FlightEntity> {
        return withContext(Dispatchers.IO) {
            val apiKey = preferencesManager.getFlightApiKey()
            if (apiKey.isNullOrBlank()) {
                return@withContext Result.failure(Exception("Flight API key not configured"))
            }

            val cached = flightDao.getFlightOnce(flightNumber)

            // A flight whose last lookup failed has nothing cached, which the policy reads as
            // "never fetched" and would retry on every automatic refresh. Honour the backoff
            // recorded at that failure; an explicit refresh still goes through.
            val now = System.currentTimeMillis()
            if (!force && cached == null && now < requestBudget.retryAllowedAt(flightNumber)) {
                val at = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(requestBudget.retryAllowedAt(flightNumber)))
                return@withContext Result.failure(
                    Exception("$flightNumber could not be looked up. Retrying after $at.")
                )
            }

            // Skip the request entirely when the policy says nothing can have changed.
            if (!force && !FlightPollingPolicy.shouldPoll(cached)) {
                return@withContext cached?.let { Result.success(it) }
                    ?: Result.failure(Exception("No cached data for $flightNumber"))
            }

            if (!requestBudget.canSpend(dataSource.freeTierMonthlyRequests)) {
                // Serve stale data rather than failing outright: an old departure time is
                // more useful than an error, and the widget marks staleness already.
                return@withContext cached?.let { Result.success(it) }
                    ?: Result.failure(
                        FlightQuotaExhausted(
                            "Monthly flight request allowance used up for ${dataSource.displayName}"
                        )
                    )
            }

            // No record() here — FlightRequestCounter increments on the actual HTTP call,
            // so the count matches what the provider bills even if one fetch causes more
            // than one request.
            requestBudget.logRequest(flightNumber, trigger)
            dataSource.fetchFlight(flightNumber, apiKey)
                .onSuccess {
                    flightDao.insertFlight(it)
                    requestBudget.clearFailure(flightNumber)
                }
                .onFailure { error ->
                    requestBudget.recordFailure(
                        flightNumber,
                        System.currentTimeMillis() + FlightPollingPolicy.retryDelayAfter(error)
                    )
                }
                .recoverCatching { error ->
                    // Fall back to cache for transient failures; propagate the ones that
                    // retrying cannot fix so the UI can tell the user something actionable.
                    if (error is FlightAuthFailed || error is FlightNotFound) throw error
                    cached ?: throw error
                }
        }
    }

    suspend fun trackFlight(flightNumber: String) {
        withContext(Dispatchers.IO) {
            fetchAndCacheFlightStatus(flightNumber, force = true)
        }
    }

    suspend fun untrackFlight(flightNumber: String) {
        withContext(Dispatchers.IO) {
            flightDao.deleteFlight(flightNumber)
        }
    }

    suspend fun getCachedFlights(): List<FlightEntity> {
        return withContext(Dispatchers.IO) {
            flightDao.getTrackedFlights().firstOrNull() ?: emptyList()
        }
    }

    /**
     * Refreshes every flight the user tracks, honouring the polling policy per flight.
     *
     * Reads the tracked list from preferences rather than from the flight table, so a flight
     * the user just added — and which therefore has no cached row yet — is still fetched.
     */
    suspend fun fetchAllTrackedFlights(
        force: Boolean = false,
        trigger: String = "refresh"
    ): Result<List<FlightEntity>> {
        return withContext(Dispatchers.IO) {
            try {
                val tracked = preferencesManager.getTrackedFlights()
                if (tracked.isEmpty()) return@withContext Result.success(emptyList())

                val failures = mutableListOf<String>()
                tracked.forEachIndexed { index, flightNumber ->
                    // AeroDataBox allows one request a second; two flights back to back would
                    // spend the second request on a 429.
                    if (index > 0) kotlinx.coroutines.delay(1_100)
                    fetchAndCacheFlightStatus(flightNumber, force = force, trigger = trigger)
                        .onFailure { failures += it.message ?: "$flightNumber could not be loaded" }
                }

                val cached = getCachedFlights()
                // Failures were discarded here, so a rejected key showed as an empty widget.
                if (cached.isEmpty() && failures.isNotEmpty()) {
                    Result.failure(Exception(failures.joinToString(separator = "; ")))
                } else {
                    Result.success(cached)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

// ==================== MASCOT STATE REPOSITORY ====================

@Singleton
class MascotRepository @Inject constructor(
    private val mascotDao: MascotStateDao,
    private val preferencesManager: PreferencesManager,
    private val weatherRepository: WeatherRepository,
    private val flightRepository: FlightRepository,
    private val nowPlayingRepository: NowPlayingRepository
) {
    val mascotState: Flow<MascotStateEntity?> = mascotDao.getMascotState().flowOn(Dispatchers.IO)

    suspend fun updateMascotMood() {
        withContext(Dispatchers.IO) {
            try {
                // Gather data to determine mood
                val weather = weatherRepository.getCachedWeather()
                val flights = flightRepository.getCachedFlights()
                val musicPlaying = nowPlayingRepository.nowPlaying.value?.isPlaying == true
                
                val character = preferencesManager.getMascotCharacter() ?: "robot"
                val animationsEnabled = preferencesManager.areMascotAnimationsEnabled()
                
                // Calculate mood based on data
                val mood = calculateMood(weather, flights, musicPlaying)
                val animation = determineAnimation(mood, animationsEnabled)
                
                val state = MascotStateEntity(
                    id = 0,
                    mood = mood.name,
                    animation = animation,
                    character = character,
                    lastUpdate = System.currentTimeMillis()
                )
                
                mascotDao.saveMascotState(state)
            } catch (e: Exception) {
                // Keep previous state on error
            }
        }
    }

    private fun calculateMood(
        weather: com.quantumslate.dashboard.domain.model.Weather?,
        flights: List<FlightEntity>,
        musicPlaying: Boolean
    ): MascotMood {
        // Default mood
        var mood = MascotMood.NEUTRAL
        
        // Weather affects mood
        weather?.condition?.lowercase()?.let { condition ->
            when {
                condition.contains("sun") || condition.contains("clear") -> mood = MascotMood.HAPPY
                condition.contains("rain") || condition.contains("storm") -> mood = MascotMood.CONCERNED
                condition.contains("snow") -> mood = MascotMood.EXCITED
            }
        }
        
        // Flight status affects mood
        flights.forEach { flight ->
            val statusLower = flight.status.lowercase()
            if (statusLower.contains("delayed") || statusLower.contains("cancelled")) {
                mood = MascotMood.CONCERNED
            } else if (statusLower.contains("on time") || statusLower.contains("landed")) {
                mood = MascotMood.HAPPY
            }
        }
        
        // Music makes mascot happy
        if (musicPlaying) {
            mood = MascotMood.EXCITED
        }
        
        return mood
    }

    /**
     * Names the Quantum Boy pose a mood resolves to.
     *
     * The renderer selects its drawable from the mood itself, so this value is descriptive
     * rather than load-bearing — it is what shows up in diagnostics and cached state.
     */
    private fun determineAnimation(mood: MascotMood, animationsEnabled: Boolean): String {
        val pose = when (mood) {
            MascotMood.HAPPY -> "happy_wave"
            MascotMood.EXCITED -> "excited_peak_spread"
            MascotMood.CONCERNED -> "concerned_shoulders_drop"
            MascotMood.SLEEPY -> "sleepy_progression"
            MascotMood.NEUTRAL -> "neutral_ready_stance"
        }
        return if (animationsEnabled) pose else "${pose}_static"
    }

    /** Persists an already-computed mascot state (e.g. a mood recalculated in the UI layer). */
    suspend fun updateMascotState(state: MascotStateEntity) {
        withContext(Dispatchers.IO) {
            mascotDao.saveMascotState(state)
        }
    }

    suspend fun getCachedMascotState(): MascotStateEntity? {
        return withContext(Dispatchers.IO) {
            mascotDao.getMascotStateOnce()
        }
    }
}
