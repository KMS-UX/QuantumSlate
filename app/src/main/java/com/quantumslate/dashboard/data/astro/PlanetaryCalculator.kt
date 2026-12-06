package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.data.astro.AstroMath.centuriesSinceJ2000
import com.quantumslate.dashboard.data.astro.AstroMath.cosDeg
import com.quantumslate.dashboard.data.astro.AstroMath.normalizeDegrees
import com.quantumslate.dashboard.data.astro.AstroMath.sinDeg
import com.quantumslate.dashboard.data.astro.AstroMath.solveKepler
import com.quantumslate.dashboard.domain.model.Planet
import com.quantumslate.dashboard.domain.model.PlanetaryPosition
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Geocentric ecliptic longitudes for the classical bodies.
 *
 * Keplerian elements with linear rates, from the JPL/Caltech *Approximate Positions of the
 * Planets* tables (Standish). Valid 1800–2050 to within about 0.1° for the inner planets and
 * 0.5° for the outer ones — chosen over a full VSOP87 expansion because sign placement needs
 * 30° of resolution, and the error budget this project fixed is ±0.5°.
 *
 * The Sun and Moon do not come from this table: the Sun is [SolarCalculator] and the Moon is
 * [MoonCalculator], both of which are more accurate than the Keplerian approximation would be.
 */
internal object PlanetaryCalculator {

    /**
     * General precession in longitude, degrees per Julian century.
     *
     * The orbital elements are referred to the J2000 ecliptic; the tropical zodiac is referred
     * to the equinox of date. Without this term every planet would sit ~0.4° from where an
     * ephemeris prints it in 2026, and the gap grows by a degree every 72 years.
     */
    private const val PRECESSION_PER_CENTURY = 1.396971

    /** One day, in Julian centuries — the step used to detect retrograde motion. */
    private const val ONE_DAY_IN_CENTURIES = 1.0 / 36525.0

    /**
     * Orbital elements at J2000 and their rates per Julian century.
     *
     * Angles in degrees, [semiMajorAxis] in astronomical units.
     */
    private data class Elements(
        val semiMajorAxis: Double, val semiMajorAxisRate: Double,
        val eccentricity: Double, val eccentricityRate: Double,
        val inclination: Double, val inclinationRate: Double,
        val meanLongitude: Double, val meanLongitudeRate: Double,
        val longitudeOfPerihelion: Double, val longitudeOfPerihelionRate: Double,
        val longitudeOfAscendingNode: Double, val longitudeOfAscendingNodeRate: Double
    )

    private val MERCURY = Elements(
        0.38709927, 0.00000037, 0.20563593, 0.00001906, 7.00497902, -0.00594749,
        252.25032350, 149472.67411175, 77.45779628, 0.16047689, 48.33076593, -0.12534081
    )
    private val VENUS = Elements(
        0.72333566, 0.00000390, 0.00677672, -0.00004107, 3.39467605, -0.00078890,
        181.97909950, 58517.81538729, 131.60246718, 0.00268329, 76.67984255, -0.27769418
    )

    /** Earth–Moon barycentre; the observer's own orbit, needed to make positions geocentric. */
    private val EARTH = Elements(
        1.00000261, 0.00000562, 0.01671123, -0.00004392, -0.00001531, -0.01294668,
        100.46457166, 35999.37244981, 102.93768193, 0.32327364, 0.0, 0.0
    )
    private val MARS = Elements(
        1.52371034, 0.00001847, 0.09339410, 0.00007882, 1.84969142, -0.00813131,
        -4.55343205, 19140.30268499, -23.94362959, 0.44441088, 49.55953891, -0.29257343
    )
    private val JUPITER = Elements(
        5.20288700, -0.00011607, 0.04838624, -0.00013253, 1.30439695, -0.00183714,
        34.39644051, 3034.74612775, 14.72847983, 0.21252668, 100.47390909, 0.20469106
    )
    private val SATURN = Elements(
        9.53667594, -0.00125060, 0.05386179, -0.00050991, 2.48599187, 0.00193609,
        49.95424423, 1222.49362201, 92.59887831, -0.41897216, 113.66242448, -0.28867794
    )
    private val URANUS = Elements(
        19.18916464, -0.00196176, 0.04725744, -0.00004397, 0.77263783, -0.00242939,
        313.23810451, 428.48202785, 170.95427630, 0.40805281, 74.01692503, 0.04240589
    )
    private val NEPTUNE = Elements(
        30.06992276, 0.00026291, 0.00859048, 0.00005105, 1.77004347, 0.00035372,
        -55.12002969, 218.45945325, 44.96476227, -0.32241464, 131.78422574, -0.00508664
    )
    private val PLUTO = Elements(
        39.48211675, -0.00031596, 0.24882730, 0.00005170, 17.14001206, 0.00004818,
        238.92903833, 145.20780515, 224.06891629, -0.04062942, 110.30393684, -0.01183482
    )

    private fun elementsFor(planet: Planet): Elements? = when (planet) {
        Planet.MERCURY -> MERCURY
        Planet.VENUS -> VENUS
        Planet.MARS -> MARS
        Planet.JUPITER -> JUPITER
        Planet.SATURN -> SATURN
        Planet.URANUS -> URANUS
        Planet.NEPTUNE -> NEPTUNE
        Planet.PLUTO -> PLUTO
        // Handled by their own, more accurate calculators.
        Planet.SUN, Planet.MOON -> null
    }

    /** A heliocentric position in the J2000 ecliptic frame, in astronomical units. */
    private data class Vector(val x: Double, val y: Double, val z: Double)

    /**
     * Apparent geocentric ecliptic longitude of [planet], in degrees `[0, 360)`, referred to
     * the equinox of date.
     */
    fun longitude(planet: Planet, julianDay: Double): Double = when (planet) {
        Planet.SUN -> SolarCalculator.apparentLongitude(julianDay)
        Planet.MOON -> MoonCalculator.longitude(julianDay)
        else -> {
            val t = centuriesSinceJ2000(julianDay)
            val elements = elementsFor(planet)!!
            val body = heliocentric(elements, t)
            val earth = heliocentric(EARTH, t)
            val dx = body.x - earth.x
            val dy = body.y - earth.y
            normalizeDegrees(Math.toDegrees(atan2(dy, dx)) + precession(t))
        }
    }

    /**
     * True when [planet] is moving backwards through the zodiac at [julianDay].
     *
     * Determined by finite difference over one day rather than by a velocity formula: it is
     * exact at the level that matters, and it cannot disagree with the longitude the widget
     * is simultaneously displaying.
     *
     * The Sun and Moon never retrograde as seen from Earth.
     */
    fun isRetrograde(planet: Planet, julianDay: Double): Boolean {
        if (planet == Planet.SUN || planet == Planet.MOON) return false
        val today = longitude(planet, julianDay)
        val yesterday = longitude(planet, julianDay - 1.0)
        // Signed difference, so a wrap across 0° does not read as a year of backward motion.
        return AstroMath.normalizeSigned(today - yesterday) < 0
    }

    /** Every body's position at [julianDay], in zodiacal order of the [Planet] enum. */
    fun positions(julianDay: Double): List<PlanetaryPosition> =
        Planet.entries.map { planet ->
            val longitude = longitude(planet, julianDay)
            val sign = Zodiac.signFor(longitude)
            PlanetaryPosition(
                planet = planet,
                eclipticLongitude = longitude,
                sign = sign,
                degreeInSign = Zodiac.degreeInSign(longitude),
                isRetrograde = isRetrograde(planet, julianDay)
            )
        }

    private fun precession(centuries: Double): Double =
        PRECESSION_PER_CENTURY * centuries + 0.0003086 * centuries * centuries

    /**
     * Heliocentric rectangular coordinates in the J2000 ecliptic frame.
     *
     * Standard Keplerian reduction: propagate the elements to the epoch, solve Kepler's
     * equation for the eccentric anomaly, build the position in the orbital plane, then rotate
     * by argument of perihelion, inclination and ascending node.
     */
    private fun heliocentric(elements: Elements, centuries: Double): Vector {
        val a = elements.semiMajorAxis + elements.semiMajorAxisRate * centuries
        val e = elements.eccentricity + elements.eccentricityRate * centuries
        val inclination = elements.inclination + elements.inclinationRate * centuries
        val meanLongitude = elements.meanLongitude + elements.meanLongitudeRate * centuries
        val perihelion = elements.longitudeOfPerihelion +
            elements.longitudeOfPerihelionRate * centuries
        val ascendingNode = elements.longitudeOfAscendingNode +
            elements.longitudeOfAscendingNodeRate * centuries

        val argumentOfPerihelion = perihelion - ascendingNode
        val eccentricAnomaly = solveKepler(meanLongitude - perihelion, e)

        // Position in the orbital plane, perihelion along +x.
        val xOrbital = a * (cosDeg(eccentricAnomaly) - e)
        val yOrbital = a * sqrt(1.0 - e * e) * sinDeg(eccentricAnomaly)

        val cosArgument = cosDeg(argumentOfPerihelion)
        val sinArgument = sinDeg(argumentOfPerihelion)
        val cosNode = cosDeg(ascendingNode)
        val sinNode = sinDeg(ascendingNode)
        val cosInclination = cosDeg(inclination)
        val sinInclination = sinDeg(inclination)

        return Vector(
            x = (cosArgument * cosNode - sinArgument * sinNode * cosInclination) * xOrbital +
                (-sinArgument * cosNode - cosArgument * sinNode * cosInclination) * yOrbital,
            y = (cosArgument * sinNode + sinArgument * cosNode * cosInclination) * xOrbital +
                (-sinArgument * sinNode + cosArgument * cosNode * cosInclination) * yOrbital,
            z = (sinArgument * sinInclination) * xOrbital +
                (cosArgument * sinInclination) * yOrbital
        )
    }
}
