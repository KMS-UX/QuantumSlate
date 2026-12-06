package com.quantumslate.dashboard.data.illustration

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import com.quantumslate.dashboard.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Tier 3: a picture drawn on the device, so the Wire always has one. A small pixel canvas —
 * a skyline under a storm-lit Limbo sky, a planet, stars, and Quantum Boy watching from a
 * rooftop — scaled up with hard pixel edges to match the HUD. The seed varies it day to day.
 */
@Singleton
class PixelCollageIllustrator @Inject constructor(
    @ApplicationContext private val context: Context
) : IllustrationProvider {

    override val tier = IllustrationTier.DEVICE

    override suspend fun illustrate(request: IllustrationRequest): IllustrationResult {
        val rng = Random(request.seed)
        val w = 320; val h = 180
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(small)
        val p = Paint()

        // Sky: a storm gradient in the HUD palette.
        val skies = listOf(
            intArrayOf(0xFF050814.toInt(), 0xFF1B1446.toInt(), 0xFF3A1E5C.toInt()),
            intArrayOf(0xFF03121A.toInt(), 0xFF0B3A48.toInt(), 0xFF1F5E6B.toInt()),
            intArrayOf(0xFF0A0710.toInt(), 0xFF301238.toInt(), 0xFF6B2A3A.toInt())
        )
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), skies[rng.nextInt(skies.size)], null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // Stars.
        repeat(90) {
            p.color = Color.argb(120 + rng.nextInt(135), 220, 230, 255)
            c.drawPoint(rng.nextInt(w).toFloat(), rng.nextInt(h * 2 / 3).toFloat(), p)
        }

        // A planet with a flux ring.
        val px = 40f + rng.nextInt(w - 80); val py = 25f + rng.nextInt(40); val pr = 14f + rng.nextInt(18)
        p.color = listOf(0xFF2AA7A0.toInt(), 0xFFB08A3E.toInt(), 0xFF7A4DB3.toInt())[rng.nextInt(3)]
        c.drawCircle(px, py, pr, p)
        p.color = Color.argb(160, 255, 210, 120); p.style = Paint.Style.STROKE; p.strokeWidth = 1f
        c.drawOval(px - pr * 1.8f, py - pr * 0.35f, px + pr * 1.8f, py + pr * 0.35f, p)
        p.style = Paint.Style.FILL

        // A flux storm: a few jagged violet streaks.
        p.color = Color.argb(90, 190, 120, 255); p.strokeWidth = 1f
        repeat(3) {
            var x = rng.nextInt(w).toFloat(); var y = 0f
            while (y < h * 0.55f) {
                val nx = x + rng.nextInt(-6, 7); val ny = y + 4 + rng.nextInt(6)
                c.drawLine(x, y, nx, ny, p); x = nx; y = ny
            }
        }

        // Skyline with lit windows.
        var x = 0
        val roofs = mutableListOf<Pair<Int, Int>>()
        while (x < w) {
            val bw = 10 + rng.nextInt(22); val bh = 30 + rng.nextInt(70)
            p.color = Color.rgb(8 + rng.nextInt(10), 10 + rng.nextInt(12), 20 + rng.nextInt(16))
            c.drawRect(x.toFloat(), (h - bh).toFloat(), (x + bw).toFloat(), h.toFloat(), p)
            roofs += x to (h - bh)
            repeat(bw * bh / 60) {
                if (rng.nextInt(3) == 0) {
                    p.color = listOf(0xFFFFC857.toInt(), 0xFF5CE1E6.toInt(), 0xFFFF6B9A.toInt())[rng.nextInt(3)]
                    c.drawPoint((x + 2 + rng.nextInt(maxOf(1, bw - 4))).toFloat(), (h - bh + 3 + rng.nextInt(maxOf(1, bh - 6))).toFloat(), p)
                }
            }
            x += bw + rng.nextInt(3)
        }

        // Quantum Boy on a rooftop, small.
        runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.quantum_boy_neutral) }.getOrNull()?.let { boy ->
            val (rx, ry) = roofs[rng.nextInt(roofs.size)]
            val bh = 34; val bw = bh * boy.width / boy.height
            val left = rx.coerceIn(0, w - bw); val top = (ry - bh + 2).coerceAtLeast(0)
            c.drawBitmap(boy, null, Rect(left, top, left + bw, top + bh), Paint().apply { isFilterBitmap = true })
        }

        // Scanlines.
        p.color = Color.argb(38, 0, 0, 0)
        for (y in 0 until h step 2) c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), p)

        // Scale up with hard edges for the pixel look.
        val big = Bitmap.createScaledBitmap(small, w * 3, h * 3, false)
        val out = ByteArrayOutputStream()
        big.compress(Bitmap.CompressFormat.PNG, 100, out)
        return IllustrationResult.Image(out.toByteArray(), tier)
    }
}
