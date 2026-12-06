package com.quantumslate.dashboard

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.media.MediaNotificationListener
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Now Playing end to end: a real media session, published the way a music or radio app
 * publishes one, must reach the dashboard, and its controls must reach the session.
 *
 * The pure choice of session is unit-tested; this covers what a unit test cannot — the
 * notification-listener gate, the session callbacks, and the wiring into the UI.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NowPlayingSessionTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    /**
     * What the user does in Settings: turn on Notification access. Runs before the activity
     * launches and waits for the command to finish — installing the test APK clears the grant,
     * and an unfinished grant would race the dashboard's first read of the sessions.
     */
    @get:Rule(order = 1)
    val grantAccess = object : ExternalResource() {
        override fun before() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            val listener = ComponentName(context, MediaNotificationListener::class.java).flattenToString()
            instrumentation.uiAutomation.executeShellCommand("cmd notification allow_listener $listener")
                .use { pfd -> java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() } }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var session: MediaSession
    private val paused = CountDownLatch(1)

    @Before
    fun publishSession() {
        instrumentation.runOnMainSync {
            session = MediaSession(context, "NowPlayingSessionTest").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPause() {
                        paused.countDown()
                    }
                })
                setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, "Test Tone")
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, "Instrumented Orchestra")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000)
                        .build()
                )
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PAUSE)
                        .setState(PlaybackState.STATE_PLAYING, 30_000, 1f, SystemClock.elapsedRealtime())
                        .build()
                )
                isActive = true
            }
        }
    }

    @After
    fun releaseSession() {
        instrumentation.runOnMainSync { session.release() }
    }

    /** Now Playing lives on each theme's third page ("Read & Listen") since 2026-09-14. */
    private fun openListenPage() {
        composeRule.onNode(hasContentDescription("Page 3 of 3", substring = true)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun aPlayingSessionAppearsOnTheDashboardAndPauseReachesIt() {
        openListenPage()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText("Test Tone", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText("Test Tone", substring = true)).onFirst().performScrollTo()

        composeRule.onAllNodesWithContentDescription("Pause").onFirst().performScrollTo().performClick()

        assertThat(paused.await(5, TimeUnit.SECONDS)).isTrue()
    }

    @Test
    fun theArtistAndAPauseControlShowWhilePlaying() {
        openListenPage()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText("Instrumented Orchestra", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        // Pause is only offered when something is playing.
        assertThat(
            composeRule.onAllNodes(hasContentDescription("Pause")).fetchSemanticsNodes()
        ).isNotEmpty()
    }
}
