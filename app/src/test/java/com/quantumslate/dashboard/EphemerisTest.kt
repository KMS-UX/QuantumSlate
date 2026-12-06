package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quantumslate.dashboard.data.astro.AspectCalculator
import com.quantumslate.dashboard.data.astro.AstroMath
import com.quantumslate.dashboard.data.astro.CompatibilityCalculator
import com.quantumslate.dashboard.data.astro.MoonCalculator
import com.quantumslate.dashboard.data.astro.PlanetaryCalculator
import com.quantumslate.dashboard.data.astro.SolarCalculator
import com.quantumslate.dashboard.data.astro.Zodiac
import com.quantumslate.dashboard.data.repository.EphemerisRepository
import com.quantumslate.dashboard.domain.model.AspectType
import com.quantumslate.dashboard.domain.model.AstrologicalAspect
import com.quantumslate.dashboard.domain.model.MoonPhase
import com.quantumslate.dashboard.domain.model.Planet
import com.quantumslate.dashboard.domain.model.ZodiacSign
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.min

/**
 * Validation for the locally computed sky.
 *
 * The hard part of testing an ephemeris is finding ground truth that does not amount to
 * asserting the implementation against itself — the trap CosmicDaily's original suite fell
 * into, where eight of thirteen cases asserted hardcoded literals back at the hardcoded
 * literals that produced them.
 *
 * Three kinds of anchor are used here instead, none of which depend on the implementation:
 *
 *  1. **Definitional instants.** An equinox is *defined* as solar longitude 0°; a solstice as
 *     90°. These are not measurements, so they cannot be misremembered.
 *  2. **Eclipses.** A solar eclipse only happens when Sun and Moon share an ecliptic
 *     longitude, and a lunar eclipse only when they oppose. Well-known eclipse timings are
 *     therefore exact tests of the lunar theory.
 *  3. **Geometric invariants.** Mercury can never appear more than ~28° from the Sun. If the
 *     heliocentric-to-geocentric conversion were wrong, that bound would break immediately —
 *     something a longitude spot-check could easily miss.
 *
 * The project's stated tolerance is ±0.5° of ecliptic longitude (MERGE_PLAN.md, Phase I).
 */
class EphemerisTest {

    /**
     * How far a computed rise or set may sit from the published one.
     *
     * Measured, not chosen: on 2026-12-06 the six fixtures below came out at London rise −4s,
     * London set +2s, New York rise +33s, New York set −17s, Sydney rise −22s, Sydney set −6s.
     * 90 seconds is roughly 2.7x the worst of those — loose enough for the ten-minute sampling
     * grid and for the geocentric-vs-topocentric difference, tight enough that a regression in
     * the lunar theory cannot hide inside it.
     */
    private val MEASURED_TOLERANCE = 90_000L

    private fun utc(
        year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0
    ): Long = LocalDateTime.of(year, month, day, hour, minute)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    private fun julianDay(
        year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0
    ): Double = AstroMath.julianDay(utc(year, month, day, hour, minute))

    /** Smallest angle between two longitudes, for assertions that must not care about wrap. */
    private fun separation(first: Double, second: Double): Double =
        AstroMath.angularSeparation(first, second)

    // ---------------------------------------------------------------- Sun: definitional anchors

    /**
     * At an equinox the Sun's apparent longitude is 0° or 180° by definition; at a solstice,
     * 90° or 270°. The Sun moves ~0.04° per hour, so even a timing recalled an hour or two out
     * stays far inside tolerance.
     */
    @Test
    fun `solar longitude hits the cardinal points at equinoxes and solstices`() {
        val cases = listOf(
            Triple("2000 March equinox", julianDay(2000, 3, 20, 7, 35), 0.0),
            Triple("2024 March equinox", julianDay(2024, 3, 20, 3, 6), 0.0),
            Triple("2024 June solstice", julianDay(2024, 6, 20, 20, 51), 90.0),
            Triple("2000 September equinox", julianDay(2000, 9, 22, 17, 27), 180.0),
            Triple("2024 December solstice", julianDay(2024, 12, 21, 9, 20), 270.0)
        )

        cases.forEach { (label, jd, expected) ->
            val actual = SolarCalculator.apparentLongitude(jd)
            assertWithMessage("%s: solar longitude was %s, expected %s", label, actual, expected)
                .that(separation(actual, expected))
                .isLessThan(0.5)
        }
    }

    @Test
    fun `solar longitude advances one full turn per year`() {
        val start = SolarCalculator.apparentLongitude(julianDay(2026, 1, 1))
        val end = SolarCalculator.apparentLongitude(julianDay(2027, 1, 1))
        // 365 days is a fraction short of the tropical year, so the Sun lands just shy of home.
        assertThat(separation(start, end)).isLessThan(1.5)
    }

    // ------------------------------------------------------------------- Moon: eclipse anchors

    /**
     * A total solar eclipse is a new moon observed edge-on: Sun and Moon share an ecliptic
     * longitude within a fraction of a degree at greatest eclipse.
     */
    @Test
    fun `elongation is near zero at known total solar eclipses`() {
        val eclipses = listOf(
            julianDay(1999, 8, 11, 11, 3),   // Europe / Middle East
            julianDay(2017, 8, 21, 18, 26),  // continental United States
            julianDay(2024, 4, 8, 18, 17)    // Mexico / United States / Canada
        )

        eclipses.forEach { jd ->
            val elongation = MoonCalculator.elongation(jd)
            val fromConjunction = min(elongation, 360.0 - elongation)
            assertThat(fromConjunction).isLessThan(1.5)
            assertThat(MoonCalculator.illuminatedFraction(jd)).isLessThan(0.01)
            assertThat(MoonCalculator.phaseFor(elongation)).isEqualTo(MoonPhase.NEW)
        }
    }

    /** A total lunar eclipse is a full moon in the Earth's shadow: elongation 180°. */
    @Test
    fun `elongation is near 180 degrees at known total lunar eclipses`() {
        val eclipses = listOf(
            julianDay(2000, 1, 21, 4, 44),
            julianDay(2018, 7, 27, 20, 22),
            julianDay(2019, 1, 21, 5, 12)
        )

        eclipses.forEach { jd ->
            assertThat(abs(MoonCalculator.elongation(jd) - 180.0)).isLessThan(1.5)
            assertThat(MoonCalculator.illuminatedFraction(jd)).isGreaterThan(0.99)
            assertThat(MoonCalculator.phaseFor(MoonCalculator.elongation(jd)))
                .isEqualTo(MoonPhase.FULL)
        }
    }

    /**
     * The Moon returns to the same phase after one synodic month, by definition of the synodic
     * month. This exercises the lunar and solar theories jointly — an error in either would
     * make the period drift.
     */
    @Test
    fun `phase repeats after one synodic month`() {
        val start = utc(2026, 3, 14, 12, 0)
        val startElongation = MoonCalculator.elongation(AstroMath.julianDay(start))

        repeat(6) { cycle ->
            val later = start + ((cycle + 1) * AstroMath.SYNODIC_MONTH * 86_400_000L).toLong()
            val laterElongation = MoonCalculator.elongation(AstroMath.julianDay(later))
            // SYNODIC_MONTH is the *mean* month. Real ones run from 29.27 to 29.83 days
            // because both orbits are elliptical, so stepping by the mean drifts by up to
            // ~0.85 days against the true phase — about 10° of elongation at 12.2°/day.
            assertThat(separation(startElongation, laterElongation)).isLessThan(13.0)
        }
    }

    @Test
    fun `moon completes a zodiac circuit in about 27 and a third days`() {
        val start = julianDay(2026, 5, 1)
        val siderealMonth = 27.321661
        val end = start + siderealMonth
        assertThat(
            separation(MoonCalculator.longitude(start), MoonCalculator.longitude(end))
        ).isLessThan(2.0)
    }

    @Test
    fun `illumination and phase name agree across a full month`() {
        val start = utc(2026, 6, 1)
        for (day in 0..29) {
            val jd = AstroMath.julianDay(start + day * 86_400_000L)
            val elongation = MoonCalculator.elongation(jd)
            val illumination = MoonCalculator.illuminatedFraction(jd)

            when (MoonCalculator.phaseFor(elongation)) {
                MoonPhase.NEW -> assertThat(illumination).isLessThan(0.10)
                MoonPhase.FULL -> assertThat(illumination).isGreaterThan(0.90)
                // A quarter is a 45°-wide bucket of elongation, not an instant. At its edges
                // the phase angle is 67.5° from opposition, so illumination legitimately
                // reaches (1 + cos 112.5°) / 2 ≈ 0.31 and (1 + cos 67.5°) / 2 ≈ 0.69.
                MoonPhase.FIRST_QUARTER, MoonPhase.LAST_QUARTER -> {
                    assertThat(illumination).isAtLeast(0.29)
                    assertThat(illumination).isAtMost(0.71)
                }
                else -> {
                    assertThat(illumination).isAtLeast(0.0)
                    assertThat(illumination).isAtMost(1.0)
                }
            }
        }
    }

    // ------------------------------------------------------------- Planets: geometric invariants

    /**
     * The strongest available check on the heliocentric-to-geocentric conversion.
     *
     * Mercury and Venus are interior planets, so from Earth they oscillate about the Sun and
     * can never exceed their maximum elongations — about 28° and 47°. Had the Earth's position
     * not been subtracted correctly, both would appear to wander the whole zodiac, which a
     * single-date longitude check would not necessarily reveal.
     */
    @Test
    fun `inferior planets stay within their maximum elongation from the sun`() {
        val start = utc(2026, 1, 1)
        var maxMercury = 0.0
        var maxVenus = 0.0

        for (day in 0..729) {
            val jd = AstroMath.julianDay(start + day * 86_400_000L)
            val sun = PlanetaryCalculator.longitude(Planet.SUN, jd)
            maxMercury = maxOf(
                maxMercury, separation(PlanetaryCalculator.longitude(Planet.MERCURY, jd), sun)
            )
            maxVenus = maxOf(
                maxVenus, separation(PlanetaryCalculator.longitude(Planet.VENUS, jd), sun)
            )
        }

        // Reached over two years, but never exceeded.
        assertThat(maxMercury).isAtLeast(20.0)
        assertThat(maxMercury).isAtMost(29.0)
        assertThat(maxVenus).isAtLeast(40.0)
        assertThat(maxVenus).isAtMost(48.5)
    }

    /**
     * Mean motion validates the orbital periods, and through them the elements and the Kepler
     * solution, without needing a published position for any date.
     *
     * Measured over two centuries rather than one year. A short baseline is not a valid test:
     * these are *geocentric* longitudes, so each planet carries a parallax wobble from the
     * Earth's own orbit — about 11° peak to peak for Jupiter, 2° for Neptune. Over one year
     * that residual swamps Neptune's 2.2° of real motion entirely, and even over forty years
     * Jupiter's leaves a 0.55°/yr bias, because annual sampling aliases against its 399-day
     * synodic period. The endpoint residual is bounded by the wobble amplitude however long
     * the baseline, so lengthening it to 1850–2050 — the span the JPL elements are fitted
     * for — divides that bias by five and leaves the mean motion exposed.
     *
     * Longitudes are accumulated as signed year-on-year differences so that Jupiter's three
     * full circuits do not alias back to zero.
     */
    @Test
    fun `outer planets advance by their known annual mean motion`() {
        val years = 200
        val expectedDegreesPerYear = mapOf(
            Planet.JUPITER to 30.35,
            Planet.SATURN to 12.22,
            Planet.URANUS to 4.29,
            Planet.NEPTUNE to 2.19
        )

        expectedDegreesPerYear.forEach { (planet, expected) ->
            var total = 0.0
            var previous = PlanetaryCalculator.longitude(planet, julianDay(1850, 1, 1))

            for (year in 1..years) {
                val current = PlanetaryCalculator.longitude(
                    planet, julianDay(1850, 1, 1) + year * 365.25
                )
                total += AstroMath.normalizeSigned(current - previous)
                previous = current
            }

            val meanAnnualMotion = total / years
            assertWithMessage("%s moved %s deg/yr, expected %s", planet, meanAnnualMotion, expected)
                .that(abs(meanAnnualMotion - expected))
                .isLessThan(0.25)
        }
    }

    @Test
    fun `every longitude is normalised into a single turn`() {
        val jd = julianDay(2026, 8, 31, 22, 0)
        Planet.entries.forEach { planet ->
            assertThat(PlanetaryCalculator.longitude(planet, jd)).isAtLeast(0.0)
            assertThat(PlanetaryCalculator.longitude(planet, jd)).isLessThan(360.0)
        }
    }

    /**
     * Mercury retrogrades three or four times a year for about three weeks each — roughly a
     * fifth of all days. A finite-difference sign error would show up here as either zero
     * retrograde days or half the year.
     */
    @Test
    fun `mercury is retrograde for a plausible fraction of the year`() {
        val start = utc(2026, 1, 1)
        val retrogradeDays = (0..364).count { day ->
            PlanetaryCalculator.isRetrograde(
                Planet.MERCURY, AstroMath.julianDay(start + day * 86_400_000L)
            )
        }
        assertThat(retrogradeDays).isAtLeast(40)
        assertThat(retrogradeDays).isAtMost(90)
    }

    @Test
    fun `the sun and moon are never retrograde`() {
        val start = utc(2026, 1, 1)
        for (day in 0..364) {
            val jd = AstroMath.julianDay(start + day * 86_400_000L)
            assertThat(PlanetaryCalculator.isRetrograde(Planet.SUN, jd)).isFalse()
            assertThat(PlanetaryCalculator.isRetrograde(Planet.MOON, jd)).isFalse()
        }
    }

    // --------------------------------------------------------------------------- Rise and set

    /**
     * Self-validating: whatever instant the solver returns as moonrise, the Moon's altitude at
     * that instant must be the rise/set altitude. This tests the interpolation rather than
     * trusting a published rise time for a particular town.
     */
    @Test
    fun `computed moonrise lands at the rise altitude`() {
        val london = 51.5074 to -0.1278
        val from = utc(2026, 9, 1)

        val (rise, set) = MoonCalculator.riseAndSet(from, london.first, london.second)

        assertThat(rise).isNotNull()
        assertThat(set).isNotNull()

        listOfNotNull(rise, set).forEach { instant ->
            val altitude = MoonCalculator.altitude(
                AstroMath.julianDay(instant), london.first, london.second
            )
            assertThat(abs(altitude - 0.125)).isLessThan(0.25)
        }
    }

    /**
     * The fourth kind of anchor, and the one this file had been missing: a published time.
     *
     * The self-validating test above proves the interpolation finds the instant where the
     * altitude series crosses the threshold. It cannot prove the series itself, or the
     * threshold, is right — a lunar theory wrong by a degree would still be interpolated
     * faithfully. These are the US Naval Observatory's own rise and set times, fetched from
     * aa.usno.navy.mil/api/rstt/oneday on 2026-12-06 and recorded here as fixtures so the test
     * needs no network.
     *
     * Three locations, because the failure modes differ: London for the northern mid-latitude
     * case, New York for a different longitude on the same hemisphere, and Sydney because a
     * sign error in the observer's latitude is invisible north of the equator.
     *
     * Tolerance is [MEASURED_TOLERANCE], which was measured rather than hoped for: the worst
     * of the six is 33 seconds. That is better than expected — this solver is geocentric by
     * deliberate choice (see MoonCalculator.altitude) and USNO's is topocentric, which could
     * have cost minutes near the horizon, and evidently does not at these latitudes.
     */
    @Test
    fun `moonrise and moonset are within minutes of the naval observatory almanac`() {
        data class Almanac(
            val place: String,
            val latitude: Double,
            val longitude: Double,
            val from: Long,
            val rise: Long,
            val set: Long
        )

        val published = listOf(
            Almanac(
                "London", 51.5074, -0.1278, utc(2026, 9, 1),
                rise = utc(2026, 9, 1, 19, 50), set = utc(2026, 9, 1, 10, 34)
            ),
            Almanac(
                "New York", 40.7128, -74.0060, utc(2026, 1, 15),
                rise = utc(2026, 1, 15, 10, 7), set = utc(2026, 1, 15, 18, 46)
            ),
            Almanac(
                "Sydney", -33.8688, 151.2093, utc(2026, 3, 20),
                rise = utc(2026, 3, 20, 22, 5), set = utc(2026, 3, 20, 8, 34)
            )
        )

        // Every location is measured before anything is asserted, so one failure message carries
        // all six residuals rather than only the first one to break.
        val residuals = published.flatMap { almanac ->
            val (rise, set) = MoonCalculator.riseAndSet(
                almanac.from, almanac.latitude, almanac.longitude
            )

            assertWithMessage("no moonrise computed for ${almanac.place}").that(rise).isNotNull()
            assertWithMessage("no moonset computed for ${almanac.place}").that(set).isNotNull()

            listOf(
                "${almanac.place} rise" to rise!! - almanac.rise,
                "${almanac.place} set" to set!! - almanac.set
            )
        }

        val report = residuals.joinToString(", ") { (what, delta) ->
            "$what ${delta / 1000}s"
        }

        residuals.forEach { (what, delta) ->
            assertWithMessage("$what exceeds the measured residual — all of: $report")
                .that(abs(delta)).isLessThan(MEASURED_TOLERANCE)
        }
    }

    /**
     * The crossing interpolator is total, not merely safe where it is called.
     *
     * `riseAndSet` only hands it samples that straddle the horizon, so the divisor cannot be
     * zero there. This pins what happens if that ever stops being true, because the natural
     * failure is silent and absurd rather than loud: `NaN.toLong()` is `0`, which would put a
     * moonrise in January 1970 on the dashboard.
     */
    @Test
    fun `an impossible crossing degrades to a time inside the bracket`() {
        val start = utc(2026, 9, 1)
        val end = start + 600_000L

        // Equal samples: no crossing to find, so the earlier instant rather than a divide by zero.
        assertThat(MoonCalculator.interpolateCrossing(start, 0.5, end, 0.5)).isEqualTo(start)
        assertThat(MoonCalculator.interpolateCrossing(start, 0.0, end, 0.0)).isEqualTo(start)

        // Non-finite samples cannot be interpolated either, and must not become instant zero.
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { bad ->
            assertThat(MoonCalculator.interpolateCrossing(start, bad, end, 1.0)).isEqualTo(start)
            assertThat(MoonCalculator.interpolateCrossing(start, 1.0, end, bad)).isEqualTo(start)
        }

        // Same-signed samples do not bracket a crossing; the answer is clamped into the window
        // instead of landing outside it.
        listOf(
            MoonCalculator.interpolateCrossing(start, 2.0, end, 1.0),
            MoonCalculator.interpolateCrossing(start, -2.0, end, -1.0)
        ).forEach { instant ->
            assertThat(instant).isAtLeast(start)
            assertThat(instant).isAtMost(end)
        }

        // A real straddle still interpolates: halfway down from +1 to -1 is the midpoint.
        assertThat(MoonCalculator.interpolateCrossing(start, 1.0, end, -1.0))
            .isEqualTo(start + 300_000L)
    }

    @Test
    fun `moon rises and sets on most days at mid latitudes`() {
        val start = utc(2026, 1, 1)
        val daysWithBoth = (0..59).count { day ->
            val (rise, set) = MoonCalculator.riseAndSet(start + day * 86_400_000L, 40.0, -74.0)
            rise != null && set != null
        }
        // The Moon skips a rise or a set roughly once a month as it slips past midnight.
        assertThat(daysWithBoth).isAtLeast(50)
    }

    // ------------------------------------------------------------------------------- Zodiac

    @Test
    fun `longitude maps onto the correct thirty degree sign`() {
        assertThat(Zodiac.signFor(0.0)).isEqualTo(ZodiacSign.ARIES)
        assertThat(Zodiac.signFor(29.99)).isEqualTo(ZodiacSign.ARIES)
        assertThat(Zodiac.signFor(30.0)).isEqualTo(ZodiacSign.TAURUS)
        assertThat(Zodiac.signFor(155.0)).isEqualTo(ZodiacSign.VIRGO)
        assertThat(Zodiac.signFor(359.99)).isEqualTo(ZodiacSign.PISCES)
        // Wraps rather than throwing.
        assertThat(Zodiac.signFor(360.0)).isEqualTo(ZodiacSign.ARIES)
        assertThat(Zodiac.signFor(-1.0)).isEqualTo(ZodiacSign.PISCES)
    }

    @Test
    fun `degree in sign is the remainder within the sign`() {
        assertThat(Zodiac.degreeInSign(0.0)).isWithin(1e-9).of(0.0)
        assertThat(Zodiac.degreeInSign(45.5)).isWithin(1e-9).of(15.5)
        assertThat(Zodiac.degreeInSign(359.0)).isWithin(1e-9).of(29.0)
    }

    @Test
    fun `sun sign date boundaries are exact on both sides`() {
        assertThat(Zodiac.signForDate(3, 20)).isEqualTo(ZodiacSign.PISCES)
        assertThat(Zodiac.signForDate(3, 21)).isEqualTo(ZodiacSign.ARIES)
        assertThat(Zodiac.signForDate(12, 21)).isEqualTo(ZodiacSign.SAGITTARIUS)
        assertThat(Zodiac.signForDate(12, 22)).isEqualTo(ZodiacSign.CAPRICORN)
        // The sign that straddles the new year.
        assertThat(Zodiac.signForDate(1, 19)).isEqualTo(ZodiacSign.CAPRICORN)
        assertThat(Zodiac.signForDate(1, 20)).isEqualTo(ZodiacSign.AQUARIUS)
    }

    @Test
    fun `every day of the year resolves to a sign`() {
        val daysInMonth = listOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        daysInMonth.forEachIndexed { index, days ->
            (1..days).forEach { day ->
                assertThat(Zodiac.signForDate(index + 1, day)).isNotNull()
            }
        }
    }

    /**
     * The tropical sun sign for a date should agree with the sign computed from the Sun's
     * actual longitude, except within a day of an ingress where the conventional almanac
     * boundary and the real one legitimately differ.
     */
    @Test
    fun `computed solar sign agrees with the conventional date table away from boundaries`() {
        val checks = listOf(
            Triple(2026, 4, 5) to ZodiacSign.ARIES,
            Triple(2026, 7, 5) to ZodiacSign.CANCER,
            Triple(2026, 9, 5) to ZodiacSign.VIRGO,
            Triple(2026, 11, 5) to ZodiacSign.SCORPIO,
            Triple(2027, 1, 5) to ZodiacSign.CAPRICORN
        )

        checks.forEach { (date, expected) ->
            val (year, month, day) = date
            val computed = Zodiac.signFor(
                SolarCalculator.apparentLongitude(julianDay(year, month, day, 12, 0))
            )
            assertThat(computed).isEqualTo(expected)
            assertThat(Zodiac.signForDate(month, day)).isEqualTo(expected)
        }
    }

    // ------------------------------------------------------------------------------- Aspects

    @Test
    fun `angular separation is symmetric and never exceeds 180 degrees`() {
        assertThat(AstroMath.angularSeparation(10.0, 350.0)).isWithin(1e-9).of(20.0)
        assertThat(AstroMath.angularSeparation(350.0, 10.0)).isWithin(1e-9).of(20.0)
        assertThat(AstroMath.angularSeparation(0.0, 180.0)).isWithin(1e-9).of(180.0)
        assertThat(AstroMath.angularSeparation(0.0, 181.0)).isWithin(1e-9).of(179.0)
        assertThat(AstroMath.angularSeparation(45.0, 45.0)).isWithin(1e-9).of(0.0)
    }

    @Test
    fun `aspects are detected inside their orb and rejected outside it`() {
        // Exact trine.
        assertThat(AspectCalculator.detectAspect(0.0, 120.0)?.first).isEqualTo(AspectType.TRINE)
        // Trine with a 5 degree orb: inside the 6 degree allowance.
        assertThat(AspectCalculator.detectAspect(0.0, 125.0)?.first).isEqualTo(AspectType.TRINE)
        // 7 degrees out: past the orb, and not close enough to anything else.
        assertThat(AspectCalculator.detectAspect(0.0, 127.0)).isNull()
        // Square, measured the short way round.
        assertThat(AspectCalculator.detectAspect(350.0, 80.0)?.first).isEqualTo(AspectType.SQUARE)
        // Opposition.
        assertThat(AspectCalculator.detectAspect(15.0, 195.0)?.first)
            .isEqualTo(AspectType.OPPOSITION)
    }

    @Test
    fun `orb is the distance from exact`() {
        val (type, orb) = AspectCalculator.detectAspect(0.0, 123.0)!!
        assertThat(type).isEqualTo(AspectType.TRINE)
        assertThat(orb).isWithin(1e-9).of(3.0)
    }

    @Test
    fun `aspect strength runs from zero at the orb edge to one when exact`() {
        fun trineWithOrb(orb: Double) = AstrologicalAspect(
            first = Planet.SUN,
            second = Planet.MARS,
            type = AspectType.TRINE,
            orb = orb
        )

        assertThat(trineWithOrb(0.0).strength).isWithin(1e-9).of(1.0)
        assertThat(trineWithOrb(AspectType.TRINE.orb).strength).isWithin(1e-9).of(0.0)
        assertThat(trineWithOrb(3.0).strength).isWithin(1e-9).of(0.5)
        assertThat(trineWithOrb(0.5).isExact).isTrue()
        assertThat(trineWithOrb(2.0).isExact).isFalse()
    }

    @Test
    fun `active aspects considers each pair once and sorts by tightness`() {
        val positions = PlanetaryCalculator.positions(julianDay(2026, 8, 31))
        val aspects = AspectCalculator.activeAspects(positions)

        val pairs = aspects.map { setOf(it.first, it.second) }
        assertThat(pairs).containsNoDuplicates()
        assertThat(aspects.map { it.orb }).isInOrder()
        aspects.forEach { assertThat(it.first).isNotEqualTo(it.second) }
    }

    @Test
    fun `elemental balance counts every body exactly once`() {
        val positions = PlanetaryCalculator.positions(julianDay(2026, 8, 31))
        val balance = AspectCalculator.balanceOf(positions)

        assertThat(balance.fire + balance.earth + balance.air + balance.water)
            .isEqualTo(positions.size)
        assertThat(balance.cardinal + balance.fixed + balance.mutable).isEqualTo(positions.size)
    }

    // ------------------------------------------------------------------------- Compatibility

    @Test
    fun `compatibility is symmetric`() {
        ZodiacSign.entries.forEach { first ->
            ZodiacSign.entries.forEach { second ->
                assertThat(CompatibilityCalculator.report(first, second).score)
                    .isEqualTo(CompatibilityCalculator.report(second, first).score)
            }
        }
    }

    @Test
    fun `trines score above squares`() {
        // Aries and Leo are four signs apart: a trine, and both fire.
        val trine = CompatibilityCalculator.report(ZodiacSign.ARIES, ZodiacSign.LEO)
        // Aries and Cancer are three apart: a square, fire against water.
        val square = CompatibilityCalculator.report(ZodiacSign.ARIES, ZodiacSign.CANCER)
        assertThat(trine.score).isGreaterThan(square.score)
    }

    @Test
    fun `every pairing scores within bounds and names a relationship`() {
        ZodiacSign.entries.forEach { first ->
            ZodiacSign.entries.forEach { second ->
                val report = CompatibilityCalculator.report(first, second)
                assertThat(report.score).isAtLeast(0)
                assertThat(report.score).isAtMost(100)
                assertThat(report.relationship).isNotEmpty()
                assertThat(report.summary).contains(first.displayName)
            }
        }
    }

    // ------------------------------------------------------------------------------ Snapshot

    @Test
    fun `snapshot assembles a complete and self consistent sky`() {
        val repository = EphemerisRepository()
        val at = utc(2026, 8, 31, 22, 0)
        val snapshot = repository.snapshot(at)

        assertThat(snapshot.positions).hasSize(Planet.entries.size)
        assertThat(snapshot.timestamp).isEqualTo(at)
        assertThat(snapshot.sunSign).isNotNull()

        // The Moon in the snapshot must match the Moon in the position list.
        val moonPosition = snapshot.positionOf(Planet.MOON)!!
        assertThat(snapshot.moon.sign).isEqualTo(moonPosition.sign)
        assertThat(snapshot.moon.degreeInSign).isWithin(1e-6).of(moonPosition.degreeInSign)

        // Every aspect must reference bodies that are actually in the snapshot.
        snapshot.aspects.forEach { aspect ->
            assertThat(snapshot.positionOf(aspect.first)).isNotNull()
            assertThat(snapshot.positionOf(aspect.second)).isNotNull()
        }
    }

    @Test
    fun `snapshot memoises within the same minute and recomputes across minutes`() {
        val repository = EphemerisRepository()
        val at = utc(2026, 8, 31, 22, 0)

        val first = repository.snapshot(at)
        val sameMinute = repository.snapshot(at + 30_000L)
        val nextHour = repository.snapshot(at + 3_600_000L)

        assertThat(sameMinute).isSameInstanceAs(first)
        assertThat(nextHour).isNotSameInstanceAs(first)
        // The Moon moves about half a degree an hour, so this is a real recomputation.
        assertThat(nextHour.moon.degreeInSign).isNotEqualTo(first.moon.degreeInSign)
    }

    @Test
    fun `rise and set are absent rather than invented when no location is known`() {
        val snapshot = EphemerisRepository().snapshot(utc(2026, 8, 31))
        assertThat(snapshot.moon.riseTime).isNull()
        assertThat(snapshot.moon.setTime).isNull()
    }

    @Test
    fun `formatted position reads as degrees minutes and sign`() {
        val repository = EphemerisRepository()
        val sun = repository.snapshot(utc(2026, 9, 5, 12, 0)).positionOf(Planet.SUN)!!
        assertThat(sun.sign).isEqualTo(ZodiacSign.VIRGO)
        assertThat(sun.formattedPosition).contains("Virgo")
        assertThat(sun.formattedPosition).matches("""\d+° \d{2}' Virgo""")
    }
}
