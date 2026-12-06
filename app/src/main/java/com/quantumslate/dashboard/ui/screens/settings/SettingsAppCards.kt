package com.quantumslate.dashboard.ui.screens.settings

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.BuildConfig
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.domain.display.KeepScreenOn
import com.quantumslate.dashboard.domain.display.NightWindow
import com.quantumslate.dashboard.domain.display.PageRotation

/**
 * The app's own settings rather than any source's: appearance, display and night behaviour,
 * background updates, and the about card.
 *
 * Split out of SettingsScreen on 2026-12-06.
 */
@Composable
internal fun AppearanceCard(
    state: SettingsUiState,
    onStartMode: (UiMode) -> Unit,
    onAnimations: (Boolean) -> Unit
) {
    SettingsCard(title = "Appearance") {
        FieldLabel("Open the app in")
        UiMode.shipping.forEach { mode ->
            ChoiceRow(
                selected = state.defaultUiMode == mode,
                title = mode.displayName,
                subtitle = null,
                onClick = { onStartMode(mode) }
            )
        }
        SwitchRow(
            label = "Mascot animations",
            subtitle = "Quantum Boy only moves when his mood changes either way.",
            checked = state.mascotAnimationsEnabled,
            onChange = onAnimations
        )
    }
}

/** How the tablet behaves as a screen that is always there: bars, sleep, and night. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DisplayCard(
    state: SettingsUiState,
    onFullScreen: (Boolean) -> Unit,
    onKeepScreenOn: (KeepScreenOn) -> Unit,
    onPageRotation: (Boolean) -> Unit,
    onPageRotationMinutes: (Int) -> Unit,
    onAutoMode: (Boolean) -> Unit,
    onNightDim: (Boolean) -> Unit,
    onNightFace: (Boolean) -> Unit,
    onNightWindow: (NightWindow) -> Unit
) {
    val context = LocalContext.current
    // Which end of the night window is being edited, if any.
    var editing by remember { mutableStateOf<Boolean?>(null) }
    SettingsCard(title = "Display") {
        SwitchRow(
            label = "Full screen",
            subtitle = "Hides the status bar and navigation buttons. Swipe in from an edge to show them briefly.",
            checked = state.fullScreen,
            onChange = onFullScreen
        )
        FieldLabel("Keep the screen on")
        KeepScreenOn.entries.forEach { mode ->
            ChoiceRow(
                selected = state.keepScreenOn == mode,
                title = mode.label,
                subtitle = mode.detail,
                onClick = { onKeepScreenOn(mode) }
            )
        }
        SwitchRow(
            label = "Cycle pages",
            subtitle = "Each theme has three pages. When nobody touches the screen, they take turns, so no layout sits still for hours (burn-in protection).",
            checked = state.pageRotation,
            onChange = onPageRotation
        )
        if (state.pageRotation) {
            FieldLabel("Change page every")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PageRotation.INTERVAL_CHOICES_MINUTES.forEach { minutes ->
                    val selected = state.pageRotationMinutes == minutes
                    TextButton(onClick = { onPageRotationMinutes(minutes) }) {
                        Text(
                            text = "$minutes min",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        SwitchRow(
            label = "Theme by time of day",
            subtitle = "Switches at sunrise, noon and sunset, only while the screen is idle. Swiping to another theme keeps your choice until the next change.",
            checked = state.autoMode,
            onChange = onAutoMode
        )
        if (state.autoMode) state.autoModeSchedule?.let { Hint(it) }
        ValueRow(
            label = "Screen saver",
            value = "Set up",
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )
        Hint("Choose QuantumSlate as the screen saver and set it to start while charging or docked, so the dashboard appears on its own.")
        SwitchRow(
            label = "Night dim",
            subtitle = "Dims the dashboard during the hours below. Tap to brighten it for two minutes.",
            checked = state.nightDim,
            onChange = onNightDim
        )
        if (state.nightDim) {
            SwitchRow(
                label = "Night face",
                subtitle = "Instead of a dimmed dashboard, show only a dim clock and your next alarm on black.",
                checked = state.nightFace,
                onChange = onNightFace
            )
            ValueRow(label = "Night starts", value = NightWindow.format(state.nightWindow.startMinute), onClick = { editing = true })
            ValueRow(label = "Night ends", value = NightWindow.format(state.nightWindow.endMinute), onClick = { editing = false })
        }
    }
    editing?.let { isStart ->
        val current = if (isStart) state.nightWindow.startMinute else state.nightWindow.endMinute
        val picker = rememberTimePickerState(initialHour = current / 60, initialMinute = current % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (isStart) "Night starts" else "Night ends") },
            text = { TimePicker(state = picker) },
            confirmButton = {
                TextButton(onClick = {
                    val minute = picker.hour * 60 + picker.minute
                    onNightWindow(
                        if (isStart) state.nightWindow.copy(startMinute = minute)
                        else state.nightWindow.copy(endMinute = minute)
                    )
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdatesCard(
    state: SettingsUiState,
    onMode: (PreferencesManager.UpdateMode) -> Unit,
    onTime: (Int, Int) -> Unit
) {
    var pickingTime by remember { mutableStateOf(false) }
    SettingsCard(title = "Updates") {
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.DAILY,
            title = "Once a day",
            subtitle = "At the time below. Lowest battery use.",
            onClick = { onMode(PreferencesManager.UpdateMode.DAILY) }
        )
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.AMBIENT,
            title = "Every 30 minutes",
            subtitle = "Moderate battery use.",
            onClick = { onMode(PreferencesManager.UpdateMode.AMBIENT) }
        )
        ChoiceRow(
            selected = state.updateMode == PreferencesManager.UpdateMode.REAL_TIME,
            title = "Every minute",
            subtitle = "Shows a permanent notification and uses noticeably more battery. " +
                "Flights still follow their own schedule to protect your quota.",
            onClick = { onMode(PreferencesManager.UpdateMode.REAL_TIME) }
        )
        if (state.updateMode == PreferencesManager.UpdateMode.DAILY) {
            ValueRow(
                label = "Daily update time",
                value = "%02d:%02d".format(state.dailyHour, state.dailyMinute),
                onClick = { pickingTime = true }
            )
        }
    }
    if (pickingTime) {
        val picker = rememberTimePickerState(
            initialHour = state.dailyHour,
            initialMinute = state.dailyMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("Daily update time") },
            text = { TimePicker(state = picker) },
            confirmButton = {
                TextButton(onClick = {
                    onTime(picker.hour, picker.minute)
                    pickingTime = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun AboutCard(
    state: SettingsUiState,
    onClearCache: () -> Unit,
    onResetKeys: () -> Unit
) {
    var confirm by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmText by remember { mutableStateOf("") }

    SettingsCard(title = "About") {
        ValueRow(label = "Version", value = BuildConfig.VERSION_NAME, onClick = null)
        state.flightRequestsRemaining?.let {
            ValueRow(label = "Flight requests left", value = "$it this month", onClick = null)
        }
        Spacer(Modifier.width(8.dp))
        AccentButton(text = "Clear cached data", onClick = {
            confirmText = "Delete cached weather, news, events and flights? They will be fetched again."
            confirm = onClearCache
        })
        AccentButton(text = "Remove all keys", destructive = true, onClick = {
            confirmText = "Remove every API key? You will need to enter them again."
            confirm = onResetKeys
        })
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(confirmText) },
            confirmButton = {
                TextButton(onClick = { action(); confirm = null }) {
                    Text("Confirm", color = destructiveColor())
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
}
