package com.quantumslate.dashboard.ui.presence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.domain.display.isDimmed
import com.quantumslate.dashboard.ui.FullScreen.findActivity
import kotlinx.coroutines.delay
import java.util.Calendar

/** Reads the charging state from the sticky battery broadcast; no permission needed. */
fun isCharging(context: Context): Boolean {
    val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
}

/**
 * Wraps the whole app: keeps the screen awake per the user's choice and dims it at night.
 *
 * Settings are re-read every half minute rather than observed, so a change made in Settings
 * takes effect within moments without plumbing a flow through every screen.
 */
@Composable
fun DisplayPresenceHost(preferences: PreferencesManager, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current

    var charging by remember { mutableStateOf(isCharging(context)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                charging = intent.action == Intent.ACTION_POWER_CONNECTED || isCharging(c)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            },
            // System broadcasts still arrive; nothing outside the system can poke this receiver.
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            tick = System.currentTimeMillis()
        }
    }

    val idleTracker = remember { IdleTracker() }
    var wokenUntil by remember { mutableLongStateOf(0L) }
    val keepOn = preferences.getKeepScreenOn().shouldKeepOn(charging)
    val minuteOfDay = Calendar.getInstance().apply { timeInMillis = tick }
        .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
    val dimmed = isDimmed(preferences.isNightDimEnabled(), preferences.getNightWindow(), minuteOfDay, tick, wokenUntil)

    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    // Window brightness goes lower than a scrim alone could, and only affects this app.
    DisposableEffect(dimmed) {
        val window = context.findActivity()?.window
        window?.attributes = window?.attributes?.apply {
            screenBrightness = if (dimmed) NIGHT_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        onDispose {
            window?.attributes = window?.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    Box(Modifier.fillMaxSize().trackInteractions(idleTracker)) {
        CompositionLocalProvider(LocalIdleTracker provides idleTracker) {
            content()
        }
        if (dimmed) {
            // The first touch only wakes the screen, so it never presses a button unseen.
            val wake = Modifier.pointerInput(Unit) {
                detectTapGestures {
                    wokenUntil = System.currentTimeMillis() + WAKE_MS
                    tick = System.currentTimeMillis()
                }
            }
            if (preferences.isNightFace()) {
                NightFace(modifier = wake)
            } else {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = NIGHT_SCRIM_ALPHA)).then(wake))
            }
        }
    }
}

private const val NIGHT_BRIGHTNESS = 0.02f
private const val NIGHT_SCRIM_ALPHA = 0.45f
private const val WAKE_MS = 2 * 60_000L
