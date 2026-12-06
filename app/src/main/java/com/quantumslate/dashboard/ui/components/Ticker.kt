package com.quantumslate.dashboard.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * The clock the display reads from.
 *
 * Two things were wrong with the `while (true) { delay(periodMs) }` ticker this replaces, and
 * both of them are specific to a dashboard that is left running rather than opened and closed.
 *
 * **It never stopped.** A `LaunchedEffect` or `produceState` lives as long as the composable is
 * in composition, which is not the same as being on screen: an Activity that is stopped keeps
 * its composition, so the tablet went on waking up to retick a clock nobody could see. On a
 * device that is docked permanently that is the normal state, not the exception.
 *
 * **It drifted.** `delay(1000)` from an arbitrary start means the displayed second changes at an
 * arbitrary offset into each real second, so a clock could show 10:59 for a moment after 11:00
 * had arrived. Waiting to the next boundary instead of a fixed period costs nothing and makes
 * the minute turn over when it actually turns over.
 */
object Ticker {

    /**
     * Milliseconds from [now] to the next whole multiple of [periodMs] since the epoch.
     *
     * Never returns 0: landing exactly on a boundary waits a full period rather than firing
     * twice for the same instant.
     */
    fun millisUntilNextTick(now: Long, periodMs: Long): Long {
        require(periodMs > 0) { "periodMs must be positive, was $periodMs" }

        val sinceBoundary = Math.floorMod(now, periodMs)
        return periodMs - sinceBoundary
    }
}

/**
 * The current time, advancing on each [periodMs] boundary, and only while on screen.
 *
 * Pauses below [Lifecycle.State.STARTED] and resumes with a fresh reading, so what appears when
 * the display comes back is the time now rather than the time it stopped at.
 *
 * Safe inside the screen saver: `DashboardDreamService` is its own `LifecycleOwner` and moves
 * itself to RESUMED in `onDreamingStarted`, so a dreaming clock is a started clock.
 */
@Composable
fun rememberNow(periodMs: Long = 30_000): Long {
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lifecycleOwner, periodMs) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(Ticker.millisUntilNextTick(System.currentTimeMillis(), periodMs))
            }
        }
    }

    return now
}
