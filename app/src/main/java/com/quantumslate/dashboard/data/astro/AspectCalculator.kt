package com.quantumslate.dashboard.data.astro

import com.quantumslate.dashboard.data.astro.AstroMath.angularSeparation
import com.quantumslate.dashboard.domain.model.AspectType
import com.quantumslate.dashboard.domain.model.AstrologicalAspect
import com.quantumslate.dashboard.domain.model.Element
import com.quantumslate.dashboard.domain.model.ElementBalance
import com.quantumslate.dashboard.domain.model.Modality
import com.quantumslate.dashboard.domain.model.PlanetaryPosition
import kotlin.math.abs

/**
 * Angular relationships between bodies, and the elemental balance of a chart.
 *
 * Pure geometry over [PlanetaryPosition] values — no time, no I/O, no interpretation.
 */
object AspectCalculator {

    /**
     * The aspect between two longitudes, or null if the separation falls in no aspect's orb.
     *
     * Where two aspects could both claim a separation — they cannot with the standard orbs,
     * but a future orb change could make it possible — the tighter fit wins.
     */
    fun detectAspect(firstLongitude: Double, secondLongitude: Double): Pair<AspectType, Double>? {
        val separation = angularSeparation(firstLongitude, secondLongitude)
        return AspectType.entries
            .map { it to abs(separation - it.exactAngle) }
            .filter { (type, orb) -> orb <= type.orb }
            .minByOrNull { (_, orb) -> orb }
    }

    /**
     * Every aspect active among [positions], tightest first.
     *
     * Each unordered pair is considered once.
     */
    fun activeAspects(positions: List<PlanetaryPosition>): List<AstrologicalAspect> {
        val aspects = mutableListOf<AstrologicalAspect>()
        for (i in positions.indices) {
            for (j in i + 1 until positions.size) {
                val first = positions[i]
                val second = positions[j]
                val detected = detectAspect(first.eclipticLongitude, second.eclipticLongitude)
                if (detected != null) {
                    aspects += AstrologicalAspect(
                        first = first.planet,
                        second = second.planet,
                        type = detected.first,
                        orb = detected.second
                    )
                }
            }
        }
        return aspects.sortedBy { it.orb }
    }

    /**
     * Element and modality counts across [positions], with the dominants named.
     *
     * Ties break toward the earlier enum constant, which keeps the result stable from one
     * refresh to the next rather than flickering between two equal counts.
     */
    fun balanceOf(positions: List<PlanetaryPosition>): ElementBalance {
        val elements = positions.groupingBy { it.sign.element }.eachCount()
        val modalities = positions.groupingBy { it.sign.modality }.eachCount()

        return ElementBalance(
            fire = elements[Element.FIRE] ?: 0,
            earth = elements[Element.EARTH] ?: 0,
            air = elements[Element.AIR] ?: 0,
            water = elements[Element.WATER] ?: 0,
            cardinal = modalities[Modality.CARDINAL] ?: 0,
            fixed = modalities[Modality.FIXED] ?: 0,
            mutable = modalities[Modality.MUTABLE] ?: 0,
            dominantElement = Element.entries.maxByOrNull { elements[it] ?: 0 } ?: Element.FIRE,
            dominantModality = Modality.entries.maxByOrNull { modalities[it] ?: 0 }
                ?: Modality.CARDINAL
        )
    }
}
