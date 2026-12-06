package com.quantumslate.dashboard.ui.components

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.quantumslate.dashboard.ui.presence.displayEntryPoint
import kotlinx.coroutines.delay

/** How a theme frames its photographs. */
enum class PhotoLook { NEWSPRINT, PLAIN }

/**
 * The next few photos from the chosen folder, one at a time: cross-faded, each drifting slowly in
 * (a "Ken Burns" pan and zoom) so a still picture is never still on the screen. Shows nothing when
 * no folder is chosen — callers decide whether to show a hint instead.
 */
@Composable
fun PhotoFrame(
    look: PhotoLook,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    /** Drawn above the photo, only when there is a photo to show. */
    header: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val entry = remember { displayEntryPoint(context) }
    var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            val list = entry.photoLibrary().photos()
            if (list != photos) {
                photos = list
                index = 0
            }
            if (list.isNotEmpty()) {
                delay(entry.preferences().getPhotoIntervalSeconds() * 1000L)
                index = (index + 1) % list.size
            } else {
                delay(60_000)
            }
        }
    }

    val current = photos.getOrNull(index) ?: return
    header?.invoke()
    val sized = if (height != null) modifier.fillMaxWidth().height(height) else modifier.fillMaxSize()
    Box(sized.clipToBounds().background(Color.Black)) {
        Crossfade(targetState = current, animationSpec = tween(1_200), label = "photo") { uri ->
            val drift = remember(uri) { Animatable(0f) }
            LaunchedEffect(uri) {
                drift.animateTo(1f, tween(durationMillis = entry.preferences().getPhotoIntervalSeconds() * 1000 + 1_500, easing = LinearEasing))
            }
            // Alternate the pan direction photo to photo, so consecutive drifts do not all slide one way.
            val direction = if (uri.hashCode() % 2 == 0) 1f else -1f
            AsyncImage(
                model = uri,
                // The photo is the widget's whole content, so null would announce nothing at
                // all. There is no caption to read, so it says what it is.
                contentDescription = "Photo from your library",
                contentScale = ContentScale.Crop,
                colorFilter = if (look == PhotoLook.NEWSPRINT) {
                    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                } else null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1.04f + 0.08f * drift.value
                        scaleX = scale
                        scaleY = scale
                        translationX = direction * (drift.value - 0.5f) * size.width * 0.04f
                    }
            )
        }
    }
}
