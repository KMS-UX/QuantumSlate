package com.quantumslate.dashboard.ui.cosmic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.data.insight.InsightTier

/**
 * The oracle.
 *
 * Its title and its prompt change with the tier that will answer, because the honest thing to
 * call a deterministic reference panel is not "Ask AI". CosmicDaily's version was labelled for
 * a cloud model in every state, including the state where no key was configured and the only
 * possible reply was an apology.
 */
@Composable
fun OracleDialog(
    question: String,
    answer: Reading?,
    isLoading: Boolean,
    availableTier: InsightTier,
    onQuestionChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val isModelBacked = availableTier != InsightTier.DETERMINISTIC

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isModelBacked) "Cosmic Oracle" else "Sky Reference",
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isModelBacked) {
                        "Ask about the sky. The computed positions are sent as fact; only the " +
                            "interpretation is generated."
                    } else {
                        "No model is available, so this answers from the computed chart " +
                            "directly. Name a body or a sign — \"What is Mars doing?\""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = question,
                    onValueChange = onQuestionChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Question") },
                    singleLine = false,
                    maxLines = 3
                )

                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Text(
                            text = "Consulting…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                answer?.let {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = it.text,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            TierBadge(
                                tier = it.tier,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = question.isNotBlank() && !isLoading) {
                Text("Ask")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Says which tier produced a piece of prose.
 *
 * Small and unobtrusive, but never omitted: the difference between a cloud model's reading and
 * one composed on the device is exactly the kind of thing an ambient display makes easy to
 * forget.
 */
@Composable
fun TierBadge(
    tier: InsightTier,
    modifier: Modifier = Modifier
) {
    val description = when (tier) {
        InsightTier.CLOUD -> "Interpreted by a cloud model"
        InsightTier.LOCAL -> "Interpreted by your local model"
        InsightTier.DETERMINISTIC -> "Composed on this device from the computed chart"
    }

    Text(
        text = "${tier.badge.uppercase()} · $description",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}
