package com.quantumslate.dashboard.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.data.illustration.GeminiIllustrator
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.media.MediaNotificationListener
import com.quantumslate.dashboard.data.remote.flight.AeroDataBoxDataSource
import com.quantumslate.dashboard.data.remote.openmeteo.OpenMeteo
import com.quantumslate.dashboard.ui.components.AddFeedDialog
import com.quantumslate.dashboard.ui.components.AddFlightDialog
import kotlinx.coroutines.launch

/**
 * One card per data source, plus the status summary that scrolls to them.
 *
 * Each card owns the keys, permissions and switches for its own source and nothing else, which
 * is why they are all the same shape: a title, the state of the thing, then what to do about it.
 * Split out of SettingsScreen on 2026-12-06. Members are `internal` rather than private because
 * the screen next door routes to them; they are not API.
 */
// ============================================================================
// Sections
// ============================================================================

@Composable
internal fun Notices(
    state: SettingsUiState,
    onDismissReset: () -> Unit,
    onDismissNotice: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.credentialsWereReset) {
            NoticeBanner(
                text = "Your saved keys couldn't be read on this install, so they were cleared. " +
                    "This usually happens after reinstalling. Please enter them again below.",
                onDismiss = onDismissReset
            )
        }
        if (state.credentialsStoredUnencrypted) {
            NoticeBanner(
                text = "This device's secure key storage is unavailable, so keys are being " +
                    "kept in ordinary app storage instead of encrypted storage.",
                onDismiss = null
            )
        }
        state.notice?.let { NoticeBanner(text = it, onDismiss = onDismissNotice) }
    }
}

@Composable
internal fun NoticeBanner(text: String, onDismiss: (() -> Unit)?) {
    val style = LocalSettingsStyle.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = style.attention,
            modifier = Modifier.weight(1f)
        )
        if (onDismiss != null) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss")
            }
        }
    }
}

@Composable
internal fun SourcesSummary(
    statuses: List<SourceStatus>,
    titleFor: (Source) -> String,
    onOpen: (Source) -> Unit
) {
    SettingsCard(title = "Sources") {
        Text(
            text = SourceStatusCalculator.headline(statuses),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        statuses.forEach { status ->
            val title = titleFor(status.source)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onOpen(status.source) }
                    .semantics { contentDescription = "$title: ${status.summary}. Opens its settings." },
                verticalAlignment = Alignment.CenterVertically
            ) {
                HealthDot(status.health)
                Spacer(Modifier.width(12.dp))
                // Titles win the space; the summary truncates. Cosmic names such as
                // "Terrestrial Transits" are long enough to crowd a narrow phone otherwise.
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = status.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                Text("  ›", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
internal fun WeatherCard(
    title: String,
    state: SettingsUiState,
    onUseDeviceLocation: (Boolean) -> Unit,
    onRequestLocation: () -> Unit,
    onSaveCity: (String) -> Unit,
    onTest: () -> Unit
) {
    SettingsCard(title = title) {
        Hint("Forecasts, rain chance and air quality come from Open-Meteo. No key or account needed.")
        FieldLabel("Location")
        ChoiceRow(
            selected = state.useDeviceLocation,
            title = "Device location",
            subtitle = "Falls back to the city below when location is unavailable.",
            onClick = { onUseDeviceLocation(true) }
        )
        ChoiceRow(
            selected = !state.useDeviceLocation,
            title = "City only",
            subtitle = "Never uses location.",
            onClick = { onUseDeviceLocation(false) }
        )
        if (state.useDeviceLocation && !state.locationPermission) {
            PermissionActions(
                message = "Location permission is off.",
                onGrant = onRequestLocation
            )
        }
        TextSetting(
            label = "City",
            value = state.city,
            placeholder = "e.g. Edinburgh",
            onSave = onSaveCity
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentButton(
                text = "Test",
                onClick = onTest,
                enabled = state.weatherTest != WeatherTest.Running
            )
            Spacer(Modifier.width(12.dp))
            when (val t = state.weatherTest) {
                WeatherTest.Running -> Hint("Checking…")
                is WeatherTest.Passed -> Text(
                    text = "Working: ${t.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.ready
                )
                is WeatherTest.Failed -> Text(
                    text = t.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.attention
                )
                null -> Unit
            }
        }
        // CC BY 4.0 requires attribution wherever the data is used.
        Hint(OpenMeteo.ATTRIBUTION)
    }
}

@Composable
internal fun CalendarCard(title: String, granted: Boolean, onGrant: () -> Unit) {
    SettingsCard(title = title) {
        if (granted) {
            Hint("Reading the calendars already on this device, including Google calendars. " +
                "No account setup is needed.")
        } else {
            PermissionActions(
                message = "Calendar permission is off, so no events can be shown.",
                onGrant = onGrant
            )
        }
    }
}

@Composable
internal fun FlightsCard(
    title: String,
    state: SettingsUiState,
    onSaveKey: (String) -> Unit,
    onProvider: (String) -> Unit,
    onMarketplace: (AeroDataBoxDataSource.Marketplace) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    val adb = state.flightProvider == AeroDataBoxDataSource.ID
    SettingsCard(title = title) {
        FieldLabel("Provider")
        ChoiceRow(
            selected = !adb,
            title = "aviationstack",
            subtitle = "100 lookups a month free. Status and times.",
            onClick = { onProvider("aviationstack") }
        )
        ChoiceRow(
            selected = adb,
            title = "AeroDataBox",
            subtitle = "About 200 lookups a month free (400 units, 2 per lookup), with gates, terminals and revised times. Personal use; free sign-up.",
            onClick = { onProvider(AeroDataBoxDataSource.ID) }
        )
        if (adb) {
            FieldLabel("AeroDataBox key from")
            AeroDataBoxDataSource.Marketplace.entries.forEach { market ->
                ChoiceRow(
                    selected = state.aeroDataBoxMarketplace == market,
                    title = market.label,
                    subtitle = when (market) {
                        AeroDataBoxDataSource.Marketplace.API_MARKET -> "apimarket.aerodatabox.com — the Basic plan is free with no trial end."
                        AeroDataBoxDataSource.Marketplace.RAPIDAPI -> "rapidapi.com/aedbx-aedbx/api/aerodatabox — subscribe to the Basic plan."
                    },
                    onClick = { onMarketplace(market) }
                )
            }
        }
        SecretSetting(
            label = if (adb) "AeroDataBox key (${state.aeroDataBoxMarketplace.label})" else "aviationstack access key",
            isSet = state.flightKeySet,
            onSave = onSaveKey
        )
        state.flightRequestsRemaining?.let {
            Hint(
                if (adb) "$it lookups left this month on AeroDataBox."
                else "$it requests left this month. The free tier allows 100; a whole flight costs about 20."
            )
        }

        FieldLabel("Tracked (up to 2)")
        if (state.trackedFlights.isEmpty()) Hint("None yet.")
        state.trackedFlights.forEach { flight ->
            RemovableRow(text = flight, removeLabel = "Stop tracking $flight", onRemove = { onRemove(flight) })
        }
        AccentButton(text = "Track a flight", onClick = { adding = true })

        // Shows what caused each request, so a quota that drops faster than expected can be
        // traced to a specific action rather than guessed at.
        if (state.recentFlightRequests.isNotEmpty()) {
            FieldLabel("Recent requests")
            state.recentFlightRequests.take(5).forEach { Hint(it) }
        }
    }
    if (adding) {
        AddFlightDialog(
            onDismiss = { adding = false },
            onConfirm = { onAdd(it); adding = false },
            existingFlights = state.trackedFlights
        )
    }
}

@Composable
internal fun NewsCard(
    title: String,
    feeds: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    SettingsCard(title = title) {
        if (feeds.isEmpty()) Hint("No feeds. Add any RSS or Atom feed URL.")
        feeds.forEach { url ->
            RemovableRow(
                text = url.removePrefix("https://").removePrefix("www."),
                removeLabel = "Remove feed $url",
                onRemove = { onRemove(url) }
            )
        }
        AccentButton(text = "Add a feed", onClick = { adding = true })
    }
    if (adding) {
        AddFeedDialog(
            onDismiss = { adding = false },
            onConfirm = { onAdd(it); adding = false },
            existingFeeds = feeds
        )
    }
}

/**
 * Now Playing reads the device's media sessions, which Android exposes only to apps holding
 * Notification access. Replaced the Spotify sign-in on 2026-09-13: Spotify stopped accepting
 * app-scheme redirects, so that sign-in could never complete — and this covers radio too.
 */
/**
 * A folder of the user's own photos, shown on each theme's third page and optionally as the
 * screen saver. The system picker grants access to that folder only; no storage permission.
 */
@Composable
internal fun PhotoFrameCard(
    state: SettingsUiState,
    onChoose: (android.net.Uri) -> Unit,
    onClear: () -> Unit,
    onInterval: (Int) -> Unit,
    onScreenSaverPhotos: (Boolean) -> Unit
) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(onChoose)
    }
    SettingsCard(title = "Photo frame") {
        val folder = state.photoFolderName
        if (folder == null) {
            Hint("Show photos from a folder on this tablet. Only that folder is opened; nothing leaves the device.")
            AccentButton(text = "Choose a folder", onClick = { pick.launch(null) })
        } else {
            ValueRow(label = "Folder", value = folder, onClick = { pick.launch(null) })
            if (!state.photoFolderAccess) {
                Text(
                    "Access to this folder was lost. Choose it again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSettingsStyle.current.attention
                )
            } else {
                Hint(
                    when (state.photoCount) {
                        null -> "Counting photos…"
                        0 -> "No photos found in this folder or its subfolders."
                        else -> "${state.photoCount} photos."
                    }
                )
            }
            FieldLabel("Next photo every")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(15, 30, 60, 300).forEach { seconds ->
                    val selected = state.photoIntervalSeconds == seconds
                    TextButton(onClick = { onInterval(seconds) }) {
                        Text(
                            text = if (seconds < 60) "$seconds s" else "${seconds / 60} min",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            SwitchRow(
                label = "Photos as the screen saver",
                subtitle = "When the screen saver starts, show a slideshow with a small clock instead of the dashboard.",
                checked = state.screenSaverPhotos,
                onChange = onScreenSaverPhotos
            )
            AccentButton(text = "Remove folder", destructive = true, onClick = onClear)
        }
    }
}

@Composable
internal fun NowPlayingCard(title: String, state: SettingsUiState) {
    val context = LocalContext.current
    SettingsCard(title = title) {
        ValueRow(
            label = "Notification access",
            value = if (state.mediaAccess) "On" else "Off",
            onClick = { openNotificationAccess(context) }
        )
        if (state.mediaAccess) {
            Hint(
                if (state.playingFrom != null) {
                    "Showing \u201C${state.playingTitle.orEmpty()}\u201D from ${state.playingFrom}."
                } else {
                    "Nothing is playing. Start music, a podcast or a radio app and it appears on the dashboard."
                }
            )
            Hint("Spotify playing on another speaker shows here when the Spotify app on this tablet is in control.")
        } else {
            Hint(
                "Shows what any app on this tablet is playing \u2014 music, podcasts, radio \u2014 " +
                    "with play, pause and skip. No account or key needed."
            )
            Hint(
                "Android grants this only through Notification access, and its warning covers " +
                    "all notifications. QuantumSlate reads media sessions only; it does not read or keep your notifications."
            )
            AccentButton(text = "Grant notification access", onClick = { openNotificationAccess(context) })
            Hint(
                "Switch greyed out? Android 13 and later restrict this for sideloaded apps. " +
                    "Open App info, tap \u22EE, choose \u201CAllow restricted settings\u201D, then try again."
            )
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text("App info") }
        }
    }
}

/**
 * Opens the system's Notification access screen — straight to QuantumSlate's own switch where
 * Android supports it (11+), else the full list. Some OEM builds lack the detail screen.
 */
internal fun openNotificationAccess(context: android.content.Context) {
    val component = android.content.ComponentName(context, MediaNotificationListener::class.java)
    val intents = buildList {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            add(
                Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
            )
        }
        add(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    for (intent in intents) {
        val opened = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (opened) return
    }
}

@Composable
internal fun InsightCard(
    state: SettingsUiState,
    onPolicy: (InsightPolicy) -> Unit,
    onSaveGeminiKey: (String) -> Unit,
    onSaveEndpoint: (String) -> Unit,
    onSaveModel: (String) -> Unit
) {
    SettingsCard(title = "Cosmic insight") {
        Hint("The cosmic mode works fully without any of these. They only decide who interprets the chart.")
        InsightPolicy.entries.forEach { policy ->
            ChoiceRow(
                selected = state.insightPolicy == policy,
                title = policy.label,
                subtitle = when (policy) {
                    InsightPolicy.AUTO -> "Cloud, then your local model, then this device."
                    InsightPolicy.CLOUD_ONLY -> "Never contacts a machine on your network."
                    InsightPolicy.LOCAL_ONLY -> "Nothing leaves your network."
                    InsightPolicy.OFF -> "No model is ever contacted. Readings are composed here."
                },
                onClick = { onPolicy(policy) }
            )
        }
        SecretSetting(label = "Gemini API key", isSet = state.geminiKeySet, onSave = onSaveGeminiKey)
        TextSetting(
            label = "Local model endpoint",
            value = state.localLlmEndpoint,
            placeholder = "http://192.168.1.20:11434",
            keyboardType = KeyboardType.Uri,
            onSave = onSaveEndpoint
        )
        TextSetting(
            label = "Local model name",
            value = state.localLlmModel,
            placeholder = "llama3.2",
            onSave = onSaveModel
        )
    }
}

/** The Galactic Wire's lead picture: your PC first, Gemini only if paid for, the device always. */
@Composable
internal fun WirePicturesCard(
    state: SettingsUiState,
    onSaveEndpoint: (String) -> Unit,
    onSaveCheckpoint: (String) -> Unit,
    onGeminiImages: (Boolean) -> Unit,
    onCap: (Int) -> Unit,
    onRedraw: () -> Unit
) {
    SettingsCard(title = "Galactic Wire pictures") {
        Hint("One picture a day for the lead story. Tried in order: ComfyUI on your PC, then Gemini if you allow it, then a pixel scene drawn on this tablet. The Cosmic insight choice above applies here too.")
        TextSetting(
            label = "ComfyUI address",
            value = state.comfyUiEndpoint,
            placeholder = "http://192.168.1.20:8188",
            keyboardType = KeyboardType.Uri,
            onSave = onSaveEndpoint
        )
        Hint("Start ComfyUI with --listen so the tablet can reach it. Needs an SD 1.5 or SDXL checkpoint.")
        TextSetting(
            label = "Checkpoint (blank picks one)",
            value = state.comfyUiCheckpoint,
            placeholder = "sd_xl_base_1.0.safetensors",
            onSave = onSaveCheckpoint
        )
        SwitchRow(
            label = "Allow paid Gemini pictures",
            subtitle = "About US$0.04 per picture, billed to your Gemini key; Google has no free tier for images. Used only when your PC is unavailable.",
            checked = state.geminiImages,
            onChange = onGeminiImages
        )
        if (state.geminiImages) {
            FieldLabel("At most, per month")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GeminiIllustrator.CAP_CHOICES.forEach { cap ->
                    val selected = state.geminiImageCap == cap
                    TextButton(onClick = { onCap(cap) }) {
                        Text(
                            text = "$cap",
                            color = if (selected) LocalSettingsStyle.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Hint("${state.geminiImagesUsed} of ${state.geminiImageCap} used this month.")
        }
        state.wireArtStatus?.let { Hint(it) }
        AccentButton(text = if (state.wireArtRunning) "Drawing…" else "Draw today's picture again", enabled = !state.wireArtRunning, onClick = onRedraw)
    }
}
