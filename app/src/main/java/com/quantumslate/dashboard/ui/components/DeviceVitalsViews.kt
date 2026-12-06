package com.quantumslate.dashboard.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.quantumslate.dashboard.data.device.DeviceVitals
import com.quantumslate.dashboard.data.device.NetworkKind
import com.quantumslate.dashboard.ui.lens.ReadingRow
import com.quantumslate.dashboard.ui.theme.QeAlertRed
import com.quantumslate.dashboard.ui.theme.QeAtomGold
import com.quantumslate.dashboard.ui.theme.QeElectricBlue
import com.quantumslate.dashboard.ui.theme.QeFg2
import com.quantumslate.dashboard.ui.theme.QeSuccessGreen
import com.quantumslate.dashboard.ui.theme.QeTeal
import kotlinx.coroutines.delay

/**
 * The device's vitals, kept current: battery changes arrive as broadcasts, the rest is re-read
 * every half minute. Cheap enough to leave running on an always-on dashboard.
 */
@Composable
fun rememberDeviceVitals(): DeviceVitals {
    val context = LocalContext.current
    var vitals by remember { mutableStateOf(DeviceVitals.read(context)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                vitals = DeviceVitals.read(c)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    // Paused below STARTED: a stopped dashboard does not need to re-read the battery, and
    // repeatOnLifecycle restarts the loop at the top on resume, so what comes back is current
    // rather than up to thirty seconds stale.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vitals = DeviceVitals.read(context)
                delay(30_000)
            }
        }
    }
    return vitals
}

private fun DeviceVitals.batteryPhrase(): String = batteryPercent?.let {
    "$it%" + if (charging) ", charging" else ""
} ?: "Unknown"

private fun DeviceVitals.networkPhrase(): String = when {
    network == NetworkKind.OFFLINE -> "Offline"
    !internetReachable -> "${network.label}, no internet"
    signalBars != null -> "${network.label}, ${listOf("very weak", "weak", "fair", "good", "strong")[signalBars]}"
    else -> network.label
}

/** Quantum Daily: a short notice in the paper's own register. */
@Composable
fun NewspaperDeviceReport(modifier: Modifier = Modifier) {
    val v = rememberDeviceVitals()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "The Household Report",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "The slate reports its battery at ${v.batteryPhrase()}, with " +
                "${DeviceVitals.formatBytes(v.storageFreeBytes)} of storage to spare. " +
                "Its wire service is ${v.networkPhrase().lowercase()}, and it has kept its post for " +
                "${DeviceVitals.formatUptime(v.uptimeMs)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
        )
    }
}

/** QuantumEffect: a HUD systems panel with meters. */
@Composable
fun QeSystemsPanel(modifier: Modifier = Modifier) {
    val v = rememberDeviceVitals()
    QePanel(title = "Systems", accent = QeElectricBlue, modifier = modifier.fillMaxWidth()) {
        v.batteryPercent?.let { level ->
            QeStatBar(
                label = if (v.charging) "Power · charging" else "Power",
                value = level.toFloat(),
                max = 100f,
                to = when {
                    level <= 15 -> QeAlertRed
                    level <= 35 -> QeAtomGold
                    else -> QeSuccessGreen
                }
            )
        }
        QeStatBar(
            label = "Storage · ${DeviceVitals.formatBytes(v.storageFreeBytes)} free",
            value = v.storageUsedFraction * 100f,
            max = 100f,
            to = if (v.storageUsedFraction > 0.9f) QeAlertRed else QeTeal,
            showValue = false
        )
        QeStatBar(
            label = "Link · ${v.networkPhrase()}",
            value = (v.signalBars ?: if (v.internetReachable) 4 else 0).toFloat(),
            max = 4f,
            to = if (v.internetReachable) QeElectricBlue else QeAlertRed,
            showValue = false
        )
        Text(
            text = buildString {
                append("UPTIME ${DeviceVitals.formatUptime(v.uptimeMs).uppercase()}")
                v.batteryTempC?.let { append("  ·  CORE ${"%.0f".format(it)}°C") }
            },
            style = MaterialTheme.typography.labelSmall,
            color = QeFg2
        )
    }
}

/** Cosmic: the observatory's instrument status, as plain readings. */
@Composable
fun CosmicInstrumentStatus(modifier: Modifier = Modifier) {
    val v = rememberDeviceVitals()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "INSTRUMENT STATUS",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ReadingRow("Power", v.batteryPhrase())
        ReadingRow("Storage free", DeviceVitals.formatBytes(v.storageFreeBytes))
        ReadingRow("Uplink", v.networkPhrase())
        v.batteryTempC?.let { ReadingRow("Instrument temperature", "%.0f °C".format(it)) }
        ReadingRow("Time on watch", DeviceVitals.formatUptime(v.uptimeMs))
    }
}
