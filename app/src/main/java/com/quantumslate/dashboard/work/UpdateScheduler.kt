package com.quantumslate.dashboard.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registers background updates for the chosen update mode (Bible §4).
 *
 * Until 2026-09-13 nothing called this class: the Update-frequency setting was saved and
 * never applied, so neither background sync nor the real-time service had ever run. It is
 * now invoked from [com.quantumslate.dashboard.MainActivity] on launch and from Settings
 * whenever the mode or the daily time changes.
 *
 * Every mode is periodic work under one unique name. The earlier "daily" mode was a one-shot
 * request with an initial delay, which would have synced exactly once and never again.
 */
@Singleton
class UpdateScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesManager: PreferencesManager
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    /**
     * Makes sure the current mode's schedule exists, without disturbing one already running.
     *
     * Called on every launch. Replacing periodic work restarts its period, and periodic work
     * with no initial delay runs immediately — so replacing on launch would trigger a full
     * sync every time the activity was recreated.
     */
    fun ensureScheduled() = apply(preferencesManager.getUpdateMode(), replace = false)

    /** Applies a just-changed mode or daily time, replacing whatever was scheduled. */
    fun reschedule() = apply(preferencesManager.getUpdateMode(), replace = true)

    private fun apply(mode: PreferencesManager.UpdateMode, replace: Boolean) {
        // WorkManager cannot run more often than every 15 minutes, so real-time needs the
        // foreground service; every other mode must make sure that service is stopped.
        if (mode == PreferencesManager.UpdateMode.REAL_TIME) {
            RealtimeSyncService.startIfAllowed(context)
        } else {
            RealtimeSyncService.stop(context)
        }

        val request = when (mode) {
            PreferencesManager.UpdateMode.DAILY -> dailyRequest()
            PreferencesManager.UpdateMode.AMBIENT -> periodic(AMBIENT_INTERVAL_MINUTES)
            // The service does the minute-level work; this is only a safety net in case the
            // service is stopped by the system.
            PreferencesManager.UpdateMode.REAL_TIME -> periodic(MIN_PERIODIC_MINUTES)
        }

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
            else ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun dailyRequest(): PeriodicWorkRequest {
        val (hour, minute) = parseDailyTime(preferencesManager.getAutoUpdateTime())
        return PeriodicWorkRequestBuilder<DashboardUpdateWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(
                millisUntil(hour, minute, System.currentTimeMillis()),
                TimeUnit.MILLISECONDS
            )
            .addTag(UPDATE_WORK_TAG)
            .build()
    }

    private fun periodic(minutes: Long): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<DashboardUpdateWorker>(minutes, TimeUnit.MINUTES)
            .addTag(UPDATE_WORK_TAG)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

    /** Triggers an immediate one-off refresh. */
    fun triggerManualRefresh() {
        workManager.enqueue(
            OneTimeWorkRequestBuilder<DashboardUpdateWorker>()
                .addTag("manual_refresh")
                .build()
        )
    }

    fun cancelUpdates() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        workManager.cancelAllWorkByTag(UPDATE_WORK_TAG)
        RealtimeSyncService.stop(context)
    }

    companion object {
        private const val UPDATE_WORK_TAG = "dashboard_update"
        private const val UNIQUE_WORK_NAME = "quantumslate_dashboard_sync"

        private const val AMBIENT_INTERVAL_MINUTES = 30L

        /** WorkManager's floor for periodic work; shorter intervals are silently raised. */
        private const val MIN_PERIODIC_MINUTES = 15L

        const val DEFAULT_DAILY_TIME = "08:00"

        /**
         * Parses a stored "HH:mm" time, falling back to [DEFAULT_DAILY_TIME].
         *
         * The previous parser was `split(":").map { it.toInt() }` destructured into two
         * values, which crashed on `"8"` (one part) or `"8am"` (not a number). Settings now
         * uses a time picker, but a value written by an older build must still not crash.
         */
        fun parseDailyTime(raw: String?): Pair<Int, Int> {
            val parts = raw?.trim()?.split(":")
            val hour = parts?.getOrNull(0)?.toIntOrNull()
            val minute = parts?.getOrNull(1)?.toIntOrNull()
            return if (parts?.size == 2 && hour in 0..23 && minute in 0..59) {
                hour!! to minute!!
            } else {
                8 to 0
            }
        }

        /** Formats hour and minute the way [parseDailyTime] reads them back. */
        fun formatDailyTime(hour: Int, minute: Int): String = "%02d:%02d".format(hour, minute)

        /** Milliseconds from [now] until the next occurrence of hour:minute. */
        fun millisUntil(hour: Int, minute: Int, now: Long): Long {
            val target = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (target.timeInMillis <= now) target.add(Calendar.DAY_OF_YEAR, 1)
            return target.timeInMillis - now
        }
    }
}
