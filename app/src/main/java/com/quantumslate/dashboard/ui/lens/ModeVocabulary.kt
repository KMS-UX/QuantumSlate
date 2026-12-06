package com.quantumslate.dashboard.ui.lens

import com.quantumslate.dashboard.data.local.DashboardWidget
import com.quantumslate.dashboard.data.local.PreferencesManager

/**
 * What one mode calls things.
 *
 * A mode differs from another in vocabulary, framing and ordering — not in what it fetches
 * and not in what is true. The cosmic mode may present a flight as a mission with a launch
 * window; it may not present a different flight, a different time, or a different status.
 * That boundary is the reason this type carries only labels and limits, and never values.
 *
 * Before this layer existed, each dashboard re-implemented every widget's empty, error,
 * loading and permission branches inline — which is why the same calendar branch was written
 * differently in `RetroNewspaperDashboard` and `QuantumEffectDashboard`, and why every added
 * mode multiplied the cost of every fix. See MERGE_PLAN.md §1.
 */
data class WidgetVocabulary(
    val title: String,
    val emptyMessage: String,
    /** Shown on the button that resolves an empty state, when one applies. */
    val addActionLabel: String? = null
)

data class ModeVocabulary(
    val mode: PreferencesManager.UiMode,
    val time: WidgetVocabulary,
    val weather: WidgetVocabulary,
    val calendar: WidgetVocabulary,
    val news: WidgetVocabulary,
    val flights: WidgetVocabulary,
    val spotify: WidgetVocabulary,
    val mascot: WidgetVocabulary,

    /** How a flight's scheduled departure and arrival are named. */
    val departureLabel: String,
    val arrivalLabel: String,

    /** How many rows each list widget shows before truncating. */
    val newsLimit: Int,
    val calendarLimit: Int,
    val flightLimit: Int,

    /** Cosmic framing switches. Off in every conventional mode. */
    val showJulianDay: Boolean = false,
    val showObservingConditions: Boolean = false,
    val showSiderealTime: Boolean = false
) {

    fun forWidget(widget: DashboardWidget): WidgetVocabulary = when (widget) {
        DashboardWidget.TIME -> time
        DashboardWidget.WEATHER -> weather
        DashboardWidget.CALENDAR -> calendar
        DashboardWidget.NEWS -> news
        DashboardWidget.FLIGHTS -> flights
        DashboardWidget.SPOTIFY -> spotify
        DashboardWidget.MASCOT -> mascot
    }

    companion object {

        /** The plain-language framing used by every non-cosmic mode. */
        val Default = ModeVocabulary(
            mode = PreferencesManager.UiMode.QUANTUM_DAILY,
            time = WidgetVocabulary("Time & Date", "—"),
            weather = WidgetVocabulary(
                title = "Weather",
                emptyMessage = "Set a city or allow location in Settings to see conditions.",
                addActionLabel = "Open Settings"
            ),
            calendar = WidgetVocabulary(
                title = "Calendar",
                emptyMessage = "Nothing scheduled in the next seven days."
            ),
            news = WidgetVocabulary(
                title = "News",
                emptyMessage = "No feeds yet.",
                addActionLabel = "Add a feed"
            ),
            flights = WidgetVocabulary(
                title = "Flights",
                emptyMessage = "No flights tracked.",
                addActionLabel = "Track a flight"
            ),
            spotify = WidgetVocabulary(
                title = "Now Playing",
                emptyMessage = "Nothing playing."
            ),
            mascot = WidgetVocabulary("Quantum Boy", "—"),
            departureLabel = "Departs",
            arrivalLabel = "Arrives",
            newsLimit = 5,
            calendarLimit = 3,
            flightLimit = 2
        )

        /**
         * The cosmic lens.
         *
         * Every string here renames; none reinterprets. "Launch window" is the same scheduled
         * departure, to the minute, of the same flight.
         */
        val Cosmic = Default.copy(
            mode = PreferencesManager.UiMode.COSMIC,
            time = WidgetVocabulary("Terrestrial Time", "—"),
            weather = WidgetVocabulary(
                title = "Observing Conditions",
                emptyMessage = "Set a city or allow location in Settings to assess the seeing.",
                addActionLabel = "Open Settings"
            ),
            calendar = WidgetVocabulary(
                title = "Terrestrial Transits",
                emptyMessage = "No transits logged for the coming week."
            ),
            news = WidgetVocabulary(
                title = "Dispatches",
                emptyMessage = "No dispatch channels tuned.",
                addActionLabel = "Tune a channel"
            ),
            flights = WidgetVocabulary(
                title = "Missions",
                emptyMessage = "No missions tracked.",
                addActionLabel = "Track a mission"
            ),
            spotify = WidgetVocabulary(
                title = "Cosmic Audio",
                emptyMessage = "Signal silent."
            ),
            mascot = WidgetVocabulary("Quantum Boy", "—"),
            departureLabel = "Launch window",
            arrivalLabel = "Landing",
            showJulianDay = true,
            showObservingConditions = true,
            showSiderealTime = true
        )

        /**
         * The QuantumEffect HUD.
         *
         * These strings were previously written inline in `QuantumEffectDashboard` - "NO
         * VESSELS TRACKED" lived in the flight panel, "NO INCOMING TRANSMISSIONS" in the comms
         * panel - so the mode's voice was spread across widget bodies and could not be changed
         * in one place. Like [Cosmic], every string renames and none reinterprets.
         */
        val QuantumEffect = Default.copy(
            mode = PreferencesManager.UiMode.QUANTUM_EFFECT,
            time = WidgetVocabulary("Chrono", "—"),
            weather = WidgetVocabulary(
                title = "Atmos",
                emptyMessage = "NO ATMOSPHERIC SIGNAL · SET A CITY OR ALLOW LOCATION",
                addActionLabel = "OPEN SETTINGS"
            ),
            calendar = WidgetVocabulary(
                title = "Mission Log",
                emptyMessage = "NO OBJECTIVES IN RANGE"
            ),
            news = WidgetVocabulary(
                title = "Comms",
                emptyMessage = "NO INCOMING TRANSMISSIONS",
                addActionLabel = "ADD A CHANNEL"
            ),
            flights = WidgetVocabulary(
                title = "Transit",
                emptyMessage = "NO VESSELS TRACKED",
                addActionLabel = "TRACK A VESSEL"
            ),
            spotify = WidgetVocabulary(
                title = "Audio",
                emptyMessage = "SIGNAL SILENT"
            ),
            departureLabel = "DEPART",
            arrivalLabel = "ARRIVE"
        )

        fun forMode(mode: PreferencesManager.UiMode): ModeVocabulary = when (mode) {
            PreferencesManager.UiMode.COSMIC -> Cosmic
            PreferencesManager.UiMode.QUANTUM_EFFECT -> QuantumEffect
            else -> Default.copy(mode = mode)
        }
    }
}
