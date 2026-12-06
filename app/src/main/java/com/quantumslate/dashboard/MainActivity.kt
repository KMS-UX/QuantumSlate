package com.quantumslate.dashboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.core.view.WindowCompat
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.ui.FullScreen
import com.quantumslate.dashboard.ui.navigation.QuantumSlateNavHost
import com.quantumslate.dashboard.ui.presence.DisplayPresenceHost
import com.quantumslate.dashboard.work.UpdateScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesManager: PreferencesManager

    @Inject
    lateinit var updateScheduler: UpdateScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        FullScreen.apply(this, preferencesManager.isFullScreen())

        // Bible §5: the user picks which mode the app opens in. Index into the shipping
        // list, so a retired mode stored by an older build resolves to the default.
        val startMode = PreferencesManager.UiMode.shipping
            .indexOf(preferencesManager.getDefaultUiMode())
            .coerceAtLeast(0)

        // Update mode had never been applied: nothing called the scheduler. Keep (not
        // replace) on launch so activity recreation does not restart the sync period.
        updateScheduler.ensureScheduled()

        setContent {
            DisplayPresenceHost(preferencesManager) {
                QuantumSlateApp(startMode = startMode)
            }
        }
    }

    // Android shows the bars again after a dialog, the shade or another app takes focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) FullScreen.apply(this, preferencesManager.isFullScreen())
    }
}

@Composable
fun QuantumSlateApp(startMode: Int = 0) {
    QuantumSlateNavHost(startMode = startMode)
}
