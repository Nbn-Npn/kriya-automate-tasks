package com.automatetasks.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.CollisionPolicy
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.projection.FlowchartProjection
import com.automatetasks.app.core.projection.LinearCardProjection
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.registry.BlockHelpCatalog
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.variable.VariableScope
import com.automatetasks.app.runtime.plugin.DiscoveredPlugin
import com.automatetasks.app.runtime.privilege.AppPermissionManager
import com.automatetasks.app.runtime.privilege.AppPermissionStatus
import com.automatetasks.app.ui.design.EMIL_CROSSFADE_MS
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.editor.BlockConfigSheet
import com.automatetasks.app.ui.editor.BlockPickerSheet
import com.automatetasks.app.ui.editor.EditableBlockTarget
import com.automatetasks.app.ui.editor.FlowchartCanvas
import com.automatetasks.app.ui.editor.LinearCardEditor
import com.automatetasks.app.ui.editor.WireConnectionUi
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald

@Composable
fun WorkflowEditorScreen(
    rule: AutomationRuleAST,
    flowchartProjection: FlowchartProjection,
    linearCardProjection: LinearCardProjection,
    isLinearMode: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    activeNodeIds: Set<String>,
    traversedWires: Set<Pair<String, String>>,
    nodeDurationsMs: Map<String, Long>,
    activeDifferentials: List<StateDifferentialEntry>,
    variables: List<AutomationVariable<*>>,
    discoveredPlugins: List<DiscoveredPlugin>,
    focusedNodeId: String?,
    connectingFromId: String?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onTestRule: () -> Unit,
    onToggleMode: (Boolean) -> Unit,
    onUpdateTitle: (String) -> Unit,
    onCycleCollisionPolicy: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectBlockToAdd: (BlockDefinition, NodeKind?) -> Unit,
    onStartConnect: (String?) -> Unit,
    onConnectTo: (String, String) -> Unit,
    onMoveElement: (String, CanvasPosition) -> Unit,
    onToggleRestore: (String) -> Unit,
    onTestNode: (String) -> Unit,
    onRemoveTrigger: (String) -> Unit,
    onCycleConstraintOperator: (ConstraintSpec) -> Unit,
    onRemoveConstraint: (String) -> Unit,
    onDeleteNode: (String) -> Unit,
    onJumpToFlowchartNode: (String) -> Unit,
    modifier: Modifier = Modifier,
    extraBlockDefinitions: List<BlockDefinition> = emptyList(),
    onDisconnectWire: (String, String) -> Unit = { _, _ -> },
    onCycleWireLabel: (String, String, String) -> Unit = { _, _, _ -> },
    onUpdateTrigger: (TriggerSpec) -> Unit = {},
    onUpdateConstraint: (ConstraintSpec) -> Unit = {},
    onUpdateDagNode: (DagNode) -> Unit = {},
    onOpenPermissionSettings: () -> Unit = {},
    isAccessibilityEnabled: Boolean = false,
    isShizukuReady: Boolean = false,
    hasWriteSecureSettings: Boolean = false,
    permissionRefreshTick: Int = 0,
    onRequestPermissionStatus: (AppPermissionStatus) -> Unit = {},
) {
    var showBlockPicker by rememberSaveable { mutableStateOf(false) }
    var pickerKindFilter by rememberSaveable { mutableStateOf<NodeKind?>(null) }
    var selectedBlockIdForConfig by rememberSaveable { mutableStateOf<String?>(null) }
    var showSaveSetupDialog by rememberSaveable { mutableStateOf(false) }

    val openPicker: (NodeKind) -> Unit = { kind ->
        pickerKindFilter = kind
        showBlockPicker = true
    }

    val isRuleNonEmpty = rule.triggers.isNotEmpty() ||
        rule.constraints.isNotEmpty() ||
        rule.executionGraph.nodes.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
    ) {
        WorkflowEditorToolbar(
            title = rule.metadata.title,
            collisionPolicy = rule.metadata.collisionPolicy,
            isLinearMode = isLinearMode,
            canUndo = canUndo,
            canRedo = canRedo,
            onBack = onBack,
            onUpdateTitle = onUpdateTitle,
            onToggleMode = onToggleMode,
            onCycleCollisionPolicy = onCycleCollisionPolicy,
            onUndo = onUndo,
            onRedo = onRedo,
            onTestRule = onTestRule,
            onSave = {
                if (isRuleNonEmpty) {
                    showSaveSetupDialog = true
                } else {
                    onSave()
                }
            },
        )

        QuickAddBlockBar(
            onAddTrigger = { openPicker(NodeKind.TRIGGER) },
            onAddConstraint = { openPicker(NodeKind.CONDITION) },
            onAddAction = { openPicker(NodeKind.ACTION) },
        )

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = HairlineAlpha),
        )

        Crossfade(
            targetState = isLinearMode,
            animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "workflow_editor_mode_crossfade",
        ) { linearMode ->
            if (linearMode) {
                LinearCardEditor(
                    projection = linearCardProjection,
                    activeDifferentials = activeDifferentials,
                    variables = variables,
                    onAddTriggerClick = { openPicker(NodeKind.TRIGGER) },
                    onRemoveTrigger = onRemoveTrigger,
                    onAddConstraintClick = { openPicker(NodeKind.CONDITION) },
                    onCycleConstraintOperator = onCycleConstraintOperator,
                    onRemoveConstraint = onRemoveConstraint,
                    onAddActionClick = { openPicker(NodeKind.ACTION) },
                    onToggleRestore = onToggleRestore,
                    onTestNode = onTestNode,
                    onRemoveNode = onDeleteNode,
                    onJumpToFlowchartNode = onJumpToFlowchartNode,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                FlowchartCanvas(
                    projection = flowchartProjection,
                    activeNodeIds = activeNodeIds,
                    traversedWires = traversedWires,
                    nodeDurationsMs = nodeDurationsMs,
                    activeDifferentials = activeDifferentials,
                    focusedNodeId = focusedNodeId,
                    connectingFromId = connectingFromId,
                    onStartConnect = onStartConnect,
                    onConnectTo = onConnectTo,
                    onMoveElement = onMoveElement,
                    onToggleRestore = onToggleRestore,
                    onTestNode = onTestNode,
                    onDeleteNode = onDeleteNode,
                    modifier = Modifier.fillMaxSize(),
                    onSelectBlockForConfig = { selectedBlockIdForConfig = it },
                    onDisconnectWire = onDisconnectWire,
                    onCycleWireLabel = onCycleWireLabel,
                    extraBlockDefinitions = extraBlockDefinitions,
                )
            }
        }
    }

    if (showBlockPicker) {
        BlockPickerSheet(
            targetKindFilter = pickerKindFilter,
            discoveredPlugins = discoveredPlugins,
            onSelectBlock = { block ->
                onSelectBlockToAdd(block, pickerKindFilter)
                showBlockPicker = false
            },
            onDismiss = { showBlockPicker = false },
            extraBlockDefinitions = extraBlockDefinitions,
        )
    }

    val selectedTarget = remember(rule, selectedBlockIdForConfig) {
        val targetId = selectedBlockIdForConfig ?: return@remember null
        rule.triggers.firstOrNull { it.id == targetId }?.let { EditableBlockTarget.TriggerTarget(it) }
            ?: rule.constraints.firstOrNull { it.id == targetId }?.let { EditableBlockTarget.ConstraintTarget(it) }
            ?: rule.executionGraph.nodes.firstOrNull { it.id == targetId }?.let { EditableBlockTarget.DagNodeTarget(it) }
    }
    if (selectedTarget != null) {
        val targetId = selectedBlockIdForConfig!!
        val extraByKey = remember(extraBlockDefinitions) { extraBlockDefinitions.associateBy { it.key } }
        fun titleForElement(id: String): String {
            rule.triggers.firstOrNull { it.id == id }?.let {
                return extraByKey[it.blockTypeKey]?.titleEn ?: BlockRegistry.getByKey(it.blockTypeKey)?.titleEn ?: it.blockTypeKey
            }
            rule.constraints.firstOrNull { it.id == id }?.let {
                return extraByKey[it.blockTypeKey]?.titleEn ?: BlockRegistry.getByKey(it.blockTypeKey)?.titleEn ?: it.blockTypeKey
            }
            rule.executionGraph.nodes.firstOrNull { it.id == id }?.let {
                return extraByKey[it.blockTypeKey]?.titleEn ?: BlockRegistry.getByKey(it.blockTypeKey)?.titleEn ?: it.blockTypeKey
            }
            return id
        }

        val allDagNodes = remember(rule, extraByKey) {
            rule.executionGraph.nodes.map { it.id to titleForElement(it.id) }
        }
        val dagNodeIdSet = remember(rule) { rule.executionGraph.nodes.mapTo(HashSet()) { it.id } }
        val incomingWires = remember(flowchartProjection.wires, targetId, rule) {
            flowchartProjection.wires
                .filter { it.toId == targetId }
                .map { wire ->
                    WireConnectionUi(
                        fromId = wire.fromId,
                        fromTitle = titleForElement(wire.fromId),
                        toId = wire.toId,
                        toTitle = titleForElement(wire.toId),
                        label = wire.label,
                        canCycleLabel = wire.fromId in dagNodeIdSet,
                    )
                }
        }
        val outgoingWires = remember(flowchartProjection.wires, targetId, rule) {
            flowchartProjection.wires
                .filter { it.fromId == targetId }
                .map { wire ->
                    WireConnectionUi(
                        fromId = wire.fromId,
                        fromTitle = titleForElement(wire.fromId),
                        toId = wire.toId,
                        toTitle = titleForElement(wire.toId),
                        label = wire.label,
                        canCycleLabel = wire.fromId in dagNodeIdSet,
                    )
                }
        }
        val enrichedVariables = remember(variables, rule, targetId, extraByKey) {
            val existingIds = variables.mapTo(HashSet()) { it.identifier }
            val stepVars = buildList<AutomationVariable<*>> {
                rule.triggers.filter { it.id != targetId }.forEach { trig ->
                    val def = extraByKey[trig.blockTypeKey] ?: BlockRegistry.getByKey(trig.blockTypeKey)
                    BlockHelpCatalog.outputVariablesFor(trig.blockTypeKey, def).forEach { out ->
                        val id = "step.${out.key}"
                        if (existingIds.add(id)) {
                            add(AutomationVariable.StringVariable(id, VariableScope.STEP_LOCAL, out.label))
                        }
                    }
                }
                rule.executionGraph.nodes.filter { it.id != targetId }.forEach { node ->
                    val def = extraByKey[node.blockTypeKey] ?: BlockRegistry.getByKey(node.blockTypeKey)
                    BlockHelpCatalog.outputVariablesFor(node.blockTypeKey, def).forEach { out ->
                        val id = "step.${out.key}"
                        if (existingIds.add(id)) {
                            add(AutomationVariable.StringVariable(id, VariableScope.STEP_LOCAL, out.label))
                        }
                    }
                }
            }
            variables + stepVars
        }

        BlockConfigSheet(
            target = selectedTarget,
            extraBlockDefinitions = extraBlockDefinitions,
            availableVariables = enrichedVariables,
            allDagNodes = allDagNodes,
            incomingWires = incomingWires,
            outgoingWires = outgoingWires,
            onConnectToNode = onConnectTo,
            onDisconnectWire = onDisconnectWire,
            onCycleWireLabel = onCycleWireLabel,
            onPickTargetOnCanvas = { fromId -> onStartConnect(fromId) },
            onSaveTrigger = onUpdateTrigger,
            onSaveConstraint = onUpdateConstraint,
            onSaveDagNode = onUpdateDagNode,
            onTestNode = onTestNode,
            onDelete = {
                when (selectedTarget) {
                    is EditableBlockTarget.TriggerTarget -> onRemoveTrigger(selectedTarget.trigger.id)
                    is EditableBlockTarget.ConstraintTarget -> onRemoveConstraint(selectedTarget.constraint.id)
                    is EditableBlockTarget.DagNodeTarget -> onDeleteNode(selectedTarget.node.id)
                }
                selectedBlockIdForConfig = null
            },
            onDismiss = { selectedBlockIdForConfig = null },
        )
    }

    if (showSaveSetupDialog) {
        FlowSetupChecklistDialog(
            rule = rule,
            extraBlockDefinitions = extraBlockDefinitions,
            isAccessibilityEnabled = isAccessibilityEnabled,
            isShizukuReady = isShizukuReady,
            hasWriteSecureSettings = hasWriteSecureSettings,
            permissionRefreshTick = permissionRefreshTick,
            onRequestPermissionStatus = onRequestPermissionStatus,
            onOpenPermissionSettings = onOpenPermissionSettings,
            onSelectBlockToEdit = { blockId ->
                showSaveSetupDialog = false
                selectedBlockIdForConfig = blockId
            },
            onAcceptAndSave = {
                showSaveSetupDialog = false
                onSave()
            },
            onDismiss = { showSaveSetupDialog = false },
        )
    }
}

@Composable
private fun WorkflowEditorToolbar(
    title: String,
    collisionPolicy: CollisionPolicy,
    isLinearMode: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onToggleMode: (Boolean) -> Unit,
    onCycleCollisionPolicy: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTestRule: () -> Unit,
    onSave: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Top bar: Back, editable rule title, Undo/Redo, Save
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = HairlineAlpha),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (title.isEmpty()) {
                        Text(
                            text = stringResource(R.string.new_rule),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = onUpdateTitle,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleSmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                IconButton(onClick = onUndo, enabled = canUndo) {
                    Icon(
                        imageVector = AppIcons.Undo,
                        contentDescription = stringResource(R.string.undo),
                        tint = if (canUndo) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                    )
                }

                IconButton(onClick = onRedo, enabled = canRedo) {
                    Icon(
                        imageVector = AppIcons.Redo,
                        contentDescription = stringResource(R.string.redo),
                        tint = if (canRedo) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                    )
                }

                val saveInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onSave,
                    interactionSource = saveInteraction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .emilPressable(saveInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.save_rule),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Secondary toolbar row: Mode Toggle (Flowchart <-> Cards), Collision Policy pill, Test Rule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EditorModeToggle(
                    isLinearMode = isLinearMode,
                    onToggleMode = onToggleMode,
                )

                CollisionPolicyPill(
                    policy = collisionPolicy,
                    onClick = onCycleCollisionPolicy,
                )

                val testInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onTestRule,
                    interactionSource = testInteraction,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WireTrueEmerald.copy(alpha = 0.14f),
                        contentColor = WireTrueEmerald,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .emilPressable(testInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.test_rule),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorModeToggle(
    isLinearMode: Boolean,
    onToggleMode: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = HairlineAlpha),
                shape = RoundedCornerShape(10.dp),
            )
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeSegmentChip(
            label = stringResource(R.string.mode_flowchart),
            icon = AppIcons.Flowchart,
            selected = !isLinearMode,
            onClick = { onToggleMode(false) },
        )
        ModeSegmentChip(
            label = stringResource(R.string.mode_linear_card),
            icon = AppIcons.LinearList,
            selected = isLinearMode,
            onClick = { onToggleMode(true) },
        )
    }
}

@Composable
private fun ModeSegmentChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val fgColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .emilPressable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun CollisionPolicyPill(
    policy: CollisionPolicy,
    onClick: () -> Unit,
) {
    val labelRes = when (policy) {
        CollisionPolicy.ABORT_NEW -> R.string.collision_abort_new
        CollisionPolicy.ABORT_EXISTING -> R.string.collision_abort_existing
        CollisionPolicy.RUN_BOTH_TOGETHER -> R.string.collision_run_both
    }
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = HairlineAlpha),
                shape = RoundedCornerShape(10.dp),
            )
            .emilPressable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuickAddBlockBar(
    onAddTrigger: () -> Unit,
    onAddConstraint: () -> Unit,
    onAddAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuickAddChip(
            label = stringResource(R.string.add_trigger),
            accentColor = MaterialTheme.colorScheme.primary,
            onClick = onAddTrigger,
        )
        QuickAddChip(
            label = stringResource(R.string.add_constraint),
            accentColor = WireFalseAmber,
            onClick = onAddConstraint,
        )
        QuickAddChip(
            label = stringResource(R.string.add_action),
            accentColor = WireTrueEmerald,
            onClick = onAddAction,
        )
    }
}

@Composable
private fun QuickAddChip(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor.copy(alpha = 0.12f))
            .border(
                width = 1.dp,
                color = accentColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(10.dp),
            )
            .emilPressable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = AppIcons.Plus,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            maxLines = 1,
        )
    }
}

private data class FlowDataParamNeed(
    val blockId: String,
    val blockTitle: String,
    val paramKey: String,
    val currentValue: String,
)

private val PLACEHOLDER_REGEX = Regex("<[^>]+>")

@Composable
private fun FlowSetupChecklistDialog(
    rule: AutomationRuleAST,
    extraBlockDefinitions: List<BlockDefinition>,
    isAccessibilityEnabled: Boolean,
    isShizukuReady: Boolean,
    hasWriteSecureSettings: Boolean,
    permissionRefreshTick: Int,
    onRequestPermissionStatus: (AppPermissionStatus) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onSelectBlockToEdit: (String) -> Unit,
    onAcceptAndSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val extraByKey = remember(extraBlockDefinitions) {
        extraBlockDefinitions.associateBy { it.key }
    }
    val rulePermissions = remember(rule, context, permissionRefreshTick) {
        AppPermissionManager.requiredForRule(context, rule)
    }
    val requiredPrivileges = remember(rule, extraByKey) {
        val privs = LinkedHashSet<PrivilegeLevel>()
        fun collectPriv(key: String) {
            val def = extraByKey[key] ?: BlockRegistry.getByKey(key)
            val priv = def?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX
            if (priv != PrivilegeLevel.STANDARD_SANDBOX) {
                privs.add(priv)
            }
        }
        rule.triggers.forEach { collectPriv(it.blockTypeKey) }
        rule.constraints.forEach { collectPriv(it.blockTypeKey) }
        rule.executionGraph.nodes.forEach { collectPriv(it.blockTypeKey) }
        privs.toList()
    }
    val missingDataParams = remember(rule, extraByKey) {
        val items = ArrayList<FlowDataParamNeed>()
        fun inspectParams(blockId: String, blockTypeKey: String, params: Map<String, String>) {
            val def = extraByKey[blockTypeKey] ?: BlockRegistry.getByKey(blockTypeKey)
            val blockTitle = def?.titleEn ?: blockTypeKey
            val keysToCheck = linkedSetOf<String>().apply {
                addAll(def?.defaultParameters?.keys.orEmpty())
                addAll(params.keys)
            }
            for (key in keysToCheck) {
                val value = params[key] ?: ""
                val isPlaceholder = PLACEHOLDER_REGEX.containsMatchIn(value)
                val isBlankRequired = value.isBlank() &&
                    (key == "packageName" || key == "url" || key == "ssid" || key in params || key in def?.defaultParameters.orEmpty())
                if (isPlaceholder || isBlankRequired) {
                    items.add(
                        FlowDataParamNeed(
                            blockId = blockId,
                            blockTitle = blockTitle,
                            paramKey = key,
                            currentValue = value,
                        ),
                    )
                }
            }
        }
        rule.triggers.forEach { inspectParams(it.id, it.blockTypeKey, it.parameters) }
        rule.constraints.forEach { inspectParams(it.id, it.blockTypeKey, it.parameters) }
        rule.executionGraph.nodes.forEach { inspectParams(it.id, it.blockTypeKey, it.parameters) }
        items
    }

    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val anyPermissionMissing = requiredPrivileges.any { priv ->
        when (priv) {
            PrivilegeLevel.STANDARD_SANDBOX -> false
            PrivilegeLevel.ACCESSIBILITY_SERVICE -> !isAccessibilityEnabled
            PrivilegeLevel.WRITE_SECURE_SETTINGS -> !hasWriteSecureSettings
            PrivilegeLevel.SHIZUKU_ADB_SHELL -> !isShizukuReady
            PrivilegeLevel.SUPERUSER_ROOT -> true
        }
    }
    val anyAppPermissionMissing = rulePermissions.any { !it.granted }
    val allPermissionsReady = !anyPermissionMissing && !anyAppPermissionMissing

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, hairlineColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.flow_setup_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.flow_setup_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (rulePermissions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "App & Device Permissions",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            for (perm in rulePermissions) {
                                val permAccent = if (perm.granted) WireTrueEmerald else WireFalseAmber
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(permAccent.copy(alpha = 0.1f))
                                        .border(1.dp, permAccent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = perm.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = perm.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (perm.granted) {
                                        Icon(
                                            imageVector = AppIcons.Check,
                                            contentDescription = null,
                                            tint = WireTrueEmerald,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    } else {
                                        val allowInteraction = remember(perm.id) { MutableInteractionSource() }
                                        OutlinedButton(
                                            onClick = { onRequestPermissionStatus(perm) },
                                            interactionSource = allowInteraction,
                                            modifier = Modifier.emilPressable(allowInteraction),
                                            shape = RoundedCornerShape(999.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "Allow",
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (requiredPrivileges.isEmpty() && allPermissionsReady) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(WireTrueEmerald.copy(alpha = 0.12f))
                                .border(1.dp, WireTrueEmerald.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                tint = WireTrueEmerald,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.flow_setup_all_ready),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = WireTrueEmerald,
                            )
                        }
                    } else if (requiredPrivileges.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.flow_setup_permissions_needed),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (anyPermissionMissing) {
                                    val grantInteraction = remember { MutableInteractionSource() }
                                    OutlinedButton(
                                        onClick = onOpenPermissionSettings,
                                        interactionSource = grantInteraction,
                                        modifier = Modifier.emilPressable(grantInteraction),
                                        shape = RoundedCornerShape(999.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.flow_setup_grant_now),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            for (priv in requiredPrivileges) {
                                val isReady = when (priv) {
                                    PrivilegeLevel.STANDARD_SANDBOX -> true
                                    PrivilegeLevel.ACCESSIBILITY_SERVICE -> isAccessibilityEnabled
                                    PrivilegeLevel.WRITE_SECURE_SETTINGS -> hasWriteSecureSettings
                                    PrivilegeLevel.SHIZUKU_ADB_SHELL -> isShizukuReady
                                    PrivilegeLevel.SUPERUSER_ROOT -> false
                                }
                                val (labelRes, accentColor) = when (priv) {
                                    PrivilegeLevel.STANDARD_SANDBOX -> R.string.privilege_stock to WireTrueEmerald
                                    PrivilegeLevel.ACCESSIBILITY_SERVICE -> R.string.privilege_accessibility to WireFalseAmber
                                    PrivilegeLevel.WRITE_SECURE_SETTINGS -> R.string.privilege_secure_settings to ScopeGlobalPurple
                                    PrivilegeLevel.SHIZUKU_ADB_SHELL -> R.string.privilege_shizuku to WireLoopViolet
                                    PrivilegeLevel.SUPERUSER_ROOT -> R.string.privilege_root to WireErrorCoral
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accentColor.copy(alpha = 0.1f))
                                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor,
                                    )
                                    Icon(
                                        imageVector = if (isReady) AppIcons.Check else AppIcons.Warning,
                                        contentDescription = null,
                                        tint = if (isReady) WireTrueEmerald else accentColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (missingDataParams.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.flow_setup_data_needed),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            for (item in missingDataParams) {
                                val rowInteraction = remember(item.blockId, item.paramKey) { MutableInteractionSource() }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ScopeStepBlue.copy(alpha = 0.1f))
                                        .border(1.dp, ScopeStepBlue.copy(alpha = 0.32f), RoundedCornerShape(10.dp))
                                        .emilPressable(rowInteraction)
                                        .clickable(
                                            interactionSource = rowInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClick = { onSelectBlockToEdit(item.blockId) },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.blockTitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (item.currentValue.isNotBlank()) {
                                                "${item.paramKey}: ${item.currentValue}"
                                            } else {
                                                item.paramKey
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ScopeStepBlue,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = AppIcons.Edit,
                                        contentDescription = null,
                                        tint = ScopeStepBlue,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = hairlineColor)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                    ) {
                        Text(text = stringResource(android.R.string.cancel))
                    }
                    val acceptInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = onAcceptAndSave,
                        interactionSource = acceptInteraction,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .emilPressable(acceptInteraction),
                    ) {
                        Text(
                            text = stringResource(R.string.flow_setup_accept),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
