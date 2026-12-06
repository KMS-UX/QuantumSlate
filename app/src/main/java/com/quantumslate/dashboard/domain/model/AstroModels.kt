package com.quantumslate.dashboard.domain.model

/**
 * Domain models for the computed sky.
 *
 * Everything here is derived from [com.quantumslate.dashboard.data.astro] calculators —
 * deterministic arithmetic over a timestamp, with no network call and no API key. Nothing in
 * this file may ever be produced by a language model; interpretation of these values is a
 * separate concern (see `data.insight`).
 */

enum class Element { FIRE, EARTH, AIR, WATER }

enum class Modality { CARDINAL, FIXED, MUTABLE }

enum class Polarity { POSITIVE, NEGATIVE }

/**
 * The twelve tropical signs, in zodiacal order.
 *
 * [startLongitude] is the sign's ecliptic longitude boundary; each sign spans exactly 30°.
 */
enum class ZodiacSign(
    val displayName: String,
    val symbol: String,
    val element: Element,
    val modality: Modality,
    val traditionalRuler: String,
    val modernRuler: String,
    val dateRange: String
) {
    ARIES("Aries", "♈", Element.FIRE, Modality.CARDINAL, "Mars", "Mars", "Mar 21 – Apr 19"),
    TAURUS("Taurus", "♉", Element.EARTH, Modality.FIXED, "Venus", "Venus", "Apr 20 – May 20"),
    GEMINI("Gemini", "♊", Element.AIR, Modality.MUTABLE, "Mercury", "Mercury", "May 21 – Jun 20"),
    CANCER("Cancer", "♋", Element.WATER, Modality.CARDINAL, "Moon", "Moon", "Jun 21 – Jul 22"),
    LEO("Leo", "♌", Element.FIRE, Modality.FIXED, "Sun", "Sun", "Jul 23 – Aug 22"),
    VIRGO("Virgo", "♍", Element.EARTH, Modality.MUTABLE, "Mercury", "Mercury", "Aug 23 – Sep 22"),
    LIBRA("Libra", "♎", Element.AIR, Modality.CARDINAL, "Venus", "Venus", "Sep 23 – Oct 22"),
    SCORPIO("Scorpio", "♏", Element.WATER, Modality.FIXED, "Mars", "Pluto", "Oct 23 – Nov 21"),
    SAGITTARIUS("Sagittarius", "♐", Element.FIRE, Modality.MUTABLE, "Jupiter", "Jupiter", "Nov 22 – Dec 21"),
    CAPRICORN("Capricorn", "♑", Element.EARTH, Modality.CARDINAL, "Saturn", "Saturn", "Dec 22 – Jan 19"),
    AQUARIUS("Aquarius", "♒", Element.AIR, Modality.FIXED, "Saturn", "Uranus", "Jan 20 – Feb 18"),
    PISCES("Pisces", "♓", Element.WATER, Modality.MUTABLE, "Jupiter", "Neptune", "Feb 19 – Mar 20");

    val startLongitude: Double get() = ordinal * 30.0

    val endLongitude: Double get() = startLongitude + 30.0

    val polarity: Polarity
        get() = when (element) {
            Element.FIRE, Element.AIR -> Polarity.POSITIVE
            Element.EARTH, Element.WATER -> Polarity.NEGATIVE
        }
}

/** The bodies the app places. "Planet" is used in the astrological sense — Sun and Moon included. */
enum class Planet(val displayName: String, val symbol: String) {
    SUN("Sun", "☉"),
    MOON("Moon", "☽"),
    MERCURY("Mercury", "☿"),
    VENUS("Venus", "♀"),
    MARS("Mars", "♂"),
    JUPITER("Jupiter", "♃"),
    SATURN("Saturn", "♄"),
    URANUS("Uranus", "♅"),
    NEPTUNE("Neptune", "♆"),
    PLUTO("Pluto", "♇")
}

/**
 * One body's position at an instant.
 *
 * [eclipticLongitude] is geocentric apparent longitude in degrees, `[0, 360)`. [degreeInSign]
 * is the same value reduced into its 30° sign.
 */
data class PlanetaryPosition(
    val planet: Planet,
    val eclipticLongitude: Double,
    val sign: ZodiacSign,
    val degreeInSign: Double,
    val isRetrograde: Boolean
) {
    val displayName: String get() = planet.displayName
    val symbol: String get() = planet.symbol
    val element: Element get() = sign.element

    /** e.g. `"14° 32' Virgo"`. */
    val formattedPosition: String
        get() {
            val degrees = degreeInSign.toInt()
            val minutes = ((degreeInSign - degrees) * 60).toInt()
            return "$degrees° ${minutes.toString().padStart(2, '0')}' ${sign.displayName}"
        }
}

/** The classical Ptolemaic aspects, plus the modern quincunx. */
enum class AspectType(
    val displayName: String,
    val exactAngle: Double,
    val orb: Double,
    val nature: AspectNature,
    val symbol: String
) {
    CONJUNCTION("Conjunction", 0.0, 8.0, AspectNature.NEUTRAL, "☌"),
    SEXTILE("Sextile", 60.0, 4.0, AspectNature.HARMONIOUS, "⚹"),
    SQUARE("Square", 90.0, 6.0, AspectNature.DYNAMIC, "□"),
    TRINE("Trine", 120.0, 6.0, AspectNature.HARMONIOUS, "△"),
    QUINCUNX("Quincunx", 150.0, 2.0, AspectNature.DYNAMIC, "⚻"),
    OPPOSITION("Opposition", 180.0, 8.0, AspectNature.DYNAMIC, "☍")
}

enum class AspectNature { HARMONIOUS, DYNAMIC, NEUTRAL }

/**
 * An active angular relationship between two bodies.
 *
 * [orb] is how far from exact the aspect is, in degrees — smaller is stronger.
 */
data class AstrologicalAspect(
    val first: Planet,
    val second: Planet,
    val type: AspectType,
    val orb: Double
) {
    val nature: AspectNature get() = type.nature

    /** 0.0 at the edge of orb, 1.0 when exact. Used to weight derived scores. */
    val strength: Double get() = (1.0 - (orb / type.orb)).coerceIn(0.0, 1.0)

    val isExact: Boolean get() = orb < 1.0
}

/** Eight-phase lunar classification. */
enum class MoonPhase(val displayName: String) {
    NEW("New Moon"),
    WAXING_CRESCENT("Waxing Crescent"),
    FIRST_QUARTER("First Quarter"),
    WAXING_GIBBOUS("Waxing Gibbous"),
    FULL("Full Moon"),
    WANING_GIBBOUS("Waning Gibbous"),
    LAST_QUARTER("Last Quarter"),
    WANING_CRESCENT("Waning Crescent")
}

/**
 * The Moon at an instant.
 *
 * [riseTime] and [setTime] are epoch millis and are null when no observer location is known,
 * or when the Moon genuinely does not rise or set that day at that latitude.
 */
data class MoonInfo(
    val phase: MoonPhase,
    val illuminationPercent: Int,
    val ageDays: Double,
    val sign: ZodiacSign,
    val degreeInSign: Double,
    val elongationDegrees: Double,
    val daysToFullMoon: Double,
    val daysToNewMoon: Double,
    val riseTime: Long? = null,
    val setTime: Long? = null
) {
    val isWaxing: Boolean get() = elongationDegrees < 180.0
}

/** Counts of bodies by element and modality, with the dominants named. */
data class ElementBalance(
    val fire: Int,
    val earth: Int,
    val air: Int,
    val water: Int,
    val cardinal: Int,
    val fixed: Int,
    val mutable: Int,
    val dominantElement: Element,
    val dominantModality: Modality
)

/**
 * Everything the app knows about the sky at [timestamp], computed locally.
 *
 * This is the single input to every cosmic widget and to every insight provider. Nothing
 * downstream re-derives astronomy.
 */
data class SkySnapshot(
    val timestamp: Long,
    val julianDay: Double,
    val positions: List<PlanetaryPosition>,
    val aspects: List<AstrologicalAspect>,
    val moon: MoonInfo,
    val balance: ElementBalance
) {
    fun positionOf(planet: Planet): PlanetaryPosition? = positions.firstOrNull { it.planet == planet }

    /** Every aspect involving [planet], strongest first. */
    fun aspectsTo(planet: Planet): List<AstrologicalAspect> =
        aspects.filter { it.first == planet || it.second == planet }.sortedBy { it.orb }

    val sunSign: ZodiacSign? get() = positionOf(Planet.SUN)?.sign
}

/** Synastry between two signs, derived from the angle between their starting longitudes. */
data class CompatibilityReport(
    val first: ZodiacSign,
    val second: ZodiacSign,
    val score: Int,
    val relationship: String,
    val elementalDynamic: String,
    val summary: String
)
