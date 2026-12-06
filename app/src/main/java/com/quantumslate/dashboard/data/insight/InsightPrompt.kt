package com.quantumslate.dashboard.data.insight

import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign

/**
 * Prompt construction, shared by every model-backed tier.
 *
 * Both the cloud and local providers send the *computed* sky as fact and ask only for
 * interpretation. That is the difference between a reading and a fabrication: a model asked
 * "what does today's sky mean" will invent positions, while a model handed the positions can
 * only interpret the ones it was given.
 *
 * The instruction to not contradict the data is explicit for the same reason.
 */
internal object InsightPrompt {

    private const val GROUND_RULES =
        "You are an astrological and astronomical interpreter for an ambient dashboard. " +
            "The positions below were computed locally and are authoritative: never " +
            "contradict them, never introduce a position or aspect that is not listed, and " +
            "never invent a date. Interpret only. Write plainly, in at most 120 words, with " +
            "no headings, no bullet points and no markdown."

    fun skyFacts(sky: SkySnapshot): String = buildString {
        appendLine("Computed sky (authoritative):")
        sky.positions.forEach { position ->
            appendLine(
                "- ${position.displayName}: ${position.formattedPosition}" +
                    if (position.isRetrograde) " (retrograde)" else ""
            )
        }
        appendLine(
            "- Moon phase: ${sky.moon.phase.displayName}, " +
                "${sky.moon.illuminationPercent}% illuminated, " +
                "${sky.moon.ageDays.toInt()} days old"
        )
        if (sky.aspects.isEmpty()) {
            appendLine("- No aspects within orb.")
        } else {
            appendLine("Active aspects:")
            sky.aspects.take(8).forEach { aspect ->
                appendLine(
                    "- ${aspect.first.displayName} ${aspect.type.displayName.lowercase()} " +
                        "${aspect.second.displayName}, orb ${"%.1f".format(aspect.orb)}°"
                )
            }
        }
        appendLine(
            "Dominant element: ${sky.balance.dominantElement.name.lowercase()}; " +
                "dominant modality: ${sky.balance.dominantModality.name.lowercase()}."
        )
    }

    fun horoscope(sign: ZodiacSign, sky: SkySnapshot): String = buildString {
        appendLine(GROUND_RULES)
        appendLine()
        append(skyFacts(sky))
        appendLine()
        append(
            "Write today's reading for ${sign.displayName} " +
                "(${sign.element.name.lowercase()}, ${sign.modality.name.lowercase()}, " +
                "ruled by ${sign.modernRuler}), grounded in the aspects listed above."
        )
    }

    fun oracle(question: String, sky: SkySnapshot): String = buildString {
        appendLine(GROUND_RULES)
        appendLine()
        append(skyFacts(sky))
        appendLine()
        appendLine("Question: $question")
        append("Answer using only the sky above. If it does not bear on the question, say so.")
    }
}
