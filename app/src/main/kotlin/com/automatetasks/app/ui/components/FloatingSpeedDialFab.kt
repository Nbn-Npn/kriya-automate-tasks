package com.automatetasks.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.rememberReducedMotion
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireForkCyan

@Composable
fun FloatingSpeedDialFab(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAiModeClick: () -> Unit,
    onManualModeClick: () -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val fabInteraction = remember { MutableInteractionSource() }

    val iconRotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else 180,
            easing = EmilEaseOut,
        ),
        label = "speed_dial_fab_rotation",
    )

    val enterSpec = remember(reducedMotion) {
        if (reducedMotion) {
            fadeIn(tween(0))
        } else {
            fadeIn(tween(durationMillis = 190, easing = EmilEaseOut)) +
                scaleIn(
                    initialScale = 0.94f,
                    animationSpec = tween(durationMillis = 190, easing = EmilEaseOut),
                )
        }
    }
    val exitSpec = remember(reducedMotion) {
        if (reducedMotion) {
            fadeOut(tween(0))
        } else {
            fadeOut(tween(durationMillis = 150, easing = EmilEaseOut)) +
                scaleOut(
                    targetScale = 0.94f,
                    animationSpec = tween(durationMillis = 150, easing = EmilEaseOut),
                )
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = enterSpec,
            exit = exitSpec,
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SpeedDialActionPill(
                    icon = AppIcons.Sparkles,
                    label = stringResource(R.string.fab_ai_mode),
                    accentColor = ScopeGlobalPurple,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpandedChange(false)
                        onAiModeClick()
                    },
                )
                SpeedDialActionPill(
                    icon = AppIcons.Flowchart,
                    label = stringResource(R.string.fab_manual_mode),
                    accentColor = ScopeStepBlue,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpandedChange(false)
                        onManualModeClick()
                    },
                )
                SpeedDialActionPill(
                    icon = AppIcons.Download,
                    label = stringResource(R.string.fab_import),
                    accentColor = WireForkCyan,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpandedChange(false)
                        onImportClick()
                    },
                )
            }
        }

        val fabLabel = stringResource(R.string.new_rule)
        val fabShape = RoundedCornerShape(18.dp)
        Surface(
            modifier = Modifier
                .size(56.dp)
                .emilPressable(fabInteraction, activeScale = 0.94f)
                .clip(fabShape)
                .semantics {
                    contentDescription = fabLabel
                }
                .clickable(
                    interactionSource = fabInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpandedChange(!expanded)
                    },
                ),
            shape = fabShape,
            color = if (expanded) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.primary
            },
            contentColor = if (expanded) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onPrimary
            },
            shadowElevation = 8.dp,
            border = BorderStroke(
                width = 1.dp,
                color = if (expanded) {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
                } else {
                    Color.White.copy(alpha = 0.22f)
                },
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.Plus,
                    contentDescription = null,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            rotationZ = iconRotation
                        },
                )
            }
        }
    }
}

@Composable
private fun SpeedDialActionPill(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(999.dp)
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource, activeScale = 0.96f)
            .clip(pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = pillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = accentColor,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
