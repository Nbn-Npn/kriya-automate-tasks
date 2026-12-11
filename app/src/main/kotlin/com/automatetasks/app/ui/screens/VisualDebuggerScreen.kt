package com.automatetasks.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.variable.VariableScope
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.engine.TraceEvent
import com.automatetasks.app.runtime.engine.TraceStatus
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.formatSmartTimestamp
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeRuleGreen
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.ScopeSystemGray
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireForkCyan
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisualDebuggerScreen(
    activeDifferentials: List<StateDifferentialEntry>,
    observedVariables: List<AutomationVariable<*>>,
    traceEvents: List<TraceEvent>,
    onClearLogs: () -> Unit,
    onJumpToRuleNode: (ruleId: String, nodeId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val orderedTraceEvents = remember(traceEvents) { traceEvents.asReversed() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header row
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.debugger_title),
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${activeDifferentials.size} · ${observedVariables.size} · ${traceEvents.size}",
                        style = MaterialTheme.typography.labelMedium.withTabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                val clearInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClearLogs()
                    },
                    enabled = traceEvents.isNotEmpty(),
                    interactionSource = clearInteraction,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(clearInteraction, enabled = traceEvents.isNotEmpty()),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, hairlineColor),
                ) {
                    Icon(
                        imageVector = AppIcons.Trash,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.clear_logs),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Section 1: Explicit State Differential Table
        item(key = "section_differentials") {
            DebuggerSectionHeader(
                title = stringResource(R.string.active_differentials_title),
                count = activeDifferentials.size,
                accent = WireForkCyan,
            )
        }

        item(key = "differentials_table") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                if (activeDifferentials.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.no_active_differentials),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        activeDifferentials.forEachIndexed { index, entry ->
                            StateDifferentialRow(entry = entry)
                            if (index < activeDifferentials.lastIndex) {
                                HorizontalDivider(color = hairlineColor)
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Visual Variable Pills Inspector
        item(key = "section_variables") {
            DebuggerSectionHeader(
                title = stringResource(R.string.variables_inspector_title),
                count = observedVariables.size,
                accent = ScopeGlobalPurple,
            )
        }

        item(key = "variables_pills") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    observedVariables.forEach { variable ->
                        VariableScopePill(variable = variable)
                    }
                }
            }
        }

        // Section 3: Interactive Trace Logs
        item(key = "section_trace") {
            DebuggerSectionHeader(
                title = stringResource(R.string.trace_logs_title),
                count = traceEvents.size,
                accent = WireTrueEmerald,
            )
        }

        if (orderedTraceEvents.isEmpty()) {
            item(key = "trace_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, hairlineColor),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Bug,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.no_trace_events),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(
                items = orderedTraceEvents,
                key = { it.id },
            ) { event ->
                TraceEventCard(
                    event = event,
                    hairlineColor = hairlineColor,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onJumpToRuleNode(event.ruleId, event.nodeId)
                    },
                )
            }
        }
    }
}

@Composable
private fun DebuggerSectionHeader(
    title: String,
    count: Int,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = accent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, accent.copy(alpha = HairlineAlpha)),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    .withTabularNums(),
                color = accent,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun StateDifferentialRow(entry: StateDifferentialEntry) {
    val baselineIsolated = BidiTextIsolator.isolateLtr(entry.baselineValue.ifEmpty { "∅" })
    val targetIsolated = BidiTextIsolator.isolateLtr(entry.targetValue.ifEmpty { "∅" })

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = BidiTextIsolator.isolateLtr(entry.settingKey),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${BidiTextIsolator.isolateLtr(entry.ruleId)} · ${formatSmartTimestamp(entry.activatedAtMs)}",
                style = MaterialTheme.typography.labelSmall.withTabularNums(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = WireForkCyan.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, WireForkCyan.copy(alpha = HairlineAlpha)),
        ) {
            Text(
                text = stringResource(
                    R.string.restore_baseline_target,
                    baselineIsolated,
                    targetIsolated,
                ),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ).withTabularNums(),
                color = WireForkCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun VariableScopePill(variable: AutomationVariable<*>) {
    val (scopeLabel, scopeColor) = when (variable.scope) {
        VariableScope.STEP_LOCAL -> stringResource(R.string.variable_scope_step) to ScopeStepBlue
        VariableScope.RULE_LIFECYCLE -> stringResource(R.string.variable_scope_rule) to ScopeRuleGreen
        VariableScope.GLOBAL_PERSISTENT -> stringResource(R.string.variable_scope_global) to ScopeGlobalPurple
        VariableScope.SYSTEM_READONLY -> stringResource(R.string.variable_scope_system) to ScopeSystemGray
    }

    val rawValue = variable.value?.toString().orEmpty().ifEmpty { "∅" }
    val displayValue = BidiTextIsolator.isolateTechnicalTokens(
        if (rawValue.length > 48) "${rawValue.take(45)}…" else rawValue,
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = scopeColor.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, scopeColor.copy(alpha = HairlineAlpha)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = scopeColor,
            ) {
                Text(
                    text = scopeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }

            Text(
                text = BidiTextIsolator.isolateLtr(variable.identifier),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = "=",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = displayValue,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ).withTabularNums(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TraceEventCard(
    event: TraceEvent,
    hairlineColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val statusColor = when (event.status) {
        TraceStatus.SUCCEEDED -> WireTrueEmerald
        TraceStatus.FAILED -> WireErrorCoral
        TraceStatus.RESTORED -> WireForkCyan
        TraceStatus.SKIPPED -> WireFalseAmber
        TraceStatus.STARTED -> ScopeStepBlue
    }
    val shape = RoundedCornerShape(14.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .emilPressable(interactionSource)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top row: status badge + rule/node info + duration & smart timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = HairlineAlpha)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Text(
                                text = event.status.name,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = statusColor,
                                maxLines = 1,
                            )
                        }
                    }

                    Text(
                        text = "${event.durationMs} ms",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        ).withTabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                Text(
                    text = formatSmartTimestamp(event.timestampMs),
                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // Rule title & block/node identifier
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = BidiTextIsolator.isolateTechnicalTokens(
                        event.ruleTitle.ifBlank { event.ruleId },
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${BidiTextIsolator.isolateLtr(event.blockTypeKey)} · ${BidiTextIsolator.isolateLtr(event.nodeId)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Optional detail message
            if (event.detail.isNotBlank()) {
                Text(
                    text = BidiTextIsolator.isolateTechnicalTokens(event.detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Tap-to-jump-to-canvas affordance
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.CenterFocus,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.tap_to_jump_canvas),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = AppIcons.ChevronForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
