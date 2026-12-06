package com.quantumslate.dashboard.ui.components

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.quantumslate.dashboard.data.media.NowPlaying
import com.quantumslate.dashboard.ui.lens.NowPlayingView
import kotlinx.coroutines.delay

/**
 * The playback position, advancing once a second while playing.
 *
 * Sessions report a position and a timestamp, not a stream of updates, so the widget keeps
 * its own clock. Restarts whenever the session reports something new.
 */
@Composable
fun rememberPlaybackPosition(track: NowPlaying): Long {
    val position by produceState(track.positionAt(SystemClock.elapsedRealtime()), track) {
        while (true) {
            value = track.positionAt(SystemClock.elapsedRealtime())
            if (!track.isPlaying) break
            delay(1_000)
        }
    }
    return position
}

/** "3:07", or "1:02:45" past the hour. */
fun formatPlaybackTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Previous, play/pause, next — styled only by [tint], so every mode can use it. */
@Composable
fun TransportControls(
    view: NowPlayingView,
    tint: Color,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = view.canSkipPrevious) {
            Icon(Icons.Default.SkipPrevious, "Previous", tint = tint.copy(alpha = if (view.canSkipPrevious) 1f else 0.3f))
        }
        IconButton(onClick = onPlayPause) {
            Icon(
                imageVector = if (view.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (view.isPlaying) "Pause" else "Play",
                tint = tint
            )
        }
        IconButton(onClick = onNext, enabled = view.canSkipNext) {
            Icon(Icons.Default.SkipNext, "Next", tint = tint.copy(alpha = if (view.canSkipNext) 1f else 0.3f))
        }
    }
}

/**
 * Cover art or station logo. [monochrome] renders it as newsprint; [pixelated] keeps hard pixel
 * edges when a small image is scaled up, for the pixel-art HUD.
 */
@Composable
fun NowPlayingArt(
    art: Bitmap,
    size: Dp,
    modifier: Modifier = Modifier,
    monochrome: Boolean = false,
    pixelated: Boolean = false
) {
    val image = remember(art) { art.asImageBitmap() }
    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = if (pixelated) FilterQuality.None else FilterQuality.Low,
        colorFilter = if (monochrome) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
        modifier = modifier.size(size)
    )
}
