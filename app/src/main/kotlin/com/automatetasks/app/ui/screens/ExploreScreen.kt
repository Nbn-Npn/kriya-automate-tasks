package com.automatetasks.app.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.CommunityFlowItem
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.plugins.AppConnectorPlugin
import com.automatetasks.app.core.plugins.AppConnectorRegistry
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.templates.StarterTemplate
import com.automatetasks.app.templates.StarterTemplatesCatalog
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
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

private enum class ExploreSubTab {
    TEMPLATES,
    COMMUNITY,
    PLUGINS,
}

private enum class TemplateFilter {
    POPULAR,
    TRENDING,
    ALL,
    BATTERY_CHARGING,
    DRIVING_COMMUTE,
    WORK_FOCUS,
    SLEEP_NIGHT,
    SMART_HOME_WEBHOOKS,
    FILE_HYGIENE,
    NOTIFICATION_AI,
}

private data class PreviewRuleRequest(
    val title: String,
    val subtitle: String,
    val categoryLabel: String,
    val accentColor: Color,
    val privilege: PrivilegeLevel,
    val ast: AutomationRuleAST,
    val template: StarterTemplate? = null,
    val communityFlow: CommunityFlowItem? = null,
    val isInstalled: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    activeLanguageTag: String,
    userRules: List<AutomationRuleAST>,
    communityFlows: List<CommunityFlowItem>,
    installedTemplateIds: Set<String>,
    starredTemplateIds: Set<String>,
    installedConnectorIds: Set<String>,
    onInstallTemplate: (StarterTemplate, Map<String, String>) -> Unit,
    onToggleStarTemplate: (String) -> Unit,
    onCopyCommunityFlow: (CommunityFlowItem) -> Unit,
    onToggleStarCommunityFlow: (String) -> Unit,
    onPublishCustomFlow: (rule: AutomationRuleAST, authorName: String, categoryTag: String) -> Unit,
    onToggleInstallConnector: (String) -> Unit,
    modifier: Modifier = Modifier,
    pluginCredentials: Map<String, Map<String, String>> = emptyMap(),
    onSavePluginCredentials: (connectorId: String, credentials: Map<String, String>) -> Unit = { _, _ -> },
) {
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)

    var activeSubTab by rememberSaveable { mutableStateOf(ExploreSubTab.TEMPLATES) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var communitySearchQuery by rememberSaveable { mutableStateOf("") }
    var communityCategory by rememberSaveable { mutableStateOf("All") }
    var pluginsSearchQuery by rememberSaveable { mutableStateOf("") }
    var pluginsCategory by rememberSaveable { mutableStateOf("All") }
    var selectedFilter by rememberSaveable { mutableStateOf(TemplateFilter.POPULAR) }
    var previewRequest by remember { mutableStateOf<PreviewRuleRequest?>(null) }
    var showUploadDialog by rememberSaveable { mutableStateOf(false) }
    var accountSetupPlugin by remember { mutableStateOf<AppConnectorPlugin?>(null) }

    // Fallback local star toggle tracking for seeded community flows when not already persisted in communityFlows
    var localStarredSeedIds by rememberSaveable { mutableStateOf(setOf<String>()) }

    val mergedCommunityFlows = remember(communityFlows) {
        val providedIds = communityFlows.mapTo(HashSet()) { it.flowId }
        communityFlows + SeededCommunityFlows.filterNot { it.flowId in providedIds }
    }

    val connectorBlocksByKey = remember {
        AppConnectorRegistry.allConnectors()
            .flatMap { it.providedBlocks }
            .associateBy { it.key }
    }

    val allConnectors = remember { AppConnectorRegistry.allConnectors() }

    Column(modifier = modifier.fillMaxSize()) {
        // Header + Instant Peer Sub-Tabs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.explore_title),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (activeSubTab == ExploreSubTab.COMMUNITY) {
                    val uploadInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showUploadDialog = true
                        },
                        interactionSource = uploadInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .emilPressable(uploadInteraction),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.upload_flow),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            ExplorePeerSubTabBar(
                activeSubTab = activeSubTab,
                hairlineColor = hairlineColor,
                onSelectTab = { nextTab ->
                    if (activeSubTab != nextTab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSubTab = nextTab
                    }
                },
            )
        }

        // Instant peer switching (zero sliding animation per Emil Kowalski frequency gate)
        when (activeSubTab) {
            ExploreSubTab.TEMPLATES -> {
                TemplatesExploreTab(
                    activeLanguageTag = activeLanguageTag,
                    searchQuery = searchQuery,
                    selectedFilter = selectedFilter,
                    installedTemplateIds = installedTemplateIds,
                    starredTemplateIds = starredTemplateIds,
                    hairlineColor = hairlineColor,
                    onSearchChange = { searchQuery = it },
                    onSelectFilter = { selectedFilter = it },
                    onToggleStar = { templateId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleStarTemplate(templateId)
                    },
                    onOpenPreview = { template ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        previewRequest = PreviewRuleRequest(
                            title = BidiTextIsolator.isolateTechnicalTokens(
                                template.localizedTitle(activeLanguageTag),
                            ),
                            subtitle = BidiTextIsolator.isolateTechnicalTokens(
                                template.localizedSummary(activeLanguageTag),
                            ),
                            categoryLabel = formatTemplateCategoryLabel(template.category),
                            accentColor = categoryAccentColor(template.category),
                            privilege = template.requiredPrivilege,
                            ast = template.buildAst(emptyMap()),
                            template = template,
                            isInstalled = template.templateId in installedTemplateIds,
                        )
                    },
                    onQuickInstall = { template ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (template.placeholders.isNotEmpty()) {
                            previewRequest = PreviewRuleRequest(
                                title = BidiTextIsolator.isolateTechnicalTokens(
                                    template.localizedTitle(activeLanguageTag),
                                ),
                                subtitle = BidiTextIsolator.isolateTechnicalTokens(
                                    template.localizedSummary(activeLanguageTag),
                                ),
                                categoryLabel = formatTemplateCategoryLabel(template.category),
                                accentColor = categoryAccentColor(template.category),
                                privilege = template.requiredPrivilege,
                                ast = template.buildAst(emptyMap()),
                                template = template,
                                isInstalled = template.templateId in installedTemplateIds,
                            )
                        } else {
                            onInstallTemplate(template, emptyMap())
                        }
                    },
                )
            }

            ExploreSubTab.COMMUNITY -> {
                CommunityExploreTab(
                    flows = mergedCommunityFlows,
                    searchQuery = communitySearchQuery,
                    onSearchChange = { communitySearchQuery = it },
                    selectedCategory = communityCategory,
                    onSelectCategory = { communityCategory = it },
                    persistedFlowIds = remember(communityFlows) { communityFlows.mapTo(HashSet()) { it.flowId } },
                    localStarredSeedIds = localStarredSeedIds,
                    hairlineColor = hairlineColor,
                    onToggleStar = { flow, isPersisted ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!isPersisted) {
                            localStarredSeedIds = if (flow.flowId in localStarredSeedIds) {
                                localStarredSeedIds - flow.flowId
                            } else {
                                localStarredSeedIds + flow.flowId
                            }
                        }
                        onToggleStarCommunityFlow(flow.flowId)
                    },
                    onOpenPreview = { flow ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        previewRequest = PreviewRuleRequest(
                            title = BidiTextIsolator.isolateTechnicalTokens(flow.title),
                            subtitle = BidiTextIsolator.isolateTechnicalTokens(flow.description),
                            categoryLabel = "${flow.categoryTag} · ${BidiTextIsolator.isolateLtr(flow.authorName)}",
                            accentColor = Color(flow.accentHex),
                            privilege = PrivilegeLevel.STANDARD_SANDBOX,
                            ast = flow.ast,
                            communityFlow = flow,
                        )
                    },
                    onCopyFlow = { flow ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCopyCommunityFlow(flow)
                    },
                )
            }

            ExploreSubTab.PLUGINS -> {
                PluginsExploreTab(
                    connectors = allConnectors,
                    searchQuery = pluginsSearchQuery,
                    onSearchChange = { pluginsSearchQuery = it },
                    selectedCategory = pluginsCategory,
                    onSelectCategory = { pluginsCategory = it },
                    hairlineColor = hairlineColor,
                    installedConnectorIds = installedConnectorIds,
                    pluginCredentials = pluginCredentials,
                    onToggleInstall = { pluginId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleInstallConnector(pluginId)
                    },
                    onOpenAccountSetup = { plugin ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        accountSetupPlugin = plugin
                    },
                )
            }
        }
    }

    accountSetupPlugin?.let { plugin ->
        PluginAccountSetupDialog(
            plugin = plugin,
            existingCredentials = pluginCredentials[plugin.id].orEmpty(),
            hairlineColor = hairlineColor,
            onSave = { updated ->
                onSavePluginCredentials(plugin.id, updated)
                accountSetupPlugin = null
            },
            onDismiss = { accountSetupPlugin = null },
        )
    }

    previewRequest?.let { activePreview ->
        ExploreRulePreviewSheet(
            request = activePreview,
            connectorBlocksByKey = connectorBlocksByKey,
            hairlineColor = hairlineColor,
            onCopyTemplate = { tpl, filledValues ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onInstallTemplate(tpl, filledValues)
                previewRequest = null
            },
            onCopyCommunity = { flow ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCopyCommunityFlow(flow)
                previewRequest = null
            },
            onDismiss = { previewRequest = null },
        )
    }

    if (showUploadDialog) {
        UploadCommunityFlowDialog(
            userRules = userRules,
            hairlineColor = hairlineColor,
            onPublish = { rule, author, category ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPublishCustomFlow(rule, author, category)
                showUploadDialog = false
            },
            onDismiss = { showUploadDialog = false },
        )
    }
}

@Composable
private fun ExplorePeerSubTabBar(
    activeSubTab: ExploreSubTab,
    hairlineColor: Color,
    onSelectTab: (ExploreSubTab) -> Unit,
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
                ExploreSubTab.TEMPLATES to R.string.explore_tab_templates,
                ExploreSubTab.COMMUNITY to R.string.explore_tab_community,
                ExploreSubTab.PLUGINS to R.string.explore_tab_plugins,
            )
            tabs.forEach { (tab, labelRes) ->
                val selected = activeSubTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                val bgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
                    label = "explore_subtab_bg",
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
                    label = "explore_subtab_fg",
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
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = fgColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplatesExploreTab(
    activeLanguageTag: String,
    searchQuery: String,
    selectedFilter: TemplateFilter,
    installedTemplateIds: Set<String>,
    starredTemplateIds: Set<String>,
    hairlineColor: Color,
    onSearchChange: (String) -> Unit,
    onSelectFilter: (TemplateFilter) -> Unit,
    onToggleStar: (String) -> Unit,
    onOpenPreview: (StarterTemplate) -> Unit,
    onQuickInstall: (StarterTemplate) -> Unit,
) {
    val templates = remember(searchQuery, selectedFilter, activeLanguageTag, starredTemplateIds) {
        val categoryScope = selectedFilter.toTemplateCategoryOrNull()
        val searched = StarterTemplatesCatalog.search(
            query = searchQuery,
            category = categoryScope,
            langTag = activeLanguageTag,
        )
        when (selectedFilter) {
            TemplateFilter.POPULAR -> {
                searched
                    .filter { it.templateId in CuratedPopularTemplateIds || it.templateId in starredTemplateIds }
                    .sortedByDescending { effectiveTemplateStarCount(it.templateId, starredTemplateIds) }
            }
            TemplateFilter.TRENDING -> {
                searched
                    .filter {
                        it.templateId in CuratedTrendingTemplateIds ||
                            it.category == TemplateCategory.NOTIFICATION_AI ||
                            it.category == TemplateCategory.SMART_HOME_WEBHOOKS ||
                            it.category == TemplateCategory.DRIVING_COMMUTE ||
                            it.templateId in starredTemplateIds
                    }
                    .sortedByDescending { tpl ->
                        val trendBoost = if (tpl.templateId in CuratedTrendingTemplateIds) 100 else 0
                        trendBoost + effectiveTemplateStarCount(tpl.templateId, starredTemplateIds)
                    }
            }
            else -> searched
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "explore_templates_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_templates_hint),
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

        item(key = "explore_templates_filters") {
            TemplateFilterRow(
                selectedFilter = selectedFilter,
                hairlineColor = hairlineColor,
                onSelectFilter = onSelectFilter,
            )
        }

        items(items = templates, key = { it.templateId }) { template ->
            val isInstalled = template.templateId in installedTemplateIds
            val isStarred = template.templateId in starredTemplateIds
            val starCount = effectiveTemplateStarCount(template.templateId, starredTemplateIds)
            val accentColor = categoryAccentColor(template.category)

            BoldFlashcardItem(
                accentColor = accentColor,
                badgeIcon = categoryIcon(template.category),
                categoryLabel = formatTemplateCategoryLabel(template.category),
                title = BidiTextIsolator.isolateTechnicalTokens(
                    template.localizedTitle(activeLanguageTag),
                ),
                description = BidiTextIsolator.isolateTechnicalTokens(
                    template.localizedSummary(activeLanguageTag),
                ),
                authorBadge = null,
                starCount = starCount,
                isStarred = isStarred,
                primaryActionLabel = stringResource(
                    if (isInstalled) R.string.template_installed else R.string.install_template,
                ),
                primaryActionDone = isInstalled,
                onCardClick = { onOpenPreview(template) },
                onPreviewClick = { onOpenPreview(template) },
                onStarClick = { onToggleStar(template.templateId) },
                onPrimaryActionClick = { onQuickInstall(template) },
            )
        }
    }
}

@Composable
private fun TemplateFilterRow(
    selectedFilter: TemplateFilter,
    hairlineColor: Color,
    onSelectFilter: (TemplateFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterPillChip(
            label = stringResource(R.string.cat_popular),
            selected = selectedFilter == TemplateFilter.POPULAR,
            hairlineColor = hairlineColor,
            onClick = { onSelectFilter(TemplateFilter.POPULAR) },
        )
        FilterPillChip(
            label = stringResource(R.string.cat_trending),
            selected = selectedFilter == TemplateFilter.TRENDING,
            hairlineColor = hairlineColor,
            onClick = { onSelectFilter(TemplateFilter.TRENDING) },
        )
        FilterPillChip(
            label = stringResource(R.string.all_categories),
            selected = selectedFilter == TemplateFilter.ALL,
            hairlineColor = hairlineColor,
            onClick = { onSelectFilter(TemplateFilter.ALL) },
        )
        TemplateCategory.entries.forEach { category ->
            val filter = category.toTemplateFilter()
            FilterPillChip(
                label = formatTemplateCategoryLabel(category),
                selected = selectedFilter == filter,
                hairlineColor = hairlineColor,
                onClick = { onSelectFilter(filter) },
            )
        }
    }
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    hairlineColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
        label = "explore_filter_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
        label = "explore_filter_fg",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .emilPressable(interactionSource)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else hairlineColor,
                shape = RoundedCornerShape(999.dp),
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ExploreSearchField(
    query: String,
    placeholder: String,
    onSearchChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onSearchChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        placeholder = {
            Text(
                text = placeholder,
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
        trailingIcon = if (query.isNotEmpty()) {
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

@Composable
private fun ExploreCategoryFilterRow(
    categories: List<Pair<String, Int>>,
    selectedCategory: String,
    hairlineColor: Color,
    onSelectCategory: (String) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = categories, key = { it.first }) { (categoryKey, labelRes) ->
            FilterPillChip(
                label = stringResource(labelRes),
                selected = selectedCategory == categoryKey,
                hairlineColor = hairlineColor,
                onClick = { onSelectCategory(categoryKey) },
            )
        }
    }
}

@Composable
private fun CommunityExploreTab(
    flows: List<CommunityFlowItem>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    persistedFlowIds: Set<String>,
    localStarredSeedIds: Set<String>,
    hairlineColor: Color,
    onToggleStar: (CommunityFlowItem, Boolean) -> Unit,
    onOpenPreview: (CommunityFlowItem) -> Unit,
    onCopyFlow: (CommunityFlowItem) -> Unit,
) {
    val categories = remember {
        listOf(
            "All" to R.string.cat_all,
            "Popular" to R.string.cat_popular,
            "Trending" to R.string.cat_trending,
            "Productivity" to R.string.cat_productivity,
            "Smart Home" to R.string.cat_smart_home,
            "Social" to R.string.cat_social,
            "Battery" to R.string.cat_battery,
        )
    }

    val filteredFlows = remember(flows, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        flows.filter { flow ->
            val matchesCategory = when (selectedCategory) {
                "All" -> true
                "Popular" -> flow.isPopular || flow.starCount >= 10 || flow.categoryTag.equals("Popular", ignoreCase = true)
                "Trending" -> flow.isTrending || flow.categoryTag.equals("Trending", ignoreCase = true)
                else -> flow.categoryTag.equals(selectedCategory, ignoreCase = true)
            }
            val matchesQuery = q.isEmpty() ||
                flow.title.lowercase().contains(q) ||
                flow.description.lowercase().contains(q) ||
                flow.authorName.lowercase().contains(q) ||
                flow.categoryTag.lowercase().contains(q)
            matchesCategory && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "explore_community_search") {
            ExploreSearchField(
                query = searchQuery,
                placeholder = stringResource(R.string.search_templates_hint),
                onSearchChange = onSearchChange,
            )
        }

        item(key = "explore_community_filters") {
            ExploreCategoryFilterRow(
                categories = categories,
                selectedCategory = selectedCategory,
                hairlineColor = hairlineColor,
                onSelectCategory = onSelectCategory,
            )
        }

        items(items = filteredFlows, key = { it.flowId }) { flow ->
            val isPersisted = flow.flowId in persistedFlowIds
            val isLocallyStarred = !isPersisted && flow.flowId in localStarredSeedIds
            val displayedStars = flow.starCount + if (isLocallyStarred) 1 else 0

            BoldFlashcardItem(
                accentColor = Color(flow.accentHex),
                badgeIcon = AppIcons.Explore,
                categoryLabel = flow.categoryTag,
                title = BidiTextIsolator.isolateTechnicalTokens(flow.title),
                description = BidiTextIsolator.isolateTechnicalTokens(flow.description),
                authorBadge = BidiTextIsolator.isolateLtr(flow.authorName),
                starCount = displayedStars,
                isStarred = isLocallyStarred || (isPersisted && flow.starCount > 1),
                primaryActionLabel = stringResource(R.string.copy_to_my_tasks),
                primaryActionDone = false,
                onCardClick = { onOpenPreview(flow) },
                onPreviewClick = { onOpenPreview(flow) },
                onStarClick = { onToggleStar(flow, isPersisted) },
                onPrimaryActionClick = { onCopyFlow(flow) },
            )
        }
    }
}

@Composable
private fun PluginsExploreTab(
    connectors: List<AppConnectorPlugin>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    hairlineColor: Color,
    installedConnectorIds: Set<String>,
    pluginCredentials: Map<String, Map<String, String>>,
    onToggleInstall: (String) -> Unit,
    onOpenAccountSetup: (AppConnectorPlugin) -> Unit,
) {
    val categories = remember {
        listOf(
            "All" to R.string.cat_all,
            "Social" to R.string.cat_social,
            "Productivity" to R.string.cat_productivity,
            "Media" to R.string.cat_media,
            "Smart Home" to R.string.cat_smart_home,
        )
    }

    val filteredConnectors = remember(connectors, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        connectors.filter { plugin ->
            val matchesCategory = selectedCategory == "All" ||
                plugin.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                plugin.name.lowercase().contains(q) ||
                plugin.descriptionEn.lowercase().contains(q) ||
                plugin.packageName.lowercase().contains(q) ||
                plugin.category.lowercase().contains(q) ||
                plugin.providedBlocks.any { it.titleEn.lowercase().contains(q) }
            matchesCategory && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "explore_plugins_search") {
            ExploreSearchField(
                query = searchQuery,
                placeholder = stringResource(R.string.search_blocks_hint),
                onSearchChange = onSearchChange,
            )
        }

        item(key = "explore_plugins_filters") {
            ExploreCategoryFilterRow(
                categories = categories,
                selectedCategory = selectedCategory,
                hairlineColor = hairlineColor,
                onSelectCategory = onSelectCategory,
            )
        }

        items(items = filteredConnectors, key = { it.id }) { plugin ->
            val isInstalled = plugin.id in installedConnectorIds
            val hasAccountCreds = !pluginCredentials[plugin.id].isNullOrEmpty()
            PluginBrandCard(
                plugin = plugin,
                isInstalled = isInstalled,
                hasAccountCreds = hasAccountCreds,
                onToggleInstall = { onToggleInstall(plugin.id) },
                onOpenAccountSetup = { onOpenAccountSetup(plugin) },
            )
        }
    }
}

@Composable
private fun BoldFlashcardItem(
    accentColor: Color,
    badgeIcon: ImageVector,
    categoryLabel: String,
    title: String,
    description: String,
    authorBadge: String?,
    starCount: Int,
    isStarred: Boolean,
    primaryActionLabel: String,
    primaryActionDone: Boolean,
    onCardClick: () -> Unit,
    onPreviewClick: () -> Unit,
    onStarClick: () -> Unit,
    onPrimaryActionClick: () -> Unit,
) {
    val contentInk = remember(accentColor) { adaptiveForeground(accentColor) }
    val subtleSurface = contentInk.copy(alpha = 0.14f)
    val subtleBorder = contentInk.copy(alpha = 0.28f)
    val cardInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .emilPressable(cardInteraction, activeScale = 0.985f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                role = Role.Button,
                onClick = onCardClick,
            ),
        shape = RoundedCornerShape(22.dp),
        color = accentColor,
        border = BorderStroke(1.dp, contentInk.copy(alpha = 0.18f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Row: Prominent icon badge + Category/Author + Preview Icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(subtleSurface)
                        .border(1.dp, subtleBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = contentInk,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = categoryLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = contentInk.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!authorBadge.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(subtleSurface)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = authorBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = contentInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onPreviewClick,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(subtleSurface),
                ) {
                    Icon(
                        imageVector = AppIcons.Eye,
                        contentDescription = stringResource(R.string.preview_task),
                        tint = contentInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Bold IFTTT Title + Summary
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = contentInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentInk.copy(alpha = 0.88f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Bottom Action Row: Star/Like Pill + 1-Tap Install/Copy Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val starInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .emilPressable(starInteraction)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isStarred) contentInk.copy(alpha = 0.26f) else subtleSurface)
                        .border(1.dp, subtleBorder, RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = starInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = onStarClick,
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isStarred) AppIcons.StarFilled else AppIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isStarred) Color(0xFFFACC15) else contentInk,
                    )
                    Text(
                        text = stringResource(R.string.star_count_fmt, starCount),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold).withTabularNums(),
                        color = contentInk,
                        maxLines = 1,
                    )
                }

                val actionInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onPrimaryActionClick,
                    interactionSource = actionInteraction,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .emilPressable(actionInteraction),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (primaryActionDone) subtleSurface else contentInk,
                        contentColor = if (primaryActionDone) contentInk else accentColor,
                    ),
                    border = if (primaryActionDone) BorderStroke(1.dp, subtleBorder) else null,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = if (primaryActionDone) AppIcons.Check else AppIcons.Plus,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = primaryActionLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginBrandCard(
    plugin: AppConnectorPlugin,
    isInstalled: Boolean,
    hasAccountCreds: Boolean,
    onToggleInstall: () -> Unit,
    onOpenAccountSetup: () -> Unit,
) {
    val brandColor = Color(plugin.accentColorHex)
    val contentInk = remember(brandColor) { adaptiveForeground(brandColor) }
    val subtleSurface = contentInk.copy(alpha = 0.14f)
    val subtleBorder = contentInk.copy(alpha = 0.28f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = brandColor,
        border = BorderStroke(1.dp, contentInk.copy(alpha = 0.18f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(subtleSurface)
                        .border(1.dp, subtleBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Puzzle,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = contentInk,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = plugin.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = contentInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = BidiTextIsolator.isolateLtr(plugin.packageName),
                        style = MaterialTheme.typography.bodySmall,
                        color = contentInk.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(subtleSurface)
                        .border(1.dp, subtleBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = plugin.category,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = contentInk,
                        maxLines = 1,
                    )
                }
            }

            Text(
                text = BidiTextIsolator.isolateTechnicalTokens(plugin.descriptionEn),
                style = MaterialTheme.typography.bodyMedium,
                color = contentInk.copy(alpha = 0.9f),
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                plugin.providedBlocks.forEach { block ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(subtleSurface)
                            .border(1.dp, subtleBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = block.titleEn,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = contentInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(subtleSurface)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.plugin_blocks_count, plugin.providedBlocks.size),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold).withTabularNums(),
                            color = contentInk,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(subtleSurface)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = BidiTextIsolator.isolateLtr(plugin.sizeLabel),
                            style = MaterialTheme.typography.labelMedium.withTabularNums(),
                            color = contentInk.copy(alpha = 0.9f),
                            maxLines = 1,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val accountInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = onOpenAccountSetup,
                        interactionSource = accountInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .emilPressable(accountInteraction),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, subtleBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = subtleSurface,
                            contentColor = contentInk,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = if (hasAccountCreds) AppIcons.Check else AppIcons.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (hasAccountCreds) "Connected" else "Account",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }

                    val installInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = onToggleInstall,
                        interactionSource = installInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .emilPressable(installInteraction),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isInstalled) subtleSurface else contentInk,
                            contentColor = if (isInstalled) contentInk else brandColor,
                        ),
                        border = if (isInstalled) BorderStroke(1.dp, subtleBorder) else null,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = if (isInstalled) AppIcons.Check else AppIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isInstalled) R.string.plugin_installed else R.string.plugin_install,
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private data class PluginCredentialFieldSpec(
    val key: String,
    val label: String,
    val placeholder: String,
)

private fun credentialFieldsForPlugin(pluginId: String): List<PluginCredentialFieldSpec> = when (pluginId) {
    "conn_slack" -> listOf(
        PluginCredentialFieldSpec("url", "Incoming Webhook URL", "https://hooks.slack.com/services/..."),
    )
    "conn_discord" -> listOf(
        PluginCredentialFieldSpec("url", "Discord Webhook URL", "https://discord.com/api/webhooks/..."),
    )
    "conn_telegram" -> listOf(
        PluginCredentialFieldSpec("botToken", "Telegram Bot Token", "123456:ABC-DEF..."),
        PluginCredentialFieldSpec("chatId", "Default Chat / Channel ID", "@mychannel or 123456789"),
    )
    "conn_github" -> listOf(
        PluginCredentialFieldSpec("clientId", "OAuth Client ID (optional)", "Iv1...."),
        PluginCredentialFieldSpec("token", "Personal / OAuth Access Token", "ghp_..."),
        PluginCredentialFieldSpec("repository", "Default Repository", "owner/repo"),
    )
    "conn_notion" -> listOf(
        PluginCredentialFieldSpec("clientId", "OAuth Client ID (optional)", "Notion OAuth client ID"),
        PluginCredentialFieldSpec("token", "Integration / OAuth Token", "secret_..."),
        PluginCredentialFieldSpec("databaseId", "Default Database / Page ID", "32-char Notion ID"),
    )
    "conn_home_assistant" -> listOf(
        PluginCredentialFieldSpec("url", "Home Assistant Base URL", "http://homeassistant.local:8123"),
        PluginCredentialFieldSpec("token", "Long-Lived Access Token", "eyJhbGciOi..."),
    )
    "conn_gmail" -> listOf(
        PluginCredentialFieldSpec("clientId", "Google OAuth Client ID", "12345.apps.googleusercontent.com"),
        PluginCredentialFieldSpec("accessToken", "OAuth2 Access Token", "ya29...."),
        PluginCredentialFieldSpec("to", "Default Recipient Email", "you@gmail.com"),
    )
    "conn_gdrive" -> listOf(
        PluginCredentialFieldSpec("clientId", "Google OAuth Client ID", "12345.apps.googleusercontent.com"),
        PluginCredentialFieldSpec("accessToken", "OAuth2 Access Token", "ya29...."),
    )
    "conn_gcal" -> listOf(
        PluginCredentialFieldSpec("clientId", "Google OAuth Client ID", "12345.apps.googleusercontent.com"),
        PluginCredentialFieldSpec("accessToken", "OAuth2 Access Token", "ya29...."),
    )
    "conn_spotify" -> listOf(
        PluginCredentialFieldSpec("clientId", "Spotify OAuth Client ID", "32-char Spotify Client ID"),
        PluginCredentialFieldSpec("accessToken", "OAuth2 Access Token", "BQA..."),
    )
    else -> emptyList()
}

@Composable
private fun PluginAccountSetupDialog(
    plugin: AppConnectorPlugin,
    existingCredentials: Map<String, String>,
    hairlineColor: Color,
    onSave: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val fields = remember(plugin.id) { credentialFieldsForPlugin(plugin.id) }
    val draftValues = remember(plugin.id, existingCredentials) {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { f -> put(f.key, existingCredentials[f.key].orEmpty()) }
        }
    }
    val isAppInstalledOnPhone = remember(plugin.packageName, context) {
        runCatching {
            context.packageManager.getLaunchIntentForPackage(plugin.packageName) != null
        }.getOrDefault(false)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, hairlineColor),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(plugin.accentColorHex)),
                    )
                    Text(
                        text = "${plugin.name} Account",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Device app status
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (isAppInstalledOnPhone) WireTrueEmerald else WireFalseAmber).copy(alpha = 0.12f),
                    border = BorderStroke(
                        1.dp,
                        (if (isAppInstalledOnPhone) WireTrueEmerald else WireFalseAmber).copy(alpha = 0.4f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAppInstalledOnPhone) "App installed on phone" else "App not installed on phone",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isAppInstalledOnPhone) WireTrueEmerald else WireFalseAmber,
                            )
                            Text(
                                text = plugin.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isAppInstalledOnPhone) {
                            TextButton(
                                onClick = {
                                    context.packageManager.getLaunchIntentForPackage(plugin.packageName)?.let { intent ->
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(intent) }
                                    }
                                },
                            ) {
                                Text("Open App")
                            }
                        }
                    }
                }

                if (fields.isEmpty()) {
                    Text(
                        text = "${plugin.name} authenticates directly through your signed-in ${plugin.name} app on this phone (via Android Intents, Media Keys, Calendar Provider, or Accessibility notifications).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Saved credentials are used automatically by ${plugin.name} blocks in your flows.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    fields.forEach { spec ->
                        OutlinedTextField(
                            value = draftValues[spec.key].orEmpty(),
                            onValueChange = { draftValues[spec.key] = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(spec.label) },
                            placeholder = {
                                Text(
                                    text = spec.placeholder,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                    if (com.automatetasks.app.core.auth.OAuth2ConnectorManager.supportsOAuth(plugin.id)) {
                        OutlinedButton(
                            onClick = {
                                val cid = draftValues["clientId"].orEmpty().trim()
                                if (cid.isEmpty()) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Enter OAuth Client ID first (redirect: kriya://oauth)",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    onSave(draftValues.toMap())
                                    com.automatetasks.app.core.auth.OAuth2ConnectorManager.launchBrowserSignIn(
                                        context = context,
                                        connectorId = plugin.id,
                                        clientId = cid,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Sign in with Browser (OAuth2)")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(android.R.string.cancel))
                    }
                    if (fields.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onSave(draftValues.toMap()) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(text = stringResource(R.string.save_rule))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreRulePreviewSheet(
    request: PreviewRuleRequest,
    connectorBlocksByKey: Map<String, BlockDefinition>,
    hairlineColor: Color,
    onCopyTemplate: (StarterTemplate, Map<String, String>) -> Unit,
    onCopyCommunity: (CommunityFlowItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val template = request.template
    val placeholderValues = remember(template?.templateId) {
        mutableStateMapOf<String, String>().apply {
            template?.placeholders?.forEach { key ->
                put(key, defaultExplorePlaceholderValue(key))
            }
        }
    }

    val previewAst = remember(request, placeholderValues.toMap()) {
        template?.buildAst(placeholderValues.toMap()) ?: request.ast
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Accent Header Banner
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = request.accentColor,
            ) {
                val contentInk = adaptiveForeground(request.accentColor)
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = request.categoryLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = contentInk.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = request.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = contentInk,
                    )
                    Text(
                        text = request.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentInk.copy(alpha = 0.9f),
                    )
                }
            }

            // Required Privilege Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.preflight_permissions),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                ExplorePrivilegeBadge(privilege = request.privilege)
            }

            HorizontalDivider(color = hairlineColor)

            // When Triggers
            PreviewSectionColumn(
                sectionTitle = stringResource(R.string.section_when_or),
                accentColor = ScopeStepBlue,
                hairlineColor = hairlineColor,
                items = previewAst.triggers.map { trg ->
                    resolveBlockTitleAndParams(
                        blockKey = trg.blockTypeKey,
                        params = trg.parameters,
                        connectorBlocksByKey = connectorBlocksByKey,
                    )
                },
            )

            // Only If Constraints (if present)
            if (previewAst.constraints.isNotEmpty()) {
                PreviewSectionColumn(
                    sectionTitle = stringResource(R.string.section_only_if),
                    accentColor = WireFalseAmber,
                    hairlineColor = hairlineColor,
                    items = previewAst.constraints.map { cnd ->
                        val (title, paramsText) = resolveBlockTitleAndParams(
                            blockKey = cnd.blockTypeKey,
                            params = cnd.parameters,
                            connectorBlocksByKey = connectorBlocksByKey,
                        )
                        val prefix = if (cnd.negated) "NOT " else ""
                        "$prefix$title" to paramsText
                    },
                )
            }

            // Then Actions
            PreviewSectionColumn(
                sectionTitle = stringResource(R.string.section_then),
                accentColor = WireTrueEmerald,
                hairlineColor = hairlineColor,
                items = previewAst.executionGraph.nodes.map { node ->
                    resolveBlockTitleAndParams(
                        blockKey = node.blockTypeKey,
                        params = node.parameters,
                        connectorBlocksByKey = connectorBlocksByKey,
                    )
                },
            )

            // Editable placeholders (for starter templates)
            if (template != null && template.placeholders.isNotEmpty()) {
                HorizontalDivider(color = hairlineColor)
                Text(
                    text = stringResource(R.string.preflight_placeholders),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                template.placeholders.forEach { key ->
                    val current = placeholderValues[key].orEmpty()
                    OutlinedTextField(
                        value = current,
                        onValueChange = { placeholderValues[key] = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = {
                            Text(
                                text = BidiTextIsolator.isolateLtr(key),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val copyInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    when {
                        request.template != null -> onCopyTemplate(request.template, placeholderValues.toMap())
                        request.communityFlow != null -> onCopyCommunity(request.communityFlow)
                    }
                },
                interactionSource = copyInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .emilPressable(copyInteraction),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Plus,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.copy_to_my_tasks),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PreviewSectionColumn(
    sectionTitle: String,
    accentColor: Color,
    hairlineColor: Color,
    items: List<Pair<String, String>>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        items.forEach { (blockTitle, paramsSummary) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = BidiTextIsolator.isolateTechnicalTokens(blockTitle),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (paramsSummary.isNotEmpty()) {
                        Text(
                            text = BidiTextIsolator.isolateTechnicalTokens(paramsSummary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExplorePrivilegeBadge(privilege: PrivilegeLevel) {
    val (labelRes, accentColor) = when (privilege) {
        PrivilegeLevel.STANDARD_SANDBOX -> R.string.privilege_stock to ScopeRuleGreen
        PrivilegeLevel.ACCESSIBILITY_SERVICE -> R.string.privilege_accessibility to WireFalseAmber
        PrivilegeLevel.WRITE_SECURE_SETTINGS -> R.string.privilege_secure_settings to ScopeGlobalPurple
        PrivilegeLevel.SHIZUKU_ADB_SHELL -> R.string.privilege_shizuku to WireLoopViolet
        PrivilegeLevel.SUPERUSER_ROOT -> R.string.privilege_root to WireErrorCoral
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = AppIcons.Shield,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = accentColor,
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accentColor,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UploadCommunityFlowDialog(
    userRules: List<AutomationRuleAST>,
    hairlineColor: Color,
    onPublish: (AutomationRuleAST, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRuleId by rememberSaveable(userRules) {
        mutableStateOf(userRules.firstOrNull()?.ruleId)
    }
    var authorHandle by rememberSaveable { mutableStateOf("@automator") }
    val categories = remember { listOf("Popular", "Productivity", "Smart Home", "Social", "Battery") }
    var selectedCategory by rememberSaveable { mutableStateOf("Productivity") }

    val selectedRule = userRules.firstOrNull { it.ruleId == selectedRuleId }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, hairlineColor),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.upload_flow_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = null,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.upload_flow_select_rule),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (userRules.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, hairlineColor),
                    ) {
                        Text(
                            text = stringResource(R.string.empty_rules_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        userRules.take(8).forEach { rule ->
                            val isSelected = rule.ruleId == selectedRuleId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedRuleId = rule.ruleId },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else hairlineColor,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = BidiTextIsolator.isolateTechnicalTokens(rule.metadata.title),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = AppIcons.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = authorHandle,
                    onValueChange = { authorHandle = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.upload_flow_author_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { cat ->
                        FilterPillChip(
                            label = cat,
                            selected = selectedCategory == cat,
                            hairlineColor = hairlineColor,
                            onClick = { selectedCategory = cat },
                        )
                    }
                }

                val publishInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        if (selectedRule != null) {
                            val cleanAuthor = authorHandle.trim().ifBlank { "@automator" }
                            onPublish(selectedRule, cleanAuthor, selectedCategory)
                        }
                    },
                    enabled = selectedRule != null,
                    interactionSource = publishInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(publishInteraction, enabled = selectedRule != null),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.upload_flow_publish),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun resolveBlockTitleAndParams(
    blockKey: String,
    params: Map<String, String>,
    connectorBlocksByKey: Map<String, BlockDefinition>,
): Pair<String, String> {
    val def = BlockRegistry.getByKey(blockKey) ?: connectorBlocksByKey[blockKey]
    val title = def?.titleEn ?: blockKey
    val paramsSummary = params.entries
        .filter { (_, value) -> value.isNotBlank() }
        .joinToString(" · ") { (k, v) -> "$k: $v" }
    return title to paramsSummary
}

private fun adaptiveForeground(background: Color): Color =
    if (background.luminance() > 0.42f) Color(0xFF0B111A) else Color.White

private fun TemplateFilter.toTemplateCategoryOrNull(): TemplateCategory? = when (this) {
    TemplateFilter.BATTERY_CHARGING -> TemplateCategory.BATTERY_CHARGING
    TemplateFilter.DRIVING_COMMUTE -> TemplateCategory.DRIVING_COMMUTE
    TemplateFilter.WORK_FOCUS -> TemplateCategory.WORK_FOCUS
    TemplateFilter.SLEEP_NIGHT -> TemplateCategory.SLEEP_NIGHT
    TemplateFilter.SMART_HOME_WEBHOOKS -> TemplateCategory.SMART_HOME_WEBHOOKS
    TemplateFilter.FILE_HYGIENE -> TemplateCategory.FILE_HYGIENE
    TemplateFilter.NOTIFICATION_AI -> TemplateCategory.NOTIFICATION_AI
    else -> null
}

private fun TemplateCategory.toTemplateFilter(): TemplateFilter = when (this) {
    TemplateCategory.BATTERY_CHARGING -> TemplateFilter.BATTERY_CHARGING
    TemplateCategory.DRIVING_COMMUTE -> TemplateFilter.DRIVING_COMMUTE
    TemplateCategory.WORK_FOCUS -> TemplateFilter.WORK_FOCUS
    TemplateCategory.SLEEP_NIGHT -> TemplateFilter.SLEEP_NIGHT
    TemplateCategory.SMART_HOME_WEBHOOKS -> TemplateFilter.SMART_HOME_WEBHOOKS
    TemplateCategory.FILE_HYGIENE -> TemplateFilter.FILE_HYGIENE
    TemplateCategory.NOTIFICATION_AI -> TemplateFilter.NOTIFICATION_AI
}

private fun formatTemplateCategoryLabel(category: TemplateCategory): String = when (category) {
    TemplateCategory.BATTERY_CHARGING -> "Battery & Charging"
    TemplateCategory.DRIVING_COMMUTE -> "Driving & Commute"
    TemplateCategory.WORK_FOCUS -> "Work & Focus"
    TemplateCategory.SLEEP_NIGHT -> "Sleep & Night"
    TemplateCategory.SMART_HOME_WEBHOOKS -> "Smart Home & Webhooks"
    TemplateCategory.FILE_HYGIENE -> "File Hygiene"
    TemplateCategory.NOTIFICATION_AI -> "Notification AI"
}

private fun categoryAccentColor(category: TemplateCategory): Color = when (category) {
    TemplateCategory.BATTERY_CHARGING -> Color(0xFF059669)
    TemplateCategory.DRIVING_COMMUTE -> Color(0xFF2563EB)
    TemplateCategory.WORK_FOCUS -> Color(0xFF4F46E5)
    TemplateCategory.SLEEP_NIGHT -> Color(0xFF5B21B6)
    TemplateCategory.SMART_HOME_WEBHOOKS -> Color(0xFF0E7490)
    TemplateCategory.FILE_HYGIENE -> Color(0xFFB45309)
    TemplateCategory.NOTIFICATION_AI -> Color(0xFFBE185D)
}

private fun categoryIcon(category: TemplateCategory): ImageVector = when (category) {
    TemplateCategory.BATTERY_CHARGING -> AppIcons.Shield
    TemplateCategory.DRIVING_COMMUTE -> AppIcons.Explore
    TemplateCategory.WORK_FOCUS -> AppIcons.CenterFocus
    TemplateCategory.SLEEP_NIGHT -> AppIcons.Restore
    TemplateCategory.SMART_HOME_WEBHOOKS -> AppIcons.Globe
    TemplateCategory.FILE_HYGIENE -> AppIcons.Backup
    TemplateCategory.NOTIFICATION_AI -> AppIcons.Sparkles
}

private val CuratedPopularTemplateIds = setOf(
    "bat_charge_80_alert",
    "bat_low_20_saver",
    "drv_car_bt_launch",
    "wrk_office_wifi_silent",
    "wrk_pomodoro_focus",
    "slp_bedtime_winddown",
    "sh_arrive_home_scene",
    "nai_whatsapp_digest",
    "nai_sms_otp_copy",
    "fil_screenshot_cloud_sync",
)

private val CuratedTrendingTemplateIds = setOf(
    "nai_whatsapp_digest",
    "nai_slack_reply_draft",
    "nai_sms_otp_copy",
    "nai_sentiment_triage",
    "sh_webhook_ha_lights",
    "sh_n8n_button_trigger",
    "drv_whatsapp_tts",
    "slp_alarm_morning_brief",
    "fil_receipt_ocr_csv",
    "wrk_slack_vip_ping",
)

private val BaseTemplateStarCounts = mapOf(
    "nai_whatsapp_digest" to 428,
    "bat_charge_80_alert" to 391,
    "drv_car_bt_launch" to 364,
    "nai_sms_otp_copy" to 342,
    "slp_bedtime_winddown" to 319,
    "sh_arrive_home_scene" to 297,
    "wrk_office_wifi_silent" to 285,
    "sh_webhook_ha_lights" to 264,
    "bat_low_20_saver" to 251,
    "wrk_pomodoro_focus" to 238,
    "fil_screenshot_cloud_sync" to 214,
    "drv_whatsapp_tts" to 206,
    "nai_slack_reply_draft" to 194,
    "sh_n8n_button_trigger" to 187,
    "slp_alarm_morning_brief" to 179,
    "fil_receipt_ocr_csv" to 165,
    "nai_sentiment_triage" to 153,
    "wrk_slack_vip_ping" to 146,
)

private fun effectiveTemplateStarCount(
    templateId: String,
    starredTemplateIds: Set<String>,
): Int {
    val base = BaseTemplateStarCounts[templateId]
        ?: (42 + (templateId.hashCode().let { if (it < 0) -it else it } % 95))
    return base + if (templateId in starredTemplateIds) 1 else 0
}

private fun defaultExplorePlaceholderValue(key: String): String = when (key) {
    "emergencyPhone" -> "+15550100"
    "carBtName" -> "Car Audio"
    "replyText" -> "Driving right now, I will call you back soon."
    "partnerPhone" -> "+15550199"
    "officeSsid" -> "Corp-WiFi"
    "checkinUrl" -> "https://example.com/checkin"
    "vaultPath" -> "WorkVault"
    "vipNumber" -> "+15550111"
    "webhookPath" -> "/hooks/alert"
    "haEntity" -> "light.living_room"
    "mqttTopic" -> "home/presence/away"
    "sceneUrl" -> "https://home.local/api/goodnight"
    "doorbellEntity" -> "binary_sensor.front_door"
    "n8nWebhookUrl" -> "https://n8n.local/webhook/run"
    "serverHost" -> "nas.local"
    "sftpHost" -> "nas.local"
    "notesDir" -> "/sdcard/Documents/Notes"
    "targetLang" -> "English"
    "logWebhookUrl" -> "https://logs.example.com/ingest"
    else -> ""
}

private val SeededCommunityFlows: List<CommunityFlowItem> = listOf(
    CommunityFlowItem(
        flowId = "comm_seed_spotify_commute",
        authorName = "@mira_dev",
        title = "Car BT Auto-Launch Spotify + Waze",
        description = "Connects to car audio, boosts media volume, and launches Spotify Liked Songs + navigation.",
        categoryTag = "Popular",
        starCount = 312,
        isTrending = true,
        isPopular = true,
        accentHex = 0xFF1DB954,
        ast = AutomationRuleAST(
            ruleId = "comm_seed_spotify_commute",
            metadata = RuleMetadata(
                title = "Car BT Auto-Launch Spotify + Waze",
                description = "Connects to car audio and starts music + navigation.",
                folderTag = "Commute",
            ),
            triggers = listOf(
                TriggerSpec(
                    id = "t_bt",
                    blockTypeKey = "trg_bt_connected",
                    parameters = mapOf("device" to "Car Audio"),
                ),
            ),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("a_vol"),
                nodes = listOf(
                    DagNode(
                        id = "a_vol",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_volume_media",
                        parameters = mapOf(
                            AstParameterKeys.SETTING_KEY to "volume_music",
                            AstParameterKeys.SETTING_VALUE to "85",
                        ),
                        restoreOnDeactivate = true,
                        position = CanvasPosition(340f, 140f),
                    ),
                    DagNode(
                        id = "a_spot",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_spotify_play_liked",
                        parameters = mapOf(AstParameterKeys.PACKAGE_NAME to "com.spotify.music"),
                        position = CanvasPosition(580f, 140f),
                    ),
                ),
                edges = listOf(DagEdge("a_vol", "a_spot")),
            ),
        ),
    ),
    CommunityFlowItem(
        flowId = "comm_seed_github_discord",
        authorName = "@kai_ops",
        title = "GitHub Release → Discord & Notification",
        description = "Forwards release webhook alerts into a Discord channel embed and posts a heads-up alert.",
        categoryTag = "Productivity",
        starCount = 248,
        isTrending = true,
        isPopular = true,
        accentHex = 0xFF5865F2,
        ast = AutomationRuleAST(
            ruleId = "comm_seed_github_discord",
            metadata = RuleMetadata(
                title = "GitHub Release → Discord & Notification",
                description = "Forwards GitHub release hooks to Discord and phone alert.",
                folderTag = "Developer",
            ),
            triggers = listOf(
                TriggerSpec(
                    id = "t_gh",
                    blockTypeKey = "trg_github_release_pr",
                    parameters = mapOf(
                        AstParameterKeys.PACKAGE_NAME to "com.github.android",
                        "eventType" to "release",
                    ),
                ),
            ),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("a_dc"),
                nodes = listOf(
                    DagNode(
                        id = "a_dc",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_discord_webhook_embed",
                        parameters = mapOf(
                            AstParameterKeys.PACKAGE_NAME to "com.discord",
                            "title" to "New GitHub Release",
                        ),
                        position = CanvasPosition(340f, 140f),
                    ),
                    DagNode(
                        id = "a_notif",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_notification_show",
                        parameters = mapOf("title" to "Release shipped!"),
                        position = CanvasPosition(580f, 140f),
                    ),
                ),
                edges = listOf(DagEdge("a_dc", "a_notif")),
            ),
        ),
    ),
    CommunityFlowItem(
        flowId = "comm_seed_ha_night_guard",
        authorName = "@lena_home",
        title = "Late Night Charging → Lights Off",
        description = "When plugged in after 23:00, turns off living room lights via Home Assistant and enables DND.",
        categoryTag = "Smart Home",
        starCount = 219,
        isTrending = true,
        isPopular = false,
        accentHex = 0xFF0E7490,
        ast = AutomationRuleAST(
            ruleId = "comm_seed_ha_night_guard",
            metadata = RuleMetadata(
                title = "Late Night Charging → Lights Off",
                description = "Triggers Home Assistant service and DND when charging late.",
                folderTag = "Smart Home",
            ),
            triggers = listOf(
                TriggerSpec(
                    id = "t_chg",
                    blockTypeKey = "trg_charging_state",
                    parameters = mapOf("state" to "plugged"),
                ),
            ),
            constraints = listOf(
                ConstraintSpec(
                    id = "c_win",
                    blockTypeKey = "cnd_time_window",
                    parameters = mapOf("start" to "23:00", "end" to "06:00"),
                ),
            ),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("a_ha"),
                nodes = listOf(
                    DagNode(
                        id = "a_ha",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_ha_call_service",
                        parameters = mapOf("domain" to "light", "service" to "turn_off"),
                        position = CanvasPosition(340f, 140f),
                    ),
                    DagNode(
                        id = "a_dnd",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_dnd_mode",
                        parameters = mapOf(
                            AstParameterKeys.SETTING_KEY to "dnd_mode",
                            AstParameterKeys.SETTING_VALUE to "alarms",
                        ),
                        restoreOnDeactivate = true,
                        position = CanvasPosition(580f, 140f),
                    ),
                ),
                edges = listOf(DagEdge("a_ha", "a_dnd")),
            ),
        ),
    ),
    CommunityFlowItem(
        flowId = "comm_seed_insta_focus_mute",
        authorName = "@samir_ux",
        title = "Deep Focus: Mute Instagram + Slack Away",
        description = "Silences Instagram notifications and updates Slack status while your Pomodoro tile is active.",
        categoryTag = "Social",
        starCount = 176,
        isTrending = false,
        isPopular = true,
        accentHex = 0xFFE1306C,
        ast = AutomationRuleAST(
            ruleId = "comm_seed_insta_focus_mute",
            metadata = RuleMetadata(
                title = "Deep Focus: Mute Instagram + Slack Away",
                description = "Mutes Instagram and updates Slack status on Quick Tile tap.",
                folderTag = "Focus",
            ),
            triggers = listOf(
                TriggerSpec(id = "t_tile", blockTypeKey = "trg_quick_tile"),
            ),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("a_ig"),
                nodes = listOf(
                    DagNode(
                        id = "a_ig",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_instagram_mute_focus",
                        parameters = mapOf(AstParameterKeys.PACKAGE_NAME to "com.instagram.android"),
                        restoreOnDeactivate = true,
                        position = CanvasPosition(340f, 140f),
                    ),
                    DagNode(
                        id = "a_slk",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_slack_set_status",
                        parameters = mapOf(
                            AstParameterKeys.PACKAGE_NAME to "com.Slack",
                            "status" to "away",
                            "statusText" to "In Focus",
                        ),
                        restoreOnDeactivate = true,
                        position = CanvasPosition(580f, 140f),
                    ),
                ),
                edges = listOf(DagEdge("a_ig", "a_slk")),
            ),
        ),
    ),
)
