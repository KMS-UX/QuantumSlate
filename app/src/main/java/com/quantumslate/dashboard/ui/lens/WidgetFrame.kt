package com.quantumslate.dashboard.ui.lens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.ui.components.EmptyStateWidget
import com.quantumslate.dashboard.ui.components.ErrorStateWidget
import com.quantumslate.dashboard.ui.components.WidgetLoadingIndicator

/**
 * The one place a widget's non-content states are rendered.
 *
 * Every dashboard passes a [WidgetPresentation] through here and supplies only the content
 * case. Loading, empty, failure and permission-blocked look the same everywhere and are fixed
 * in one edit — which is the whole point of the lens layer, and the thing whose absence made
 * a fourth mode expensive enough to retire two.
 *
 * Styling still varies by mode: this reads [MaterialTheme], so the cosmic scheme and the
 * newspaper scheme render the same states in their own colours and type.
 */
@Composable
fun <T> WidgetFrame(
    presentation: WidgetPresentation<T>,
    title: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onAction: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    /**
     * Replaces the default title row.
     *
     * The newspaper sets its headings in a serif inside a ruled box, and QuantumEffect puts
     * them on a scanlined panel with corner ticks; neither is the default row, and both
     * already draw their own. Pass an empty lambda to suppress the heading entirely, which is
     * what a mode whose own container supplies it should do. [title] is still used for the
     * failure message and the loading line, so give it a real name either way.
     */
    header: @Composable (() -> Unit)? = null,
    content: @Composable (T) -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            header()
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                trailing?.invoke()
            }
        }

        // Fade between KINDS of state, never between two readings of the same kind: contentKey
        // collapses every Content to one key, so arriving data updates the panel in place and
        // only a real change - content to failed, loading to content - crossfades. SizeTransform
        // does not clip, because a panel that grows while fading looks like a glitch on a wall
        // display. A fade and nothing else: no slide, no scale, nothing that moves across the
        // screen for someone who would rather it did not.
        AnimatedContent(
            targetState = presentation,
            contentKey = { it.stateKey },
            transitionSpec = {
                fadeIn(animationSpec = tween(durationMillis = 220)) togetherWith
                    fadeOut(animationSpec = tween(durationMillis = 140)) using
                    SizeTransform(clip = false)
            },
            label = "widget-state"
        ) { shown ->
        when (shown) {
            is WidgetPresentation.Content -> {
                content(shown.value)
                if (shown.isStale) {
                    // A failed refresh over good cached data is a staleness note, not an
                    // error screen — the data on show is still the last real reading.
                    Text(
                        text = "Showing last known values",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            is WidgetPresentation.Loading -> WidgetLoadingIndicator(
                modifier = Modifier.padding(vertical = 12.dp),
                message = "Loading $title…"
            )

            is WidgetPresentation.Empty -> EmptyStateWidget(
                message = shown.message,
                modifier = Modifier.padding(top = 8.dp),
                actionLabel = shown.actionLabel,
                onAction = onAction
            )

            is WidgetPresentation.Failed -> ErrorStateWidget(
                errorMessage = shown.message,
                onRetry = onRetry ?: {},
                modifier = Modifier.padding(top = 8.dp),
                title = "$title unavailable"
            )

            is WidgetPresentation.NeedsPermission -> EmptyStateWidget(
                message = shown.message,
                modifier = Modifier.padding(top = 8.dp),
                actionLabel = shown.actionLabel,
                onAction = onAction
            )
        }
        }
    }
}

/**
 * A label and value on one line, read as a single phrase by TalkBack.
 *
 * Without [clearAndSetSemantics] a screen reader announces the two halves separately, which
 * turns a table of readings into a stream of disconnected fragments.
 */
@Composable
fun ReadingRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "$label: $value" },
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
