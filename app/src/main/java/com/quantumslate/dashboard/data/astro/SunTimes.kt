package com.quantumslate.dashboard.data.astro

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * Sunrise and sunset from latitude and longitude, with the standard sunrise equation (the
 * solar-transit form used by NOAA's simplified calculator). Accurate to a minute or two, which
 * is far finer than switching a dashboard theme needs, and it needs no network.
 */
object SunTimes {

    data class Result(val sunriseMillis: Long, val sunsetMillis: Long)

    /**
     * @param dayMillis any instant on the day wanted (local noon is safest)
     * @return null during polar day or polar night, when the sun does not cross the horizon
     */
    fun compute(dayMillis: Long, latitude: Double, longitude: Double): Result? {
        val jd = dayMillis / MILLIS_PER_DAY + UNIX_EPOCH_JD
        // The solar day nearest the given instant. (The ceil form of this step picks the next
        // day whenever the instant falls exactly on a Julian noon — caught by the London test.)
        val n = round(jd - J2000 - 0.0009 + longitude / 360.0)
        val meanSolarNoon = n + 0.0009 - longitude / 360.0

        val m = normalize(357.5291 + 0.98560028 * meanSolarNoon)
        val centre = 1.9148 * sinDeg(m) + 0.0200 * sinDeg(2 * m) + 0.0003 * sinDeg(3 * m)
        val eclipticLongitude = normalize(m + centre + 180.0 + 102.9372)
        val transit = J2000 + meanSolarNoon + 0.0053 * sinDeg(m) - 0.0069 * sinDeg(2 * eclipticLongitude)

        val declination = Math.toDegrees(asin(sinDeg(eclipticLongitude) * sinDeg(OBLIQUITY)))
        // -0.833° accounts for refraction and the sun's radius: the moment the upper limb shows.
        val cosHourAngle = (sinDeg(-0.833) - sinDeg(latitude) * sinDeg(declination)) /
            (cosDeg(latitude) * cosDeg(declination))
        if (cosHourAngle < -1.0 || cosHourAngle > 1.0) return null
        val hourAngle = Math.toDegrees(acos(cosHourAngle))

        return Result(
            sunriseMillis = toMillis(transit - hourAngle / 360.0),
            sunsetMillis = toMillis(transit + hourAngle / 360.0)
        )
    }

    private fun toMillis(julianDay: Double): Long = ((julianDay - UNIX_EPOCH_JD) * MILLIS_PER_DAY).toLong()
    private fun normalize(degrees: Double): Double = ((degrees % 360.0) + 360.0) % 360.0
    private fun sinDeg(d: Double) = sin(Math.toRadians(d))
    private fun cosDeg(d: Double) = cos(Math.toRadians(d))

    private const val J2000 = 2451545.0
    private const val UNIX_EPOCH_JD = 2440587.5
    private const val MILLIS_PER_DAY = 86_400_000.0
    private const val OBLIQUITY = 23.4397
}
