package com.quantumslate.dashboard.ui.components

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class TimeDateViewModel @Inject constructor(
    application: Application,
    private val preferencesManager: PreferencesManager
) : AndroidViewModel(application) {

    /**
     * The time, on the second, for as long as something is watching.
     *
     * This was a `while (true) { delay(1000) }` in `init` writing to a MutableStateFlow, which
     * meant the clock ticked 86,400 times a day for the life of the ViewModel whether or not any
     * screen was collecting it - and on a docked tablet the ViewModel outlives every period of
     * anyone looking. WhileSubscribed stops the ticker when the last collector goes away, which
     * (now that the UI uses collectAsStateWithLifecycle) is when the dashboard stops.
     *
     * The five-second grace period keeps it running across a configuration change rather than
     * tearing the ticker down and building it again.
     */
    val currentTime: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(Ticker.millisUntilNextTick(System.currentTimeMillis(), 1_000L))
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = System.currentTimeMillis()
    )

    private val _is24HourFormat = MutableStateFlow(true)
    val is24HourFormat: StateFlow<Boolean> = _is24HourFormat.asStateFlow()

    init {
        // Load user preference for time format
        loadTimeFormatPreference()
    }

    private fun loadTimeFormatPreference() {
        // For now, default to 24-hour format
        // Can be extended to read from preferences
        _is24HourFormat.value = true
    }

    fun setTimeFormat(is24Hour: Boolean) {
        _is24HourFormat.value = is24Hour
    }
}
