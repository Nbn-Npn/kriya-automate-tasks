package com.automatetasks.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.storage.AppPreferences
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.ai.AiBackend
import com.automatetasks.app.runtime.privilege.AppPermissionKind
import com.automatetasks.app.runtime.privilege.AppPermissionManager
import com.automatetasks.app.runtime.privilege.AppPermissionStatus
import com.automatetasks.app.runtime.privilege.HealthSnapshot
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireForkCyan
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

@Composable
fun PermissionHealthScreen(
    health: HealthSnapshot,
    preferences: AppPreferences,
    isWebhookRunning: Boolean,
    sampleWebhookUrl: String,
    onRequestBatteryExemption: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onToggleWebhookServer: (Boolean) -> Unit,
    onUpdateAiConfig: (aiBackend: String, localUrl: String, geminiKey: String) -> Unit,
    modifier: Modifier = Modifier,
    permissionRefreshTick: Int = 0,
    onRequestPermissionStatus: (AppPermissionStatus) -> Unit = {},
    onRequestAllRuntimePermissions: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val permissionStatuses = remember(context, health, permissionRefreshTick) {
        AppPermissionManager.evaluateAll(context)
    }
    val hasMissingRuntimePermissions = permissionStatuses.any {
        it.kind == AppPermissionKind.RUNTIME_GROUP && !it.granted
    }

    var selectedBackend by rememberSaveable(preferences.aiBackend) {
        mutableStateOf(preferences.aiBackend)
    }
    var localUrlInput by rememberSaveable(preferences.localAiEndpoint) {
        mutableStateOf(preferences.localAiEndpoint)
    }
    var geminiKeyInput by rememberSaveable(preferences.cloudGeminiApiKey) {
        mutableStateOf(preferences.cloudGeminiApiKey)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Screen Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.health_title),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                val (privLabel, privColor) = healthPrivilegeLabelAndColor(health.highestPrivilegeLevel)
                HealthStatusBadge(label = privLabel, color = privColor)
            }
        }

        // Card 1: Battery Optimization & App Standby Bucket
        item(key = "battery_standby_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.health_battery_opt),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HealthStatusBadge(
                                label = if (health.isIgnoringBatteryOptimizations) {
                                    stringResource(R.string.health_status_ready)
                                } else {
                                    stringResource(R.string.health_status_optional)
                                },
                                color = if (health.isIgnoringBatteryOptimizations) {
                                    WireTrueEmerald
                                } else {
                                    WireFalseAmber
                                },
                            )
                        }

                        if (!health.isIgnoringBatteryOptimizations) {
                            Spacer(modifier = Modifier.width(12.dp))
                            val batteryInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRequestBatteryExemption()
                                },
                                interactionSource = batteryInteraction,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .emilPressable(batteryInteraction),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineColor),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.health_status_ready),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = hairlineColor)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.health_standby_bucket),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = BidiTextIsolator.isolateLtr(health.standbyBucketLabel),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ).withTabularNums(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Card 1B: App & Runtime Permissions
        item(key = "app_runtime_permissions_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "App & Runtime Permissions",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "${permissionStatuses.count { it.granted }} / ${permissionStatuses.size} active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (hasMissingRuntimePermissions) {
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRequestAllRuntimePermissions()
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineColor),
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            ) {
                                Text(
                                    text = "Allow All",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    permissionStatuses.forEachIndexed { index, status ->
                        HorizontalDivider(color = hairlineColor)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = status.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = status.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                HealthStatusBadge(
                                    label = if (status.granted) "Granted" else "Needed",
                                    color = if (status.granted) WireTrueEmerald else WireFalseAmber,
                                )
                            }
                            if (!status.granted) {
                                Spacer(modifier = Modifier.width(12.dp))
                                val allowInteraction = remember(status.id) { MutableInteractionSource() }
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRequestPermissionStatus(status)
                                    },
                                    interactionSource = allowInteraction,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 42.dp)
                                        .emilPressable(allowInteraction),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, hairlineColor),
                                ) {
                                    Text(
                                        text = "Allow",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Three-Tier Privilege Status
        item(key = "privilege_tiers_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PrivilegeStatusRow(
                        title = stringResource(R.string.health_shizuku),
                        subtitle = "UID 2000",
                        isReady = health.isShizukuReady,
                        readyColor = WireLoopViolet,
                    )

                    HorizontalDivider(color = hairlineColor)

                    PrivilegeStatusRow(
                        title = stringResource(R.string.health_secure_settings),
                        subtitle = "adb shell pm grant",
                        isReady = health.hasWriteSecureSettings,
                        readyColor = ScopeStepBlue,
                    )

                    HorizontalDivider(color = hairlineColor)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.health_accessibility),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HealthStatusBadge(
                                label = if (health.isAccessibilityEnabled) {
                                    stringResource(R.string.health_status_ready)
                                } else {
                                    stringResource(R.string.health_status_optional)
                                },
                                color = if (health.isAccessibilityEnabled) {
                                    WireTrueEmerald
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))
                        val a11yInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenAccessibilitySettings()
                            },
                            interactionSource = a11yInteraction,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(a11yInteraction),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hairlineColor),
                        ) {
                            Text(
                                text = stringResource(R.string.privilege_accessibility),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = AppIcons.ChevronForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Card 3: Android 13+ Restricted Settings Guide & Android 16 Advanced Protection Note
        item(key = "restricted_settings_banner") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = WireFalseAmber.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, WireFalseAmber.copy(alpha = HairlineAlpha)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            tint = WireFalseAmber,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.health_restricted_settings_guide),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.health_android16_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (health.android16ProtectionGracefulMode) {
                            HealthStatusBadge(
                                label = "API 36+",
                                color = WireForkCyan,
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        val appInfoInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenAppInfoSettings()
                            },
                            interactionSource = appInfoInteraction,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(appInfoInteraction),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, WireFalseAmber.copy(alpha = HairlineAlpha)),
                        ) {
                            Text(
                                text = "App Info",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = AppIcons.ChevronForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Card 4: Local Inbound Webhook Server
        item(key = "webhook_server_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.health_webhook_server),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HealthStatusBadge(
                                label = if (isWebhookRunning) {
                                    stringResource(R.string.health_status_ready)
                                } else {
                                    stringResource(R.string.health_status_optional)
                                },
                                color = if (isWebhookRunning) WireTrueEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = isWebhookRunning,
                            onCheckedChange = { enabled ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleWebhookServer(enabled)
                            },
                        )
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, hairlineColor),
                    ) {
                        Text(
                            text = BidiTextIsolator.isolateLtr(sampleWebhookUrl),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ).withTabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // Card 5: AI Provider Configuration
        item(key = "ai_config_card") {
            val thinkingModel = preferences.cloudThinkingModel.ifBlank { "gemini-4-carbon" }
            val executionModel = preferences.cloudExecutionModel.ifBlank { "gemini-4-hydrogen" }
            val hasUnsavedChanges = selectedBackend != preferences.aiBackend ||
                localUrlInput != preferences.localAiEndpoint ||
                geminiKeyInput != preferences.cloudGeminiApiKey

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineColor),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Sparkles,
                            contentDescription = null,
                            tint = WireLoopViolet,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.health_ai_config),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Backend chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HealthBackendChip(
                            label = stringResource(R.string.ai_backend_nano),
                            selected = selectedBackend == AiBackend.ON_DEVICE_NANO.name,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedBackend = AiBackend.ON_DEVICE_NANO.name
                                onUpdateAiConfig(selectedBackend, localUrlInput, geminiKeyInput)
                            },
                        )
                        HealthBackendChip(
                            label = stringResource(R.string.ai_backend_local),
                            selected = selectedBackend == AiBackend.LOCAL_HOSTED.name,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedBackend = AiBackend.LOCAL_HOSTED.name
                                onUpdateAiConfig(selectedBackend, localUrlInput, geminiKeyInput)
                            },
                        )
                        HealthBackendChip(
                            label = stringResource(R.string.ai_backend_gemini),
                            selected = selectedBackend == AiBackend.CLOUD_GEMINI.name,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedBackend = AiBackend.CLOUD_GEMINI.name
                                onUpdateAiConfig(selectedBackend, localUrlInput, geminiKeyInput)
                            },
                        )
                    }

                    // Carbon + Hydrogen routing readout
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = WireLoopViolet.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, WireLoopViolet.copy(alpha = HairlineAlpha)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ai_model_routing_badge),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = WireLoopViolet,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${BidiTextIsolator.isolateLtr(thinkingModel)} · ${BidiTextIsolator.isolateLtr(executionModel)}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Local Ollama / LM Studio URL field
                    OutlinedTextField(
                        value = localUrlInput,
                        onValueChange = { localUrlInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                text = stringResource(R.string.ai_backend_local),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        placeholder = {
                            Text(
                                text = BidiTextIsolator.isolateLtr("http://127.0.0.1:11434/v1/chat/completions"),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )

                    // Cloud Gemini API Key field
                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                text = stringResource(R.string.ai_backend_gemini),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        placeholder = {
                            Text(
                                text = "AIza…",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                onUpdateAiConfig(selectedBackend, localUrlInput, geminiKeyInput)
                            },
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )

                    val saveInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateAiConfig(selectedBackend, localUrlInput, geminiKeyInput)
                        },
                        enabled = hasUnsavedChanges,
                        interactionSource = saveInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .emilPressable(saveInteraction, enabled = hasUnsavedChanges),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.save_rule),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivilegeStatusRow(
    title: String,
    subtitle: String,
    isReady: Boolean,
    readyColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = BidiTextIsolator.isolateLtr(subtitle),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        HealthStatusBadge(
            label = if (isReady) {
                stringResource(R.string.health_status_ready)
            } else {
                stringResource(R.string.health_status_optional)
            },
            color = if (isReady) readyColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HealthStatusBadge(
    label: String,
    color: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = HairlineAlpha)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun HealthBackendChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    }
    val textColor = if (selected) {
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun healthPrivilegeLabelAndColor(level: PrivilegeLevel): Pair<String, Color> = when (level) {
    PrivilegeLevel.STANDARD_SANDBOX -> stringResource(R.string.privilege_stock) to WireTrueEmerald
    PrivilegeLevel.ACCESSIBILITY_SERVICE -> stringResource(R.string.privilege_accessibility) to WireFalseAmber
    PrivilegeLevel.WRITE_SECURE_SETTINGS -> stringResource(R.string.privilege_secure_settings) to ScopeStepBlue
    PrivilegeLevel.SHIZUKU_ADB_SHELL -> stringResource(R.string.privilege_shizuku) to WireLoopViolet
    PrivilegeLevel.SUPERUSER_ROOT -> stringResource(R.string.privilege_root) to WireErrorCoral
}
