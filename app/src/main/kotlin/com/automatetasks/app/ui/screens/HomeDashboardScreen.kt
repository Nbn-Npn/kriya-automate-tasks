package com.automatetasks.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.templates.StarterTemplate
import com.automatetasks.app.templates.TemplateCategory
import com.automatetasks.app.ui.design.EMIL_CROSSFADE_MS
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeRuleGreen
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireForkCyan
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

private data class FlashcardAccent(
    val color: Color,
    val icon: ImageVector,
)

private val AccentIndigo = Color(0xFF4F46E5)
private val AccentEmerald = WireTrueEmerald
private val AccentAmber = WireFalseAmber
private val AccentRose = Color(0xFFE11D48)
private val AccentCyan = WireForkCyan
private val AccentViolet = WireLoopViolet

private enum class HomeSubTab {
    RUNNING,
    SAVED,
}

@Composable
fun HomeDashboardScreen(
    rules: List<AutomationRuleAST>,
    activeFiberCount: Int,
    activeDifferentialRuleIds: Set<String>,
    suggestedTemplates: List<StarterTemplate>,
    activeLanguageTag: String,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenRule: (String) -> Unit,
    onToggleRuleEnabled: (String, Boolean) -> Unit,
    onTestRule: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onInstallSuggestedTemplate: (StarterTemplate) -> Unit,
    modifier: Modifier = Modifier,
    onShareRule: (AutomationRuleAST) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val filteredRules = remember(rules, searchQuery) {
        val query = searchQuery.trim().lowercase()
        if (query.isEmpty()) {
            rules
        } else {
            rules.filter { rule ->
                rule.metadata.title.lowercase().contains(query) ||
                    rule.metadata.description.lowercase().contains(query) ||
                    rule.metadata.folderTag.lowercase().contains(query) ||
                    rule.triggers.any { it.blockTypeKey.lowercase().contains(query) } ||
                    rule.executionGraph.nodes.any { it.blockTypeKey.lowercase().contains(query) }
            }
        }
    }

    val runningRules = remember(filteredRules) {
        filteredRules.filter { it.metadata.isEnabled }
    }
    val savedRules = remember(filteredRules) {
        filteredRules.filter { !it.metadata.isEnabled }
    }
    var activeSubTab by rememberSaveable { mutableStateOf(HomeSubTab.RUNNING) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "home_peer_subtabs") {
            HomePeerSubTabBar(
                activeSubTab = activeSubTab,
                runningCount = runningRules.size,
                savedCount = savedRules.size,
                hairlineColor = hairlineColor,
                onSelectTab = { nextTab ->
                    if (activeSubTab != nextTab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSubTab = nextTab
                    }
                },
            )
        }

        item(key = "search_bar") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_rules_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
            )
        }

        when (activeSubTab) {
            HomeSubTab.RUNNING -> {
                item(key = "header_running") {
                    HomeSectionHeader(
                        title = stringResource(R.string.home_running_tasks),
                        count = runningRules.size,
                        accentColor = AccentEmerald,
                        activeFiberCount = activeFiberCount,
                        hairlineColor = hairlineColor,
                    )
                }

                if (runningRules.isEmpty()) {
                    item(key = "empty_running") {
                        SectionHintCard(
                            text = stringResource(R.string.home_no_running_tasks),
                            hairlineColor = hairlineColor,
                        )
                    }
                } else {
                    items(items = runningRules, key = { "running_${it.ruleId}" }) { rule ->
                        FlashcardRuleCard(
                            rule = rule,
                            isDark = isDark,
                            hasActiveDifferential = rule.ruleId in activeDifferentialRuleIds,
                            hairlineColor = hairlineColor,
                            onOpenRule = { onOpenRule(rule.ruleId) },
                            onToggleEnabled = { enabled ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleRuleEnabled(rule.ruleId, enabled)
                            },
                            onTestRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTestRule(rule.ruleId)
                            },
                            onDeleteRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDeleteRule(rule.ruleId)
                            },
                            onShareRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShareRule(rule)
                            },
                        )
                    }
                }
            }

            HomeSubTab.SAVED -> {
                item(key = "header_saved") {
                    HomeSectionHeader(
                        title = stringResource(R.string.home_saved_tasks),
                        count = savedRules.size,
                        accentColor = AccentIndigo,
                        activeFiberCount = null,
                        hairlineColor = hairlineColor,
                    )
                }

                if (savedRules.isEmpty()) {
                    item(key = "empty_saved") {
                        EmptyRulesCard(hairlineColor = hairlineColor)
                    }
                } else {
                    items(items = savedRules, key = { "saved_${it.ruleId}" }) { rule ->
                        FlashcardRuleCard(
                            rule = rule,
                            isDark = isDark,
                            hasActiveDifferential = rule.ruleId in activeDifferentialRuleIds,
                            hairlineColor = hairlineColor,
                            onOpenRule = { onOpenRule(rule.ruleId) },
                            onToggleEnabled = { enabled ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleRuleEnabled(rule.ruleId, enabled)
                            },
                            onTestRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTestRule(rule.ruleId)
                            },
                            onDeleteRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDeleteRule(rule.ruleId)
                            },
                            onShareRule = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShareRule(rule)
                            },
                        )
                    }
                }
            }
        }

        // Section 3: Suggested from Library
        if (suggestedTemplates.isNotEmpty()) {
            item(key = "header_suggested") {
                Spacer(modifier = Modifier.height(4.dp))
                HomeSectionHeader(
                    title = stringResource(R.string.home_suggested_library),
                    count = suggestedTemplates.size,
                    accentColor = AccentViolet,
                    activeFiberCount = null,
                    hairlineColor = hairlineColor,
                )
            }

            item(key = "suggested_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(items = suggestedTemplates, key = { it.templateId }) { template ->
                        SuggestedTemplateFlashcard(
                            template = template,
                            activeLanguageTag = activeLanguageTag,
                            isDark = isDark,
                            onInstallClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onInstallSuggestedTemplate(template)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePeerSubTabBar(
    activeSubTab: HomeSubTab,
    runningCount: Int,
    savedCount: Int,
    hairlineColor: Color,
    onSelectTab: (HomeSubTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val tabs = listOf(
                Triple(HomeSubTab.RUNNING, R.string.home_running_tasks, runningCount),
                Triple(HomeSubTab.SAVED, R.string.home_saved_tasks, savedCount),
            )
            tabs.forEach { (tab, labelRes, count) ->
                val selected = activeSubTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                val bgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
                    label = "home_subtab_bg",
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
                    label = "home_subtab_fg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .emilPressable(interactionSource)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelMedium.withTabularNums(),
                            color = fgColor.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    count: Int,
    accentColor: Color,
    activeFiberCount: Int?,
    hairlineColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(accentColor.copy(alpha = 0.16f))
                .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                .padding(horizontal = 9.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold).withTabularNums(),
                color = accentColor,
                maxLines = 1,
            )
        }

        if (activeFiberCount != null && activeFiberCount > 0) {
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, hairlineColor, RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AccentCyan),
                )
                Text(
                    text = stringResource(R.string.active_fibers_count, activeFiberCount),
                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FlashcardRuleCard(
    rule: AutomationRuleAST,
    isDark: Boolean,
    hasActiveDifferential: Boolean,
    hairlineColor: Color,
    onOpenRule: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onTestRule: () -> Unit,
    onDeleteRule: () -> Unit,
    onShareRule: () -> Unit = {},
) {
    val context = LocalContext.current
    val cardInteraction = remember { MutableInteractionSource() }
    val accent = remember(rule.triggers, rule.executionGraph.nodes, rule.metadata.folderTag) {
        resolveRuleAccent(rule)
    }

    val targetBg = when {
        rule.metadata.isEnabled && isDark -> accent.color.copy(alpha = 0.16f)
        rule.metadata.isEnabled -> accent.color.copy(alpha = 0.11f)
        isDark -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val cardColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
        label = "flashcard_bg",
    )
    val borderColor = when {
        hasActiveDifferential -> ScopeRuleGreen.copy(alpha = 0.65f)
        rule.metadata.isEnabled -> accent.color.copy(alpha = if (isDark) 0.42f else 0.34f)
        else -> hairlineColor
    }

    val flowLine = remember(rule.triggers, rule.executionGraph.nodes, context) {
        val triggerLabel = rule.triggers.firstOrNull()?.let { trigger ->
            val title = BlockRegistry.getByKey(trigger.blockTypeKey)?.titleEn ?: trigger.blockTypeKey
            val pkg = trigger.parameters[AstParameterKeys.PACKAGE_NAME]
                ?.takeIf { it.isNotBlank() }
                ?.let { BlockRegistry.resolveAppLabel(context, it) }
            if (pkg != null) "$title ($pkg)" else title
        }.orEmpty()

        val actionNode = rule.executionGraph.nodes.firstOrNull {
            it.kind == NodeKind.ACTION || it.kind == NodeKind.AI_STEP || it.kind == NodeKind.PLUGIN
        } ?: rule.executionGraph.nodes.firstOrNull()
        val actionLabel = actionNode?.let { node ->
            val title = BlockRegistry.getByKey(node.blockTypeKey)?.titleEn ?: node.blockTypeKey
            val pkg = node.parameters[AstParameterKeys.PACKAGE_NAME]
                ?.takeIf { it.isNotBlank() }
                ?.let { BlockRegistry.resolveAppLabel(context, it) }
            if (pkg != null) "$title ($pkg)" else title
        }.orEmpty()

        val combined = listOf(triggerLabel, actionLabel).filter { it.isNotBlank() }.joinToString(" → ")
        BidiTextIsolator.isolateTechnicalTokens(combined)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .emilPressable(cardInteraction, activeScale = 0.985f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                role = Role.Button,
                onClick = onOpenRule,
            ),
        shape = RoundedCornerShape(22.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (rule.metadata.isEnabled) {
                                accent.color
                            } else {
                                accent.color.copy(alpha = 0.22f)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = accent.icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = if (rule.metadata.isEnabled) Color.White else accent.color,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = BidiTextIsolator.isolateTechnicalTokens(rule.metadata.title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        ),
                        color = if (rule.metadata.isEnabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (flowLine.isNotBlank()) {
                        Text(
                            text = flowLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Bottom action bar: compact 40dp icon buttons (Test, Delete) + differential pill + Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CompactCardIconButton(
                        icon = AppIcons.Play,
                        contentDescription = stringResource(R.string.test_short),
                        tint = AccentEmerald,
                        containerColor = AccentEmerald.copy(alpha = if (isDark) 0.18f else 0.12f),
                        onClick = onTestRule,
                    )
                    CompactCardIconButton(
                        icon = AppIcons.Upload,
                        contentDescription = "Share flow",
                        tint = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.10f),
                        onClick = onShareRule,
                    )
                    CompactCardIconButton(
                        icon = AppIcons.Trash,
                        contentDescription = stringResource(R.string.delete_short),
                        tint = WireErrorCoral,
                        containerColor = WireErrorCoral.copy(alpha = if (isDark) 0.16f else 0.10f),
                        onClick = onDeleteRule,
                    )
                    if (hasActiveDifferential) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(ScopeRuleGreen.copy(alpha = 0.16f))
                                .border(1.dp, ScopeRuleGreen.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Restore,
                                contentDescription = stringResource(R.string.restore_on_deactivate),
                                modifier = Modifier.size(14.dp),
                                tint = ScopeRuleGreen,
                            )
                        }
                    }
                }

                Switch(
                    checked = rule.metadata.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent.color,
                    ),
                )
            }
        }
    }
}

@Composable
private fun CompactCardIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(40.dp)
            .emilPressable(interactionSource, activeScale = 0.92f)
            .clip(shape)
            .background(containerColor)
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint,
        )
    }
}

@Composable
private fun SuggestedTemplateFlashcard(
    template: StarterTemplate,
    activeLanguageTag: String,
    isDark: Boolean,
    onInstallClick: () -> Unit,
) {
    val cardInteraction = remember { MutableInteractionSource() }
    val accent = remember(template.category) { resolveTemplateAccent(template.category) }
    val title = remember(template.templateId, activeLanguageTag) {
        BidiTextIsolator.isolateTechnicalTokens(template.localizedTitle(activeLanguageTag))
    }
    val installLabel = stringResource(R.string.install_template)

    Surface(
        modifier = Modifier
            .width(210.dp)
            .emilPressable(cardInteraction, activeScale = 0.97f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                role = Role.Button,
                onClick = onInstallClick,
            ),
        shape = RoundedCornerShape(22.dp),
        color = accent.color.copy(alpha = if (isDark) 0.18f else 0.12f),
        border = BorderStroke(1.dp, accent.color.copy(alpha = if (isDark) 0.45f else 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.color),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = accent.icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = Color.White,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.35f else 0.75f))
                        .border(1.dp, accent.color.copy(alpha = 0.4f), CircleShape)
                        .semantics { contentDescription = installLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Plus,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = accent.color,
                    )
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2,
            )
        }
    }
}

@Composable
private fun SectionHintCard(
    text: String,
    hairlineColor: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun EmptyRulesCard(hairlineColor: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ScopeStepBlue.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Flowchart,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = ScopeStepBlue,
                )
            }
            Text(
                text = stringResource(R.string.empty_rules_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.empty_rules_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun resolveRuleAccent(rule: AutomationRuleAST): FlashcardAccent {
    val primaryKey = rule.triggers.firstOrNull()?.blockTypeKey
        ?: rule.executionGraph.nodes.firstOrNull()?.blockTypeKey.orEmpty()
    val category = BlockRegistry.getByKey(primaryKey)?.category
    return when (category) {
        BlockCategory.TIME_CALENDAR -> FlashcardAccent(AccentAmber, AppIcons.Restore)
        BlockCategory.LOCATION_PROXIMITY -> FlashcardAccent(AccentCyan, AppIcons.Explore)
        BlockCategory.CONNECTIVITY -> FlashcardAccent(AccentIndigo, AppIcons.Globe)
        BlockCategory.DEVICE_SENSORS -> FlashcardAccent(AccentEmerald, AppIcons.Shield)
        BlockCategory.APPS_UI -> FlashcardAccent(AccentViolet, AppIcons.Widgets)
        BlockCategory.CALLS_MESSAGING -> FlashcardAccent(AccentRose, AppIcons.Profile)
        BlockCategory.WEBHOOKS_MANUAL -> FlashcardAccent(AccentCyan, AppIcons.LinkWire)
        BlockCategory.FLOW_CONTROL -> FlashcardAccent(AccentIndigo, AppIcons.Flowchart)
        BlockCategory.SYSTEM_SETTINGS -> FlashcardAccent(AccentAmber, AppIcons.Settings)
        BlockCategory.NOTIFICATIONS_DIALOGS -> FlashcardAccent(AccentRose, AppIcons.Info)
        BlockCategory.FILES_CLOUD -> FlashcardAccent(AccentEmerald, AppIcons.Backup)
        BlockCategory.MEDIA_CAMERA -> FlashcardAccent(AccentViolet, AppIcons.Eye)
        BlockCategory.WEB_JSON_SHELL -> FlashcardAccent(AccentCyan, AppIcons.Globe)
        BlockCategory.AI_STEPS -> FlashcardAccent(ScopeGlobalPurple, AppIcons.Sparkles)
        BlockCategory.PLUGINS -> FlashcardAccent(AccentIndigo, AppIcons.Puzzle)
        null -> FlashcardAccent(AccentIndigo, AppIcons.Flowchart)
    }
}

private fun resolveTemplateAccent(category: TemplateCategory): FlashcardAccent =
    when (category) {
        TemplateCategory.BATTERY_CHARGING -> FlashcardAccent(AccentEmerald, AppIcons.Shield)
        TemplateCategory.DRIVING_COMMUTE -> FlashcardAccent(AccentCyan, AppIcons.Explore)
        TemplateCategory.WORK_FOCUS -> FlashcardAccent(AccentIndigo, AppIcons.Lock)
        TemplateCategory.SLEEP_NIGHT -> FlashcardAccent(AccentViolet, AppIcons.Restore)
        TemplateCategory.SMART_HOME_WEBHOOKS -> FlashcardAccent(AccentAmber, AppIcons.LinkWire)
        TemplateCategory.FILE_HYGIENE -> FlashcardAccent(AccentRose, AppIcons.Backup)
        TemplateCategory.NOTIFICATION_AI -> FlashcardAccent(ScopeGlobalPurple, AppIcons.Sparkles)
    }
