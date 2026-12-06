package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.media.NowPlaying
import com.quantumslate.dashboard.data.media.NowPlayingSelector
import com.quantumslate.dashboard.data.media.NowPlayingText
import com.quantumslate.dashboard.data.media.SessionCandidate
import com.quantumslate.dashboard.data.media.SessionState
import org.junit.Test

/**
 * Now Playing replaced the Spotify widget on 2026-09-13 and reads any app's media session.
 * Several apps hold sessions at once, and radio apps fill metadata loosely, so the choice of
 * session and the reading of its text are pinned here.
 */
class NowPlayingTest {

    private fun candidate(state: SessionState, lastUpdated: Long = 0L, hasMetadata: Boolean = true) =
        SessionCandidate(state, hasMetadata, lastUpdated)

    // ---- Choosing a session ----

    @Test
    fun `something playing beats a more recently paused session`() {
        val chosen = NowPlayingSelector.choose(
            listOf(candidate(SessionState.PAUSED, lastUpdated = 900), candidate(SessionState.PLAYING, lastUpdated = 100))
        )
        assertThat(chosen).isEqualTo(1)
    }

    @Test
    fun `a paused session is shown when nothing plays, so it can be resumed`() {
        val chosen = NowPlayingSelector.choose(
            listOf(candidate(SessionState.STOPPED), candidate(SessionState.PAUSED))
        )
        assertThat(chosen).isEqualTo(1)
    }

    @Test
    fun `the most recently active of two playing sessions wins`() {
        val chosen = NowPlayingSelector.choose(
            listOf(candidate(SessionState.PLAYING, lastUpdated = 100), candidate(SessionState.PLAYING, lastUpdated = 500))
        )
        assertThat(chosen).isEqualTo(1)
    }

    @Test
    fun `buffering radio counts as playing`() {
        val chosen = NowPlayingSelector.choose(
            listOf(candidate(SessionState.PAUSED, lastUpdated = 900), candidate(SessionState.BUFFERING))
        )
        assertThat(chosen).isEqualTo(1)
    }

    @Test
    fun `stopped sessions and sessions without metadata show nothing`() {
        assertThat(
            NowPlayingSelector.choose(
                listOf(candidate(SessionState.STOPPED), candidate(SessionState.PLAYING, hasMetadata = false))
            )
        ).isNull()
        assertThat(NowPlayingSelector.choose(emptyList())).isNull()
    }

    // ---- Reading titles ----

    @Test
    fun `proper music metadata is used as given`() {
        assertThat(NowPlayingText.resolve("Blue in Green", "Miles Davis", null, null))
            .isEqualTo("Blue in Green" to "Miles Davis")
    }

    @Test
    fun `radio's combined artist - title string is split when no artist is given`() {
        assertThat(NowPlayingText.resolve("Nina Simone - Feeling Good", null, null, null))
            .isEqualTo("Feeling Good" to "Nina Simone")
    }

    @Test
    fun `a hyphenated title is not split when the artist is known`() {
        assertThat(NowPlayingText.resolve("Hand in Glove - Remastered", "The Smiths", null, null))
            .isEqualTo("Hand in Glove - Remastered" to "The Smiths")
    }

    @Test
    fun `display fields fill in for apps that set only those`() {
        assertThat(NowPlayingText.resolve(null, "", "BBC Radio 3", "Live"))
            .isEqualTo("BBC Radio 3" to "Live")
    }

    // ---- Position ----

    private fun track(isPlaying: Boolean, durationMs: Long) = NowPlaying(
        title = "t", artist = "a", album = "", art = null, isPlaying = isPlaying,
        positionMs = 10_000, positionUpdatedAt = 1_000, playbackSpeed = 1f, durationMs = durationMs,
        sourcePackage = "p", sourceLabel = "App", canSkipNext = true, canSkipPrevious = true
    )

    @Test
    fun `position advances while playing and holds while paused`() {
        assertThat(track(isPlaying = true, durationMs = 60_000).positionAt(6_000)).isEqualTo(15_000)
        assertThat(track(isPlaying = false, durationMs = 60_000).positionAt(6_000)).isEqualTo(10_000)
    }

    @Test
    fun `position never runs past the end, but a live stream has no end`() {
        assertThat(track(isPlaying = true, durationMs = 12_000).positionAt(100_000)).isEqualTo(12_000)
        val live = track(isPlaying = true, durationMs = 0)
        assertThat(live.isLive).isTrue()
        assertThat(live.positionAt(100_000)).isEqualTo(109_000)
    }
}
