package com.quantumslate.dashboard.ui.cosmic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.domain.model.AspectNature
import com.quantumslate.dashboard.domain.model.AstrologicalAspect
import com.quantumslate.dashboard.domain.model.PlanetaryPosition
import com.quantumslate.dashboard.domain.model.ZodiacSign
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The zodiac as a wheel, with each body drawn at its computed ecliptic longitude.
 *
 * Orientation follows the astrological convention rather than the mathematical one: 0° Aries
 * sits at the left and longitude increases anticlockwise, so the signs read in their usual
 * order. Aspect lines are chorded across the centre, which is what makes a stellium or a grand
 * trine legible at a glance instead of requiring the reader to compare numbers.
 *
 * Static by design. This mode sits on a desk for hours; a rotating wheel would burn battery
 * to say nothing, and the house style keeps ambient surfaces still unless they have news.
 */
@Composable
fun CelestialZodiacWheel(
    positions: List<PlanetaryPosition>,
    aspects: List<AstrologicalAspect>,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current

    val description = remember(positions) {
        positions.joinToString(separator = ", ") { position ->
            "${position.displayName} at ${position.formattedPosition}" +
                if (position.isRetrograde) ", retrograde" else ""
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { contentDescription = "Zodiac wheel. $description" }
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val centre = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = min(size.width, size.height) / 2f - with(density) { 8.dp.toPx() }
            val signRingInner = outerRadius * 0.80f
            val planetRadius = outerRadius * 0.63f
            val aspectRadius = outerRadius * 0.50f

            drawCircle(colors.outline, radius = outerRadius, center = centre, style = Stroke(1.5f))
            drawCircle(colors.outline, radius = signRingInner, center = centre, style = Stroke(1f))
            drawCircle(
                colors.outline.copy(alpha = 0.4f),
                radius = aspectRadius,
                center = centre,
                style = Stroke(0.8f)
            )

            // Sign divisions every 30°.
            ZodiacSign.entries.forEach { sign ->
                val angle = longitudeToRadians(sign.startLongitude)
                drawLine(
                    color = colors.outline,
                    start = centre + polar(angle, signRingInner),
                    end = centre + polar(angle, outerRadius),
                    strokeWidth = 1f
                )
                drawGlyph(
                    text = sign.symbol,
                    centre = centre + polar(
                        longitudeToRadians(sign.startLongitude + 15.0),
                        (signRingInner + outerRadius) / 2f
                    ),
                    color = colors.onSurfaceVariant,
                    sizePx = with(density) { 13.dp.toPx() }
                )
            }

            // Aspect chords, drawn first so the glyphs sit above them.
            aspects.forEach { aspect ->
                val from = positions.firstOrNull { it.planet == aspect.first } ?: return@forEach
                val to = positions.firstOrNull { it.planet == aspect.second } ?: return@forEach
                val colour = when (aspect.nature) {
                    AspectNature.HARMONIOUS -> colors.tertiary
                    AspectNature.DYNAMIC -> colors.error
                    AspectNature.NEUTRAL -> colors.secondary
                }
                drawLine(
                    // Tighter aspects draw stronger, so the dominant geometry reads first.
                    color = colour.copy(alpha = (0.20f + 0.55f * aspect.strength).toFloat()),
                    start = centre + polar(longitudeToRadians(from.eclipticLongitude), aspectRadius),
                    end = centre + polar(longitudeToRadians(to.eclipticLongitude), aspectRadius),
                    strokeWidth = 1f + aspect.strength.toFloat()
                )
            }

            // Bodies.
            positions.forEach { position ->
                val angle = longitudeToRadians(position.eclipticLongitude)
                val at = centre + polar(angle, planetRadius)

                drawLine(
                    color = colors.outline,
                    start = centre + polar(angle, aspectRadius),
                    end = centre + polar(angle, signRingInner),
                    strokeWidth = 0.6f
                )
                drawGlyph(
                    text = position.symbol,
                    centre = at,
                    color = if (position.isRetrograde) colors.primary else colors.onSurface,
                    sizePx = with(density) { 16.dp.toPx() }
                )
                if (position.isRetrograde) {
                    drawGlyph(
                        text = "℞",
                        centre = at + Offset(with(density) { 11.dp.toPx() }, 0f),
                        color = colors.primary,
                        sizePx = with(density) { 9.dp.toPx() }
                    )
                }
            }
        }
    }
}

/**
 * Ecliptic longitude to canvas angle.
 *
 * Screen y grows downward, so negating the angle turns the wheel anticlockwise as the
 * convention requires; the π offset puts 0° Aries on the left.
 */
private fun longitudeToRadians(longitude: Double): Float =
    (Math.PI - Math.toRadians(longitude)).toFloat()

private fun polar(angleRadians: Float, radius: Float): Offset =
    Offset(cos(angleRadians) * radius, -sin(angleRadians) * radius)

/**
 * Astrological and astronomical glyphs are not in Compose's text drawing path here, so they go
 * through the platform canvas, which has the font coverage for them.
 */
private fun DrawScope.drawGlyph(
    text: String,
    centre: Offset,
    color: Color,
    sizePx: Float
) {
    val paint = android.graphics.Paint().apply {
        this.color = color.toArgb()
        textSize = sizePx
        textAlign = android.graphics.Paint.Align.CENTER
        isAntiAlias = true
    }
    // Paint draws from the baseline; shifting by half the text height centres the glyph.
    val baselineOffset = (paint.descent() + paint.ascent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(
        text,
        centre.x,
        centre.y - baselineOffset,
        paint
    )
}
