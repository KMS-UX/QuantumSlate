package com.quantumslate.dashboard.data.astro

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared angular and time primitives for the ephemeris.
 *
 * All angles are degrees unless a name says otherwise; trigonometric helpers here take and
 * return degrees so the calculator code reads like the published formulae it implements.
 */
internal object AstroMath {

    /** Julian Day number of the J2000.0 epoch (2000 Jan 1, 12:00 TT). */
    const val J2000 = 2451545.0

    /** Mean synodic month — new moon to new moon, in days. */
    const val SYNODIC_MONTH = 29.530588853

    /** Julian Day of the Unix epoch (1970 Jan 1, 00:00 UTC). */
    private const val UNIX_EPOCH_JD = 2440587.5

    private const val MILLIS_PER_DAY = 86_400_000.0

    /**
     * Julian Day for an epoch-millis instant.
     *
     * UTC is used directly rather than converted to Terrestrial Time. The offset is ~70
     * seconds, which moves the Moon by ~0.03° and the planets by far less — an order of
     * magnitude inside the ±0.5° tolerance this ephemeris is built to.
     */
    fun julianDay(epochMillis: Long): Double = epochMillis / MILLIS_PER_DAY + UNIX_EPOCH_JD

    /** Inverse of [julianDay]. */
    fun epochMillis(julianDay: Double): Long =
        ((julianDay - UNIX_EPOCH_JD) * MILLIS_PER_DAY).toLong()

    /** Julian centuries since J2000.0. */
    fun centuriesSinceJ2000(julianDay: Double): Double = (julianDay - J2000) / 36525.0

    /** Reduce an angle to `[0, 360)`. */
    fun normalizeDegrees(degrees: Double): Double {
        val wrapped = degrees % 360.0
        return if (wrapped < 0) wrapped + 360.0 else wrapped
    }

    /** Reduce an angle to `(-180, 180]` — the signed form Kepler's equation wants. */
    fun normalizeSigned(degrees: Double): Double {
        val wrapped = normalizeDegrees(degrees)
        return if (wrapped > 180.0) wrapped - 360.0 else wrapped
    }

    /**
     * Smallest angle between two longitudes, in `[0, 180]`.
     *
     * Direction is discarded: 350° and 10° are 20° apart.
     */
    fun angularSeparation(first: Double, second: Double): Double {
        val diff = abs(normalizeDegrees(first) - normalizeDegrees(second))
        return if (diff > 180.0) 360.0 - diff else diff
    }

    fun sinDeg(degrees: Double): Double = sin(Math.toRadians(degrees))

    fun cosDeg(degrees: Double): Double = cos(Math.toRadians(degrees))

    /**
     * Mean obliquity of the ecliptic (Meeus 22.2), in degrees.
     *
     * Needed to convert ecliptic coordinates to equatorial for rise/set work.
     */
    fun obliquity(centuries: Double): Double =
        23.439291 - 0.0130042 * centuries -
            1.64e-7 * centuries * centuries +
            5.04e-7 * centuries * centuries * centuries

    /**
     * Solve Kepler's equation `M = E - e·sin E` for the eccentric anomaly.
     *
     * Newton–Raphson, with [meanAnomaly] and the result in degrees and [eccentricity]
     * dimensionless. Six iterations converges to well under a milliarcsecond for every
     * eccentricity in the solar system — Pluto's 0.249 is the worst case here and settles
     * in three.
     */
    fun solveKepler(meanAnomaly: Double, eccentricity: Double): Double {
        val m = normalizeSigned(meanAnomaly)
        val eStar = Math.toDegrees(eccentricity)
        var eccentricAnomaly = m + eStar * sinDeg(m)
        repeat(6) {
            val deltaM = m - (eccentricAnomaly - eStar * sinDeg(eccentricAnomaly))
            val deltaE = deltaM / (1.0 - eccentricity * cosDeg(eccentricAnomaly))
            eccentricAnomaly += deltaE
            if (abs(deltaE) < 1e-9) return eccentricAnomaly
        }
        return eccentricAnomaly
    }

    /**
     * Greenwich mean sidereal time in degrees (Meeus 12.4).
     */
    fun greenwichMeanSiderealTime(julianDay: Double): Double {
        val t = centuriesSinceJ2000(julianDay)
        val theta = 280.46061837 +
            360.98564736629 * (julianDay - J2000) +
            0.000387933 * t * t -
            t * t * t / 38_710_000.0
        return normalizeDegrees(theta)
    }
}
