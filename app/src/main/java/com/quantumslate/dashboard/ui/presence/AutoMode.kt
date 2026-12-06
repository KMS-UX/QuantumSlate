package com.quantumslate.dashboard.ui.presence

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.data.repository.DaySchedule
import com.quantumslate.dashboard.domain.display.DaySlot
import com.quantumslate.dashboard.domain.display.ModeSchedule
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay

/** Reached from composables in both the app and the screen saver, where no ViewModel exists. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DisplayEntryPoint {
    fun preferences(): PreferencesManager
    fun daySchedule(): DaySchedule
    fun editions(): com.quantumslate.dashboard.data.brief.EditionRepository
    fun photoLibrary(): com.quantumslate.dashboard.data.photos.PhotoLibrary
    fun galaxyNews(): com.quantumslate.dashboard.data.galaxy.GalaxyNewsRepository
    fun wireIllustrations(): com.quantumslate.dashboard.data.illustration.WireIllustrationRepository
}

fun displayEntryPoint(context: Context): DisplayEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, DisplayEntryPoint::class.java)

/** Quantum Daily with the morning paper, QuantumEffect through the working afternoon, Cosmic after dark. */
fun modeFor(slot: DaySlot): UiMode = when (slot) {
    DaySlot.MORNING -> UiMode.QUANTUM_DAILY
    DaySlot.AFTERNOON -> UiMode.QUANTUM_EFFECT
    DaySlot.NIGHT -> UiMode.COSMIC
}

/** Remembers which slot the user has already answered, so a manual choice holds until the next one. */
@Stable
class AutoModeController {
    internal var acknowledged: DaySlot? = null
    internal var current: DaySlot? = null

    /** Call when the user picks a theme themselves. */
    fun onManualChange() {
        acknowledged = current
    }
}

/** Saveable, so rotating the tablet does not count as a fresh start and override a manual choice. */
@Composable
fun rememberAutoModeController(): AutoModeController = rememberSaveable(
    saver = Saver(
        save = { it.acknowledged?.ordinal ?: -1 },
        restore = { saved -> AutoModeController().apply { acknowledged = DaySlot.entries.getOrNull(saved) } }
    )
) { AutoModeController() }

/**
 * Switches the theme at sunrise, noon and sunset when "theme by time of day" is on.
 *
 * On first run it applies the current slot straight away, so the app opens in the theme that
 * fits the hour. Afterwards it waits for the user to be idle, and never switches while the
 * news reader is open.
 */
@Composable
fun AutoModeEffect(
    controller: AutoModeController,
    modes: List<UiMode>,
    currentMode: Int,
    onAutoChange: (Int) -> Unit
) {
    val context = LocalContext.current
    val tracker = LocalIdleTracker.current
    val latestMode by rememberUpdatedState(currentMode)
    val change by rememberUpdatedState(onAutoChange)

    LaunchedEffect(controller) {
        val entry = displayEntryPoint(context)
        var today: DaySchedule.Today? = null
        var fetchedAt = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (today == null || now - fetchedAt > SCHEDULE_REFRESH_MS) {
                today = runCatching { entry.daySchedule().today(now) }.getOrNull()
                fetchedAt = now
            }
            val t = today
            val enabled = entry.preferences().isAutoMode()
            if (t != null) {
                val slot = ModeSchedule.slotAt(DaySchedule.minuteOfDay(now), t.sunriseMinute, t.sunsetMinute)
                controller.current = slot
                val target = modes.indexOf(modeFor(slot))
                val firstRun = controller.acknowledged == null
                if (enabled && target >= 0 && firstRun) {
                    if (target != latestMode) change(target)
                    controller.acknowledged = slot
                } else if (target >= 0 && ModeSchedule.shouldSwitch(enabled, slot, controller.acknowledged, tracker.idleMs(now), tracker.isBlocked)) {
                    if (target != latestMode) change(target)
                    controller.acknowledged = slot
                } else if (firstRun) {
                    controller.acknowledged = slot
                }
            }
            delay(CHECK_INTERVAL_MS)
        }
    }
}

private const val CHECK_INTERVAL_MS = 30_000L
private const val SCHEDULE_REFRESH_MS = 30 * 60_000L
