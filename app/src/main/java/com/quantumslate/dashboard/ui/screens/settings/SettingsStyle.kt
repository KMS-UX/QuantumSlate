package com.quantumslate.dashboard.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.ui.components.QePanel
import com.quantumslate.dashboard.ui.theme.CosmicAmber
import com.quantumslate.dashboard.ui.theme.CosmicCyan
import com.quantumslate.dashboard.ui.theme.CosmicNight1
import com.quantumslate.dashboard.ui.theme.CosmicRust
import com.quantumslate.dashboard.ui.theme.CosmicStarlightDim
import com.quantumslate.dashboard.ui.theme.CosmicViolet
import com.quantumslate.dashboard.ui.theme.OldStandard
import com.quantumslate.dashboard.ui.theme.QeAlertRed
import com.quantumslate.dashboard.ui.theme.QeAtomGold
import com.quantumslate.dashboard.ui.theme.QeFg3
import com.quantumslate.dashboard.ui.theme.QeSuccessGreen
import com.quantumslate.dashboard.ui.theme.QeTeal
import com.quantumslate.dashboard.ui.theme.RetroAccent
import com.quantumslate.dashboard.ui.theme.RetroOnBackground

/**
 * How Settings looks in the mode it was opened from.
 *
 * Settings follows the dashboard you came from. Doing that by writing each control three
 * times would reintroduce exactly the multiplier that retired two modes on 2026-08-28, so
 * every control is written once against the colours and typography `QuantumSlateTheme`
 * already provides per mode, and only the few things a colour scheme cannot express live
 * here: how a card is framed, and the status colours.
 */
data class SettingsStyle(
    val mode: UiMode,
    val frame: CardFrame,
    val ready: Color,
    val attention: Color,
    val notSetUp: Color,
    /** Accent for card titles and interactive highlights. */
    val accent: Color,
    val uppercaseTitles: Boolean
)

enum class CardFrame {
    /** Double rule over a caps headline, no fill — a newspaper section. */
    NEWSPAPER_RULE,

    /** QuantumEffect's scanlined, corner-ticked HUD panel. */
    HUD_PANEL,

    /** A soft, bordered night-sky card. */
    NIGHT_CARD
}

fun settingsStyleFor(mode: UiMode): SettingsStyle = when (mode) {
    UiMode.QUANTUM_EFFECT -> SettingsStyle(
        mode = mode,
        frame = CardFrame.HUD_PANEL,
        ready = QeSuccessGreen,
        attention = QeAtomGold,
        notSetUp = QeFg3,
        accent = QeTeal,
        uppercaseTitles = true
    )
    UiMode.COSMIC -> SettingsStyle(
        mode = mode,
        frame = CardFrame.NIGHT_CARD,
        ready = CosmicCyan,
        attention = CosmicAmber,
        notSetUp = CosmicStarlightDim,
        accent = CosmicAmber,
        uppercaseTitles = true
    )
    // Quantum Daily, and any retired mode that somehow reaches here.
    else -> SettingsStyle(
        mode = UiMode.QUANTUM_DAILY,
        frame = CardFrame.NEWSPAPER_RULE,
        ready = Color(0xFF3E6B3A),
        attention = RetroAccent,
        notSetUp = RetroOnBackground.copy(alpha = 0.45f),
        accent = RetroAccent,
        uppercaseTitles = true
    )
}

val LocalSettingsStyle = staticCompositionLocalOf { settingsStyleFor(UiMode.QUANTUM_DAILY) }

/** A titled group of controls, framed in the current mode's manner. */
@Composable
fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val style = LocalSettingsStyle.current
    val shownTitle = if (style.uppercaseTitles) title.uppercase() else title

    when (style.frame) {
        CardFrame.HUD_PANEL -> QePanel(
            title = title,
            accent = style.accent,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
        }

        CardFrame.NIGHT_CARD -> Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CosmicNight1)
                .border(1.dp, CosmicViolet.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = shownTitle,
                style = MaterialTheme.typography.labelSmall,
                color = style.accent,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(4.dp))
            content()
        }

        CardFrame.NEWSPAPER_RULE -> Column(modifier = modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 3.dp, color = RetroOnBackground.copy(alpha = 0.8f))
            Spacer(Modifier.height(2.dp))
            HorizontalDivider(thickness = 1.dp, color = RetroOnBackground.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            Text(
                text = shownTitle,
                fontFamily = OldStandard,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = 1.5.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** A small filled dot in the colour of a [SourceHealth]. */
@Composable
fun HealthDot(health: SourceHealth, modifier: Modifier = Modifier) {
    val style = LocalSettingsStyle.current
    val color = when (health) {
        SourceHealth.READY -> style.ready
        SourceHealth.NEEDS_ATTENTION -> style.attention
        SourceHealth.NOT_SET_UP -> style.notSetUp
    }
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color)
    )
}

/** Warning colour for destructive actions, per mode. */
@Composable
fun destructiveColor(): Color = when (LocalSettingsStyle.current.frame) {
    CardFrame.HUD_PANEL -> QeAlertRed
    CardFrame.NIGHT_CARD -> CosmicRust
    CardFrame.NEWSPAPER_RULE -> MaterialTheme.colorScheme.error
}
