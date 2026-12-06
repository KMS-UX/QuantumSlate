package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.data.astro.AstroMath.normalizeDegrees
import com.quantumslate.dashboard.domain.model.ZodiacSign

/**
 * Mapping between ecliptic longitude, calendar dates and the twelve signs.
 *
 * This is the tropical zodiac: 0° Aries is the vernal equinox, not the constellation. The
 * two diverge by about 24° today, which is why sign placement must use longitude referred to
 * the equinox of date rather than J2000 — see [PlanetaryCalculator].
 */
object Zodiac {

    private const val DEGREES_PER_SIGN = 30.0

    /** The sign containing [eclipticLongitude]. Wraps, so any real value is valid input. */
    fun signFor(eclipticLongitude: Double): ZodiacSign {
        val index = (normalizeDegrees(eclipticLongitude) / DEGREES_PER_SIGN).toInt()
        return ZodiacSign.entries[index.coerceIn(0, 11)]
    }

    /** Position within the sign, `[0, 30)`. */
    fun degreeInSign(eclipticLongitude: Double): Double =
        normalizeDegrees(eclipticLongitude) % DEGREES_PER_SIGN

    /**
     * The sun sign for a calendar date, by the conventional boundaries.
     *
     * These are the fixed dates almanacs print, not a computation — the true ingress moves by
     * up to a day either way between leap years. Use [signFor] with a computed solar longitude
     * when the exact answer matters; use this when a birthday is all that is known.
     */
    fun signForDate(month: Int, day: Int): ZodiacSign {
        require(month in 1..12) { "month must be 1..12, was $month" }
        require(day in 1..31) { "day must be 1..31, was $day" }

        return when (month) {
            1 -> if (day <= 19) ZodiacSign.CAPRICORN else ZodiacSign.AQUARIUS
            2 -> if (day <= 18) ZodiacSign.AQUARIUS else ZodiacSign.PISCES
            3 -> if (day <= 20) ZodiacSign.PISCES else ZodiacSign.ARIES
            4 -> if (day <= 19) ZodiacSign.ARIES else ZodiacSign.TAURUS
            5 -> if (day <= 20) ZodiacSign.TAURUS else ZodiacSign.GEMINI
            6 -> if (day <= 20) ZodiacSign.GEMINI else ZodiacSign.CANCER
            7 -> if (day <= 22) ZodiacSign.CANCER else ZodiacSign.LEO
            8 -> if (day <= 22) ZodiacSign.LEO else ZodiacSign.VIRGO
            9 -> if (day <= 22) ZodiacSign.VIRGO else ZodiacSign.LIBRA
            10 -> if (day <= 22) ZodiacSign.LIBRA else ZodiacSign.SCORPIO
            11 -> if (day <= 21) ZodiacSign.SCORPIO else ZodiacSign.SAGITTARIUS
            else -> if (day <= 21) ZodiacSign.SAGITTARIUS else ZodiacSign.CAPRICORN
        }
    }
}
