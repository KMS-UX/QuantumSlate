package com.quantumslate.dashboard.ui.presence

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantumslate.dashboard.ui.components.rememberNextAlarmPhrase
import com.quantumslate.dashboard.ui.components.rememberNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The bedtime face: a dim clock, the date and the next alarm on black, and nothing else.
 *
 * A black screen with a few dim pixels is as close to off as a display that is still showing
 * something can be, and it moves a little every minute so no pixel holds the same glyph all
 * night (burn-in). Warm, low-contrast colour so it does not light a dark bedroom.
 */
@Composable
fun NightFace(modifier: Modifier = Modifier) {
    val now = rememberNow(periodMs = 20_000)
    val alarm = rememberNextAlarmPhrase()
    // Drift around a small circle, one step per minute.
    val step = (now / 60_000 % 12).toInt()
    val dx = listOf(0, 8, 14, 16, 14, 8, 0, -8, -14, -16, -14, -8)[step]
    val dy = listOf(-16, -14, -8, 0, 8, 14, 16, 14, 8, 0, -8, -14)[step]

    Box(modifier = modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(dx.dp, dy.dp)) {
            Text(
                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
                color = NIGHT_INK,
                fontSize = 96.sp,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.SansSerif
            )
            Text(
                text = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(now)),
                color = NIGHT_INK.copy(alpha = 0.6f),
                fontSize = 18.sp
            )
            alarm?.let {
                Text(
                    text = it,
                    color = NIGHT_INK.copy(alpha = 0.75f),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp)
                )
            }
            Text(
                text = "Tap to show the dashboard",
                color = NIGHT_INK.copy(alpha = 0.3f),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 36.dp)
            )
        }
    }
}

private val NIGHT_INK = Color(0xFFB07A55)
