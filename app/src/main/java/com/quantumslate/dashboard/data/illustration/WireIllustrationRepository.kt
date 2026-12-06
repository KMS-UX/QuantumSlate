package com.quantumslate.dashboard.data.illustration

import android.content.Context
import com.quantumslate.dashboard.data.galaxy.GalaxyStory
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Today's lead picture for the Galactic Wire, on disk, with where it came from. */
data class WireIllustration(val file: File, val tier: IllustrationTier, val stamp: String)

/**
 * One lead illustration per Wire edition, drawn once and kept as a file, so the paid tier costs at
 * most one image a day. Old days' pictures are deleted when a new one is saved.
 */
@Singleton
class WireIllustrationRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PreferencesManager,
    comfyUi: ComfyUiIllustrator,
    gemini: GeminiIllustrator,
    device: PixelCollageIllustrator
) {
    private val chain = IllustrationChain(listOf(comfyUi, gemini, device)) { preferences.getInsightPolicy() }
    private val mutex = Mutex()
    private val folder get() = File(context.filesDir, "galactic_wire")

    /** Why the better tiers were passed over last time, for Settings. */
    @Volatile var lastSkipped: List<Pair<IllustrationTier, String>> = emptyList()
        private set

    /** The saved picture for today's edition, without drawing one. */
    fun cached(now: Long = System.currentTimeMillis()): WireIllustration? {
        val stamp = stampOf(now)
        val saved = preferences.getString(KEY)?.split("|")?.takeIf { it.size == 3 && it[0] == stamp } ?: return null
        val file = File(folder, saved[2]).takeIf { it.exists() && it.length() > 0 } ?: return null
        val tier = IllustrationTier.entries.firstOrNull { it.name == saved[1] } ?: return null
        return WireIllustration(file, tier, stamp)
    }

    suspend fun today(lead: GalaxyStory, force: Boolean = false, now: Long = System.currentTimeMillis()): WireIllustration =
        mutex.withLock {
            if (!force) cached(now)?.let { return@withLock it }
            val stamp = stampOf(now)
            val outcome = chain.illustrate(IllustrationRequest(scene(lead), seed = if (force) now else stamp.toLong()))
            lastSkipped = outcome.skipped
            withContext(Dispatchers.IO) {
                folder.mkdirs()
                // A new name per picture, so image caches never show yesterday's (or the replaced) one.
                val name = "${stamp}_$now.png"
                folder.listFiles()?.forEach { it.delete() }
                val temp = File(folder, "$name.tmp")
                temp.writeBytes(outcome.png)
                val file = File(folder, name)
                temp.renameTo(file)
                preferences.putString(KEY, "$stamp|${outcome.tier.name}|$name")
                WireIllustration(file, outcome.tier, stamp)
            }
        }

    private fun stampOf(now: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))

    companion object {
        private const val KEY = "galactic_wire_art"

        /** The lead story as a picture brief. The headline carries the subject; the summary adds place and mood. */
        fun scene(lead: GalaxyStory): String =
            "A news illustration for the story \"${lead.headline}\": ${lead.summary.take(240)}"
    }
}
