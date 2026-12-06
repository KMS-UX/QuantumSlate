package com.quantumslate.dashboard.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.quantumslate.dashboard.data.galaxy.GalaxyEdition
import com.quantumslate.dashboard.data.illustration.IllustrationTier
import com.quantumslate.dashboard.data.illustration.WireIllustration
import com.quantumslate.dashboard.data.local.NewsArticleEntity
import com.quantumslate.dashboard.ui.news.LocalNewsReader
import com.quantumslate.dashboard.ui.presence.displayEntryPoint
import com.quantumslate.dashboard.ui.theme.QeAtomGold
import com.quantumslate.dashboard.ui.theme.QeFg2
import com.quantumslate.dashboard.ui.theme.QeQuantumPurple
import kotlinx.coroutines.delay

/**
 * The Galactic Wire on the QuantumEffect HUD: today's five fictional stories from the Quantum
 * Effect universe, each opening in the news reader. Labelled as fiction in the panel itself.
 */
@Composable
fun QeGalacticWire() {
    val context = LocalContext.current
    val reader = LocalNewsReader.current
    var edition by remember { mutableStateOf<GalaxyEdition?>(null) }
    var refreshToken by remember { mutableIntStateOf(0) }
    var art by remember { mutableStateOf<WireIllustration?>(null) }

    // Same reasoning as rememberEdition: this reaches a repository, and the illustration tier
    // behind it can be a PC or a paid cloud model, so it must not run on a stopped dashboard.
    // On resume force is false and both the edition and the picture come from the day's cache.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, refreshToken) {
        val repository = displayEntryPoint(context).galaxyNews()
        var force = refreshToken > 0
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                edition = runCatching { repository.today(force) }.getOrNull() ?: edition
                // The picture follows the words: a PC or cloud model can take a minute, the text should not wait.
                edition?.stories?.firstOrNull()?.let { lead ->
                    val illustrations = displayEntryPoint(context).wireIllustrations()
                    art = illustrations.cached() ?: art
                    art = runCatching { illustrations.today(lead, force) }.getOrNull() ?: art
                }
                force = false
                delay(30 * 60_000L) // picks up the next day's edition
            }
        }
    }

    QePanel(title = "Galactic Wire", accent = QeQuantumPurple, modifier = Modifier.fillMaxWidth()) {
        val e = edition
        if (e == null) {
            Text("TUNING THE WIRE…", style = MaterialTheme.typography.labelSmall, color = QeFg2)
        } else {
            val stories = e.stories.mapIndexed { i, s ->
                NewsArticleEntity(
                    guid = "galactic-wire-${e.dateLabel}-$i",
                    title = s.headline,
                    description = s.summary,
                    link = "",
                    pubDate = e.generatedAt,
                    source = "Galactic Wire · ${s.desk}",
                    imageUrl = if (i == 0) art?.let { Uri.fromFile(it.file).toString() } else null
                )
            }
            art?.let { picture ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(
                            enabled = reader != null,
                            onClickLabel = "Open the lead dispatch",
                            role = Role.Button
                        ) { reader?.openStories("Galactic Wire", stories, stories.first()) }
                ) {
                    AsyncImage(
                        model = picture.file,
                        contentDescription = "Illustration for ${stories.first().title}",
                        contentScale = ContentScale.Crop,
                        // Keep the on-device picture's hard pixel edges.
                        filterQuality = if (picture.tier == IllustrationTier.DEVICE) FilterQuality.None else FilterQuality.Low,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = "ART · ${picture.tier.label.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = QeFg2,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            stories.forEachIndexed { i, story ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            enabled = reader != null,
                            onClickLabel = "Open this dispatch",
                            role = Role.Button
                        ) { reader?.openStories("Galactic Wire", stories, story) }
                        .padding(vertical = 3.dp)
                ) {
                    Text(e.stories[i].desk.uppercase(), style = MaterialTheme.typography.labelSmall, color = QeAtomGold)
                    Text(
                        text = story.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    text = "FICTION · QUANTUM EFFECT UNIVERSE · ${e.tier.badge.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = QeFg2,
                    modifier = Modifier.weight(1f)
                )
                if (reader != null) {
                    Text(
                        text = "READ ▸",
                        style = MaterialTheme.typography.labelSmall,
                        color = QeAtomGold,
                        modifier = Modifier
                            .clickable(onClickLabel = "Open every dispatch", role = Role.Button) {
                                reader.openStories("Galactic Wire", stories)
                            }
                            .padding(6.dp)
                    )
                }
            }
        }
    }
}
