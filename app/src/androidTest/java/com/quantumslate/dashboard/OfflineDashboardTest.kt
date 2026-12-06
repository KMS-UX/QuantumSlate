package com.quantumslate.dashboard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A keyless install still shows a dashboard. Phase O.
 *
 * `OfflineGuaranteeTest` pins the chain invariants on the JVM; this is the end-to-end half,
 * which no unit test can reach: that the app actually *renders* on a device with nothing
 * configured, in every shipping mode, and that the prose it shows is labelled as having come
 * from the device.
 *
 * Scope, stated so nobody over-reads a pass: this clears every key, so the model tiers report
 * NOT_CONFIGURED and skip without touching the network. That is the state of a fresh install
 * and the common case. It is **not** airplane mode with keys saved, where the providers
 * instead report NO_NETWORK after a real attempt — an instrumented test cannot toggle the
 * radio, so that case stays a manual row in TESTING.md step 18.
 *
 * **This file has never been executed.** It was written and compiled on a machine with no
 * device attached; `connectedDebugAndroidTest` has not been run against it. Treat a first run
 * as part of the device pass, not as a regression if it needs adjusting.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class OfflineDashboardTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val modes = PreferencesManager.UiMode.shipping
    private fun modeDot(index: Int) = "${modes[index].displayName} dashboard"

    @Before
    fun clearEverythingConfigurable() {
        // The point of the suite: nothing is set up. A key left behind by a manual session
        // would make the model tiers reachable and quietly invalidate every assertion here.
        val prefs = PreferencesManager(InstrumentationRegistry.getInstrumentation().targetContext)
        prefs.saveOpenWeatherApiKey("")
        prefs.saveFlightApiKey("")
        prefs.saveSpotifyClientId("")
    }

    @Test
    fun everyShippingModeRendersWithNothingConfigured() {
        // The failure this guards against is a blank or crashed mode on a fresh install -
        // which is how the app behaved on its first device round, for different reasons.
        modes.indices.forEach { index ->
            composeRule.onNode(hasContentDescription(modeDot(index), substring = true)).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("${modeDot(index)}, selected").assertIsDisplayed()
        }
    }

    @Test
    fun theMorningEditionSaysItWasSetByTheOfflinePress() {
        // The newspaper's masthead line reads "set by <tier> press". With no keys the only
        // tier that can answer is the deterministic one, so this is the badge made visible.
        val expected = "set by ${InsightTier.DETERMINISTIC.badge.lowercase()} press"

        composeRule.onNode(hasContentDescription(modeDot(0), substring = true)).performClick()
        composeRule.waitForIdle()

        // The edition is composed asynchronously and cached in Room, so the first frame shows
        // "The presses are warming up…". Wait for the line rather than assert on that frame.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasText(expected, substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasText(expected, substring = true)).assertIsDisplayed()
    }

    @Test
    fun theSettingsScreenOpensWithNothingConfigured() {
        // Settings reads every source's status, and a keyless install is the state in which a
        // null key most easily becomes a crash. This is where the 2026-09-13 crash lived.
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Sources", substring = true)).assertIsDisplayed()
    }

    @Test
    fun theShippingSetIsWhatTheOfflinePassCovers() {
        // Keeps this suite honest: if a fourth mode is added, the loop above must grow with it
        // rather than silently covering three of four.
        assertThat(modes).hasSize(3)
    }
}
