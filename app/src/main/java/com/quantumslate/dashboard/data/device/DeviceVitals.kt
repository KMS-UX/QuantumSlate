package com.quantumslate.dashboard.data.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.util.Locale

enum class NetworkKind(val label: String) { WIFI("Wi-Fi"), ETHERNET("Ethernet"), CELLULAR("Mobile data"), OTHER("Connected"), OFFLINE("Offline") }

/** The tablet's own condition: power, storage and connection. Read on the device; nothing is sent. */
data class DeviceVitals(
    val batteryPercent: Int?,
    val charging: Boolean,
    val batteryTempC: Float?,
    val storageFreeBytes: Long,
    val storageTotalBytes: Long,
    val network: NetworkKind,
    /** 0–4 bars, or null when the platform does not report strength for this connection. */
    val signalBars: Int?,
    /** The connection reaches the internet, not just the router. */
    val internetReachable: Boolean,
    val uptimeMs: Long
) {
    val storageUsedFraction: Float
        get() = if (storageTotalBytes <= 0) 0f else 1f - storageFreeBytes.toFloat() / storageTotalBytes

    companion object {
        /** No permissions: the battery broadcast is sticky, StatFs and connectivity state are open. */
        fun read(context: Context): DeviceVitals {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE

            val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()

            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            val kind = when {
                caps == null -> NetworkKind.OFFLINE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.ETHERNET
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
                else -> NetworkKind.OTHER
            }
            val strength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps?.signalStrength?.takeIf { it != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED }
            } else null

            return DeviceVitals(
                batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
                charging = plugged != 0,
                batteryTempC = tempTenths.takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
                storageFreeBytes = stat?.availableBytes ?: 0L,
                storageTotalBytes = stat?.totalBytes ?: 0L,
                network = kind,
                signalBars = strength?.let { signalBars(it) },
                internetReachable = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                uptimeMs = SystemClock.elapsedRealtime()
            )
        }

        /** RSSI in dBm to 0–4 bars, on the thresholds Android's own status bar uses for Wi-Fi. */
        fun signalBars(rssi: Int): Int = when {
            rssi >= -55 -> 4
            rssi >= -66 -> 3
            rssi >= -77 -> 2
            rssi >= -88 -> 1
            else -> 0
        }

        /** "41.2 GB", "812 MB". Decimal units, as storage is sold and as Android's Settings shows it. */
        fun formatBytes(bytes: Long): String {
            val gb = bytes / 1e9
            return if (gb >= 1) String.format(Locale.US, "%.1f GB", gb) else String.format(Locale.US, "%d MB", (bytes / 1e6).toLong())
        }

        /** "3 d 4 h", "5 h 12 m", "18 m". */
        fun formatUptime(ms: Long): String {
            val minutes = ms / 60_000
            val d = minutes / (60 * 24)
            val h = (minutes / 60) % 24
            val m = minutes % 60
            return when {
                d > 0 -> "$d d $h h"
                h > 0 -> "$h h $m m"
                else -> "$m m"
            }
        }
    }
}
