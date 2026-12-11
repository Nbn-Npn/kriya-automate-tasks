package com.automatetasks.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.ai.AiBackend
import com.automatetasks.app.runtime.ai.CompiledFlowDraft
import com.automatetasks.app.ui.design.EMIL_ENTER_MS
import com.automatetasks.app.ui.design.EMIL_EXIT_MS
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.rememberReducedMotion
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

private const val TAB_GOAL = 0
private const val TAB_RECIPE = 1

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiFlowAssistantModal(
    selectedBackend: AiBackend,
    isCompiling: Boolean,
    draft: CompiledFlowDraft?,
    onSelectBackend: (AiBackend) -> Unit,
    onCompileGoal: (String) -> Unit,
    onTranslateRecipe: (String) -> Unit,
    onOpenDraftInCanvas: (AutomationRuleAST) -> Unit,
    onDismiss: () -> Unit,
    initialTabIndex: Int = TAB_GOAL,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()

    var activeTab by rememberSaveable(initialTabIndex) {
        mutableIntStateOf(if (initialTabIndex == TAB_RECIPE) TAB_RECIPE else TAB_GOAL)
    }
    var goalPrompt by rememberSaveable { mutableStateOf("") }
    var recipeInput by rememberSaveable { mutableStateOf("") }

    val currentInput = if (activeTab == TAB_GOAL) goalPrompt else recipeInput
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Sheet header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.Sparkles,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.ai_modal_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val closeInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = onDismiss,
                    interactionSource = closeInteraction,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .emilPressable(closeInteraction),
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Instant peer tabs (zero sliding animation on tab switch)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.dp, hairlineColor, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PeerTabButton(
                    label = stringResource(R.string.ai_tab_goal),
                    selected = activeTab == TAB_GOAL,
                    onClick = { activeTab = TAB_GOAL },
                    modifier = Modifier.weight(1f),
                )
                PeerTabButton(
                    label = stringResource(R.string.ai_tab_recipe),
                    selected = activeTab == TAB_RECIPE,
                    onClick = { activeTab = TAB_RECIPE },
                    modifier = Modifier.weight(1f),
                )
            }

            // Multiline prompt / Tasker-XML input
            OutlinedTextField(
                value = currentInput,
                onValueChange = { updated ->
                    if (activeTab == TAB_GOAL) {
                        goalPrompt = updated
                    } else {
                        recipeInput = updated
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = stringResource(
                            if (activeTab == TAB_GOAL) R.string.ai_prompt_hint else R.string.ai_recipe_hint,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                minLines = 4,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = if (activeTab == TAB_RECIPE) FontFamily.Monospace else FontFamily.SansSerif,
                ),
                shape = RoundedCornerShape(14.dp),
            )

            // Compile button
            val compileInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (activeTab == TAB_GOAL) {
                        onCompileGoal(goalPrompt)
                    } else {
                        onTranslateRecipe(recipeInput)
                    }
                },
                enabled = !isCompiling && currentInput.isNotBlank(),
                interactionSource = compileInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .emilPressable(
                        interactionSource = compileInteraction,
                        enabled = !isCompiling && currentInput.isNotBlank(),
                    ),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (isCompiling) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                } else {
                    Icon(
                        imageVector = AppIcons.Sparkles,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = stringResource(R.string.ai_compile_action),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Draft preview card
            AnimatedVisibility(
                visible = draft != null,
                enter = if (reducedMotion) {
                    fadeIn(tween(EMIL_ENTER_MS, easing = EmilEaseOut))
                } else {
                    fadeIn(tween(EMIL_ENTER_MS, easing = EmilEaseOut)) +
                        scaleIn(
                            initialScale = 0.95f,
                            animationSpec = tween(EMIL_ENTER_MS, easing = EmilEaseOut),
                        )
                },
                exit = fadeOut(tween(EMIL_EXIT_MS, easing = EmilEaseOut)),
            ) {
                if (draft != null) {
                    CompiledDraftPreviewCard(
                        draft = draft,
                        onOpenDraftInCanvas = { ast ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenDraftInCanvas(ast)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        Color.Transparent
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource)
            .clip(shape)
            .background(bgColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BackendSelectorChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    }
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .emilPressable(interactionSource)
            .clip(shape)
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompiledDraftPreviewCard(
    draft: CompiledFlowDraft,
    onOpenDraftInCanvas: (AutomationRuleAST) -> Unit,
) {
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val ast = draft.ast

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Title + Model badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = BidiTextIsolator.isolateTechnicalTokens(ast.metadata.title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(8.dp))
                NonShrinkingBadge(
                    label = BidiTextIsolator.isolateLtr(draft.modelBadge),
                    tint = ScopeStepBlue,
                )
            }

            if (ast.metadata.description.isNotBlank()) {
                Text(
                    text = BidiTextIsolator.isolateTechnicalTokens(ast.metadata.description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Trigger / Constraint / Action counts with tabular numerals
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowCountPill(
                    label = stringResource(R.string.section_when_or),
                    count = ast.triggers.size,
                    accent = WireTrueEmerald,
                )
                FlowCountPill(
                    label = stringResource(R.string.section_only_if),
                    count = ast.constraints.size,
                    accent = WireFalseAmber,
                )
                FlowCountPill(
                    label = stringResource(R.string.section_then),
                    count = ast.executionGraph.nodes.size,
                    accent = ScopeStepBlue,
                )
            }

            // Required privilege badges
            if (draft.requiredPrivileges.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.preflight_permissions),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        draft.requiredPrivileges.forEach { privilege ->
                            val (label, tint) = privilegeLabelAndTint(privilege)
                            NonShrinkingBadge(label = label, tint = tint)
                        }
                    }
                }
            }

            // Bidi-isolated placeholder chips
            if (draft.placeholders.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.preflight_placeholders),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        draft.placeholders.forEach { placeholder ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ScopeGlobalPurple.copy(alpha = 0.12f),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = 1.dp,
                                    color = ScopeGlobalPurple.copy(alpha = HairlineAlpha),
                                ),
                            ) {
                                Text(
                                    text = BidiTextIsolator.isolateLtr(placeholder),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ).withTabularNums(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Warnings
            if (draft.warnings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    draft.warnings.forEach { warning ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Warning,
                                contentDescription = null,
                                tint = WireFalseAmber,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(14.dp),
                            )
                            Text(
                                text = BidiTextIsolator.isolateTechnicalTokens(warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 1-tap Open in Flowchart Canvas CTA
            val openInteraction = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = { onOpenDraftInCanvas(ast) },
                interactionSource = openInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .emilPressable(openInteraction),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                ),
            ) {
                Icon(
                    imageVector = AppIcons.Flowchart,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ai_open_in_canvas),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FlowCountPill(
    label: String,
    count: Int,
    accent: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.12f),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = HairlineAlpha)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    .withTabularNums(),
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NonShrinkingBadge(
    label: String,
    tint: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = HairlineAlpha)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun privilegeLabelAndTint(level: PrivilegeLevel): Pair<String, Color> = when (level) {
    PrivilegeLevel.STANDARD_SANDBOX -> stringResource(R.string.privilege_stock) to WireTrueEmerald
    PrivilegeLevel.ACCESSIBILITY_SERVICE -> stringResource(R.string.privilege_accessibility) to WireFalseAmber
    PrivilegeLevel.WRITE_SECURE_SETTINGS -> stringResource(R.string.privilege_secure_settings) to ScopeStepBlue
    PrivilegeLevel.SHIZUKU_ADB_SHELL -> stringResource(R.string.privilege_shizuku) to WireLoopViolet
    PrivilegeLevel.SUPERUSER_ROOT -> stringResource(R.string.privilege_root) to WireErrorCoral
}
