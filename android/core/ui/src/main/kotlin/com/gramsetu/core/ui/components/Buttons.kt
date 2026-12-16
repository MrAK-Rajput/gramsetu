package com.gramsetu.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gramsetu.core.ui.R
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.core.ui.theme.gramSetuPressScale

/**
 * Primary high-emphasis CTA enforcing >= 56.dp touch target and press scale micro-interaction.
 */
@Composable
fun LargeActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.md),
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.primaryButtonMin)
                .gramSetuPressScale(interactionSource, enabled),
    ) {
        ButtonContentRow(text = text, icon = icon, painter = null, isLoading = false)
    }
}

/**
 * Primary CTA with built-in loading spinner state enforcing >= 56.dp touch target.
 */
@Composable
fun GramSetuLoadingButton(
    text: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    val effectiveEnabled = enabled && !isLoading
    Button(
        onClick = onClick,
        enabled = effectiveEnabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.md),
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.primaryButtonMin)
                .gramSetuPressScale(interactionSource, effectiveEnabled),
    ) {
        ButtonContentRow(
            text = if (isLoading) stringResource(id = R.string.action_loading) else text,
            icon = null,
            painter = null,
            isLoading = isLoading,
        )
    }
}

/**
 * Medium-emphasis tonal CTA enforcing >= 48.dp touch target.
 */
@Composable
fun GramSetuTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.small,
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTargetMin)
                .gramSetuPressScale(interactionSource, enabled),
    ) {
        ButtonContentRow(text = text, icon = icon, painter = null, isLoading = false)
    }
}

/**
 * Secondary outlined CTA enforcing >= 48.dp touch target.
 */
@Composable
fun GramSetuSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTargetMin)
                .gramSetuPressScale(interactionSource, enabled),
    ) {
        ButtonContentRow(text = text, icon = icon, painter = null, isLoading = false)
    }
}

/**
 * Outlined destructive action button for DPDP account erasure and consent withdrawal.
 */
@Composable
fun GramSetuDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    val scheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, scheme.error),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTargetMin)
                .gramSetuPressScale(interactionSource, enabled),
    ) {
        ButtonContentRow(text = text, icon = icon, painter = null, isLoading = false)
    }
}

/**
 * Accessible vector icon button guaranteeing >= 48.dp touch target and explicit content description.
 */
@Composable
fun GramSetuIconActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val minSize = GramSetuTheme.spacing.touchTargetMin
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .defaultMinSize(minWidth = minSize, minHeight = minSize)
                .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = LocalContentColor.current)
    }
}

/**
 * Accessible painter-backed icon button guaranteeing >= 48.dp touch target and content description.
 */
@Composable
fun GramSetuPainterIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    painter: Painter,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val minSize = GramSetuTheme.spacing.touchTargetMin
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .defaultMinSize(minWidth = minSize, minHeight = minSize)
                .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(painter = painter, contentDescription = null, tint = LocalContentColor.current)
    }
}

/**
 * Tactile voice push-to-talk control with gentle pulse halo during active listening.
 */
@Composable
fun GramSetuVoicePushToTalkButton(
    state: GramSetuVoiceButtonState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelOverride: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = GramSetuTheme.motion
    val isListening = state == GramSetuVoiceButtonState.LISTENING
    val isProcessing = state == GramSetuVoiceButtonState.PROCESSING
    val targetColor =
        when (state) {
            GramSetuVoiceButtonState.IDLE -> scheme.primary
            GramSetuVoiceButtonState.LISTENING -> scheme.error
            GramSetuVoiceButtonState.PROCESSING -> scheme.tertiary
        }
    val containerColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = motion.standardTween(),
        label = "voiceButtonColor",
    )
    val label =
        labelOverride
            ?: when (state) {
                GramSetuVoiceButtonState.IDLE -> stringResource(id = R.string.voice_tap_to_speak)
                GramSetuVoiceButtonState.LISTENING -> stringResource(id = R.string.voice_listening_now)
                GramSetuVoiceButtonState.PROCESSING -> stringResource(id = R.string.voice_processing_now)
            }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GramSetuTheme.spacing.sm),
    ) {
        VoiceMicCircle(
            isListening = isListening,
            isProcessing = isProcessing,
            containerColor = containerColor,
            contentDescription = label,
            onClick = onClick,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isListening) scheme.error else scheme.onSurface,
        )
    }
}

@Composable
private fun VoiceMicCircle(
    isListening: Boolean,
    isProcessing: Boolean,
    containerColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val motion = GramSetuTheme.motion
    val haloScale =
        if (isListening && !motion.reduceMotion) {
            val transition = rememberInfiniteTransition(label = "voicePulse")
            val pulse by transition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.24f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = motion.pulseDurationMs),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "voicePulseScale",
            )
            pulse
        } else {
            1.0f
        }

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp)) {
        if (isListening) {
            Surface(
                shape = CircleShape,
                color = containerColor.copy(alpha = 0.20f),
                modifier =
                    Modifier
                        .size(68.dp)
                        .graphicsLayer {
                            scaleX = haloScale
                            scaleY = haloScale
                        },
            ) {}
        }
        FilledIconButton(
            onClick = onClick,
            enabled = !isProcessing,
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = containerColor,
                    contentColor = Color.White,
                ),
            modifier =
                Modifier
                    .size(68.dp)
                    .semantics { this.contentDescription = contentDescription },
        ) {
            if (isProcessing) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                Icon(
                    painter = painterResource(id = if (isListening) R.drawable.ic_stop else R.drawable.ic_mic),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

/**
 * Accessible filter chip enforcing >= 48.dp height and clear selected checkmark.
 */
@Composable
fun GramSetuFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        leadingIcon =
            if (selected) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                null
            },
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier.defaultMinSize(minHeight = GramSetuTheme.spacing.touchTargetMin),
    )
}

@Composable
private fun ButtonContentRow(
    text: String,
    icon: ImageVector?,
    painter: Painter?,
    isLoading: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
        } else if (painter != null) {
            Icon(painter = painter, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
