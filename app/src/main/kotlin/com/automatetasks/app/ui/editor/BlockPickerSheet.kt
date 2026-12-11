package com.automatetasks.app.ui.editor

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.plugin.DiscoveredPlugin
import com.automatetasks.app.runtime.plugin.LegacyPluginKind
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockPickerSheet(
    targetKindFilter: NodeKind?,
    discoveredPlugins: List<DiscoveredPlugin>,
    onSelectBlock: (BlockDefinition) -> Unit,
    onDismiss: () -> Unit,
    extraBlockDefinitions: List<BlockDefinition> = emptyList(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<BlockCategory?>(null) }

    val pluginBlocks = remember(discoveredPlugins, extraBlockDefinitions) {
        val discovered = discoveredPlugins.map { it.toBlockDefinition() }
        val extraKeys = extraBlockDefinitions.mapTo(HashSet()) { it.key }
        extraBlockDefinitions + discovered.filterNot { it.key in extraKeys }
    }

    val filteredBlocks = remember(searchQuery, selectedCategory, targetKindFilter, pluginBlocks) {
        val registryMatches = BlockRegistry.search(
            query = searchQuery,
            category = selectedCategory,
            kindFilter = targetKindFilter,
        )
        val q = searchQuery.trim().lowercase()
        val pluginMatches = if (selectedCategory == null || selectedCategory == BlockCategory.PLUGINS) {
            pluginBlocks.filter { block ->
                val matchesKind = targetKindFilter == null || block.defaultKind == targetKindFilter || when (targetKindFilter) {
                    NodeKind.TRIGGER -> block.isTrigger
                    NodeKind.CONDITION -> block.isCondition
                    NodeKind.ACTION -> block.isAction
                    else -> false
                }
                val matchesQuery = q.isEmpty() ||
                    block.key.lowercase().contains(q) ||
                    block.titleEn.lowercase().contains(q) ||
                    block.descriptionEn.lowercase().contains(q)
                matchesKind && matchesQuery
            }
        } else {
            emptyList()
        }
        pluginMatches + registryMatches
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Sheet Title + Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.block_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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

            // Instant Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_blocks_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        val clearInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = { searchQuery = "" },
                            interactionSource = clearInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .emilPressable(clearInteraction),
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
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )

            // Horizontal BlockCategory Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "cat_all") {
                    val allInteraction = remember { MutableInteractionSource() }
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        interactionSource = allInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .emilPressable(allInteraction),
                        label = {
                            Text(
                                text = stringResource(R.string.all_categories),
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                    )
                }
                items(items = BlockCategory.entries, key = { it.name }) { category ->
                    val chipInteraction = remember { MutableInteractionSource() }
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = if (selectedCategory == category) null else category
                        },
                        interactionSource = chipInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .emilPressable(chipInteraction),
                        label = {
                            Text(
                                text = formatCategoryName(category),
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                    )
                }
            }

            // Results List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = filteredBlocks, key = { it.key }) { block ->
                    BlockPickerRow(
                        block = block,
                        onClick = { onSelectBlock(block) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockPickerRow(
    block: BlockDefinition,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource)
            .clip(shape)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = block.titleEn,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (block.supportsRestore) {
                    Icon(
                        imageVector = AppIcons.Restore,
                        contentDescription = null,
                        tint = WireTrueEmerald,
                        modifier = Modifier.size(15.dp),
                    )
                }
                PrivilegeBadge(privilege = block.requiredPrivilege)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = BidiTextIsolator.isolateTechnicalTokens(block.descriptionEn),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.size(2.dp))
                PowerBadge(tier = block.powerTier)
            }
        }
    }
}

@Composable
private fun PrivilegeBadge(privilege: PrivilegeLevel) {
    val (labelRes, tint) = when (privilege) {
        PrivilegeLevel.STANDARD_SANDBOX -> R.string.privilege_stock to WireTrueEmerald
        PrivilegeLevel.ACCESSIBILITY_SERVICE -> R.string.privilege_accessibility to WireFalseAmber
        PrivilegeLevel.WRITE_SECURE_SETTINGS -> R.string.privilege_secure_settings to MaterialTheme.colorScheme.primary
        PrivilegeLevel.SHIZUKU_ADB_SHELL -> R.string.privilege_shizuku to ScopeGlobalPurple
        PrivilegeLevel.SUPERUSER_ROOT -> R.string.privilege_root to MaterialTheme.colorScheme.error
    }
    NonShrinkingBadge(text = stringResource(labelRes), tint = tint)
}

@Composable
private fun PowerBadge(tier: PowerTier) {
    val (labelRes, tint) = when (tier) {
        PowerTier.TIER_1_ZERO -> R.string.power_tier_1 to WireTrueEmerald
        PowerTier.TIER_2_LOW -> R.string.power_tier_2 to WireFalseAmber
        PowerTier.TIER_3_HIGH -> R.string.power_tier_3 to MaterialTheme.colorScheme.error
    }
    NonShrinkingBadge(text = stringResource(labelRes), tint = tint, tabular = true)
}

@Composable
private fun NonShrinkingBadge(
    text: String,
    tint: Color,
    tabular: Boolean = false,
) {
    val style = if (tabular) {
        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium).withTabularNums()
    } else {
        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        modifier = Modifier.border(
            width = 1.dp,
            color = tint.copy(alpha = HairlineAlpha),
            shape = RoundedCornerShape(999.dp),
        ),
    ) {
        Text(
            text = text,
            style = style,
            color = tint,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun DiscoveredPlugin.toBlockDefinition(): BlockDefinition = when (kind) {
    LegacyPluginKind.ACTION_SETTING -> BlockDefinition(
        key = "plg_legacy_action:$packageName/$activityClassName",
        category = BlockCategory.PLUGINS,
        defaultKind = NodeKind.PLUGIN,
        titleEn = label,
        descriptionEn = BidiTextIsolator.isolateLtr(packageName),
        isAction = true,
        defaultParameters = mapOf(
            AstParameterKeys.PACKAGE_NAME to packageName,
            "activityClassName" to activityClassName,
        ),
    )
    LegacyPluginKind.CONDITION -> BlockDefinition(
        key = "plg_legacy_cond:$packageName/$activityClassName",
        category = BlockCategory.PLUGINS,
        defaultKind = NodeKind.PLUGIN,
        titleEn = label,
        descriptionEn = BidiTextIsolator.isolateLtr(packageName),
        isCondition = true,
        defaultParameters = mapOf(
            AstParameterKeys.PACKAGE_NAME to packageName,
            "activityClassName" to activityClassName,
        ),
    )
    LegacyPluginKind.TASKER_EVENT -> BlockDefinition(
        key = "plg_legacy_event:$packageName/$activityClassName",
        category = BlockCategory.PLUGINS,
        defaultKind = NodeKind.PLUGIN,
        titleEn = label,
        descriptionEn = BidiTextIsolator.isolateLtr(packageName),
        isTrigger = true,
        defaultParameters = mapOf(
            AstParameterKeys.PACKAGE_NAME to packageName,
            "activityClassName" to activityClassName,
        ),
    )
}

private fun formatCategoryName(category: BlockCategory): String = when (category) {
    BlockCategory.TIME_CALENDAR -> "Time & Calendar"
    BlockCategory.LOCATION_PROXIMITY -> "Location"
    BlockCategory.CONNECTIVITY -> "Connectivity"
    BlockCategory.DEVICE_SENSORS -> "Sensors & Power"
    BlockCategory.APPS_UI -> "Apps & UI"
    BlockCategory.CALLS_MESSAGING -> "Calls & SMS"
    BlockCategory.WEBHOOKS_MANUAL -> "Webhooks & Manual"
    BlockCategory.FLOW_CONTROL -> "Flow Control"
    BlockCategory.SYSTEM_SETTINGS -> "System Settings"
    BlockCategory.NOTIFICATIONS_DIALOGS -> "Notifications"
    BlockCategory.FILES_CLOUD -> "Files & Cloud"
    BlockCategory.MEDIA_CAMERA -> "Media & Camera"
    BlockCategory.WEB_JSON_SHELL -> "Web, JSON & Shell"
    BlockCategory.AI_STEPS -> "AI Steps"
    BlockCategory.PLUGINS -> "Plugins"
}
