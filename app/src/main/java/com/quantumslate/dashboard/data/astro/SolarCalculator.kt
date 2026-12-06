package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.data.astro.AstroMath.centuriesSinceJ2000
import com.quantumslate.dashboard.data.astro.AstroMath.normalizeDegrees
import com.quantumslate.dashboard.data.astro.AstroMath.sinDeg

/**
 * The Sun's apparent geocentric position.
 *
 * Meeus, *Astronomical Algorithms*, chapter 25 (low-accuracy solar coordinates). Accurate to
 * roughly 0.01° over the modern era — two orders of magnitude better than this project needs,
 * and cheap enough to compute on every frame if it came to that.
 */
internal object SolarCalculator {

    /** Apparent geocentric ecliptic longitude in degrees, `[0, 360)`. */
    fun apparentLongitude(julianDay: Double): Double {
        val t = centuriesSinceJ2000(julianDay)

        // Geometric mean longitude, referred to the mean equinox of date.
        val meanLongitude = 280.46646 + 36000.76983 * t + 0.0003032 * t * t

        val meanAnomaly = meanAnomaly(t)

        // Equation of the centre — the correction from the mean to the true anomaly.
        val centre = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sinDeg(meanAnomaly) +
            (0.019993 - 0.000101 * t) * sinDeg(2 * meanAnomaly) +
            0.000289 * sinDeg(3 * meanAnomaly)

        val trueLongitude = meanLongitude + centre

        // Nutation and aberration, reduced to the single dominant term.
        val omega = 125.04 - 1934.136 * t
        return normalizeDegrees(trueLongitude - 0.00569 - 0.00478 * sinDeg(omega))
    }

    /** The Sun's mean anomaly in degrees — shared with the lunar phase calculation. */
    fun meanAnomaly(centuries: Double): Double =
        normalizeDegrees(
            357.52911 + 35999.05029 * centuries - 0.0001537 * centuries * centuries
        )
}
