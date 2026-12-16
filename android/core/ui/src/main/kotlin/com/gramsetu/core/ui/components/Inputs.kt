package com.gramsetu.core.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.gramsetu.core.ui.theme.GramSetuTheme

/**
 * Standardized Material 3 text input with rounded 12.dp corners and inline supporting/error feedback.
 */
@Composable
fun GramSetuTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    config: GramSetuTextFieldConfig = GramSetuTextFieldConfig(),
) {
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label, style = MaterialTheme.typography.bodyMedium) },
        supportingText =
            if (!config.supportingText.isNullOrBlank()) {
                { Text(text = config.supportingText, style = MaterialTheme.typography.bodySmall) }
            } else {
                null
            },
        isError = config.isError,
        singleLine = config.singleLine,
        minLines = config.minLines,
        maxLines = config.maxLines,
        keyboardOptions = config.keyboardOptions,
        visualTransformation = config.visualTransformation,
        leadingIcon = config.leadingIcon,
        trailingIcon = config.trailingIcon,
        shape = MaterialTheme.shapes.small,
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = scheme.primary,
                unfocusedBorderColor = scheme.outline,
                errorBorderColor = scheme.error,
            ),
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = GramSetuTheme.spacing.primaryButtonMin),
    )
}

/**
 * Full-row accessible clickable container (>= 48.dp height) for checkboxes, radio buttons, and switches.
 */
@Composable
fun GramSetuSelectableRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingControl: @Composable () -> Unit,
) {
    val spacing = GramSetuTheme.spacing
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTargetMin)
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onClick)
                .padding(horizontal = spacing.xs, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        leadingControl()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
