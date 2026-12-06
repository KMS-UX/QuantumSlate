package com.quantumslate.dashboard.data.insight

import com.quantumslate.dashboard.domain.model.AspectNature
import com.quantumslate.dashboard.domain.model.AstrologicalAspect
import com.quantumslate.dashboard.domain.model.Element
import com.quantumslate.dashboard.domain.model.Modality
import com.quantumslate.dashboard.domain.model.MoonPhase
import com.quantumslate.dashboard.domain.model.Planet
import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Readings composed on the device, from the computed sky, with no model of any kind.
 *
 * This is the tier that must never fail, and it was built before either AI tier existed. Had
 * the cloud provider come first, this would have degraded into an "AI unavailable" placeholder;
 * building it first makes the model tiers a genuine enhancement rather than a dependency.
 *
 * The method is older than language models: a slot-filling grammar driven by real positions.
 * Because the inputs are the actual sky — the sign's ruler, where that ruler currently sits,
 * which aspects are within orb of it, the lunar phase — the output is *more* faithful to the
 * chart than a model's would be. A model asked about today's sky can invent a trine. This
 * cannot: it only has the trines that are there.
 */
@Singleton
class TemplateInsightProvider @Inject constructor() : InsightProvider {

    override val tier = InsightTier.DETERMINISTIC

    override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult {
        val ruler = rulerOf(sign)
        val rulerPosition = sky.positionOf(ruler)
        val rulerAspects = sky.aspectsTo(ruler).take(2)

        val opening = buildString {
            append(sign.displayName)
            append(" is ruled by ")
            append(ruler.displayName)
            if (rulerPosition != null) {
                append(", currently at ")
                append(rulerPosition.formattedPosition)
                if (rulerPosition.isRetrograde) append(" and retrograde")
            }
            append(". ")
        }

        val aspectSentence = when {
            rulerAspects.isEmpty() ->
                "It stands unaspected today, which leaves the initiative with you rather " +
                    "than with the sky."

            else -> rulerAspects.joinToString(" ") { describe(it, ruler) }
        }

        val moonSentence = moonSentence(sky)
        val elementSentence = elementSentence(sign, sky)
        val scores = scoresFor(sign, sky)

        val text = buildString {
            append(opening)
            append(aspectSentence)
            append(" ")
            append(moonSentence)
            append(" ")
            append(elementSentence)
            appendLine()
            appendLine()
            append("Love ${scores.love} · Career ${scores.career} · Wellness ${scores.wellness}")
            appendLine()
            append(adviceFor(sign, rulerAspects))
        }

        return InsightResult.Success(text, tier)
    }

    /**
     * Without a model, the oracle stops pretending to converse and becomes a reference.
     *
     * It answers from the chart it actually has: what the question's subject is doing now,
     * what it is in aspect to, and what that aspect conventionally means. The entry point is
     * relabelled in this state rather than left saying "Ask AI" over something that cannot.
     */
    override suspend fun write(request: WritingRequest): InsightResult =
        InsightResult.Success(request.offline(), tier)

    override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult {
        val subject = Planet.entries.firstOrNull {
            question.contains(it.displayName, ignoreCase = true)
        } ?: ZodiacSign.entries
            .firstOrNull { question.contains(it.displayName, ignoreCase = true) }
            ?.let { rulerOf(it) }

        val text = if (subject != null) {
            val position = sky.positionOf(subject)
            val aspects = sky.aspectsTo(subject)
            buildString {
                append(subject.displayName)
                if (position != null) {
                    append(" is at ")
                    append(position.formattedPosition)
                    if (position.isRetrograde) {
                        append(", retrograde — a period for revisiting rather than launching")
                    }
                    append(". ")
                    append(dignitySentence(subject, position.sign))
                }
                if (aspects.isEmpty()) {
                    append(" It holds no aspect within orb today.")
                } else {
                    appendLine()
                    appendLine()
                    append("Active aspects:")
                    aspects.take(4).forEach { aspect ->
                        appendLine()
                        val other = if (aspect.first == subject) aspect.second else aspect.first
                        append(
                            "· ${aspect.type.displayName} to ${other.displayName}, " +
                                "orb ${"%.1f".format(aspect.orb)}° — ${meaningOf(aspect.nature)}"
                        )
                    }
                }
            }
        } else {
            // Nothing in the question named a body, so answer with the shape of the whole sky.
            buildString {
                append("The sky right now: ")
                append(
                    sky.positions.take(3).joinToString(", ") {
                        "${it.displayName} in ${it.sign.displayName}"
                    }
                )
                append(". ")
                append(moonSentence(sky))
                appendLine()
                appendLine()
                append(
                    "Ask about a specific body or sign — \"What is Mars doing?\" — for a " +
                        "reading drawn from its current position and aspects."
                )
            }
        }

        return InsightResult.Success(text, tier)
    }

    // ------------------------------------------------------------------------------ Scores

    data class Scores(val love: Int, val career: Int, val wellness: Int)

    /**
     * Scores derived from the chart, not from randomness.
     *
     * Harmonious aspects to the sign's ruler raise a score and dynamic ones lower it, each
     * weighted by how close to exact it is. The result is reproducible: the same day and the
     * same sign always give the same number, so a refresh does not reshuffle the reading and
     * make yesterday's screenshot a lie.
     */
    fun scoresFor(sign: ZodiacSign, sky: SkySnapshot): Scores {
        val ruler = rulerOf(sign)
        val aspects = sky.aspectsTo(ruler)

        val harmony = aspects.sumOf { aspect ->
            when (aspect.nature) {
                AspectNature.HARMONIOUS -> aspect.strength * 18.0
                AspectNature.DYNAMIC -> -aspect.strength * 14.0
                AspectNature.NEUTRAL -> aspect.strength * 4.0
            }
        }

        // The Moon's phase lifts or damps the whole chart's tone.
        val lunar = when (sky.moon.phase) {
            MoonPhase.FULL -> 8.0
            MoonPhase.WAXING_GIBBOUS, MoonPhase.FIRST_QUARTER -> 5.0
            MoonPhase.NEW -> -4.0
            MoonPhase.WANING_CRESCENT, MoonPhase.LAST_QUARTER -> -2.0
            else -> 0.0
        }

        // Element and modality give each sign a different baseline, so twelve signs do not
        // all read the same on a quiet day.
        val elementBias = when (sign.element) {
            Element.FIRE -> 6.0
            Element.AIR -> 3.0
            Element.EARTH -> 0.0
            Element.WATER -> -2.0
        }
        val modalityBias = when (sign.modality) {
            Modality.CARDINAL -> 4.0
            Modality.FIXED -> 0.0
            Modality.MUTABLE -> 2.0
        }

        val base = 68.0 + harmony + lunar
        return Scores(
            love = clamp(base + elementBias + moonAffinity(sign, sky)),
            career = clamp(base + modalityBias + 4.0),
            wellness = clamp(base + (elementBias + modalityBias) / 2.0 - 1.0)
        )
    }

    private fun moonAffinity(sign: ZodiacSign, sky: SkySnapshot): Double {
        val moonSign = sky.moon.sign
        return when {
            moonSign == sign -> 7.0
            moonSign.element == sign.element -> 4.0
            else -> 0.0
        }
    }

    private fun clamp(value: Double): Int = value.roundToInt().coerceIn(12, 99)

    // ------------------------------------------------------------------------------ Prose

    private fun describe(aspect: AstrologicalAspect, subject: Planet): String {
        val other = if (aspect.first == subject) aspect.second else aspect.first
        val closeness = when {
            aspect.isExact -> "exactly"
            aspect.strength > 0.6 -> "closely"
            else -> "loosely"
        }
        val effect = when (aspect.nature) {
            AspectNature.HARMONIOUS ->
                "which eases matters that would otherwise need forcing"
            AspectNature.DYNAMIC ->
                "which produces friction, and with it the pressure that actually moves things"
            AspectNature.NEUTRAL ->
                "which concentrates both bodies' themes into one place"
        }
        return "It is $closeness ${aspect.type.displayName.lowercase()} " +
            "${other.displayName}, $effect."
    }

    private fun moonSentence(sky: SkySnapshot): String {
        val moon = sky.moon
        val direction = if (moon.isWaxing) "building toward" else "releasing from"
        return "The Moon is ${moon.phase.displayName.lowercase()} in " +
            "${moon.sign.displayName}, ${moon.illuminationPercent}% lit and $direction its " +
            "peak — ${lunarAdvice(moon.phase)}"
    }

    private fun lunarAdvice(phase: MoonPhase): String = when (phase) {
        MoonPhase.NEW -> "a beginning, best used for intention rather than announcement."
        MoonPhase.WAXING_CRESCENT -> "early momentum that rewards small, consistent moves."
        MoonPhase.FIRST_QUARTER -> "the point where a plan meets its first real resistance."
        MoonPhase.WAXING_GIBBOUS -> "refinement, not expansion."
        MoonPhase.FULL -> "culmination, and the clarity that comes with being fully lit."
        MoonPhase.WANING_GIBBOUS -> "a time to share what has been learned."
        MoonPhase.LAST_QUARTER -> "a reckoning; drop what is not working."
        MoonPhase.WANING_CRESCENT -> "rest, and the quiet before the next cycle."
    }

    private fun elementSentence(sign: ZodiacSign, sky: SkySnapshot): String {
        val dominant = sky.balance.dominantElement
        return if (dominant == sign.element) {
            "The sky's weight sits in ${dominant.label.lowercase()} today, your own element — " +
                "conditions favour you, which is also a reason to check your assumptions."
        } else {
            "The sky's weight sits in ${dominant.label.lowercase()} while you work in " +
                "${sign.element.label.lowercase()}; expect to translate before you are understood."
        }
    }

    private fun adviceFor(sign: ZodiacSign, aspects: List<AstrologicalAspect>): String {
        val dominant = aspects.minByOrNull { it.orb }
        return when (dominant?.nature) {
            AspectNature.HARMONIOUS ->
                "Advice: the door is open. Walk through it rather than admiring it."
            AspectNature.DYNAMIC ->
                "Advice: the obstacle is the instruction. Push where it resists."
            AspectNature.NEUTRAL ->
                "Advice: two themes have merged. Name which one you are actually serving."
            null -> when (sign.modality) {
                Modality.CARDINAL -> "Advice: nothing is pushing you today. Push first."
                Modality.FIXED -> "Advice: a quiet sky suits you. Consolidate."
                Modality.MUTABLE -> "Advice: no fixed current. Choose a direction and hold it."
            }
        }
    }

    /** Conventional essential dignity: rulership and detriment only, not the full scheme. */
    private fun dignitySentence(planet: Planet, sign: ZodiacSign): String = when {
        rulerOf(sign) == planet ->
            "It rules ${sign.displayName}, so it acts here with its own authority."
        abs(rulerSignOf(planet).ordinal - sign.ordinal) == 6 ->
            "It sits opposite the sign it rules, and works here against the grain."
        else -> "It is a guest in ${sign.displayName} and takes on that sign's manner."
    }

    private fun meaningOf(nature: AspectNature): String = when (nature) {
        AspectNature.HARMONIOUS -> "flow, easily missed because it asks nothing"
        AspectNature.DYNAMIC -> "tension, and the movement tension produces"
        AspectNature.NEUTRAL -> "fusion; the two themes are hard to separate"
    }

    /**
     * Modern rulerships, which is what the app's [ZodiacSign] table records.
     *
     * The Sun and Moon rule one sign each; the rest of the mapping follows the outer-planet
     * assignments in general use since Pluto's discovery.
     */
    private fun rulerOf(sign: ZodiacSign): Planet = when (sign) {
        ZodiacSign.ARIES -> Planet.MARS
        ZodiacSign.TAURUS -> Planet.VENUS
        ZodiacSign.GEMINI -> Planet.MERCURY
        ZodiacSign.CANCER -> Planet.MOON
        ZodiacSign.LEO -> Planet.SUN
        ZodiacSign.VIRGO -> Planet.MERCURY
        ZodiacSign.LIBRA -> Planet.VENUS
        ZodiacSign.SCORPIO -> Planet.PLUTO
        ZodiacSign.SAGITTARIUS -> Planet.JUPITER
        ZodiacSign.CAPRICORN -> Planet.SATURN
        ZodiacSign.AQUARIUS -> Planet.URANUS
        ZodiacSign.PISCES -> Planet.NEPTUNE
    }

    private fun rulerSignOf(planet: Planet): ZodiacSign =
        ZodiacSign.entries.firstOrNull { rulerOf(it) == planet } ?: ZodiacSign.ARIES

    private val Element.label: String
        get() = name.lowercase().replaceFirstChar { it.uppercase() }
}
