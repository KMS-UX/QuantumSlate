package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.domain.model.CompatibilityReport
import com.quantumslate.dashboard.domain.model.Element
import com.quantumslate.dashboard.domain.model.ZodiacSign
import kotlin.math.abs
import kotlin.math.min

/**
 * Synastry between two signs.
 *
 * Derived from the angle between the signs rather than looked up in a table, so the result is
 * symmetric by construction and explainable: signs four apart are trine, three apart square,
 * and so on. The scores are conventional astrological weightings, stated once here rather
 * than scattered through the UI.
 */
object CompatibilityCalculator {

    fun report(first: ZodiacSign, second: ZodiacSign): CompatibilityReport {
        // Distance around the wheel in signs, 0..6.
        val separation = abs(first.ordinal - second.ordinal).let { min(it, 12 - it) }

        val (base, relationship) = when (separation) {
            0 -> 78 to "Conjunct — Mirrored"
            1 -> 52 to "Semi-sextile — Adjacent"
            2 -> 84 to "Sextile — Harmonic"
            3 -> 58 to "Square — Dynamic"
            4 -> 92 to "Trine — Synergistic"
            5 -> 46 to "Quincunx — Inconjunct"
            else -> 74 to "Opposition — Polarising"
        }

        val elemental = elementalDynamic(first.element, second.element)
        val score = (base + elementalBonus(first.element, second.element)).coerceIn(0, 100)

        return CompatibilityReport(
            first = first,
            second = second,
            score = score,
            relationship = relationship,
            elementalDynamic = elemental,
            summary = summaryFor(first, second, separation, elemental)
        )
    }

    private fun elementalBonus(first: Element, second: Element): Int = when {
        first == second -> 6
        areCompatible(first, second) -> 4
        else -> -6
    }

    /** Fire feeds Air; Earth holds Water. The other pairings grind. */
    private fun areCompatible(first: Element, second: Element): Boolean {
        val pair = setOf(first, second)
        return pair == setOf(Element.FIRE, Element.AIR) ||
            pair == setOf(Element.EARTH, Element.WATER)
    }

    private fun elementalDynamic(first: Element, second: Element): String = when {
        first == second -> "Doubled ${first.label} — intensified, with no counterweight"
        areCompatible(first, second) -> "${first.label} and ${second.label} — mutually feeding"
        else -> "${first.label} against ${second.label} — friction that demands translation"
    }

    private fun summaryFor(
        first: ZodiacSign,
        second: ZodiacSign,
        separation: Int,
        elemental: String
    ): String {
        val shape = when (separation) {
            0 -> "share a sign, which makes recognition immediate and blind spots identical"
            1 -> "sit side by side, close enough to misread each other's motives"
            2 -> "sit two signs apart, an easy angle that asks little and gives steadily"
            3 -> "square each other, the angle that produces friction and, through it, movement"
            4 -> "trine each other, the smoothest angle on the wheel"
            5 -> "stand at an awkward angle, sharing neither element nor modality"
            else -> "oppose each other across the wheel, each holding what the other lacks"
        }
        return "${first.displayName} and ${second.displayName} $shape. $elemental."
    }

    private val Element.label: String
        get() = name.lowercase().replaceFirstChar { it.uppercase() }
}
