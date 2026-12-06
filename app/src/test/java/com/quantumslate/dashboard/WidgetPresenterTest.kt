package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.local.CalendarEventEntity
import com.quantumslate.dashboard.data.local.FlightEntity
import com.quantumslate.dashboard.data.local.NewsArticleEntity
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.domain.model.Weather
import com.quantumslate.dashboard.ui.components.DashboardUiState
import com.quantumslate.dashboard.ui.lens.ModeVocabulary
import com.quantumslate.dashboard.ui.lens.SeeingQuality
import com.quantumslate.dashboard.ui.lens.WidgetPresentation
import com.quantumslate.dashboard.ui.lens.WidgetPresenter
import com.quantumslate.dashboard.ui.lens.stateKey
import org.junit.Test

/**
 * The lens layer, tested without Compose or an emulator.
 *
 * These are the rules that were previously re-derived inside each dashboard — and got written
 * differently each time. Pinning them here is what makes a new mode a vocabulary table rather
 * than a fresh chance to mishandle a permission branch.
 */
class WidgetPresenterTest {

    private val default = ModeVocabulary.Default
    private val cosmic = ModeVocabulary.Cosmic
    private val quantumEffect = ModeVocabulary.QuantumEffect

    private fun weather(
        cloudCover: Int = 0,
        humidity: Int = 50
    ) = Weather(
        temperature = 14.0,
        condition = "clear sky",
        highTemp = 18.0,
        lowTemp = 9.0,
        location = "Cambridge",
        timestamp = 1_000L,
        humidity = humidity,
        windSpeed = 3.2,
        cloudCoverPercent = cloudCover,
        sunrise = 2_000L,
        sunset = 3_000L
    )

    private fun flight(number: String = "BA117", status: String = "delayed") = FlightEntity(
        flightNumber = number,
        airline = "British Airways",
        departureAirport = "LHR",
        arrivalAirport = "JFK",
        scheduledDeparture = 5_000L,
        scheduledArrival = 9_000L,
        estimatedDeparture = 6_000L,
        estimatedArrival = 10_000L,
        status = status,
        gate = "A12",
        terminal = "5",
        timestamp = 1_000L
    )

    // -------------------------------------------------------------------- Precedence rules

    /**
     * A dashboard is on display for hours. Blinking to a spinner every time a background sync
     * runs would be worse than showing a value a minute old.
     */
    @Test
    fun `cached content outranks a refresh in flight`() {
        val state = DashboardUiState(weather = weather(), isWeatherLoading = true)
        val presentation = WidgetPresenter.weather(state, default)
        assertThat(presentation).isInstanceOf(WidgetPresentation.Content::class.java)
    }

    /** A failed refresh over good data is staleness, not failure. */
    @Test
    fun `cached content outranks a failed refresh and is marked stale`() {
        val state = DashboardUiState(weather = weather(), weatherError = "timeout")
        val presentation = WidgetPresenter.weather(state, default)

        assertThat(presentation).isInstanceOf(WidgetPresentation.Content::class.java)
        assertThat((presentation as WidgetPresentation.Content).isStale).isTrue()
    }

    @Test
    fun `failure surfaces only when there is nothing cached`() {
        val state = DashboardUiState(weather = null, weatherError = "no key")
        assertThat(WidgetPresenter.weather(state, default))
            .isEqualTo(WidgetPresentation.Failed("no key"))
    }

    /**
     * "Nothing scheduled" is a false statement when the truth is "not permitted to look", and
     * it is the one that leaves the user with nothing to act on.
     */
    @Test
    fun `a missing permission outranks emptiness`() {
        val state = DashboardUiState(calendarEvents = emptyList(), calendarPermissionMissing = true)
        val presentation = WidgetPresenter.calendar(state, default)

        assertThat(presentation).isInstanceOf(WidgetPresentation.NeedsPermission::class.java)
        assertThat((presentation as WidgetPresentation.NeedsPermission).actionLabel)
            .isEqualTo("Grant access")
    }

    @Test
    fun `empty state carries the vocabulary's own wording and action`() {
        val state = DashboardUiState()

        val plain = WidgetPresenter.news(state, default) as WidgetPresentation.Empty
        val themed = WidgetPresenter.news(state, cosmic) as WidgetPresentation.Empty

        assertThat(plain.message).isEqualTo("No feeds yet.")
        assertThat(plain.actionLabel).isEqualTo("Add a feed")
        assertThat(themed.message).isEqualTo("No dispatch channels tuned.")
        assertThat(themed.actionLabel).isEqualTo("Tune a channel")
    }

    // ------------------------------------------------------------------ The honesty constraint

    /**
     * The load-bearing test for MERGE_PLAN.md §4: the cosmic lens may rename a flight's fields
     * but must not restate them. A delayed BA117 stays a delayed BA117.
     */
    @Test
    fun `the cosmic lens renames flight fields without altering any of them`() {
        val state = DashboardUiState(flights = listOf(flight()))

        val plain = (WidgetPresenter.flights(state, default)
            as WidgetPresentation.Content).value.single()
        val themed = (WidgetPresenter.flights(state, cosmic)
            as WidgetPresentation.Content).value.single()

        // Only the labels differ.
        assertThat(plain.departureLabel).isEqualTo("Departs")
        assertThat(themed.departureLabel).isEqualTo("Launch window")
        assertThat(themed.arrivalLabel).isEqualTo("Landing")

        // Every fact is identical between modes.
        assertThat(themed.flightNumber).isEqualTo(plain.flightNumber)
        assertThat(themed.airline).isEqualTo(plain.airline)
        assertThat(themed.status).isEqualTo(plain.status)
        assertThat(themed.scheduledDeparture).isEqualTo(plain.scheduledDeparture)
        assertThat(themed.scheduledArrival).isEqualTo(plain.scheduledArrival)
        assertThat(themed.estimatedDeparture).isEqualTo(plain.estimatedDeparture)
        assertThat(themed.gate).isEqualTo(plain.gate)
        assertThat(themed.terminal).isEqualTo(plain.terminal)

        // And they are the source values, not something the lens invented.
        assertThat(themed.flightNumber).isEqualTo("BA117")
        assertThat(themed.status).isEqualTo("delayed")
    }

    @Test
    fun `the cosmic lens leaves weather measurements untouched`() {
        val state = DashboardUiState(weather = weather(cloudCover = 70, humidity = 60))

        val plain = (WidgetPresenter.weather(state, default) as WidgetPresentation.Content).value
        val themed = (WidgetPresenter.weather(state, cosmic) as WidgetPresentation.Content).value

        assertThat(themed.temperature).isEqualTo(plain.temperature)
        assertThat(themed.condition).isEqualTo(plain.condition)
        assertThat(themed.humidity).isEqualTo(plain.humidity)
        assertThat(themed.location).isEqualTo(plain.location)

        // The cosmic mode adds a derived reading; it does not replace the measured ones.
        assertThat(plain.observing).isNull()
        assertThat(themed.observing).isNotNull()
        assertThat(themed.observing!!.cloudCoverPercent).isEqualTo(70)
    }

    // ---------------------------------------------------------------- Derived observing quality

    @Test
    fun `observing quality is driven by cloud cover`() {
        fun qualityAt(cloud: Int) =
            WidgetPresenter.observingConditions(cloud, humidity = 50, sunrise = null, sunset = null)
                .quality

        assertThat(qualityAt(0)).isEqualTo(SeeingQuality.EXCELLENT)
        assertThat(qualityAt(20)).isEqualTo(SeeingQuality.GOOD)
        assertThat(qualityAt(45)).isEqualTo(SeeingQuality.FAIR)
        assertThat(qualityAt(70)).isEqualTo(SeeingQuality.POOR)
        assertThat(qualityAt(95)).isEqualTo(SeeingQuality.OVERCAST)
    }

    /** Dry air cannot rescue an overcast sky, so humidity may demote but never promote. */
    @Test
    fun `humidity demotes a clear sky but never lifts a cloudy one`() {
        val clearAndDry = WidgetPresenter.observingConditions(0, 40, null, null).quality
        val clearAndMuggy = WidgetPresenter.observingConditions(0, 90, null, null).quality
        val overcastAndDry = WidgetPresenter.observingConditions(95, 10, null, null).quality

        assertThat(clearAndDry).isEqualTo(SeeingQuality.EXCELLENT)
        assertThat(clearAndMuggy).isEqualTo(SeeingQuality.GOOD)
        assertThat(overcastAndDry).isEqualTo(SeeingQuality.OVERCAST)
    }

    @Test
    fun `observing conditions carry the real sun times through`() {
        val conditions = WidgetPresenter.observingConditions(10, 50, sunrise = 111L, sunset = 222L)
        assertThat(conditions.sunrise).isEqualTo(111L)
        assertThat(conditions.sunset).isEqualTo(222L)
    }

    // ------------------------------------------------------------------- Ordering and limits

    @Test
    fun `list widgets honour the mode's limit and sort deterministically`() {
        val articles = (1..10).map {
            NewsArticleEntity(
                guid = "g$it",
                title = "Story $it",
                description = null,
                link = "https://example.com/$it",
                pubDate = it * 1_000L,
                source = "Feed"
            )
        }
        val presentation = WidgetPresenter.news(
            DashboardUiState(newsArticles = articles), default
        ) as WidgetPresentation.Content

        assertThat(presentation.value).hasSize(default.newsLimit)
        // Newest first.
        assertThat(presentation.value.first().title).isEqualTo("Story 10")
        assertThat(presentation.value.map { it.publishedAt })
            .isInOrder(Comparator<Long> { a, b -> b.compareTo(a) })
    }

    @Test
    fun `calendar events come back soonest first`() {
        val events = listOf(3_000L, 1_000L, 2_000L).mapIndexed { index, start ->
            CalendarEventEntity(
                id = "e$index",
                title = "Event $index",
                startTime = start,
                endTime = start + 100,
                calendarName = "Personal",
                color = 0
            )
        }
        val presentation = WidgetPresenter.calendar(
            DashboardUiState(calendarEvents = events), default
        ) as WidgetPresentation.Content

        assertThat(presentation.value.map { it.startTime }).isInOrder()
    }

    @Test
    fun `flights are limited and ordered by scheduled departure`() {
        val flights = listOf(
            flight("AA1").copy(scheduledDeparture = 9_000L),
            flight("BB2").copy(scheduledDeparture = 1_000L),
            flight("CC3").copy(scheduledDeparture = 5_000L)
        )
        val presentation = WidgetPresenter.flights(
            DashboardUiState(flights = flights), default
        ) as WidgetPresentation.Content

        assertThat(presentation.value).hasSize(default.flightLimit)
        assertThat(presentation.value.map { it.flightNumber }).containsExactly("BB2", "CC3").inOrder()
    }

    // ------------------------------------------------------------------------- Vocabulary

    @Test
    fun `every widget resolves to a vocabulary entry in every shipping mode`() {
        // Derived from UiMode.shipping rather than a hand-written list, so a mode added later
        // is policed by this test without anyone remembering to add it here.
        val modes = PreferencesManager.UiMode.shipping
        assertThat(modes).isNotEmpty()
        com.quantumslate.dashboard.data.local.DashboardWidget.entries.forEach { widget ->
            modes.forEach { mode ->
                val vocabulary = ModeVocabulary.forMode(mode)
                assertThat(vocabulary.forWidget(widget).title).isNotEmpty()
            }
        }
    }

    @Test
    fun `forMode returns each mode's own vocabulary`() {
        assertThat(ModeVocabulary.forMode(PreferencesManager.UiMode.COSMIC)).isEqualTo(cosmic)
        assertThat(ModeVocabulary.forMode(PreferencesManager.UiMode.QUANTUM_EFFECT))
            .isEqualTo(quantumEffect)
        assertThat(ModeVocabulary.forMode(PreferencesManager.UiMode.QUANTUM_DAILY).weather.title)
            .isEqualTo(default.weather.title)
    }

    @Test
    fun `the HUD wording lives in the vocabulary, not in the dashboard`() {
        // These strings were inline in QuantumEffectDashboard until 2026-12-06. If they drift
        // back into a widget body, this is the test that should start failing.
        val flights = WidgetPresenter.flights(DashboardUiState(), quantumEffect)
        assertThat(flights).isInstanceOf(WidgetPresentation.Empty::class.java)
        assertThat((flights as WidgetPresentation.Empty).message).isEqualTo("NO VESSELS TRACKED")

        val news = WidgetPresenter.news(DashboardUiState(), quantumEffect)
        assertThat((news as WidgetPresentation.Empty).message)
            .isEqualTo("NO INCOMING TRANSMISSIONS")
    }

    @Test
    fun `a mode renames a flight without restating it`() {
        val state = DashboardUiState(flights = listOf(flight()))
        val plain = (WidgetPresenter.flights(state, default) as WidgetPresentation.Content).value.first()
        val hud = (WidgetPresenter.flights(state, quantumEffect) as WidgetPresentation.Content).value.first()
        val sky = (WidgetPresenter.flights(state, cosmic) as WidgetPresentation.Content).value.first()

        // The labels are the mode's to choose.
        assertThat(setOf(plain.departureLabel, hud.departureLabel, sky.departureLabel)).hasSize(3)

        // Everything the carrier said is identical in all three.
        listOf(hud, sky).forEach { other ->
            assertThat(other.copy(departureLabel = plain.departureLabel, arrivalLabel = plain.arrivalLabel))
                .isEqualTo(plain)
        }
    }

    @Test
    fun `sunrise, sunset and cloud cover reach a mode that does not show observing conditions`() {
        // They used to be reachable only through `observing`, which only the cosmic lens
        // populates - so the newspaper's almanac had to read uiState.weather directly.
        val state = DashboardUiState(weather = weather(cloudCover = 40))
        val view = (WidgetPresenter.weather(state, default) as WidgetPresentation.Content).value

        assertThat(view.observing).isNull()
        assertThat(view.sunrise).isEqualTo(2_000L)
        assertThat(view.sunset).isEqualTo(3_000L)
        assertThat(view.cloudCoverPercent).isEqualTo(40)
    }

    @Test
    fun `cosmic framing switches are off in the conventional modes`() {
        assertThat(default.showObservingConditions).isFalse()
        assertThat(default.showJulianDay).isFalse()
        assertThat(cosmic.showObservingConditions).isTrue()
        assertThat(cosmic.showJulianDay).isTrue()
    }

    // ------------------------------------------------------------------- Motion, and not moving

    /**
     * The dashboard must not twitch when data arrives.
     *
     * WidgetFrame crossfades between states, keyed on [stateKey]. If that key varied with the
     * data, every weather reading would fade the panel - which is the same mistake the
     * precedence rules above exist to prevent, arriving by a different route. Content to
     * content is therefore one key, and the five kinds are five keys.
     */
    @Test
    fun `two readings of the same state share one animation key, so arriving data does not fade`() {
        val clear = WidgetPresenter.weather(DashboardUiState(weather = weather(cloudCover = 5)), default)
        val cloudy = WidgetPresenter.weather(DashboardUiState(weather = weather(cloudCover = 90)), default)

        assertThat(clear).isInstanceOf(WidgetPresentation.Content::class.java)
        assertThat(clear).isNotEqualTo(cloudy)                // the data really did change
        assertThat(clear.stateKey).isEqualTo(cloudy.stateKey)  // and the animation does not care
    }

    /** A stale refresh is still content: it adds a note, it does not restart the panel. */
    @Test
    fun `going stale over good data does not change the animation key`() {
        val fresh = WidgetPresenter.weather(DashboardUiState(weather = weather()), default)
        val stale = WidgetPresenter.weather(
            DashboardUiState(weather = weather(), weatherError = "offline"),
            default
        )

        assertThat((stale as WidgetPresentation.Content).isStale).isTrue()
        assertThat(stale.stateKey).isEqualTo(fresh.stateKey)
    }

    @Test
    fun `every kind of state has its own animation key`() {
        val keys = listOf<WidgetPresentation<*>>(
            WidgetPresentation.Content(value = Unit, lastUpdated = null, isStale = false),
            WidgetPresentation.Loading,
            WidgetPresentation.Empty("nothing"),
            WidgetPresentation.Failed("broken"),
            WidgetPresentation.NeedsPermission("not allowed", "Grant")
        ).map { it.stateKey }

        assertThat(keys).containsNoDuplicates()
        assertThat(keys).hasSize(5)
    }
}
