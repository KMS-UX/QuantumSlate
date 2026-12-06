package com.quantumslate.dashboard.ui.cosmic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.local.DeviceLocationProvider
import com.quantumslate.dashboard.data.repository.EphemerisRepository
import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * A reading, and where it came from.
 *
 * [tier] is surfaced to the user as a badge. Prose written by a cloud model and prose composed
 * on the device are both legitimate, but they are not the same thing, and the reader is
 * entitled to know which they are looking at.
 */
data class Reading(
    val text: String,
    val tier: InsightTier,
    val sign: ZodiacSign
)

data class CosmicUiState(
    val sky: SkySnapshot,
    val selectedSign: ZodiacSign? = null,
    val reading: Reading? = null,
    val isReadingLoading: Boolean = false,
    val oracleQuestion: String = "",
    val oracleAnswer: Reading? = null,
    val isOracleLoading: Boolean = false,
    val showOracle: Boolean = false
)

/**
 * The sky, ticked forward once a minute, plus whatever interpretation is available for it.
 *
 * Separate from `DashboardViewModel` because it shares none of its machinery: there is no
 * fetch to schedule, no cache to expire, no key to check and no failure to report for the
 * astronomy. Folding a pure computation into the repository-backed view model would have meant
 * carrying loading and error state that can never be set.
 *
 * The observer location is read without requesting a permission: moonrise and moonset are a
 * bonus if the user has already granted location for the weather widget, and are simply absent
 * otherwise. A cosmic dashboard is not a reason to start asking for GPS.
 */
@HiltViewModel
class CosmicViewModel @Inject constructor(
    private val ephemeris: EphemerisRepository,
    private val locationProvider: DeviceLocationProvider,
    private val insight: ChainedInsightProvider
) : ViewModel() {

    private val _state = MutableStateFlow(CosmicUiState(sky = ephemeris.snapshot()))
    val state: StateFlow<CosmicUiState> = _state.asStateFlow()

    /**
     * Readings already produced today, so reselecting a sign does not re-bill a cloud call.
     *
     * Deliberately in memory rather than in Room, a **deviation from MERGE_PLAN.md M4**. That
     * task specified a persistent cache so a cold offline start would still show the last real
     * reading — a requirement that mattered when "offline" meant "no reading at all". With the
     * deterministic tier always available, a cold start with no network already produces a
     * genuine reading of the current sky rather than a blank, so persisting yesterday's cloud
     * prose across process death would buy very little and cost a schema migration.
     */
    private val readingsToday = mutableMapOf<Pair<ZodiacSign, Long>, Reading>()

    init {
        viewModelScope.launch {
            while (true) {
                _state.value = _state.value.copy(sky = computeSnapshot())
                // The Moon, the fastest body shown, moves about 0.01° in a minute.
                delay(60_000L)
            }
        }
    }

    /** Recompute now — wired to pull-to-refresh so the gesture does something in this mode too. */
    fun refresh() {
        viewModelScope.launch { _state.value = _state.value.copy(sky = computeSnapshot()) }
    }

    fun selectSign(sign: ZodiacSign) {
        val today = _state.value.sky.timestamp / 86_400_000L
        readingsToday[sign to today]?.let { cached ->
            _state.value = _state.value.copy(selectedSign = sign, reading = cached)
            return
        }

        _state.value = _state.value.copy(
            selectedSign = sign,
            reading = null,
            isReadingLoading = true
        )

        viewModelScope.launch {
            val outcome = insight.horoscope(sign, _state.value.sky)
            val reading = Reading(outcome.text, outcome.tier, sign)
            readingsToday[sign to today] = reading
            _state.value = _state.value.copy(reading = reading, isReadingLoading = false)
        }
    }

    fun clearSign() {
        _state.value = _state.value.copy(selectedSign = null, reading = null)
    }

    fun openOracle() {
        _state.value = _state.value.copy(showOracle = true)
    }

    fun closeOracle() {
        _state.value = _state.value.copy(showOracle = false, oracleAnswer = null)
    }

    fun onOracleQuestionChanged(question: String) {
        _state.value = _state.value.copy(oracleQuestion = question)
    }

    fun askOracle() {
        val question = _state.value.oracleQuestion.trim()
        if (question.isEmpty()) return

        _state.value = _state.value.copy(isOracleLoading = true, oracleAnswer = null)

        viewModelScope.launch {
            val outcome = insight.oracle(question, _state.value.sky)
            _state.value = _state.value.copy(
                isOracleLoading = false,
                oracleAnswer = Reading(
                    outcome.text,
                    outcome.tier,
                    _state.value.sky.sunSign ?: ZodiacSign.ARIES
                )
            )
        }
    }

    private suspend fun computeSnapshot(): SkySnapshot {
        val location = if (locationProvider.hasPermission()) {
            runCatching { locationProvider.lastKnownLocation() }.getOrNull()
        } else {
            null
        }
        return ephemeris.snapshot(
            atMillis = System.currentTimeMillis(),
            observerLatitude = location?.latitude,
            observerLongitude = location?.longitude
        )
    }
}
