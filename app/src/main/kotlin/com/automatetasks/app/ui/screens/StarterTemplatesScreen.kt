package com.automatetasks.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.automatetasks.app.R
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.templates.StarterTemplate
import com.automatetasks.app.templates.StarterTemplatesCatalog
import com.automatetasks.app.templates.TemplateCategory
import com.automatetasks.app.ui.design.EMIL_CROSSFADE_MS
import com.automatetasks.app.ui.design.EMIL_ENTER_MS
import com.automatetasks.app.ui.design.EmilEaseOut
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.rememberReducedMotion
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

@Composable
fun StarterTemplatesScreen(
    activeLanguageTag: String,
    installedTemplateIds: Set<String>,
    onInstallTemplate: (StarterTemplate, Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<TemplateCategory?>(null) }
    var preflightTemplate by remember { mutableStateOf<StarterTemplate?>(null) }

    val results = remember(searchQuery, selectedCategory, activeLanguageTag) {
        StarterTemplatesCatalog.search(
            query = searchQuery,
            category = selectedCategory,
            langTag = activeLanguageTag,
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "templates_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.templates_title),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, hairlineColor, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "${results.size}",
                        style = MaterialTheme.typography.labelMedium.withTabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }

        item(key = "templates_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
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
                            onClick = { searchQuery = "" },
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

        item(key = "category_chips") {
            TemplateCategoryFilterRow(
                selectedCategory = selectedCategory,
                hairlineColor = hairlineColor,
                onSelectCategory = { selectedCategory = it },
            )
        }

        items(items = results, key = { it.templateId }) { template ->
            val isInstalled = template.templateId in installedTemplateIds
            StarterTemplateCard(
                template = template,
                activeLanguageTag = activeLanguageTag,
                isInstalled = isInstalled,
                hairlineColor = hairlineColor,
                onInstallClick = {
                    if (template.placeholders.isNotEmpty()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        preflightTemplate = template
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onInstallTemplate(template, emptyMap())
                    }
                },
            )
        }

        item(key = "templates_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    preflightTemplate?.let { activeTemplate ->
        TemplatePreflightDialog(
            template = activeTemplate,
            activeLanguageTag = activeLanguageTag,
            hairlineColor = hairlineColor,
            onConfirmInstall = { filledValues ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onInstallTemplate(activeTemplate, filledValues)
                preflightTemplate = null
            },
            onDismiss = { preflightTemplate = null },
        )
    }
}

@Composable
private fun TemplateCategoryFilterRow(
    selectedCategory: TemplateCategory?,
    hairlineColor: Color,
    onSelectCategory: (TemplateCategory?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryChip(
            label = stringResource(R.string.all_categories),
            selected = selectedCategory == null,
            hairlineColor = hairlineColor,
            onClick = { onSelectCategory(null) },
        )
        TemplateCategory.entries.forEach { category ->
            CategoryChip(
                label = formatCategoryLabel(category),
                selected = selectedCategory == category,
                hairlineColor = hairlineColor,
                onClick = { onSelectCategory(category) },
            )
        }
    }
}

@Composable
private fun CategoryChip(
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
        label = "template_cat_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = EMIL_CROSSFADE_MS, easing = EmilEaseOut),
        label = "template_cat_fg",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarterTemplateCard(
    template: StarterTemplate,
    activeLanguageTag: String,
    isInstalled: Boolean,
    hairlineColor: Color,
    onInstallClick: () -> Unit,
) {
    val title = remember(template.templateId, activeLanguageTag) {
        BidiTextIsolator.isolateTechnicalTokens(template.localizedTitle(activeLanguageTag))
    }
    val summary = remember(template.templateId, activeLanguageTag) {
        BidiTextIsolator.isolateTechnicalTokens(template.localizedSummary(activeLanguageTag))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isInstalled) WireTrueEmerald.copy(alpha = 0.45f) else hairlineColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TemplatePrivilegeBadge(
                    privilege = template.requiredPrivilege,
                )
            }

            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (template.placeholders.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ScopeStepBlue.copy(alpha = 0.14f))
                            .border(1.dp, ScopeStepBlue.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.preflight_placeholders),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ScopeStepBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    template.placeholders.forEach { key ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(1.dp, hairlineColor, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = BidiTextIsolator.isolateLtr(key),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = hairlineColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatCategoryLabel(template.category),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                Spacer(modifier = Modifier.width(8.dp))

                val installInteraction = remember { MutableInteractionSource() }
                if (isInstalled) {
                    OutlinedButton(
                        onClick = onInstallClick,
                        interactionSource = installInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .emilPressable(installInteraction),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, WireTrueEmerald.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = WireTrueEmerald,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.template_installed),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Button(
                        onClick = onInstallClick,
                        interactionSource = installInteraction,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .emilPressable(installInteraction),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Plus,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.install_template),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatePrivilegeBadge(privilege: PrivilegeLevel) {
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
            .padding(horizontal = 9.dp, vertical = 4.dp),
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

@Composable
private fun TemplatePreflightDialog(
    template: StarterTemplate,
    activeLanguageTag: String,
    hairlineColor: Color,
    onConfirmInstall: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val enterScale = remember(template.templateId, reducedMotion) {
        Animatable(if (reducedMotion) 1f else 0.95f)
    }
    val enterAlpha = remember(template.templateId) { Animatable(0f) }

    LaunchedEffect(template.templateId, reducedMotion) {
        enterAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = EMIL_ENTER_MS, easing = EmilEaseOut),
        )
    }
    LaunchedEffect(template.templateId, reducedMotion) {
        if (!reducedMotion) {
            enterScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = EMIL_ENTER_MS, easing = EmilEaseOut),
            )
        }
    }

    val fieldValues = remember(template.templateId) {
        mutableStateMapOf<String, String>().apply {
            template.placeholders.forEach { key ->
                put(key, defaultPlaceholderValue(key))
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = enterScale.value
                    scaleY = enterScale.value
                    alpha = enterAlpha.value
                },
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
                        text = BidiTextIsolator.isolateTechnicalTokens(
                            template.localizedTitle(activeLanguageTag),
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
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

                // Required Permissions section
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
                    TemplatePrivilegeBadge(privilege = template.requiredPrivilege)
                }

                HorizontalDivider(color = hairlineColor)

                Text(
                    text = stringResource(R.string.preflight_placeholders),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                template.placeholders.forEach { placeholderKey ->
                    val currentValue = fieldValues[placeholderKey].orEmpty()
                    OutlinedTextField(
                        value = currentValue,
                        onValueChange = { fieldValues[placeholderKey] = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = {
                            Text(
                                text = BidiTextIsolator.isolateLtr(placeholderKey),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        placeholder = {
                            val hint = defaultPlaceholderValue(placeholderKey)
                            if (hint.isNotEmpty()) {
                                Text(
                                    text = BidiTextIsolator.isolateLtr(hint),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                val confirmInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = { onConfirmInstall(fieldValues.toMap()) },
                    interactionSource = confirmInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(confirmInteraction),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.install_template),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun formatCategoryLabel(category: TemplateCategory): String = when (category) {
    TemplateCategory.BATTERY_CHARGING -> "Battery & Charging"
    TemplateCategory.DRIVING_COMMUTE -> "Driving & Commute"
    TemplateCategory.WORK_FOCUS -> "Work & Focus"
    TemplateCategory.SLEEP_NIGHT -> "Sleep & Night"
    TemplateCategory.SMART_HOME_WEBHOOKS -> "Smart Home & Webhooks"
    TemplateCategory.FILE_HYGIENE -> "File Hygiene"
    TemplateCategory.NOTIFICATION_AI -> "Notification AI"
}

private fun defaultPlaceholderValue(key: String): String = when (key) {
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
