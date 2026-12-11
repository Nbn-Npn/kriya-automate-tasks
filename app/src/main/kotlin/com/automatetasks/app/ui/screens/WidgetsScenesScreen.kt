package com.automatetasks.app.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.SceneElementSpec
import com.automatetasks.app.core.model.SceneLayoutType
import com.automatetasks.app.core.model.SimpleSceneSpec
import com.automatetasks.app.core.model.WidgetSize
import com.automatetasks.app.core.model.WidgetStyle
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.withTabularNums
import java.util.UUID

private enum class WidgetsScenesTab {
    HOME_WIDGETS,
    SIMPLE_SCENES,
}

private val AccentPaletteHex = listOf(
    0xFF2563EB,
    0xFF059669,
    0xFF7C3AED,
    0xFFD97706,
    0xFFDC2626,
    0xFF0891B2,
    0xFFDB2777,
    0xFF475569,
)

private val WidgetIconChoices = listOf(
    "bolt" to "Flash",
    "play" to "Play",
    "moon" to "Night",
    "wifi" to "Net",
    "bell" to "Alert",
    "shield" to "Guard",
    "sun" to "Day",
    "battery" to "Power",
    "sparkles" to "AI",
    "sliders" to "Tune",
)

private fun iconForKey(iconKey: String): ImageVector = when (iconKey) {
    "play" -> AppIcons.Play
    "moon" -> AppIcons.Palette
    "wifi" -> AppIcons.Globe
    "bell" -> AppIcons.Info
    "shield" -> AppIcons.Shield
    "sun" -> AppIcons.Sparkles
    "battery" -> AppIcons.Backup
    "sliders" -> AppIcons.Settings
    "sparkles" -> AppIcons.Sparkles
    else -> AppIcons.Play
}

@Composable
fun WidgetsScenesScreen(
    rules: List<AutomationRuleAST>,
    widgets: List<HomeWidgetSpec>,
    scenes: List<SimpleSceneSpec>,
    onSaveWidget: (HomeWidgetSpec) -> Unit,
    onDeleteWidget: (String) -> Unit,
    onPinWidgetToHome: (HomeWidgetSpec) -> Unit,
    onSaveScene: (SimpleSceneSpec) -> Unit,
    onDeleteScene: (String) -> Unit,
    onRunLinkedRule: (String) -> Unit,
    modifier: Modifier = Modifier,
    onShareWidget: (HomeWidgetSpec) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    var activeTab by rememberSaveable { mutableStateOf(WidgetsScenesTab.HOME_WIDGETS) }
    var isWidgetDesignerOpen by rememberSaveable { mutableStateOf(false) }
    var editingWidgetSpec by remember { mutableStateOf<HomeWidgetSpec?>(null) }
    var showCreateSceneDialog by rememberSaveable { mutableStateOf(false) }

    val rulesById = remember(rules) { rules.associateBy { it.ruleId } }

    Column(modifier = modifier.fillMaxSize()) {
        // Header + instant peer sub-tabs (zero sliding!)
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
                    text = stringResource(R.string.widgets_title),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                val countText = if (activeTab == WidgetsScenesTab.HOME_WIDGETS) {
                    "${widgets.size}"
                } else {
                    "${scenes.size}"
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, hairlineColor),
                ) {
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelMedium.withTabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            InstantPeerSegmentedTabs(
                activeTab = activeTab,
                hairlineColor = hairlineColor,
                onSelectTab = { tab ->
                    if (activeTab != tab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeTab = tab
                    }
                },
            )
        }

        HorizontalDivider(color = hairlineColor)

        when (activeTab) {
            WidgetsScenesTab.HOME_WIDGETS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "create_widget_cta") {
                        val createInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                editingWidgetSpec = null
                                isWidgetDesignerOpen = true
                            },
                            interactionSource = createInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(createInteraction),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Plus,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.create_widget),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (widgets.isEmpty()) {
                        item(key = "empty_widgets") {
                            EmptyWidgetsScenesCard(
                                icon = AppIcons.Widgets,
                                message = stringResource(R.string.empty_widgets_hint),
                                hairlineColor = hairlineColor,
                            )
                        }
                    } else {
                        items(items = widgets, key = { it.widgetId }) { widget ->
                            val linkedRule = rulesById[widget.linkedRuleId]
                            val linkedRuleTitle = linkedRule?.metadata?.title
                            HomeWidgetPreviewCard(
                                widget = widget,
                                linkedRuleTitle = linkedRuleTitle,
                                isRuleEnabled = linkedRule?.metadata?.isEnabled ?: true,
                                hairlineColor = hairlineColor,
                                onTestRun = {
                                    if (widget.linkedRuleId.isNotBlank()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRunLinkedRule(widget.linkedRuleId)
                                    }
                                },
                                onEdit = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    editingWidgetSpec = widget
                                    isWidgetDesignerOpen = true
                                },
                                onShare = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onShareWidget(widget)
                                },
                                onPinToHome = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPinWidgetToHome(widget)
                                },
                            )
                        }
                    }
                }
            }

            WidgetsScenesTab.SIMPLE_SCENES -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "create_scene_cta") {
                        val createInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCreateSceneDialog = true
                            },
                            interactionSource = createInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(createInteraction),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Plus,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.create_scene),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (scenes.isEmpty()) {
                        item(key = "empty_scenes") {
                            EmptyWidgetsScenesCard(
                                icon = AppIcons.Scene,
                                message = stringResource(R.string.empty_scenes_hint),
                                hairlineColor = hairlineColor,
                            )
                        }
                    } else {
                        items(items = scenes, key = { it.sceneId }) { scene ->
                            InteractiveSceneCard(
                                scene = scene,
                                rulesById = rulesById,
                                hairlineColor = hairlineColor,
                                onTriggerElement = { ruleId ->
                                    if (ruleId.isNotBlank()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRunLinkedRule(ruleId)
                                    }
                                },
                                onDelete = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDeleteScene(scene.sceneId)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (isWidgetDesignerOpen) {
        WidgetDesignerDialog(
            initialWidget = editingWidgetSpec,
            rules = rules,
            hairlineColor = hairlineColor,
            onDismiss = {
                isWidgetDesignerOpen = false
                editingWidgetSpec = null
            },
            onSave = { savedWidget ->
                onSaveWidget(savedWidget)
                isWidgetDesignerOpen = false
                editingWidgetSpec = null
            },
            onSaveAndPin = { savedWidget ->
                onSaveWidget(savedWidget)
                onPinWidgetToHome(savedWidget)
                isWidgetDesignerOpen = false
                editingWidgetSpec = null
            },
            onDelete = editingWidgetSpec?.let { existing ->
                {
                    onDeleteWidget(existing.widgetId)
                    isWidgetDesignerOpen = false
                    editingWidgetSpec = null
                }
            },
        )
    }

    if (showCreateSceneDialog) {
        CreateSceneDialog(
            rules = rules,
            hairlineColor = hairlineColor,
            onDismiss = { showCreateSceneDialog = false },
            onSave = { newScene ->
                onSaveScene(newScene)
                showCreateSceneDialog = false
            },
        )
    }
}

@Composable
private fun InstantPeerSegmentedTabs(
    activeTab: WidgetsScenesTab,
    hairlineColor: Color,
    onSelectTab: (WidgetsScenesTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PeerTabButton(
                label = stringResource(R.string.widgets_tab_home_widgets),
                icon = AppIcons.Widgets,
                selected = activeTab == WidgetsScenesTab.HOME_WIDGETS,
                onClick = { onSelectTab(WidgetsScenesTab.HOME_WIDGETS) },
                modifier = Modifier.weight(1f),
            )
            PeerTabButton(
                label = stringResource(R.string.widgets_tab_scenes),
                icon = AppIcons.Scene,
                selected = activeTab == WidgetsScenesTab.SIMPLE_SCENES,
                onClick = { onSelectTab(WidgetsScenesTab.SIMPLE_SCENES) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PeerTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyWidgetsScenesCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String,
    hairlineColor: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeWidgetPreviewCard(
    widget: HomeWidgetSpec,
    linkedRuleTitle: String?,
    isRuleEnabled: Boolean,
    hairlineColor: Color,
    onTestRun: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onPinToHome: () -> Unit,
) {
    val accentColor = Color(widget.accentHex)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Centered live launcher widget preview stage (tap to test)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF0F172A), Color(0xFF1E293B)),
                        ),
                    )
                    .border(1.dp, hairlineColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                LiveWidgetRenderBox(
                    widget = widget,
                    linkedRuleTitle = linkedRuleTitle,
                    isRuleEnabled = isRuleEnabled,
                    onClick = onTestRun,
                )
            }

            // Action row: Design + Pin to Home Screen + Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val editInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = onEdit,
                    interactionSource = editInteraction,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(editInteraction),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, hairlineColor),
                ) {
                    Icon(
                        imageVector = AppIcons.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.widget_edit_button),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val pinInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onPinToHome,
                    interactionSource = pinInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(pinInteraction),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = AppIcons.Widgets,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.widget_pin_home),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onShare,
                    modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Upload,
                        contentDescription = "Share widget",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveWidgetRenderBox(
    widget: HomeWidgetSpec,
    linkedRuleTitle: String?,
    isRuleEnabled: Boolean,
    onClick: () -> Unit,
) {
    val accentColor = Color(widget.accentHex)
    val effectiveAccent = if (widget.toggleMode && !isRuleEnabled) {
        lerp(accentColor, Color(0xFF334155), 0.65f)
    } else {
        accentColor
    }
    val shape = RoundedCornerShape(widget.cornerRadiusDp.coerceIn(8, 32).dp)
    val clickInteraction = remember { MutableInteractionSource() }
    val bgBrush: Brush = remember(widget.style, effectiveAccent) {
        when (widget.style) {
            WidgetStyle.SOLID -> Brush.linearGradient(listOf(effectiveAccent, effectiveAccent))
            WidgetStyle.GRADIENT -> Brush.linearGradient(
                listOf(effectiveAccent, lerp(effectiveAccent, Color(0xFF0F172A), 0.45f)),
            )
            WidgetStyle.GLASS -> {
                val tint = lerp(Color(0xE00F172A), effectiveAccent, 0.28f)
                Brush.linearGradient(listOf(tint, tint))
            }
            WidgetStyle.OUTLINE -> Brush.linearGradient(listOf(Color(0xEE0F172A), Color(0xEE0F172A)))
        }
    }
    val borderStroke: BorderStroke? = remember(widget.style, effectiveAccent) {
        when (widget.style) {
            WidgetStyle.GLASS -> BorderStroke(1.5.dp, lerp(Color.White.copy(alpha = 0.55f), effectiveAccent, 0.35f))
            WidgetStyle.OUTLINE -> BorderStroke(2.dp, effectiveAccent)
            WidgetStyle.SOLID, WidgetStyle.GRADIENT -> null
        }
    }
    val badgeBg = if (widget.style == WidgetStyle.SOLID || widget.style == WidgetStyle.GRADIENT) {
        Color.White.copy(alpha = 0.22f)
    } else {
        effectiveAccent.copy(alpha = 0.28f)
    }
    val subtitleText = widget.subtitle.trim()
    val badgeText = when {
        widget.toggleMode && isRuleEnabled -> "ON"
        widget.toggleMode && !isRuleEnabled -> "OFF"
        else -> ""
    }
    val iconVector = iconForKey(widget.iconKey)

    val sizeModifier = when (widget.size) {
        WidgetSize.COMPACT_1X1 -> Modifier.widthIn(min = 104.dp, max = 124.dp)
        WidgetSize.PILL_2X1 -> Modifier.fillMaxWidth(0.76f)
        WidgetSize.CARD_2X2 -> Modifier
            .fillMaxWidth(0.62f)
            .heightIn(min = 124.dp)
        WidgetSize.CARD_4X1 -> Modifier.fillMaxWidth()
    }

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = borderStroke,
        modifier = sizeModifier
            .clip(shape)
            .background(bgBrush, shape)
            .emilPressable(clickInteraction)
            .clickable(
                interactionSource = clickInteraction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        when (widget.size) {
            WidgetSize.COMPACT_1X1, WidgetSize.CARD_2X2 -> {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (widget.size == WidgetSize.CARD_2X2) 38.dp else 32.dp)
                                .clip(CircleShape)
                                .background(badgeBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (widget.size == WidgetSize.CARD_2X2) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(badgeBg)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(
                        text = widget.title.ifBlank { "Kriya Action" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = if (widget.size == WidgetSize.CARD_2X2) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (widget.size == WidgetSize.CARD_2X2 && subtitleText.isNotEmpty()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            WidgetSize.PILL_2X1, WidgetSize.CARD_4X1 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = widget.title.ifBlank { "Kriya Action" },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitleText.isNotEmpty()) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.84f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (badgeText.isNotEmpty()) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeBg)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveSceneCard(
    scene: SimpleSceneSpec,
    rulesById: Map<String, AutomationRuleAST>,
    hairlineColor: Color,
    onTriggerElement: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val accentColor = Color(scene.accentHex)
    var promptInput by rememberSaveable(scene.sceneId) { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scene.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${sceneLayoutLabel(scene.layoutType)} · ${scene.elements.size}",
                            style = MaterialTheme.typography.labelSmall.withTabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Trash,
                        contentDescription = stringResource(R.string.delete_short),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Live interactive mini-scene rendering by layoutType
            when (scene.layoutType) {
                SceneLayoutType.QUICK_CONTROL_CARD -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        scene.elements.forEach { element ->
                            SceneActionPillButton(
                                element = element,
                                linkedRuleTitle = rulesById[element.linkedRuleId]?.metadata?.title,
                                accentColor = accentColor,
                                onClick = { onTriggerElement(element.linkedRuleId) },
                            )
                        }
                    }
                }

                SceneLayoutType.FLOATING_BAR -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            scene.elements.forEach { element ->
                                SceneFloatingChip(
                                    element = element,
                                    accentColor = accentColor,
                                    onClick = { onTriggerElement(element.linkedRuleId) },
                                )
                            }
                        }
                    }
                }

                SceneLayoutType.STATUS_BANNER -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accentColor),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = scene.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    scene.elements.forEach { element ->
                                        SceneFloatingChip(
                                            element = element,
                                            accentColor = accentColor,
                                            onClick = { onTriggerElement(element.linkedRuleId) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SceneLayoutType.INPUT_PROMPT -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = promptInput,
                            onValueChange = { promptInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            placeholder = {
                                Text(
                                    text = scene.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            scene.elements.forEach { element ->
                                SceneActionPillButton(
                                    element = element,
                                    linkedRuleTitle = rulesById[element.linkedRuleId]?.metadata?.title,
                                    accentColor = accentColor,
                                    onClick = { onTriggerElement(element.linkedRuleId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneActionPillButton(
    element: SceneElementSpec,
    linkedRuleTitle: String?,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val enabled = element.linkedRuleId.isNotBlank()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource, enabled = enabled)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Play,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
            Column {
                Text(
                    text = element.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!linkedRuleTitle.isNullOrBlank()) {
                    Text(
                        text = linkedRuleTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SceneFloatingChip(
    element: SceneElementSpec,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val enabled = element.linkedRuleId.isNotBlank()

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .emilPressable(interactionSource, enabled = enabled)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = AppIcons.Play,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = element.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetDesignerDialog(
    initialWidget: HomeWidgetSpec?,
    rules: List<AutomationRuleAST>,
    hairlineColor: Color,
    onDismiss: () -> Unit,
    onSave: (HomeWidgetSpec) -> Unit,
    onSaveAndPin: (HomeWidgetSpec) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember { mutableStateOf(initialWidget?.title.orEmpty()) }
    var subtitle by remember { mutableStateOf(initialWidget?.subtitle.orEmpty()) }
    var selectedRuleId by remember {
        mutableStateOf(initialWidget?.linkedRuleId ?: rules.firstOrNull()?.ruleId.orEmpty())
    }
    var selectedSize by remember { mutableStateOf(initialWidget?.size ?: WidgetSize.PILL_2X1) }
    var selectedStyle by remember { mutableStateOf(initialWidget?.style ?: WidgetStyle.GRADIENT) }
    var selectedAccent by remember {
        mutableLongStateOf(initialWidget?.accentHex ?: AccentPaletteHex.first())
    }
    var selectedIconKey by remember { mutableStateOf(initialWidget?.iconKey ?: "bolt") }
    var selectedRadiusDp by remember { mutableIntStateOf(initialWidget?.cornerRadiusDp ?: 20) }
    var toggleMode by remember { mutableStateOf(initialWidget?.toggleMode ?: false) }

    val selectedRule = rules.firstOrNull { it.ruleId == selectedRuleId }
    val draftSpec = HomeWidgetSpec(
        widgetId = initialWidget?.widgetId ?: UUID.randomUUID().toString(),
        title = title.trim().ifEmpty { selectedRule?.metadata?.title ?: "Quick Widget" },
        linkedRuleId = selectedRuleId,
        size = selectedSize,
        accentHex = selectedAccent,
        toggleMode = toggleMode,
        subtitle = subtitle.trim(),
        iconKey = selectedIconKey,
        style = selectedStyle,
        cornerRadiusDp = selectedRadiusDp,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = AppIcons.ArrowBack,
                                contentDescription = stringResource(android.R.string.cancel),
                            )
                        }
                        Text(
                            text = if (initialWidget == null) "Widget Designer" else "Edit Widget",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    TextButton(
                        onClick = { onSave(draftSpec) },
                        enabled = selectedRuleId.isNotBlank() || title.isNotBlank(),
                    ) {
                        Text(text = stringResource(R.string.save_rule))
                    }
                }
                HorizontalDivider(color = hairlineColor)

                // Fixed Live Launcher Preview Stage (stays visible while scrolling controls below)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "LIVE HOME SCREEN PREVIEW",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF0F172A), Color(0xFF1E293B)),
                                ),
                            )
                            .border(1.dp, hairlineColor, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LiveWidgetRenderBox(
                            widget = draftSpec,
                            linkedRuleTitle = selectedRule?.metadata?.title,
                            isRuleEnabled = selectedRule?.metadata?.isEnabled ?: true,
                            onClick = {},
                        )
                    }
                }
                HorizontalDivider(color = hairlineColor)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Label & Subtitle
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "IDENTITY",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(stringResource(R.string.widget_title_hint)) },
                            placeholder = {
                                Text(
                                    text = selectedRule?.metadata?.title ?: "Morning Routine",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                        OutlinedTextField(
                            value = subtitle,
                            onValueChange = { subtitle = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text("Subtitle (optional)") },
                            placeholder = {
                                Text(
                                    text = if (toggleMode) "Tap to toggle ON / OFF" else "Tap to trigger flow",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }

                    // Size grid
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "SIZE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WidgetSize.entries.forEach { size ->
                                val isSelected = size == selectedSize
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.RadioButton) { selectedSize = size },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else hairlineColor,
                                    ),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = widgetSizeShortLabel(size),
                                            style = MaterialTheme.typography.labelLarge.withTabularNums(),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Surface Style
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "STYLE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WidgetStyle.entries.forEach { styleOption ->
                                val isSelected = styleOption == selectedStyle
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.RadioButton) { selectedStyle = styleOption },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else hairlineColor,
                                    ),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 9.dp),
                                    ) {
                                        Text(
                                            text = styleOption.name.lowercase().replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Corner Radius
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "CORNER SHAPE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(12 to "Sharp", 20 to "Rounded", 28 to "Pill").forEach { (radius, label) ->
                                val isSelected = selectedRadiusDp == radius
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.RadioButton) { selectedRadiusDp = radius },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else hairlineColor,
                                    ),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Icon Picker
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ICON",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WidgetIconChoices.forEach { (key, label) ->
                                val isSelected = selectedIconKey == key
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.RadioButton) { selectedIconKey = key },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        Color(selectedAccent).copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color(selectedAccent) else hairlineColor,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = iconForKey(key),
                                            contentDescription = label,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (isSelected) Color(selectedAccent) else MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Accent Palette
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ACCENT COLOR",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AccentColorDotRow(
                            selectedAccent = selectedAccent,
                            onSelectAccent = { selectedAccent = it },
                        )
                    }

                    // Toggle Mode Switch
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, hairlineColor),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Toggle Mode (ON / OFF)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = if (toggleMode) {
                                        "Tapping switches the linked flow between active and paused."
                                    } else {
                                        "Tapping triggers and executes the linked flow immediately."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = toggleMode,
                                onCheckedChange = { toggleMode = it },
                            )
                        }
                    }

                    // Linked Flow Picker
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.widget_link_rule),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (rules.isEmpty()) {
                            Text(
                                text = stringResource(R.string.empty_rules_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                rules.forEach { rule ->
                                    val isSelected = rule.ruleId == selectedRuleId
                                    SelectableRuleRow(
                                        title = rule.metadata.title,
                                        selected = isSelected,
                                        hairlineColor = hairlineColor,
                                        onClick = {
                                            selectedRuleId = rule.ruleId
                                            if (title.isBlank()) {
                                                title = rule.metadata.title
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Sticky Action Bar
                HorizontalDivider(color = hairlineColor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Trash,
                                contentDescription = stringResource(R.string.delete_short),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onSave(draftSpec) },
                        enabled = selectedRuleId.isNotBlank() || title.isNotBlank(),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.save_rule))
                    }
                    Button(
                        onClick = { onSaveAndPin(draftSpec) },
                        enabled = selectedRuleId.isNotBlank() || title.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(selectedAccent),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = AppIcons.Widgets,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Save & Place on Home Screen",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private data class DraftSceneButton(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val linkedRuleId: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateSceneDialog(
    rules: List<AutomationRuleAST>,
    hairlineColor: Color,
    onDismiss: () -> Unit,
    onSave: (SimpleSceneSpec) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var layoutType by remember { mutableStateOf(SceneLayoutType.QUICK_CONTROL_CARD) }
    var selectedAccent by remember { mutableLongStateOf(0xFF059669) }
    val draftButtons = remember {
        mutableStateListOf(
            DraftSceneButton(
                label = rules.firstOrNull()?.metadata?.title ?: "Run Action",
                linkedRuleId = rules.firstOrNull()?.ruleId.orEmpty(),
            ),
        )
    }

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
                Text(
                    text = stringResource(R.string.create_scene),
                    style = MaterialTheme.typography.titleLarge,
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.scene_title_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )

                // Layout Type chips
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SceneLayoutType.entries.forEach { type ->
                        val selected = type == layoutType
                        Surface(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(role = Role.RadioButton) { layoutType = type },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else hairlineColor,
                            ),
                        ) {
                            Text(
                                text = sceneLayoutLabel(type),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                // Accent color picker
                AccentColorDotRow(
                    selectedAccent = selectedAccent,
                    onSelectAccent = { selectedAccent = it },
                )

                // Dynamic + Add Button rows
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    draftButtons.forEachIndexed { index, draft ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, hairlineColor),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedTextField(
                                        value = draft.label,
                                        onValueChange = { updated ->
                                            draftButtons[index] = draft.copy(label = updated)
                                        },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.widget_title_hint),
                                                maxLines = 1,
                                            )
                                        },
                                    )
                                    if (draftButtons.size > 1) {
                                        IconButton(
                                            onClick = { draftButtons.removeAt(index) },
                                            modifier = Modifier.defaultMinSize(
                                                minWidth = 44.dp,
                                                minHeight = 44.dp,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Trash,
                                                contentDescription = stringResource(R.string.delete_short),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }

                                if (rules.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rules.forEach { rule ->
                                            val isRuleSelected = rule.ruleId == draft.linkedRuleId
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable(role = Role.RadioButton) {
                                                        draftButtons[index] = draft.copy(
                                                            linkedRuleId = rule.ruleId,
                                                            label = if (draft.label.isBlank()) {
                                                                rule.metadata.title
                                                            } else {
                                                                draft.label
                                                            },
                                                        )
                                                    },
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isRuleSelected) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainer
                                                },
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isRuleSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        hairlineColor
                                                    },
                                                ),
                                            ) {
                                                Text(
                                                    text = rule.metadata.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isRuleSelected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(
                                                        horizontal = 10.dp,
                                                        vertical = 6.dp,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val defaultRule = rules.firstOrNull()
                            draftButtons.add(
                                DraftSceneButton(
                                    label = defaultRule?.metadata?.title ?: "Action ${draftButtons.size + 1}",
                                    linkedRuleId = defaultRule?.ruleId.orEmpty(),
                                ),
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, hairlineColor),
                    ) {
                        Icon(
                            imageVector = AppIcons.Plus,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.scene_add_button))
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
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val resolvedTitle = title.trim().ifEmpty { "Quick Scene" }
                            val elements = draftButtons.mapIndexed { idx, btn ->
                                SceneElementSpec(
                                    id = btn.id,
                                    kind = "BUTTON",
                                    label = btn.label.trim().ifEmpty { "Action ${idx + 1}" },
                                    linkedRuleId = btn.linkedRuleId,
                                )
                            }
                            onSave(
                                SimpleSceneSpec(
                                    sceneId = UUID.randomUUID().toString(),
                                    title = resolvedTitle,
                                    layoutType = layoutType,
                                    accentHex = selectedAccent,
                                    elements = elements,
                                ),
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.save_rule))
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableRuleRow(
    title: String,
    selected: Boolean,
    hairlineColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else hairlineColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentColorDotRow(
    selectedAccent: Long,
    onSelectAccent: (Long) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AccentPaletteHex.forEach { hex ->
            val selected = hex == selectedAccent
            val color = Color(hex)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (selected) {
                            Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(role = Role.RadioButton) { onSelectAccent(hex) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun widgetSizeShortLabel(size: WidgetSize): String = when (size) {
    WidgetSize.COMPACT_1X1 -> "1x1"
    WidgetSize.PILL_2X1 -> "2x1"
    WidgetSize.CARD_2X2 -> "2x2"
    WidgetSize.CARD_4X1 -> "4x1"
}

private fun sceneLayoutLabel(type: SceneLayoutType): String = when (type) {
    SceneLayoutType.QUICK_CONTROL_CARD -> "Control Card"
    SceneLayoutType.FLOATING_BAR -> "Floating Bar"
    SceneLayoutType.STATUS_BANNER -> "Status Banner"
    SceneLayoutType.INPUT_PROMPT -> "Input Prompt"
}
