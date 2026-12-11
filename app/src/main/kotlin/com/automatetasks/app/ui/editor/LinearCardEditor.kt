package com.automatetasks.app.ui.editor

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.projection.LinearCardProjection
import com.automatetasks.app.core.projection.LinearThenItem
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.variable.VariableScope
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.ui.design.EMIL_ENTER_MS
import com.automatetasks.app.ui.design.EMIL_EXIT_MS
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.rememberReducedMotion
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeRuleGreen
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.ScopeSystemGray
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireForkCyan
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

private val VARIABLE_TOKEN_REGEX = Regex("""\{\{([^{}]+)\}\}""")

@Composable
fun LinearCardEditor(
    projection: LinearCardProjection,
    activeDifferentials: List<StateDifferentialEntry>,
    variables: List<AutomationVariable<*>>,
    onAddTriggerClick: () -> Unit,
    onRemoveTrigger: (String) -> Unit,
    onAddConstraintClick: () -> Unit,
    onCycleConstraintOperator: (ConstraintSpec) -> Unit,
    onRemoveConstraint: (String) -> Unit,
    onAddActionClick: () -> Unit,
    onToggleRestore: (String) -> Unit,
    onTestNode: (String) -> Unit,
    onRemoveNode: (String) -> Unit,
    onJumpToFlowchartNode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Section 1: WHEN (OR)
        item(key = "header_when") {
            SectionHeader(
                title = stringResource(R.string.section_when_or),
                accentColor = MaterialTheme.colorScheme.primary,
            )
        }

        items(items = projection.whenTriggers, key = { "trg_${it.id}" }) { trigger ->
            TriggerLinearCard(
                trigger = trigger,
                context = context,
                onRemove = { onRemoveTrigger(trigger.id) },
            )
        }

        item(key = "add_trigger_btn") {
            AddSectionButton(
                label = stringResource(R.string.add_trigger),
                accentColor = MaterialTheme.colorScheme.primary,
                onClick = onAddTriggerClick,
            )
        }

        // Section 2: ONLY IF
        item(key = "header_only_if") {
            SectionHeader(
                title = stringResource(R.string.section_only_if),
                accentColor = WireFalseAmber,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        items(items = projection.onlyIfConstraints, key = { "cnd_${it.id}" }) { constraint ->
            ConstraintLinearCard(
                constraint = constraint,
                context = context,
                onCycleOperator = { onCycleConstraintOperator(constraint) },
                onRemove = { onRemoveConstraint(constraint.id) },
            )
        }

        item(key = "add_constraint_btn") {
            AddSectionButton(
                label = stringResource(R.string.add_constraint),
                accentColor = WireFalseAmber,
                onClick = onAddConstraintClick,
            )
        }

        // Section 3: THEN
        item(key = "header_then") {
            SectionHeader(
                title = stringResource(R.string.section_then),
                accentColor = WireTrueEmerald,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        items(
            items = projection.thenItems,
            key = { item ->
                when (item) {
                    is LinearThenItem.SimpleAction -> "act_${item.node.id}"
                    is LinearThenItem.CollapsibleBranchBlock -> "branch_${item.rootNode.id}"
                }
            },
        ) { item ->
            when (item) {
                is LinearThenItem.SimpleAction -> {
                    SimpleActionLinearCard(
                        ruleId = projection.ruleId,
                        node = item.node,
                        context = context,
                        activeDifferentials = activeDifferentials,
                        variables = variables,
                        onToggleRestore = { onToggleRestore(item.node.id) },
                        onTestNode = { onTestNode(item.node.id) },
                        onRemoveNode = { onRemoveNode(item.node.id) },
                    )
                }
                is LinearThenItem.CollapsibleBranchBlock -> {
                    CollapsibleBranchLinearCard(
                        block = item,
                        context = context,
                        reducedMotion = reducedMotion,
                        onTestNode = onTestNode,
                        onJumpToFlowchartNode = { onJumpToFlowchartNode(item.rootNode.id) },
                    )
                }
            }
        }

        item(key = "add_action_btn") {
            AddSectionButton(
                label = stringResource(R.string.add_action),
                accentColor = WireTrueEmerald,
                onClick = onAddActionClick,
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accentColor),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TriggerLinearCard(
    trigger: TriggerSpec,
    context: Context,
    onRemove: () -> Unit,
) {
    val block = BlockRegistry.getByKey(trigger.blockTypeKey)
    val paramSummary = formatLinearParameters(context, trigger.parameters)
    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = block?.titleEn ?: trigger.blockTypeKey,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (paramSummary.isNotEmpty()) {
                    Text(
                        text = paramSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (block != null) {
                PowerTierBadge(tier = block.powerTier)
            }
            val deleteInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onRemove,
                interactionSource = deleteInteraction,
                modifier = Modifier
                    .size(48.dp)
                    .emilPressable(deleteInteraction),
            ) {
                Icon(
                    imageVector = AppIcons.Trash,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ConstraintLinearCard(
    constraint: ConstraintSpec,
    context: Context,
    onCycleOperator: () -> Unit,
    onRemove: () -> Unit,
) {
    val block = BlockRegistry.getByKey(constraint.blockTypeKey)
    val paramSummary = formatLinearParameters(context, constraint.parameters)
    val shape = RoundedCornerShape(16.dp)
    val opInteraction = remember { MutableInteractionSource() }
    val opLabel = if (constraint.negated && constraint.operator != LogicOperator.NOT) {
        "NOT ${constraint.operator.name}"
    } else {
        constraint.operator.name
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Tappable AND / OR / XOR / NOT operator pill
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .emilPressable(opInteraction)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = opInteraction,
                        indication = null,
                        onClick = onCycleOperator,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = WireFalseAmber.copy(alpha = 0.16f),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = WireFalseAmber.copy(alpha = HairlineAlpha),
                        shape = RoundedCornerShape(8.dp),
                    ),
                ) {
                    Text(
                        text = opLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = WireFalseAmber,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = block?.titleEn ?: constraint.blockTypeKey,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (paramSummary.isNotEmpty()) {
                    Text(
                        text = paramSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            PowerTierBadge(tier = constraint.powerTier)

            val deleteInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onRemove,
                interactionSource = deleteInteraction,
                modifier = Modifier
                    .size(48.dp)
                    .emilPressable(deleteInteraction),
            ) {
                Icon(
                    imageVector = AppIcons.Trash,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SimpleActionLinearCard(
    ruleId: String,
    node: DagNode,
    context: Context,
    activeDifferentials: List<StateDifferentialEntry>,
    variables: List<AutomationVariable<*>>,
    onToggleRestore: () -> Unit,
    onTestNode: () -> Unit,
    onRemoveNode: () -> Unit,
) {
    val block = BlockRegistry.getByKey(node.blockTypeKey)
    val paramSummary = formatLinearParameters(context, node.parameters)
    val showRestore = block?.supportsRestore == true || node.restoreOnDeactivate
    val settingKey = node.parameters[AstParameterKeys.SETTING_KEY]
    val activeDiff = if (!settingKey.isNullOrBlank()) {
        activeDifferentials.lastOrNull { it.ruleId == ruleId && it.settingKey == settingKey }
    } else {
        null
    }
    val relevantPills = remember(node.parameters, variables) {
        resolveVariablePills(node, variables)
    }
    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                shape = shape,
            ),
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = block?.titleEn ?: node.blockTypeKey,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (block != null && block.requiredPrivilege != PrivilegeLevel.STANDARD_SANDBOX) {
                    PrivilegePill(privilege = block.requiredPrivilege)
                }
            }

            if (paramSummary.isNotEmpty()) {
                Text(
                    text = paramSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Visual Variable Pills (color-coded by VariableScope)
            if (relevantPills.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (pill in relevantPills) {
                        VariableScopePill(identifier = pill.first, scope = pill.second)
                    }
                }
            }

            // Explicit Restore-on-deactivate switch + live baseline -> target differential
            if (showRestore) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = AppIcons.Restore,
                                contentDescription = null,
                                tint = if (node.restoreOnDeactivate) {
                                    WireTrueEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.restore_on_deactivate),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = node.restoreOnDeactivate,
                            onCheckedChange = { onToggleRestore() },
                        )
                    }

                    if (activeDiff != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = WireTrueEmerald.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.restore_baseline_target,
                                    BidiTextIsolator.isolateTechnicalTokens(activeDiff.baselineValue),
                                    BidiTextIsolator.isolateTechnicalTokens(activeDiff.targetValue),
                                ),
                                style = MaterialTheme.typography.labelMedium.withTabularNums(),
                                color = WireTrueEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Inline Test button + Delete button (48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val testInteraction = remember { MutableInteractionSource() }
                val testLabel = stringResource(R.string.test_step)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .emilPressable(testInteraction)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics {
                            role = Role.Button
                            contentDescription = testLabel
                        }
                        .clickable(
                            interactionSource = testInteraction,
                            indication = null,
                            onClick = onTestNode,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Play,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = testLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                val deleteInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = onRemoveNode,
                    interactionSource = deleteInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .emilPressable(deleteInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Trash,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CollapsibleBranchLinearCard(
    block: LinearThenItem.CollapsibleBranchBlock,
    context: Context,
    reducedMotion: Boolean,
    onTestNode: (String) -> Unit,
    onJumpToFlowchartNode: () -> Unit,
) {
    var expanded by rememberSaveable(block.rootNode.id) { mutableStateOf(false) }
    val rootDef = BlockRegistry.getByKey(block.rootNode.blockTypeKey)
    val accent = when (block.summaryType) {
        "FORK" -> WireForkCyan
        "LOOP" -> WireLoopViolet
        else -> WireFalseAmber
    }
    val shape = RoundedCornerShape(16.dp)
    val headerInteraction = remember { MutableInteractionSource() }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = accent.copy(alpha = 0.45f),
                shape = shape,
            ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .emilPressable(headerInteraction)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                        onClick = { expanded = !expanded },
                    )
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accent.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = block.summaryType,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.branch_loop_card_title,
                        rootDef?.titleEn ?: block.rootNode.blockTypeKey,
                        block.nestedNodes.size,
                    ),
                    style = MaterialTheme.typography.titleSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = AppIcons.ChevronForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) {
                    fadeIn(tween(EMIL_ENTER_MS, easing = EmilEaseOut))
                } else {
                    fadeIn(tween(EMIL_ENTER_MS, easing = EmilEaseOut)) +
                        expandVertically(tween(EMIL_ENTER_MS, easing = EmilEaseOut))
                },
                exit = if (reducedMotion) {
                    fadeOut(tween(EMIL_EXIT_MS, easing = EmilEaseOut))
                } else {
                    fadeOut(tween(EMIL_EXIT_MS, easing = EmilEaseOut)) +
                        shrinkVertically(tween(EMIL_EXIT_MS, easing = EmilEaseOut))
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (nested in block.nestedNodes) {
                        val nestedDef = BlockRegistry.getByKey(nested.blockTypeKey)
                        val nestedParams = formatLinearParameters(context, nested.parameters)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                                    shape = RoundedCornerShape(10.dp),
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = nestedDef?.titleEn ?: nested.blockTypeKey,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (nestedParams.isNotEmpty()) {
                                        Text(
                                            text = nestedParams,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                val testNestedInteraction = remember { MutableInteractionSource() }
                                IconButton(
                                    onClick = { onTestNode(nested.id) },
                                    interactionSource = testNestedInteraction,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .emilPressable(testNestedInteraction),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Play,
                                        contentDescription = stringResource(R.string.test_step),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // One-tap Jump to Flowchart button
            val jumpInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .emilPressable(jumpInteraction)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = jumpInteraction,
                        indication = null,
                        onClick = onJumpToFlowchartNode,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Flowchart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.jump_to_flowchart),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddSectionButton(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = accentColor.copy(alpha = 0.08f),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource)
            .clip(shape)
            .border(
                width = 1.dp,
                color = accentColor.copy(alpha = HairlineAlpha),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = AppIcons.Plus,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VariableScopePill(
    identifier: String,
    scope: VariableScope,
) {
    val pillColor = when (scope) {
        VariableScope.STEP_LOCAL -> ScopeStepBlue
        VariableScope.RULE_LIFECYCLE -> ScopeRuleGreen
        VariableScope.GLOBAL_PERSISTENT -> ScopeGlobalPurple
        VariableScope.SYSTEM_READONLY -> ScopeSystemGray
    }
    val scopeLabel = when (scope) {
        VariableScope.STEP_LOCAL -> stringResource(R.string.variable_scope_step)
        VariableScope.RULE_LIFECYCLE -> stringResource(R.string.variable_scope_rule)
        VariableScope.GLOBAL_PERSISTENT -> stringResource(R.string.variable_scope_global)
        VariableScope.SYSTEM_READONLY -> stringResource(R.string.variable_scope_system)
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = pillColor.copy(alpha = 0.14f),
        modifier = Modifier.border(
            width = 1.dp,
            color = pillColor.copy(alpha = HairlineAlpha),
            shape = RoundedCornerShape(999.dp),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = scopeLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = pillColor,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = BidiTextIsolator.isolateLtr(identifier),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun PowerTierBadge(tier: PowerTier) {
    val (labelRes, color) = when (tier) {
        PowerTier.TIER_1_ZERO -> R.string.power_tier_1 to WireTrueEmerald
        PowerTier.TIER_2_LOW -> R.string.power_tier_2 to WireFalseAmber
        PowerTier.TIER_3_HIGH -> R.string.power_tier_3 to MaterialTheme.colorScheme.error
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall.withTabularNums(),
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun PrivilegePill(privilege: PrivilegeLevel) {
    val labelRes = when (privilege) {
        PrivilegeLevel.STANDARD_SANDBOX -> R.string.privilege_stock
        PrivilegeLevel.ACCESSIBILITY_SERVICE -> R.string.privilege_accessibility
        PrivilegeLevel.WRITE_SECURE_SETTINGS -> R.string.privilege_secure_settings
        PrivilegeLevel.SHIZUKU_ADB_SHELL -> R.string.privilege_shizuku
        PrivilegeLevel.SUPERUSER_ROOT -> R.string.privilege_root
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun resolveVariablePills(
    node: DagNode,
    variables: List<AutomationVariable<*>>,
): List<Pair<String, VariableScope>> {
    val byId = variables.associateBy { it.identifier }
    val result = LinkedHashMap<String, VariableScope>()

    val targetVar = node.parameters[AstParameterKeys.TARGET_VARIABLE]?.trim().orEmpty()
    if (targetVar.isNotEmpty()) {
        result[targetVar] = byId[targetVar]?.scope ?: VariableScope.STEP_LOCAL
    }

    for (value in node.parameters.values) {
        for (match in VARIABLE_TOKEN_REGEX.findAll(value)) {
            val expr = match.groupValues[1].trim()
            if (expr.isEmpty()) continue
            val direct = byId[expr]
            if (direct != null) {
                result[expr] = direct.scope
            } else {
                val rootKey = expr.substringBefore('.').substringBefore('[').trim()
                val matched = byId[rootKey]
                result[expr] = matched?.scope ?: VariableScope.STEP_LOCAL
            }
        }
    }

    if (result.isEmpty() && variables.isNotEmpty()) {
        for (variable in variables.take(4)) {
            result[variable.identifier] = variable.scope
        }
    }

    return result.entries.map { it.key to it.value }
}

private fun formatLinearParameters(
    context: Context,
    parameters: Map<String, String>,
): String {
    if (parameters.isEmpty()) return ""
    val parts = ArrayList<String>(parameters.size)
    for ((key, value) in parameters) {
        if (value.isBlank()) continue
        val display = if (key == AstParameterKeys.PACKAGE_NAME) {
            val label = BlockRegistry.resolveAppLabel(context, value)
            if (label != value) {
                "$label (${BidiTextIsolator.isolateLtr(value)})"
            } else {
                BidiTextIsolator.isolateLtr(value)
            }
        } else {
            BidiTextIsolator.isolateTechnicalTokens(value)
        }
        parts.add(display)
    }
    return parts.joinToString(" · ")
}
