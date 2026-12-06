package com.quantumslate.dashboard.data.media

import android.graphics.Bitmap

/**
 * Whatever is playing on this device right now, from any app — a music player, a podcast app,
 * an internet radio station, or Spotify acting as a Connect remote for another speaker.
 *
 * Read from Android's media sessions rather than from any one service's web API, so it needs
 * no account, no key and no network, and it covers radio apps the Spotify widget never could.
 */
data class NowPlaying(
    val title: String,
    /** Blank when the source does not say — common for live radio. */
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val isPlaying: Boolean,
    /** Position at [positionUpdatedAt], in `SystemClock.elapsedRealtime()` terms. */
    val positionMs: Long,
    val positionUpdatedAt: Long,
    val playbackSpeed: Float,
    /** Zero or less for a live stream, which has no end to measure progress against. */
    val durationMs: Long,
    val sourcePackage: String,
    val sourceLabel: String,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean
) {
    val isLive: Boolean get() = durationMs <= 0L

    /**
     * The position now. A session reports where it was at one instant and how fast it is moving;
     * it does not publish every second, so the widget extrapolates rather than asking.
     */
    fun positionAt(elapsedRealtime: Long): Long {
        if (!isPlaying || positionUpdatedAt <= 0L) return positionMs.coerceAtLeast(0L)
        val moved = ((elapsedRealtime - positionUpdatedAt) * playbackSpeed).toLong()
        val position = (positionMs + moved).coerceAtLeast(0L)
        return if (isLive) position else position.coerceAtMost(durationMs)
    }
}

/** A session's playback state, reduced to what choosing between sessions needs. */
enum class SessionState { PLAYING, BUFFERING, PAUSED, STOPPED }

data class SessionCandidate(
    val state: SessionState,
    val hasMetadata: Boolean,
    /** When the session last reported its position; the most recent activity wins ties. */
    val lastUpdated: Long
)

object NowPlayingSelector {

    /**
     * Picks the session worth showing, or null when nothing is.
     *
     * Several apps can hold sessions at once — a paused podcast from this morning alongside the
     * radio playing now. Something actually playing always wins; a paused session is shown only
     * when nothing plays, so the user can resume it. Stopped sessions are leftovers and a
     * session with no metadata has nothing to display.
     */
    fun choose(candidates: List<SessionCandidate>): Int? {
        fun best(vararg states: SessionState): Int? = candidates.withIndex()
            .filter { it.value.hasMetadata && it.value.state in states }
            .maxByOrNull { it.value.lastUpdated }
            ?.index

        return best(SessionState.PLAYING, SessionState.BUFFERING) ?: best(SessionState.PAUSED)
    }
}

object NowPlayingText {

    /**
     * Resolves a title and artist from what a session provides.
     *
     * Music players fill title and artist properly. Radio apps often do not: the station goes
     * in one field and "Artist - Song" arrives as a single title string, or only the display
     * fields are set. This keeps whatever the app provided and splits the combined form only
     * when no artist was given, so it never overrides real metadata.
     */
    fun resolve(title: String?, artist: String?, displayTitle: String?, displaySubtitle: String?): Pair<String, String> {
        val t = title?.trim().orEmpty().ifEmpty { displayTitle?.trim().orEmpty() }
        val a = artist?.trim().orEmpty().ifEmpty { displaySubtitle?.trim().orEmpty() }
        if (a.isEmpty()) {
            val parts = t.split(" - ", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                return parts[1].trim() to parts[0].trim()
            }
        }
        return t to a
    }
}
