package com.quantumslate.dashboard.ui.cosmic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.domain.model.MoonInfo
import com.quantumslate.dashboard.ui.lens.ReadingRow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * The Moon drawn at its actual phase, with the readings beside it.
 *
 * The terminator is an ellipse, not a offset circle: the boundary between lit and unlit is a
 * great circle seen in projection, so its apparent width is the cosine of the phase angle.
 * Sliding one disc over another — the usual shortcut — gives a crescent whose horns are the
 * wrong shape and which never renders a correct quarter.
 */
@Composable
fun MoonPhaseVisualizer(
    moon: MoonInfo,
    modifier: Modifier = Modifier,
    formatTime: (Long) -> String = { "" }
) {
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "${moon.phase.displayName}, " +
                    "${moon.illuminationPercent} percent illuminated, " +
                    "${moon.ageDays.roundToInt()} days old, in ${moon.sign.displayName}"
            },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(84.dp)) {
            val radius = size.minDimension / 2f
            val centre = Offset(size.width / 2f, size.height / 2f)

            // Unlit disc.
            drawCircle(colors.surfaceVariant, radius = radius, center = centre, style = Fill)

            val illuminatedFraction = moon.illuminationPercent / 100f
            if (illuminatedFraction > 0.005f) {
                // Half the disc is always lit or always dark; the terminator only shapes the
                // other half.
                val litOnRight = moon.isWaxing
                val terminatorWidth = abs(
                    cos(Math.toRadians(moon.elongationDegrees)).toFloat()
                ) * radius
                val gibbous = moon.illuminationPercent > 50

                // The always-lit half.
                drawArc(
                    color = colors.onSurface,
                    startAngle = if (litOnRight) -90f else 90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(centre.x - radius, centre.y - radius),
                    size = Size(radius * 2, radius * 2)
                )

                // The terminator ellipse: added when gibbous, cut away when crescent.
                drawOval(
                    color = if (gibbous) colors.onSurface else colors.surfaceVariant,
                    topLeft = Offset(centre.x - terminatorWidth, centre.y - radius),
                    size = Size(terminatorWidth * 2, radius * 2),
                    blendMode = BlendMode.SrcOver
                )
            }

            drawCircle(colors.outline, radius = radius, center = centre, style = Stroke(1f))
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = moon.phase.displayName,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface
            )
            Text(
                text = "${moon.sign.symbol} ${moon.degreeInSign.roundToInt()}° " +
                    moon.sign.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            ReadingRow("Illuminated", "${moon.illuminationPercent}%")
            ReadingRow("Age", "${moon.ageDays.roundToInt()} d")
            ReadingRow("Next full", "${moon.daysToFullMoon.roundToInt()} d")
            ReadingRow("Next new", "${moon.daysToNewMoon.roundToInt()} d")

            // Absent rather than faked when no location is known.
            moon.riseTime?.let { ReadingRow("Moonrise", formatTime(it)) }
            moon.setTime?.let { ReadingRow("Moonset", formatTime(it)) }
        }
    }
}
