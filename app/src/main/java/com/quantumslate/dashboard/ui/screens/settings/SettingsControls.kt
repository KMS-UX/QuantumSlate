package com.quantumslate.dashboard.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.ui.theme.QuantumSlateTheme

/**
 * The rows, fields and dialogs every settings card is built from.
 *
 * Kept together because consistency between them is the point: every row is 48dp tall, and every
 * secret field reports whether it is set without ever showing what it is set to. A card reaches
 * for one of these rather than laying out its own.
 */
// ============================================================================
// Controls — written once, themed by QuantumSlateTheme and LocalSettingsStyle
// ============================================================================

@Composable
internal fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
internal fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    )
}

@Composable
internal fun ValueRow(label: String, value: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (onClick != null) LocalSettingsStyle.current.accent
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

@Composable
internal fun ChoiceRow(selected: Boolean, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            subtitle?.let { Hint(it) }
        }
    }
}

@Composable
internal fun SwitchRow(label: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            subtitle?.let { Hint(it) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun RemovableRow(text: String, removeLabel: String, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, contentDescription = removeLabel, tint = destructiveColor())
        }
    }
}

@Composable
internal fun AccentButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    OutlinedButton(onClick = onClick, enabled = enabled) {
        // bodyMedium, not the button default labelLarge: the mode typographies do not all
        // define labelLarge, and the fallback is the system font.
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (destructive) destructiveColor() else LocalSettingsStyle.current.accent
        )
    }
}

/**
 * A permission prompt with a second route to the system settings page.
 *
 * Once a user has denied a permission twice, Android stops showing the dialog and the
 * request silently does nothing — so a lone "Grant" button becomes a dead control.
 */
@Composable
internal fun PermissionActions(message: String, onGrant: () -> Unit) {
    val context = LocalContext.current
    Text(message, style = MaterialTheme.typography.bodySmall, color = LocalSettingsStyle.current.attention)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccentButton(text = "Grant access", onClick = onGrant)
        TextButton(onClick = {
            context.startActivity(
                Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }) { Text("Android settings") }
    }
}

/** A key or token: shows only whether it is set, and edits in a masked field. */
@Composable
internal fun SecretSetting(label: String, isSet: Boolean, onSave: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    ValueRow(label = label, value = if (isSet) "Set" else "Not set", onClick = { editing = true })
    if (editing) {
        EditDialog(
            title = label,
            initial = "",
            placeholder = if (isSet) "Enter a new key to replace it" else "Paste your key",
            secret = true,
            keyboardType = KeyboardType.Password,
            onSave = { onSave(it); editing = false },
            onDismiss = { editing = false }
        )
    }
}

/** A non-secret value, shown in full. */
@Composable
internal fun TextSetting(
    label: String,
    value: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onSave: (String) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    ValueRow(label = label, value = value.ifBlank { "Not set" }, onClick = { editing = true })
    if (editing) {
        EditDialog(
            title = label,
            initial = value,
            placeholder = placeholder,
            secret = false,
            keyboardType = keyboardType,
            onSave = { onSave(it); editing = false },
            onDismiss = { editing = false }
        )
    }
}

@Composable
internal fun EditDialog(
    title: String,
    initial: String,
    placeholder: String,
    secret: Boolean,
    keyboardType: KeyboardType,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    var reveal by remember { mutableStateOf(false) }
    // Open straight into typing: the dialog exists only to edit this one value.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                trailingIcon = if (secret) {
                    {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (reveal) "Hide" else "Show"
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = !secret || text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
