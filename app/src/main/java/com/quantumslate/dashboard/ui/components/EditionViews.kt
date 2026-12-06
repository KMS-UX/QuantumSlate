package com.quantumslate.dashboard.ui.components

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.quantumslate.dashboard.data.brief.BriefVoice
import com.quantumslate.dashboard.data.brief.Edition
import com.quantumslate.dashboard.data.device.NextAlarm
import com.quantumslate.dashboard.ui.presence.displayEntryPoint
import com.quantumslate.dashboard.ui.theme.QeAtomGold
import com.quantumslate.dashboard.ui.theme.QeFg2
import com.quantumslate.dashboard.ui.theme.QeQuantumPurple
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * The current edition for [voice]. Waits until some real data has loaded ([ready]), so the
 * morning's brief is not written about an empty dashboard, then re-checks every few minutes to
 * pick up the next part of the day. Returns the edition and a manual refresh.
 */
@Composable
fun rememberEdition(voice: BriefVoice, ready: Boolean): Pair<Edition?, () -> Unit> {
    val context = LocalContext.current
    var edition by remember(voice) { mutableStateOf<Edition?>(null) }
    var forceToken by remember { mutableIntStateOf(0) }
    var consumedToken by remember { mutableIntStateOf(0) }

    // This loop asks a repository for the edition, so leaving it running while the dashboard is
    // stopped was spending the insight and illustration budgets on a screen nobody was looking
    // at. Paused below STARTED. The re-fetch on resume is not a second call: force is false by
    // then and EditionRepository answers from the day's cache.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, voice, ready, forceToken) {
        val forced = forceToken != consumedToken
        if (!ready && !forced) return@LaunchedEffect
        consumedToken = forceToken
        val repository = displayEntryPoint(context).editions()
        var force = forced
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                edition = runCatching { repository.edition(voice, force) }.getOrNull() ?: edition
                force = false
                delay(5 * 60_000L)
            }
        }
    }
    return edition to { forceToken++ }
}

/** "Alarm 06:30 · wake in 7 h 20 min", kept current as time passes and alarms change. */
@Composable
fun rememberNextAlarmPhrase(): String? {
    val context = LocalContext.current
    var trigger by remember { mutableStateOf(NextAlarm.triggerTime(context)) }
    val now = rememberNow(periodMs = 30_000)
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                trigger = NextAlarm.triggerTime(c)
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val t = trigger ?: return null
    return NextAlarm.phrase(
        trigger = t,
        now = now,
        clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t)),
        weekday = SimpleDateFormat("EEE", Locale.getDefault()).format(Date(t))
    )
}

private fun readyFrom(uiState: DashboardUiState) =
    uiState.weather != null || uiState.newsArticles.isNotEmpty() || uiState.calendarEvents.isNotEmpty()

/** Quantum Daily: the edition as the front page's lead paragraph, in italic. */
@Composable
fun NewspaperEdition(uiState: DashboardUiState) {
    val (edition, refresh) = rememberEdition(BriefVoice.NEWSPAPER, readyFrom(uiState))
    val ink = MaterialTheme.colorScheme.onBackground
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = edition?.title ?: "Morning Edition",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ink,
                modifier = Modifier.weight(1f)
            )
            edition?.let { Text("set by ${it.tier.badge.lowercase()} press", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.45f)) }
            IconButton(onClick = refresh) { Icon(Icons.Default.Refresh, "Write a fresh edition", tint = ink.copy(alpha = 0.6f)) }
        }
        Text(
            text = edition?.text ?: "The presses are warming up…",
            style = MaterialTheme.typography.bodyLarge,
            fontStyle = FontStyle.Italic,
            color = ink.copy(alpha = if (edition == null) 0.5f else 0.9f)
        )
        HorizontalDivider(thickness = 1.dp, color = ink.copy(alpha = 0.2f), modifier = Modifier.padding(top = 6.dp))
    }
}

/** QuantumEffect: a briefing panel. */
@Composable
fun QeBriefing(uiState: DashboardUiState) {
    val (edition, refresh) = rememberEdition(BriefVoice.HUD, readyFrom(uiState))
    QePanel(title = "Briefing", accent = QeQuantumPurple, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = edition?.text ?: "COMPILING SITREP…",
            style = MaterialTheme.typography.bodyMedium,
            color = if (edition == null) QeFg2 else MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = edition?.let { "SOURCE · ${it.tier.badge.uppercase()}" } ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = QeFg2,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "REFRESH ▸",
                style = MaterialTheme.typography.labelSmall,
                color = QeAtomGold,
                modifier = Modifier
                    .clickable(onClickLabel = "Rewrite the edition", role = Role.Button) { refresh() }
                    .padding(6.dp)
            )
        }
    }
}

/** Cosmic: the almanac entry. */
@Composable
fun CosmicAlmanac(uiState: DashboardUiState) {
    val (edition, refresh) = rememberEdition(BriefVoice.OBSERVATORY, readyFrom(uiState))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = (edition?.title ?: "Today's Almanac").uppercase(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = refresh) { Icon(Icons.Default.Refresh, "Write a fresh almanac", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(
            text = edition?.text ?: "Consulting the instruments…",
            style = MaterialTheme.typography.bodyLarge,
            color = if (edition == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
        edition?.let { TierLine(it) }
    }
}

@Composable
private fun TierLine(edition: Edition) {
    Text(
        text = "Written ${edition.tier.badge.lowercase()} · ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(edition.generatedAt))}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary
    )
}
