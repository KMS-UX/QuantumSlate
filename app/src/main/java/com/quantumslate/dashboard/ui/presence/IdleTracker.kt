package com.quantumslate.dashboard.ui.presence

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * When someone last touched the dashboard. Page rotation and the time-of-day theme both wait for
 * a quiet spell, so neither changes the screen under a person using it.
 */
@Stable
class IdleTracker(now: Long = System.currentTimeMillis()) {
    var lastInteraction by mutableLongStateOf(now)
        private set

    /** True while something modal is open (the news reader), so nothing changes behind it. */
    var isBlocked by mutableStateOf(false)

    fun touch() {
        lastInteraction = System.currentTimeMillis()
    }

    fun idleMs(now: Long = System.currentTimeMillis()): Long = now - lastInteraction
}

val LocalIdleTracker = staticCompositionLocalOf { IdleTracker() }

/**
 * Observes every touch in the initial pass without consuming it, so children still receive
 * their taps and scrolls exactly as before.
 */
fun Modifier.trackInteractions(tracker: IdleTracker): Modifier = pointerInput(tracker) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            tracker.touch()
        }
    }
}
