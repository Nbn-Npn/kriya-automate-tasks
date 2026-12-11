package com.automatetasks.app.ui.editor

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.registry.BlockHelpCatalog
import com.automatetasks.app.core.registry.BlockHelpGuide
import com.automatetasks.app.core.registry.BlockRegistry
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
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

sealed interface EditableBlockTarget {
    data class TriggerTarget(val trigger: TriggerSpec) : EditableBlockTarget
    data class ConstraintTarget(val constraint: ConstraintSpec) : EditableBlockTarget
    data class DagNodeTarget(val node: DagNode) : EditableBlockTarget
}

data class WireConnectionUi(
    val fromId: String,
    val fromTitle: String,
    val toId: String,
    val toTitle: String,
    val label: String,
    val canCycleLabel: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockConfigSheet(
    target: EditableBlockTarget,
    extraBlockDefinitions: List<BlockDefinition>,
    availableVariables: List<AutomationVariable<*>>,
    allDagNodes: List<Pair<String, String>> = emptyList(),
    incomingWires: List<WireConnectionUi> = emptyList(),
    outgoingWires: List<WireConnectionUi> = emptyList(),
    onConnectToNode: ((fromId: String, toId: String) -> Unit)? = null,
    onDisconnectWire: ((fromId: String, toId: String) -> Unit)? = null,
    onCycleWireLabel: ((fromId: String, toId: String, currentLabel: String) -> Unit)? = null,
    onPickTargetOnCanvas: ((fromId: String) -> Unit)? = null,
    onSaveTrigger: (TriggerSpec) -> Unit,
    onSaveConstraint: (ConstraintSpec) -> Unit,
    onSaveDagNode: (DagNode) -> Unit,
    onTestNode: ((String) -> Unit)?,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reducedMotion = rememberReducedMotion()

    val blockKey = remember(target) {
        when (target) {
            is EditableBlockTarget.TriggerTarget -> target.trigger.blockTypeKey
            is EditableBlockTarget.ConstraintTarget -> target.constraint.blockTypeKey
            is EditableBlockTarget.DagNodeTarget -> target.node.blockTypeKey
        }
    }
    val initialParams = remember(target) {
        when (target) {
            is EditableBlockTarget.TriggerTarget -> target.trigger.parameters
            is EditableBlockTarget.ConstraintTarget -> target.constraint.parameters
            is EditableBlockTarget.DagNodeTarget -> target.node.parameters
        }
    }
    val blockDef = remember(blockKey, extraBlockDefinitions) {
        extraBlockDefinitions.firstOrNull { it.key == blockKey } ?: BlockRegistry.getByKey(blockKey)
    }

    val targetId = remember(target) {
        when (target) {
            is EditableBlockTarget.TriggerTarget -> target.trigger.id
            is EditableBlockTarget.ConstraintTarget -> target.constraint.id
            is EditableBlockTarget.DagNodeTarget -> target.node.id
        }
    }
    var paramsMap by remember(target, blockDef) {
        mutableStateOf(
            linkedMapOf<String, String>().apply {
                BlockHelpCatalog.defaultParametersFor(blockKey, blockDef).forEach { (k, v) -> put(k, v) }
                initialParams.forEach { (k, v) -> put(k, v) }
            }.toMap(),
        )
    }
    val blockOutputs = remember(blockKey, blockDef) {
        BlockHelpCatalog.outputVariablesFor(blockKey, blockDef)
    }
    var activeParamKey by remember(target) { mutableStateOf(paramsMap.keys.firstOrNull()) }
    var showHelp by remember(target) { mutableStateOf(false) }
    var newArgKey by remember(target) { mutableStateOf("") }
    var newArgValue by remember(target) { mutableStateOf("") }

    var operator by remember(target) {
        mutableStateOf((target as? EditableBlockTarget.ConstraintTarget)?.constraint?.operator ?: LogicOperator.AND)
    }
    var negated by remember(target) {
        mutableStateOf((target as? EditableBlockTarget.ConstraintTarget)?.constraint?.negated ?: false)
    }

    var restoreOnDeactivate by remember(target) {
        mutableStateOf((target as? EditableBlockTarget.DagNodeTarget)?.node?.restoreOnDeactivate ?: false)
    }
    var continueOnError by remember(target) {
        mutableStateOf((target as? EditableBlockTarget.DagNodeTarget)?.node?.continueOnError ?: false)
    }
    var actionGroup by remember(target) {
        mutableStateOf((target as? EditableBlockTarget.DagNodeTarget)?.node?.actionGroup ?: ActionGroup.NORMAL)
    }

    val helpGuide = remember(blockKey, paramsMap, blockDef) {
        BlockHelpCatalog.guideFor(
            blockKey = blockKey,
            currentParams = paramsMap,
            customBlockDef = blockDef,
        )
    }

    val parameterMeaningByKey = remember(helpGuide) {
        helpGuide.parameterDocs.associateBy { it.key }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top Header: Block Title, Canonical Key, Prominent `?` Help Button, Close Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.block_config_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = helpGuide.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = BidiTextIsolator.isolateLtr(blockKey),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val helpDesc = stringResource(R.string.block_help_title)
                val helpInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = if (showHelp) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .emilPressable(helpInteraction)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = helpDesc
                        }
                        .clickable(
                            interactionSource = helpInteraction,
                            indication = null,
                            onClick = { showHelp = !showHelp },
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Help,
                            contentDescription = null,
                            tint = if (showHelp) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                val closeInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = onDismiss,
                    interactionSource = closeInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .emilPressable(closeInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Scrollable Sheet Content
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Expandable Block Setup Guide Panel
                if (reducedMotion) {
                    if (showHelp) {
                        BlockSetupGuidePanel(
                            guide = helpGuide,
                            privilegeLevel = blockDef?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX,
                            existingParamKeys = paramsMap.keys,
                            onQuickAddParam = { key, example ->
                                if (!paramsMap.containsKey(key)) {
                                    paramsMap = paramsMap + (key to example)
                                }
                                activeParamKey = key
                            },
                        )
                    }
                } else {
                    AnimatedVisibility(
                        visible = showHelp,
                        enter = expandVertically(tween(EMIL_ENTER_MS, easing = EmilEaseOut)) +
                            fadeIn(tween(EMIL_ENTER_MS, easing = EmilEaseOut)),
                        exit = shrinkVertically(tween(EMIL_EXIT_MS, easing = EmilEaseOut)) +
                            fadeOut(tween(EMIL_EXIT_MS, easing = EmilEaseOut)),
                    ) {
                        BlockSetupGuidePanel(
                            guide = helpGuide,
                            privilegeLevel = blockDef?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX,
                            existingParamKeys = paramsMap.keys,
                            onQuickAddParam = { key, example ->
                                if (!paramsMap.containsKey(key)) {
                                    paramsMap = paramsMap + (key to example)
                                }
                                activeParamKey = key
                            },
                        )
                    }
                }

                // Tappable Color-Coded Visual Variable Pills
                if (availableVariables.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Tap a variable pill to insert into active field",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            availableVariables.forEach { variable ->
                                VisualVariablePill(
                                    variable = variable,
                                    onClick = {
                                        val token = "{{${variable.identifier}}}"
                                        val targetKey = activeParamKey
                                        if (targetKey != null && paramsMap.containsKey(targetKey)) {
                                            val prev = paramsMap[targetKey].orEmpty()
                                            paramsMap = paramsMap + (targetKey to "$prev$token")
                                        } else {
                                            newArgValue = "$newArgValue$token"
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // Editable Parameter List
                if (paramsMap.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        paramsMap.entries.forEach { (key, value) ->
                            val doc = parameterMeaningByKey[key]
                            val isActive = activeParamKey == key
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = BidiTextIsolator.isolateLtr(key),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val removeInteraction = remember { MutableInteractionSource() }
                                    IconButton(
                                        onClick = {
                                            paramsMap = paramsMap - key
                                            if (activeParamKey == key) {
                                                activeParamKey = paramsMap.keys.firstOrNull()
                                            }
                                        },
                                        interactionSource = removeInteraction,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .emilPressable(removeInteraction),
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }

                                val optionChoices = remember(key, blockKey) {
                                    BlockHelpCatalog.parameterOptionsFor(key, blockKey)
                                }
                                if (optionChoices.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        optionChoices.forEach { option ->
                                            FilterChip(
                                                selected = value.equals(option, ignoreCase = true),
                                                onClick = {
                                                    paramsMap = paramsMap + (key to option)
                                                    activeParamKey = key
                                                },
                                                label = {
                                                    Text(
                                                        text = option,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { updated ->
                                        paramsMap = paramsMap + (key to updated)
                                        activeParamKey = key
                                    },
                                    singleLine = key != AstParameterKeys.PROMPT && key != AstParameterKeys.BRANCH_EXPRESSION,
                                    maxLines = 4,
                                    placeholder = doc?.let {
                                        {
                                            Text(
                                                text = it.example,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    },
                                    supportingText = doc?.let {
                                        {
                                            Text(
                                                text = it.meaning,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                activeParamKey = key
                                            }
                                        },
                                )
                            }
                        }
                    }
                }

                // + Add Argument Row
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                            shape = RoundedCornerShape(12.dp),
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.add_argument),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = newArgKey,
                                onValueChange = { newArgKey = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.arg_key_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.weight(0.44f),
                            )
                            OutlinedTextField(
                                value = newArgValue,
                                onValueChange = { newArgValue = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.arg_value_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier
                                    .weight(0.56f)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            activeParamKey = null
                                        }
                                    },
                            )
                        }
                        val addArgInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                val trimmedKey = newArgKey.trim()
                                if (trimmedKey.isNotEmpty()) {
                                    paramsMap = paramsMap + (trimmedKey to newArgValue)
                                    activeParamKey = trimmedKey
                                    newArgKey = ""
                                    newArgValue = ""
                                }
                            },
                            enabled = newArgKey.isNotBlank(),
                            interactionSource = addArgInteraction,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(addArgInteraction, enabled = newArgKey.isNotBlank()),
                        ) {
                            Icon(
                                imageVector = AppIcons.Plus,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.add_argument),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Block-Specific Output Variables (Automate / LlamaLab style)
                if (blockOutputs.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Block Output Variables",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Variables produced when this block runs (available to downstream steps):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            blockOutputs.forEach { outVar ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ScopeStepBlue.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .border(1.dp, ScopeStepBlue.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            val token = "{{step.${outVar.key}}}"
                                            val tKey = activeParamKey
                                            if (tKey != null && paramsMap.containsKey(tKey)) {
                                                paramsMap = paramsMap + (tKey to "${paramsMap[tKey].orEmpty()}$token")
                                            }
                                        },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = outVar.key,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = ScopeStepBlue,
                                        )
                                        Text(
                                            text = "${outVar.label} · ${outVar.typeHint}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Wires & Node Connections Manager
                if (onConnectToNode != null || incomingWires.isNotEmpty() || outgoingWires.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Wires & Connections",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (onPickTargetOnCanvas != null) {
                                OutlinedButton(
                                    onClick = {
                                        onPickTargetOnCanvas(targetId)
                                        onDismiss()
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 36.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.LinkWire,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pick on Canvas", maxLines = 1)
                                }
                            }
                        }

                        if (incomingWires.isNotEmpty()) {
                            Text(
                                text = "Incoming Wires",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            incomingWires.forEach { wire ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${wire.fromTitle} → (${wire.label})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (onDisconnectWire != null) {
                                            OutlinedButton(
                                                onClick = { onDisconnectWire(wire.fromId, wire.toId) },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = WireErrorCoral),
                                                modifier = Modifier.defaultMinSize(minHeight = 34.dp),
                                            ) {
                                                Text("Unplug", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (outgoingWires.isNotEmpty()) {
                            Text(
                                text = "Outgoing Wires (tap label to cycle)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            outgoingWires.forEach { wire ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilterChip(
                                            selected = true,
                                            onClick = {
                                                if (wire.canCycleLabel && onCycleWireLabel != null) {
                                                    onCycleWireLabel(wire.fromId, wire.toId, wire.label)
                                                }
                                            },
                                            label = { Text(wire.label, maxLines = 1) },
                                        )
                                        Text(
                                            text = "→ ${wire.toTitle}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (onDisconnectWire != null) {
                                            OutlinedButton(
                                                onClick = { onDisconnectWire(wire.fromId, wire.toId) },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = WireErrorCoral),
                                                modifier = Modifier.defaultMinSize(minHeight = 34.dp),
                                            ) {
                                                Text("Unplug", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val connectTargets = remember(allDagNodes, targetId, outgoingWires) {
                            val existingOut = outgoingWires.mapTo(HashSet()) { it.toId }
                            allDagNodes.filter { (id, _) -> id != targetId && id !in existingOut }
                        }
                        if (onConnectToNode != null && connectTargets.isNotEmpty()) {
                            Text(
                                text = "Join wire to node:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                connectTargets.forEach { (nodeId, nodeTitle) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onConnectToNode(targetId, nodeId) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AppIcons.Plus,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        },
                                        label = { Text(nodeTitle, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Target-Specific Controls
                when (target) {
                    is EditableBlockTarget.TriggerTarget -> Unit
                    is EditableBlockTarget.ConstraintTarget -> {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Logic Operator",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LogicOperator.entries.forEach { op ->
                                    FilterChip(
                                        selected = operator == op,
                                        onClick = { operator = op },
                                        label = {
                                            Text(
                                                text = op.name,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Negate condition",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Switch(
                                    checked = negated,
                                    onCheckedChange = { negated = it },
                                )
                            }
                        }
                    }
                    is EditableBlockTarget.DagNodeTarget -> {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val showRestoreToggle = blockDef?.supportsRestore == true ||
                                restoreOnDeactivate ||
                                paramsMap.containsKey(AstParameterKeys.SETTING_KEY)

                            if (showRestoreToggle) {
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
                                            tint = if (restoreOnDeactivate) WireTrueEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.restore_on_deactivate),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Switch(
                                        checked = restoreOnDeactivate,
                                        onCheckedChange = { restoreOnDeactivate = it },
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.continue_on_error),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = continueOnError,
                                    onCheckedChange = { continueOnError = it },
                                )
                            }

                            Text(
                                text = "Action Group",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ActionGroup.entries.forEach { group ->
                                    FilterChip(
                                        selected = actionGroup == group,
                                        onClick = { actionGroup = group },
                                        label = {
                                            Text(
                                                text = group.name,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        },
                                    )
                                }
                            }

                            if (onTestNode != null) {
                                val testInteraction = remember { MutableInteractionSource() }
                                OutlinedButton(
                                    onClick = { onTestNode(target.node.id) },
                                    interactionSource = testInteraction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .emilPressable(testInteraction),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Play,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.test_step),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha))

            // Bottom Save & Delete Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val deleteInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WireErrorCoral),
                    interactionSource = deleteInteraction,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .emilPressable(deleteInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Trash,
                        contentDescription = null,
                        tint = WireErrorCoral,
                        modifier = Modifier.size(18.dp),
                    )
                }

                val saveInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        val finalParams = linkedMapOf<String, String>().apply {
                            putAll(paramsMap)
                            val pendingKey = newArgKey.trim()
                            if (pendingKey.isNotEmpty()) {
                                put(pendingKey, newArgValue)
                            }
                        }.filterKeys { it.isNotBlank() }

                        when (target) {
                            is EditableBlockTarget.TriggerTarget -> {
                                onSaveTrigger(target.trigger.copy(parameters = finalParams))
                            }
                            is EditableBlockTarget.ConstraintTarget -> {
                                onSaveConstraint(
                                    target.constraint.copy(
                                        operator = operator,
                                        negated = negated,
                                        parameters = finalParams,
                                    ),
                                )
                            }
                            is EditableBlockTarget.DagNodeTarget -> {
                                onSaveDagNode(
                                    target.node.copy(
                                        parameters = finalParams,
                                        restoreOnDeactivate = restoreOnDeactivate,
                                        continueOnError = continueOnError,
                                        actionGroup = actionGroup,
                                    ),
                                )
                            }
                        }
                        onDismiss()
                    },
                    interactionSource = saveInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(saveInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.save_rule),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockSetupGuidePanel(
    guide: BlockHelpGuide,
    privilegeLevel: PrivilegeLevel,
    existingParamKeys: Set<String>,
    onQuickAddParam: (key: String, example: String) -> Unit,
) {
    val privilegeTint = when (privilegeLevel) {
        PrivilegeLevel.STANDARD_SANDBOX -> WireTrueEmerald
        PrivilegeLevel.ACCESSIBILITY_SERVICE,
        PrivilegeLevel.WRITE_SECURE_SETTINGS,
        -> WireFalseAmber
        PrivilegeLevel.SHIZUKU_ADB_SHELL,
        PrivilegeLevel.SUPERUSER_ROOT,
        -> MaterialTheme.colorScheme.error
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Help,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.block_help_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Privilege Badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = privilegeTint.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = privilegeTint.copy(alpha = HairlineAlpha),
                        shape = RoundedCornerShape(10.dp),
                    ),
            ) {
                Text(
                    text = guide.privilegeNote,
                    style = MaterialTheme.typography.labelMedium,
                    color = privilegeTint,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            // What it does
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.block_help_what_it_does),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = guide.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Parameters documentation
            if (guide.parameterDocs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.block_help_parameters),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    guide.parameterDocs.forEach { doc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = BidiTextIsolator.isolateLtr(doc.key),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (doc.key !in existingParamKeys) {
                                        val addChipInteraction = remember { MutableInteractionSource() }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .emilPressable(addChipInteraction)
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable(
                                                    interactionSource = addChipInteraction,
                                                    indication = null,
                                                    onClick = { onQuickAddParam(doc.key, doc.example) },
                                                ),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Plus,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                                Text(
                                                    text = stringResource(R.string.add_argument),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = doc.meaning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Example: ${BidiTextIsolator.isolateTechnicalTokens(doc.example)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // Setup Steps
            if (guide.setupSteps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.block_help_setup_steps),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    guide.setupSteps.forEachIndexed { idx, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "${idx + 1}.",
                                style = MaterialTheme.typography.labelMedium.withTabularNums(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualVariablePill(
    variable: AutomationVariable<*>,
    onClick: () -> Unit,
) {
    val tint: Color = when (variable.scope) {
        VariableScope.STEP_LOCAL -> ScopeStepBlue
        VariableScope.RULE_LIFECYCLE -> ScopeRuleGreen
        VariableScope.GLOBAL_PERSISTENT -> ScopeGlobalPurple
        VariableScope.SYSTEM_READONLY -> ScopeSystemGray
    }
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .emilPressable(interaction)
            .border(
                width = 1.dp,
                color = tint.copy(alpha = HairlineAlpha),
                shape = RoundedCornerShape(999.dp),
            )
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
            Text(
                text = BidiTextIsolator.isolateLtr("{{${variable.identifier}}}"),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = tint,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
