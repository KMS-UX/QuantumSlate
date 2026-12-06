package com.quantumslate.dashboard.data.galaxy

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.insight.WritingRequest
import com.quantumslate.dashboard.data.local.PreferencesManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class GalaxyEdition(val stories: List<GalaxyStory>, val tier: InsightTier, val generatedAt: Long, val dateLabel: String)

/** One edition a day, written once and kept, so the Wire costs at most one model call per day. */
@Singleton
class GalaxyNewsRepository @Inject constructor(
    private val chain: ChainedInsightProvider,
    private val preferences: PreferencesManager
) {
    private val mutex = Mutex()
    private val gson = Gson()

    suspend fun today(force: Boolean = false, now: Long = System.currentTimeMillis()): GalaxyEdition = mutex.withLock {
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        val dateLabel = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(now))

        if (!force) {
            preferences.getString(KEY)?.split("|", limit = 4)?.takeIf { it.size == 4 && it[0] == stamp }?.let { saved ->
                val stories = runCatching {
                    gson.fromJson<List<GalaxyStory>>(saved[3], object : TypeToken<List<GalaxyStory>>() {}.type)
                }.getOrNull()
                if (!stories.isNullOrEmpty()) {
                    return@withLock GalaxyEdition(
                        stories,
                        InsightTier.entries.firstOrNull { it.name == saved[1] } ?: InsightTier.DETERMINISTIC,
                        saved[2].toLongOrNull() ?: now,
                        dateLabel
                    )
                }
            }
        }

        val offline = GalacticWire.offline(stamp.toLong())
        val outcome = chain.write(WritingRequest(GalacticWire.prompt(dateLabel)) { gson.toJson(offline) })
        // A model that ignored the format falls back to the offline edition rather than showing prose soup.
        val parsed = GalacticWire.parse(outcome.text)
        val (stories, tier) = if (parsed != null) parsed to outcome.tier else offline to InsightTier.DETERMINISTIC

        preferences.putString(KEY, "$stamp|${tier.name}|$now|${gson.toJson(stories)}")
        GalaxyEdition(stories, tier, now, dateLabel)
    }

    private companion object {
        const val KEY = "galactic_wire"
    }
}
