package com.quantumslate.dashboard

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Substitutes [HiltTestApplication] for the real application during instrumented tests.
 *
 * Without this, Hilt has no test component and every `@HiltAndroidTest` fails at startup.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        cl: ClassLoader?,
        className: String?,
        context: Context?
    ): Application = super.newApplication(cl, HiltTestApplication::class.java.name, context)

    /**
     * The manifest removes WorkManager's auto-initializer because the real application supplies
     * a configuration. The test application does not, and MainActivity schedules work on launch,
     * so initialise a plain WorkManager here or every activity test crashes at startup.
     */
    override fun callApplicationOnCreate(app: Application) {
        // Tests assert on what is on screen, so nothing may change it on a timer: the theme
        // would otherwise follow the emulator's clock, pages would rotate mid-test, and a run
        // after 22:00 would find the night face covering the dashboard.
        app.getSharedPreferences("quantumslate_regular_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("auto_mode", false)
            .putBoolean("page_rotation", false)
            .putBoolean("night_dim", false)
            // The tests start from the default theme, whatever a manual session left behind.
            .remove("default_ui_mode")
            .commit()
        super.callApplicationOnCreate(app)
        runCatching { WorkManager.initialize(app, Configuration.Builder().build()) }
    }
}
