package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.data.astro.AstroMath.SYNODIC_MONTH
import com.quantumslate.dashboard.data.astro.AstroMath.centuriesSinceJ2000
import com.quantumslate.dashboard.data.astro.AstroMath.cosDeg
import com.quantumslate.dashboard.data.astro.AstroMath.greenwichMeanSiderealTime
import com.quantumslate.dashboard.data.astro.AstroMath.normalizeDegrees
import com.quantumslate.dashboard.data.astro.AstroMath.obliquity
import com.quantumslate.dashboard.data.astro.AstroMath.sinDeg
import com.quantumslate.dashboard.domain.model.MoonInfo
import com.quantumslate.dashboard.domain.model.MoonPhase
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.tan

/**
 * The Moon's position and phase.
 *
 * Meeus, *Astronomical Algorithms*, chapters 47 (position) and 48 (illuminated fraction),
 * truncated to the periodic terms above roughly 0.01°. That yields ~0.15° in longitude —
 * comfortably inside the ±0.5° this project fixed as its tolerance, and far inside the 30°
 * that would change a sign placement.
 *
 * Retaining the full 60-term table would buy accuracy nothing here consumes.
 */
internal object MoonCalculator {

    /**
     * Standard altitude of the Moon's centre at rise and set (Meeus 15.1): refraction and
     * mean parallax net out to a little above the horizon rather than below it.
     */
    private const val RISE_SET_ALTITUDE = 0.125

    /** Apparent geocentric ecliptic longitude in degrees, `[0, 360)`. */
    fun longitude(julianDay: Double): Double {
        val t = centuriesSinceJ2000(julianDay)
        val a = Arguments(t)

        val sum = 6.288774 * sinDeg(a.moonAnomaly) +
            1.274027 * sinDeg(2 * a.elongation - a.moonAnomaly) +
            0.658314 * sinDeg(2 * a.elongation) +
            0.213618 * sinDeg(2 * a.moonAnomaly) +
            -0.185116 * sinDeg(a.sunAnomaly) +
            -0.114332 * sinDeg(2 * a.latitudeArgument) +
            0.058793 * sinDeg(2 * a.elongation - 2 * a.moonAnomaly) +
            0.057066 * sinDeg(2 * a.elongation - a.sunAnomaly - a.moonAnomaly) +
            0.053322 * sinDeg(2 * a.elongation + a.moonAnomaly) +
            0.045758 * sinDeg(2 * a.elongation - a.sunAnomaly) +
            -0.040923 * sinDeg(a.sunAnomaly - a.moonAnomaly) +
            -0.034720 * sinDeg(a.elongation) +
            -0.030383 * sinDeg(a.sunAnomaly + a.moonAnomaly) +
            0.015327 * sinDeg(2 * a.elongation - 2 * a.latitudeArgument) +
            -0.012528 * sinDeg(a.moonAnomaly + 2 * a.latitudeArgument) +
            0.010980 * sinDeg(a.moonAnomaly - 2 * a.latitudeArgument) +
            0.010675 * sinDeg(4 * a.elongation - a.moonAnomaly) +
            0.010034 * sinDeg(3 * a.moonAnomaly) +
            0.008548 * sinDeg(4 * a.elongation - 2 * a.moonAnomaly)

        return normalizeDegrees(a.meanLongitude + sum)
    }

    /** Ecliptic latitude in degrees — needed for rise and set, not for sign placement. */
    fun latitude(julianDay: Double): Double {
        val t = centuriesSinceJ2000(julianDay)
        val a = Arguments(t)

        return 5.128122 * sinDeg(a.latitudeArgument) +
            0.280602 * sinDeg(a.moonAnomaly + a.latitudeArgument) +
            0.277693 * sinDeg(a.moonAnomaly - a.latitudeArgument) +
            0.173237 * sinDeg(2 * a.elongation - a.latitudeArgument) +
            0.055413 * sinDeg(2 * a.elongation - a.moonAnomaly + a.latitudeArgument) +
            0.046271 * sinDeg(2 * a.elongation - a.moonAnomaly - a.latitudeArgument) +
            0.032573 * sinDeg(2 * a.elongation + a.latitudeArgument) +
            0.017198 * sinDeg(2 * a.moonAnomaly + a.latitudeArgument) +
            0.009266 * sinDeg(2 * a.elongation + a.moonAnomaly - a.latitudeArgument) +
            0.008822 * sinDeg(2 * a.moonAnomaly - a.latitudeArgument) +
            0.008216 * sinDeg(2 * a.elongation - a.sunAnomaly - a.latitudeArgument) +
            0.004324 * sinDeg(2 * a.elongation - 2 * a.moonAnomaly - a.latitudeArgument)
    }

    /**
     * Phase angle in degrees (Meeus 48.4): 0° at full, 180° at new.
     *
     * This is the Sun–Moon–Earth angle, not the elongation, and it is what the illuminated
     * fraction actually depends on.
     */
    fun phaseAngle(julianDay: Double): Double {
        val t = centuriesSinceJ2000(julianDay)
        val a = Arguments(t)

        return normalizeDegrees(
            180.0 - a.elongation -
                6.289 * sinDeg(a.moonAnomaly) +
                2.100 * sinDeg(a.sunAnomaly) -
                1.274 * sinDeg(2 * a.elongation - a.moonAnomaly) -
                0.658 * sinDeg(2 * a.elongation) -
                0.214 * sinDeg(2 * a.moonAnomaly) -
                0.110 * sinDeg(a.elongation)
        )
    }

    /** Illuminated fraction of the disc, `0.0`–`1.0`. */
    fun illuminatedFraction(julianDay: Double): Double =
        (1.0 + cos(Math.toRadians(phaseAngle(julianDay)))) / 2.0

    /**
     * Elongation east of the Sun in degrees, `[0, 360)`.
     *
     * 0° is new, 180° is full, and the value increases monotonically through the month — which
     * is what makes it, not the phase angle, the right thing to derive age and waxing from.
     */
    fun elongation(julianDay: Double): Double =
        normalizeDegrees(longitude(julianDay) - SolarCalculator.apparentLongitude(julianDay))

    /**
     * Everything the Moon widget needs at [epochMillis].
     *
     * [latitude] and [longitude] are the observer's, in degrees with east and north positive.
     * Pass null for both when no location is known — rise and set come back null rather than
     * being invented for an arbitrary city.
     */
    fun moonInfo(
        epochMillis: Long,
        observerLatitude: Double? = null,
        observerLongitude: Double? = null
    ): MoonInfo {
        val jd = AstroMath.julianDay(epochMillis)
        val elongation = elongation(jd)
        val eclipticLongitude = longitude(jd)
        val sign = Zodiac.signFor(eclipticLongitude)

        val riseSet = if (observerLatitude != null && observerLongitude != null) {
            riseAndSet(epochMillis, observerLatitude, observerLongitude)
        } else {
            null to null
        }

        return MoonInfo(
            phase = phaseFor(elongation),
            illuminationPercent = Math.round(illuminatedFraction(jd) * 100).toInt(),
            ageDays = elongation / 360.0 * SYNODIC_MONTH,
            sign = sign,
            degreeInSign = eclipticLongitude - sign.startLongitude,
            elongationDegrees = elongation,
            daysToFullMoon = normalizeDegrees(180.0 - elongation) / 360.0 * SYNODIC_MONTH,
            daysToNewMoon = normalizeDegrees(360.0 - elongation) / 360.0 * SYNODIC_MONTH,
            riseTime = riseSet.first,
            setTime = riseSet.second
        )
    }

    /** The eight-phase classification, by 45° arcs of elongation centred on the named phase. */
    fun phaseFor(elongationDegrees: Double): MoonPhase {
        val e = normalizeDegrees(elongationDegrees)
        return when {
            e < 22.5 || e >= 337.5 -> MoonPhase.NEW
            e < 67.5 -> MoonPhase.WAXING_CRESCENT
            e < 112.5 -> MoonPhase.FIRST_QUARTER
            e < 157.5 -> MoonPhase.WAXING_GIBBOUS
            e < 202.5 -> MoonPhase.FULL
            e < 247.5 -> MoonPhase.WANING_GIBBOUS
            e < 292.5 -> MoonPhase.LAST_QUARTER
            else -> MoonPhase.WANING_CRESCENT
        }
    }

    /**
     * Geocentric altitude of the Moon above the horizon, in degrees.
     *
     * Topocentric parallax is not applied; it displaces the Moon by up to ~1°, which matters
     * for an occultation prediction and not for the minute a rise time is displayed to.
     */
    fun altitude(julianDay: Double, observerLatitude: Double, observerLongitude: Double): Double {
        val lambda = longitude(julianDay)
        val beta = latitude(julianDay)
        val epsilon = obliquity(centuriesSinceJ2000(julianDay))

        val rightAscension = Math.toDegrees(
            atan2(
                sinDeg(lambda) * cosDeg(epsilon) - tan(Math.toRadians(beta)) * sinDeg(epsilon),
                cosDeg(lambda)
            )
        )
        val declination = Math.toDegrees(
            asin(
                (sinDeg(beta) * cosDeg(epsilon) + cosDeg(beta) * sinDeg(epsilon) * sinDeg(lambda))
                    .coerceIn(-1.0, 1.0)
            )
        )

        val localSidereal = greenwichMeanSiderealTime(julianDay) + observerLongitude
        val hourAngle = normalizeDegrees(localSidereal - rightAscension)

        // Clamped because the sum is within [-1, 1] mathematically but can exceed it by an ulp
        // when the Moon passes near the zenith, and asin of 1.0000000000000002 is NaN. A NaN
        // altitude makes every comparison in riseAndSet false, so the day would silently report
        // no moonrise rather than fail.
        return Math.toDegrees(
            asin(
                (
                    sinDeg(observerLatitude) * sinDeg(declination) +
                        cosDeg(observerLatitude) * cosDeg(declination) * cosDeg(hourAngle)
                    ).coerceIn(-1.0, 1.0)
            )
        )
    }

    /**
     * First rise and first set in the 24 hours following [fromMillis].
     *
     * Altitude is sampled every ten minutes and zero crossings of `altitude − h0` are
     * interpolated linearly. At ten-minute steps the Moon moves ~0.1° in altitude, so linear
     * interpolation is accurate to well under a minute — and unlike a closed-form solution it
     * degrades gracefully at high latitudes, simply finding no crossing when the Moon never
     * rises.
     */
    fun riseAndSet(
        fromMillis: Long,
        observerLatitude: Double,
        observerLongitude: Double
    ): Pair<Long?, Long?> {
        val stepMillis = 10 * 60 * 1000L
        val steps = (24 * 60 / 10)

        var rise: Long? = null
        var set: Long? = null

        var previousMillis = fromMillis
        var previous = altitude(
            AstroMath.julianDay(previousMillis), observerLatitude, observerLongitude
        ) - RISE_SET_ALTITUDE

        for (i in 1..steps) {
            val currentMillis = fromMillis + i * stepMillis
            val current = altitude(
                AstroMath.julianDay(currentMillis), observerLatitude, observerLongitude
            ) - RISE_SET_ALTITUDE

            if (previous < 0 && current >= 0 && rise == null) {
                rise = interpolateCrossing(previousMillis, previous, currentMillis, current)
            } else if (previous >= 0 && current < 0 && set == null) {
                set = interpolateCrossing(previousMillis, previous, currentMillis, current)
            }

            if (rise != null && set != null) break
            previousMillis = currentMillis
            previous = current
        }

        return rise to set
    }

    /**
     * The instant between two samples at which altitude crosses the rise/set threshold.
     *
     * [riseAndSet] only ever passes samples that straddle the horizon, so the divisor
     * `firstAltitude - secondAltitude` is strictly non-zero *there* — one sample is negative and
     * the other is not. But that invariant lives at the call site, not in this function, and the
     * failure mode if it is ever loosened is ugly out of proportion to the cause: the division
     * yields `Infinity` or `NaN`, `NaN.toLong()` is `0`, and the dashboard prints a moonrise of
     * 1 January 1970 without anything having thrown.
     *
     * So the function is total instead of merely safe-in-context. Equal or non-finite samples
     * collapse to [firstMillis], and the fraction is clamped into the bracket, so the result is
     * always an instant between the two samples whatever it is handed. `internal` rather than
     * private so that degradation can be pinned by a test; nothing else calls it.
     */
    internal fun interpolateCrossing(
        firstMillis: Long,
        firstAltitude: Double,
        secondMillis: Long,
        secondAltitude: Double
    ): Long {
        val span = firstAltitude - secondAltitude
        if (span == 0.0 || !span.isFinite()) return firstMillis

        val fraction = (firstAltitude / span).coerceIn(0.0, 1.0)
        return firstMillis + ((secondMillis - firstMillis) * fraction).toLong()
    }

    /**
     * The five fundamental lunar arguments (Meeus 47.1–47.5), all in degrees.
     *
     * Computed once per instant and shared between the longitude, latitude and phase series.
     */
    private class Arguments(t: Double) {
        val meanLongitude = normalizeDegrees(
            218.3164477 + 481267.88123421 * t - 0.0015786 * t * t +
                t * t * t / 538841.0 - t * t * t * t / 65194000.0
        )
        val elongation = normalizeDegrees(
            297.8501921 + 445267.1114034 * t - 0.0018819 * t * t +
                t * t * t / 545868.0 - t * t * t * t / 113065000.0
        )
        val sunAnomaly = normalizeDegrees(
            357.5291092 + 35999.0502909 * t - 0.0001536 * t * t + t * t * t / 24490000.0
        )
        val moonAnomaly = normalizeDegrees(
            134.9633964 + 477198.8675055 * t + 0.0087414 * t * t +
                t * t * t / 69699.0 - t * t * t * t / 14712000.0
        )
        val latitudeArgument = normalizeDegrees(
            93.2720950 + 483202.0175233 * t - 0.0036539 * t * t -
                t * t * t / 3526000.0 + t * t * t * t / 863310000.0
        )
    }
}
