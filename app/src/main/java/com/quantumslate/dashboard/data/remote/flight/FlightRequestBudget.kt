package com.quantumslate.dashboard.data.remote.flight

import android.content.Context
import android.content.SharedPreferences
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks flight API requests against the provider's monthly allowance.
 *
 * With a 100-request free tier, an unnoticed polling loop can burn a month's quota in an
 * afternoon and leave the widget dead until the next billing cycle. Counting locally lets the
 * app stop *before* the provider does, and lets the UI show the user what is left.
 *
 * The counter resets on calendar-month change. That may not align exactly with the provider's
 * own billing window, so a small reserve is kept rather than spending to the last request.
 */
@Singleton
class FlightRequestBudget @Inject constructor(
    @ApplicationContext context: Context,
    private val preferences: PreferencesManager
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("flight_request_budget", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_COUNT = "count"
        private const val KEY_PERIOD = "period"
        private const val KEY_LOG = "request_log"
        // SharedPreferences is stored as XML, so the separator must be a legal XML character.
        private const val LOG_SEPARATOR = "|"
        private const val LOG_SIZE = 10
        private const val RETRY_PREFIX = "retry_after_"

        /**
         * Requests held back from the published limit, to absorb drift between our
         * calendar-month reset and the provider's billing period.
         */
        private const val RESERVE = 5
    }

    /**
     * Counts are kept per provider (2026-09-14, with AeroDataBox): each has its own monthly
     * allowance, so switching must neither carry one's usage into the other nor reset it.
     * aviationstack keeps the original key names so an existing month's count survives.
     */
    private fun countKey(provider: String) = if (provider == "aviationstack") KEY_COUNT else "${KEY_COUNT}_$provider"
    private fun periodKey(provider: String) = if (provider == "aviationstack") KEY_PERIOD else "${KEY_PERIOD}_$provider"

    /** Requests recorded this calendar month for the provider selected in Settings. */
    val used: Int
        get() = usedBy(preferences.getFlightProvider())

    fun usedBy(provider: String): Int {
        rollOverIfNewPeriod(provider)
        return prefs.getInt(countKey(provider), 0)
    }

    fun remaining(monthlyLimit: Int?): Int? {
        if (monthlyLimit == null) return null
        return (monthlyLimit - RESERVE - used).coerceAtLeast(0)
    }

    /** True when a request may be spent without risking the reserve. */
    fun canSpend(monthlyLimit: Int?): Boolean {
        val left = remaining(monthlyLimit) ?: return true
        return left > 0
    }

    fun record(provider: String, count: Int = 1) {
        rollOverIfNewPeriod(provider)
        prefs.edit()
            .putInt(countKey(provider), prefs.getInt(countKey(provider), 0) + count)
            .apply()
    }

    // ==================== Retry backoff ====================

    /** Epoch millis before which [flightNumber] should not be retried automatically. */
    fun retryAllowedAt(flightNumber: String): Long =
        prefs.getLong(retryKey(flightNumber), 0L)

    fun recordFailure(flightNumber: String, retryAt: Long) {
        prefs.edit().putLong(retryKey(flightNumber), retryAt).apply()
    }

    fun clearFailure(flightNumber: String) {
        prefs.edit().remove(retryKey(flightNumber)).apply()
    }

    /** Called when the key changes: an auth failure under the old key says nothing now. */
    fun clearAllBackoff() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(RETRY_PREFIX) }.forEach { editor.remove(it) }
        editor.apply()
    }

    private fun retryKey(flightNumber: String) = RETRY_PREFIX + flightNumber.uppercase()

    // ==================== Request log ====================

    /**
     * Records why a request was about to be made. The counter interceptor stays the
     * authority on *how many*; this answers *which action caused it*, which is what a user
     * watching their quota needs when the numbers look wrong.
     */
    fun logRequest(flightNumber: String, trigger: String, now: Long = System.currentTimeMillis()) {
        val entry = "${java.text.SimpleDateFormat("MMM d HH:mm", java.util.Locale.getDefault()).format(java.util.Date(now))} · ${flightNumber.uppercase()} · $trigger"
        val log = (listOf(entry) + recentRequests()).take(LOG_SIZE)
        prefs.edit().putString(KEY_LOG, log.joinToString(LOG_SEPARATOR)).apply()
    }

    /** Most recent first. */
    fun recentRequests(): List<String> =
        prefs.getString(KEY_LOG, null)?.split(LOG_SEPARATOR)?.filter { it.isNotBlank() }.orEmpty()

    /** Test/support hook: clears the counter for the current period. */
    fun reset(provider: String = preferences.getFlightProvider()) {
        prefs.edit().putInt(countKey(provider), 0).putString(periodKey(provider), currentPeriod()).apply()
    }

    private fun rollOverIfNewPeriod(provider: String) {
        val period = currentPeriod()
        if (prefs.getString(periodKey(provider), null) != period) {
            prefs.edit().putInt(countKey(provider), 0).putString(periodKey(provider), period).apply()
        }
    }

    private fun currentPeriod(): String {
        val cal = Calendar.getInstance()
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.MONTH) + 1}"
    }
}
