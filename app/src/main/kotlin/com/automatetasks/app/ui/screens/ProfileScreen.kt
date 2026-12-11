package com.automatetasks.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.automatetasks.app.R
import com.automatetasks.app.core.auth.AuthState
import com.automatetasks.app.core.cloud.CloudSyncState
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.storage.AppPreferences
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.engine.TraceEvent
import com.automatetasks.app.runtime.privilege.AppPermissionStatus
import com.automatetasks.app.runtime.privilege.HealthSnapshot
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.formatSmartTimestamp
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.ScopeStepBlue
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums

private enum class ProfileSubView {
    MAIN,
    TRACE,
    ACCESS_CONTROL,
}

private val LoopStepValues = listOf(25, 50, 100, 250)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    preferences: AppPreferences,
    activeLanguageTag: String,
    health: HealthSnapshot,
    isWebhookRunning: Boolean,
    sampleWebhookUrl: String,
    activeDifferentials: List<StateDifferentialEntry>,
    observedVariables: List<AutomationVariable<*>>,
    traceEvents: List<TraceEvent>,
    installedConnectorCount: Int,
    onSelectThemeMode: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onToggleWebhookServer: (Boolean) -> Unit,
    onUpdateAiConfig: (String, String, String) -> Unit,
    onUpdateSafetySettings: (maxLoops: Int, confirmShell: Boolean) -> Unit,
    onExportBackupJson: () -> String,
    onImportBackupJson: (String) -> Unit,
    onClearTraceLogs: () -> Unit,
    onJumpToRuleNode: (ruleId: String, nodeId: String) -> Unit,
    onOpenPluginsInExplore: () -> Unit,
    modifier: Modifier = Modifier,
    authState: AuthState = AuthState.NotConfigured,
    cloudSyncState: CloudSyncState = CloudSyncState(),
    isSqliteActive: Boolean = true,
    onSignInWithGoogle: () -> Unit = {},
    onSignUpWithEmail: (username: String, displayName: String, email: String, password: String) -> Unit = { _, _, _, _ -> },
    onSignInWithEmail: (email: String, password: String) -> Unit = { _, _ -> },
    onSignOut: () -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onUpdateGoogleWebClientId: (String) -> Unit = {},
    onUpdateLocalProfile: (name: String, email: String, username: String, bio: String) -> Unit = { _, _, _, _ -> },
    onTogglePremiumPlan: (Boolean) -> Unit = {},
    permissionRefreshTick: Int = 0,
    onRequestPermissionStatus: (AppPermissionStatus) -> Unit = {},
    onRequestAllRuntimePermissions: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)

    var subView by rememberSaveable { mutableStateOf(ProfileSubView.MAIN) }
    var showBackupCopied by remember { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var showLicensesDialog by rememberSaveable { mutableStateOf(false) }
    var showLoginDialog by rememberSaveable { mutableStateOf(false) }

    val signedInUser = (authState as? AuthState.SignedIn)?.user
    val profileDisplayName = signedInUser?.displayName?.takeIf { it.isNotBlank() }
        ?: preferences.localProfileName.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.profile_guest_name)
    val profileUsername = preferences.localProfileUsername.takeIf { it.isNotBlank() }
        ?: signedInUser?.username?.takeIf { it.isNotBlank() }
        ?: ""
    val profileDisplayEmail = signedInUser?.email?.takeIf { it.isNotBlank() }
        ?: preferences.localProfileEmail.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.profile_guest_email)
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)?.versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"
    }
    val versionText = stringResource(R.string.profile_version_fmt, appVersion)
    val tierText = stringResource(
        if (preferences.isPremiumPlan) R.string.profile_tier_premium else R.string.profile_tier_free,
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Text(
                text = stringResource(R.string.profile_title),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 0. User Profile, Account & Hybrid Database (Google Sign-In + Local Profile + SQLite + Cloud Firestore)
        item(key = "section_account_cloud") {
            ProfileSectionCard(
                title = stringResource(R.string.profile_section_account),
                icon = AppIcons.Profile,
                hairlineColor = hairlineColor,
            ) {
                // Always-visible User Profile header
                val headerInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .emilPressable(headerInteraction)
                        .clickable(
                            interactionSource = headerInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showLoginDialog = true
                            },
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = profileDisplayName.firstOrNull()?.uppercase() ?: "U",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = profileDisplayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (profileDisplayEmail.contains("@")) {
                                BidiTextIsolator.isolateLtr(profileDisplayEmail)
                            } else {
                                profileDisplayEmail
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (signedInUser != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val editInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showLoginDialog = true
                            },
                            interactionSource = editInteraction,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .emilPressable(editInteraction),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hairlineColor),
                        ) {
                            Text(
                                text = "Edit Profile",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val signOutInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSignOut()
                            },
                            interactionSource = signOutInteraction,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 46.dp)
                                .emilPressable(signOutInteraction),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hairlineColor),
                        ) {
                            Text(
                                text = stringResource(R.string.google_sign_out),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    val loginBtnInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showLoginDialog = true
                        },
                        interactionSource = loginBtnInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .emilPressable(loginBtnInteraction),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = "Sign In / Edit Profile",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

                // 0B. AI Engine Routing (Offline / Local / Cloud)
                item(key = "section_ai_engine") {
                    ProfileSectionCard(
                        title = stringResource(R.string.health_ai_config),
                        icon = AppIcons.Sparkles,
                        hairlineColor = hairlineColor,
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val backendOptions = listOf(
                                "ON_DEVICE_NANO" to stringResource(R.string.ai_backend_nano),
                                "LOCAL_HOSTED" to stringResource(R.string.ai_backend_local),
                                "CLOUD_GEMINI" to stringResource(R.string.ai_backend_gemini),
                            )
                            backendOptions.forEach { (backendKey, label) ->
                                ProfileSelectChip(
                                    label = label,
                                    selected = preferences.aiBackend.equals(backendKey, ignoreCase = true),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateAiConfig(
                                            backendKey,
                                            preferences.localAiEndpoint,
                                            preferences.cloudGeminiApiKey,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // 1. Appearance & Language
                item(key = "section_appearance") {
                    ProfileSectionCard(
                        title = stringResource(R.string.profile_section_appearance),
                        icon = AppIcons.Palette,
                        hairlineColor = hairlineColor,
                    ) {
                        Text(
                            text = stringResource(R.string.profile_theme),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val themeOptions = listOf(
                                "SYSTEM" to stringResource(R.string.theme_system),
                                "LIGHT" to stringResource(R.string.theme_light),
                                "DARK" to stringResource(R.string.theme_dark),
                            )
                            themeOptions.forEach { (mode, label) ->
                                ProfileSelectChip(
                                    label = label,
                                    selected = preferences.themeMode.equals(mode, ignoreCase = true),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectThemeMode(mode)
                                    },
                                )
                            }
                        }

                        HorizontalDivider(color = hairlineColor)

                        Text(
                            text = stringResource(R.string.language_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val languages = listOf(
                                "system" to stringResource(R.string.lang_system),
                                "en" to "EN",
                                "de" to "DE",
                                "ar" to "AR",
                                "he" to "HE",
                            )
                            languages.forEach { (tag, label) ->
                                ProfileSelectChip(
                                    label = label,
                                    selected = activeLanguageTag.equals(tag, ignoreCase = true),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectLanguage(tag)
                                    },
                                )
                            }
                        }
                    }
                }

                // 2. Diagnostics & Trace
                item(key = "section_diagnostics") {
                    ProfileSectionCard(
                        title = stringResource(R.string.profile_section_diagnostics),
                        icon = AppIcons.Bug,
                        hairlineColor = hairlineColor,
                    ) {
                        ProfileNavigationRow(
                            icon = AppIcons.Bug,
                            title = stringResource(R.string.profile_open_trace),
                            badgeText = "${traceEvents.size}",
                            badgeColor = ScopeStepBlue,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                subView = ProfileSubView.TRACE
                            },
                        )

                        HorizontalDivider(color = hairlineColor)

                        val (privLabel, privColor) = profilePrivilegeLabelAndColor(
                            health.highestPrivilegeLevel,
                        )
                        ProfileNavigationRow(
                            icon = AppIcons.Shield,
                            title = stringResource(R.string.profile_open_access_control),
                            badgeText = privLabel,
                            badgeColor = privColor,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                subView = ProfileSubView.ACCESS_CONTROL
                            },
                        )

                        HorizontalDivider(color = hairlineColor)

                        ProfileNavigationRow(
                            icon = AppIcons.Puzzle,
                            title = stringResource(R.string.explore_tab_plugins),
                            badgeText = "$installedConnectorCount",
                            badgeColor = ScopeGlobalPurple,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenPluginsInExplore()
                            },
                        )
                    }
                }

                // 3. Safety Settings
                item(key = "section_safety") {
                    ProfileSectionCard(
                        title = stringResource(R.string.profile_section_safety),
                        icon = AppIcons.Lock,
                        hairlineColor = hairlineColor,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.safety_max_loops,
                                preferences.maxLoopIterations,
                            ),
                            style = MaterialTheme.typography.titleSmall.withTabularNums(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LoopStepValues.forEach { step ->
                                val isSelected = preferences.maxLoopIterations == step
                                ProfileSelectChip(
                                    label = "$step",
                                    selected = isSelected,
                                    tabularNums = true,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateSafetySettings(
                                            step,
                                            preferences.confirmDestructiveShell,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        HorizontalDivider(color = hairlineColor)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.safety_confirm_shell),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                            )
                            Switch(
                                checked = preferences.confirmDestructiveShell,
                                onCheckedChange = { checked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateSafetySettings(preferences.maxLoopIterations, checked)
                                },
                            )
                        }
                    }
                }

                // 4. Backup & Auth Settings
                item(key = "section_backup_auth") {
                    ProfileSectionCard(
                        title = stringResource(R.string.profile_section_backup_auth),
                        icon = AppIcons.Backup,
                        hairlineColor = hairlineColor,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val exportInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val json = onExportBackupJson()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                        as? ClipboardManager
                                    clipboard?.setPrimaryClip(
                                        ClipData.newPlainText("Automate Tasks Backup", json),
                                    )
                                    showBackupCopied = true
                                },
                                interactionSource = exportInteraction,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .emilPressable(exportInteraction),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineColor),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Backup,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.backup_export_json),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            val importInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showImportDialog = true
                                },
                                interactionSource = importInteraction,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .emilPressable(importInteraction),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineColor),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.backup_import_json),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (showBackupCopied) {
                            Text(
                                text = stringResource(R.string.backup_copied_toast),
                                style = MaterialTheme.typography.labelSmall,
                                color = WireTrueEmerald,
                            )
                        }

                        HorizontalDivider(color = hairlineColor)

                        // Quick status summary for Local Webhook & Cloud AI Auth
                        val authSubtitle = buildString {
                            append(
                                if (isWebhookRunning) {
                                    BidiTextIsolator.isolateLtr(sampleWebhookUrl)
                                } else {
                                    stringResource(R.string.health_webhook_server)
                                },
                            )
                            append(" · ")
                            append(BidiTextIsolator.isolateLtr(preferences.aiBackend))
                        }
                        ProfileNavigationRow(
                            icon = AppIcons.Settings,
                            title = stringResource(R.string.health_ai_config),
                            subtitle = authSubtitle,
                            badgeText = if (isWebhookRunning || preferences.cloudGeminiApiKey.isNotBlank()) {
                                stringResource(R.string.health_status_ready)
                            } else {
                                stringResource(R.string.health_status_optional)
                            },
                            badgeColor = if (isWebhookRunning || preferences.cloudGeminiApiKey.isNotBlank()) {
                                WireTrueEmerald
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                subView = ProfileSubView.ACCESS_CONTROL
                            },
                        )
                    }
                }

                // 5. About, Privacy & Licenses
                item(key = "section_about") {
                    ProfileSectionCard(
                        title = stringResource(R.string.profile_section_about),
                        icon = AppIcons.Info,
                        hairlineColor = hairlineColor,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.about_app),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            ProfileBadgePill(
                                label = "v1.0.0",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider(color = hairlineColor)

                        ProfileNavigationRow(
                            icon = AppIcons.Shield,
                            title = stringResource(R.string.privacy_policy),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showPrivacyDialog = true
                            },
                        )

                        HorizontalDivider(color = hairlineColor)

                        ProfileNavigationRow(
                            icon = AppIcons.Info,
                            title = stringResource(R.string.open_source_licenses),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showLicensesDialog = true
                            },
                        )
                    }
                }
            }

    if (subView != ProfileSubView.MAIN) {
        Dialog(
            onDismissRequest = { subView = ProfileSubView.MAIN },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
                color = MaterialTheme.colorScheme.background,
            ) {
                when (subView) {
                    ProfileSubView.TRACE -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ProfileSubViewTopBar(
                                title = stringResource(R.string.debugger_title),
                                hairlineColor = hairlineColor,
                                onBack = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    subView = ProfileSubView.MAIN
                                },
                            )
                            VisualDebuggerScreen(
                                activeDifferentials = activeDifferentials,
                                observedVariables = observedVariables,
                                traceEvents = traceEvents,
                                onClearLogs = onClearTraceLogs,
                                onJumpToRuleNode = onJumpToRuleNode,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    ProfileSubView.ACCESS_CONTROL -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ProfileSubViewTopBar(
                                title = stringResource(R.string.health_title),
                                hairlineColor = hairlineColor,
                                onBack = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    subView = ProfileSubView.MAIN
                                },
                            )
                            PermissionHealthScreen(
                                health = health,
                                preferences = preferences,
                                isWebhookRunning = isWebhookRunning,
                                sampleWebhookUrl = sampleWebhookUrl,
                                onRequestBatteryExemption = onRequestBatteryExemption,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onOpenAppInfoSettings = onOpenAppInfoSettings,
                                onToggleWebhookServer = onToggleWebhookServer,
                                onUpdateAiConfig = onUpdateAiConfig,
                                modifier = Modifier.weight(1f),
                                permissionRefreshTick = permissionRefreshTick,
                                onRequestPermissionStatus = onRequestPermissionStatus,
                                onRequestAllRuntimePermissions = onRequestAllRuntimePermissions,
                            )
                        }
                    }

                    ProfileSubView.MAIN -> Unit
                }
            }
        }
    }

    if (showLoginDialog) {
        UserLoginDialog(
            preferences = preferences,
            authState = authState,
            cloudSyncState = cloudSyncState,
            hairlineColor = hairlineColor,
            onSignInWithGoogle = onSignInWithGoogle,
            onSignUpWithEmail = onSignUpWithEmail,
            onSignInWithEmail = onSignInWithEmail,
            onSignOut = onSignOut,
            onSyncCloudNow = onSyncCloudNow,
            onSaveProfile = { name, email, username, bio ->
                onUpdateLocalProfile(name, email, username, bio)
                showLoginDialog = false
            },
            onDismiss = { showLoginDialog = false },
        )
    }

    if (showImportDialog) {
        ImportBackupDialog(
            hairlineColor = hairlineColor,
            onDismiss = { showImportDialog = false },
            onImport = { raw ->
                onImportBackupJson(raw)
                showImportDialog = false
            },
        )
    }

    if (showPrivacyDialog) {
        LegalInfoDialog(
            title = stringResource(R.string.privacy_policy),
            body = stringResource(R.string.privacy_policy_body),
            hairlineColor = hairlineColor,
            onDismiss = { showPrivacyDialog = false },
        )
    }

    if (showLicensesDialog) {
        LegalInfoDialog(
            title = stringResource(R.string.open_source_licenses),
            body = stringResource(R.string.licenses_body),
            hairlineColor = hairlineColor,
            onDismiss = { showLicensesDialog = false },
        )
    }
}

@Composable
private fun UserLoginDialog(
    preferences: AppPreferences,
    authState: AuthState,
    cloudSyncState: CloudSyncState,
    hairlineColor: Color,
    onSignInWithGoogle: () -> Unit,
    onSignUpWithEmail: (username: String, displayName: String, email: String, password: String) -> Unit,
    onSignInWithEmail: (email: String, password: String) -> Unit,
    onSignOut: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onSaveProfile: (name: String, email: String, username: String, bio: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val signedInUser = (authState as? AuthState.SignedIn)?.user

    var isSignUpMode by rememberSaveable { mutableStateOf(false) }
    var usernameDraft by rememberSaveable(preferences.localProfileUsername, signedInUser?.username) {
        mutableStateOf(
            preferences.localProfileUsername.ifBlank { signedInUser?.username.orEmpty() },
        )
    }
    var nameDraft by rememberSaveable(preferences.localProfileName, signedInUser?.displayName) {
        mutableStateOf(
            preferences.localProfileName.ifBlank { signedInUser?.displayName.orEmpty() },
        )
    }
    var emailDraft by rememberSaveable(preferences.localProfileEmail, signedInUser?.email) {
        mutableStateOf(
            preferences.localProfileEmail.ifBlank { signedInUser?.email.orEmpty() },
        )
    }
    var passwordDraft by rememberSaveable { mutableStateOf("") }
    var bioDraft by rememberSaveable(preferences.localProfileBio) {
        mutableStateOf(preferences.localProfileBio)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ProfileSubViewTopBar(
                    title = if (signedInUser != null) "Your Account & Profile" else "Sign In",
                    hairlineColor = hairlineColor,
                    onBack = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    },
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Profile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (signedInUser != null) {
                                signedInUser.displayName.ifBlank { signedInUser.email }
                            } else {
                                stringResource(R.string.login_page_title)
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        Text(
                            text = if (signedInUser != null) {
                                "Your profile, workflows, community posts, likes, and saved flows sync automatically."
                            } else {
                                "Sign in with your account or Google to sync flows, community posts, likes, and saved items."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (authState is AuthState.Error) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WireErrorCoral.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = authState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = WireErrorCoral,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    if (signedInUser == null) {
                        // Mode Switcher: Sign In vs Create Account
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ProfileSelectChip(
                                label = "Sign In",
                                selected = !isSignUpMode,
                                onClick = { isSignUpMode = false },
                                modifier = Modifier.weight(1f),
                            )
                            ProfileSelectChip(
                                label = "Create Account",
                                selected = isSignUpMode,
                                onClick = { isSignUpMode = true },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        ProfileSectionCard(
                            title = if (isSignUpMode) "Create Account" else "Account Sign In",
                            icon = AppIcons.Profile,
                            hairlineColor = hairlineColor,
                        ) {
                            if (isSignUpMode) {
                                OutlinedTextField(
                                    value = usernameDraft,
                                    onValueChange = { usernameDraft = it },
                                    label = { Text("Username (e.g. @kriya_user)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                OutlinedTextField(
                                    value = nameDraft,
                                    onValueChange = { nameDraft = it },
                                    label = { Text(stringResource(R.string.login_name_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                )
                            }
                            OutlinedTextField(
                                value = emailDraft,
                                onValueChange = { emailDraft = it },
                                label = { Text(stringResource(R.string.login_email_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = passwordDraft,
                                onValueChange = { passwordDraft = it },
                                label = { Text("Password (min 6 characters)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            )
                            val canSubmit = emailDraft.isNotBlank() && passwordDraft.length >= 6 &&
                                (!isSignUpMode || usernameDraft.isNotBlank())
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isSignUpMode) {
                                        onSignUpWithEmail(usernameDraft, nameDraft, emailDraft, passwordDraft)
                                    } else {
                                        onSignInWithEmail(emailDraft, passwordDraft)
                                    }
                                },
                                enabled = canSubmit && authState !is AuthState.SigningIn,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = if (authState is AuthState.SigningIn) {
                                        "Signing in..."
                                    } else if (isSignUpMode) {
                                        "Create Account"
                                    } else {
                                        "Sign In"
                                    },
                                    maxLines = 1,
                                )
                            }

                            HorizontalDivider(color = hairlineColor)

                            val googleInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSignInWithGoogle()
                                },
                                enabled = authState !is AuthState.SigningIn,
                                interactionSource = googleInteraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .emilPressable(googleInteraction, enabled = authState !is AuthState.SigningIn),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineColor),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Globe,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.google_sign_in),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        // Signed-in Cloud Actions
                        ProfileSectionCard(
                            title = "Cloud Account",
                            icon = AppIcons.Globe,
                            hairlineColor = hairlineColor,
                        ) {
                            if (signedInUser.email.isNotBlank()) {
                                Text(
                                    text = BidiTextIsolator.isolateLtr(signedInUser.email),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSyncCloudNow()
                                    },
                                    enabled = !cloudSyncState.isSyncing,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (cloudSyncState.isSyncing) R.string.cloud_syncing else R.string.cloud_sync_now,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSignOut()
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, hairlineColor),
                                ) {
                                    Text(
                                        text = stringResource(R.string.google_sign_out),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Profile Details Card (Username, Display Name, Email, Bio)
                    ProfileSectionCard(
                        title = "Profile Details",
                        icon = AppIcons.Profile,
                        hairlineColor = hairlineColor,
                    ) {
                        OutlinedTextField(
                            value = usernameDraft,
                            onValueChange = { usernameDraft = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            label = { Text(stringResource(R.string.login_name_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = emailDraft,
                            onValueChange = { emailDraft = it },
                            label = { Text(stringResource(R.string.login_email_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = bioDraft,
                            onValueChange = { bioDraft = it },
                            label = { Text("Bio (optional)") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        val saveLocalInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSaveProfile(
                                    nameDraft.trim(),
                                    emailDraft.trim(),
                                    usernameDraft.trim(),
                                    bioDraft.trim(),
                                )
                            },
                            enabled = nameDraft.isNotBlank() || usernameDraft.isNotBlank() || emailDraft.isNotBlank(),
                            interactionSource = saveLocalInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .emilPressable(
                                    saveLocalInteraction,
                                    enabled = nameDraft.isNotBlank() || usernameDraft.isNotBlank() || emailDraft.isNotBlank(),
                                ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = "Save Profile",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSubViewTopBar(
    title: String,
    hairlineColor: Color,
    onBack: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = null,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(color = hairlineColor)
        }
    }
}

@Composable
private fun ProfileSectionCard(
    title: String,
    icon: ImageVector,
    hairlineColor: Color,
    content: @Composable () -> Unit,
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            content()
        }
    }
}

@Composable
private fun ProfileNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .emilPressable(interactionSource)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            ProfileBadgePill(label = badgeText, color = badgeColor)
        }
        Icon(
            imageVector = AppIcons.ChevronForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ProfileSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tabularNums: Boolean = false,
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
        modifier = modifier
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
        horizontalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            style = if (tabularNums) {
                MaterialTheme.typography.labelLarge.withTabularNums()
            } else {
                MaterialTheme.typography.labelLarge
            },
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileBadgePill(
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
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                .withTabularNums(),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ImportBackupDialog(
    hairlineColor: Color,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var rawJson by remember { mutableStateOf("") }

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
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_import_json),
                    style = MaterialTheme.typography.titleLarge,
                )
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.ai_recipe_hint),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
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
                        onClick = { onImport(rawJson.trim()) },
                        enabled = rawJson.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.backup_import_json))
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalInfoDialog(
    title: String,
    body: String,
    hairlineColor: Color,
    onDismiss: () -> Unit,
) {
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
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            }
        }
    }
}

@Composable
private fun profilePrivilegeLabelAndColor(level: PrivilegeLevel): Pair<String, Color> = when (level) {
    PrivilegeLevel.STANDARD_SANDBOX -> stringResource(R.string.privilege_stock) to WireTrueEmerald
    PrivilegeLevel.ACCESSIBILITY_SERVICE -> stringResource(R.string.privilege_accessibility) to WireFalseAmber
    PrivilegeLevel.WRITE_SECURE_SETTINGS -> stringResource(R.string.privilege_secure_settings) to ScopeStepBlue
    PrivilegeLevel.SHIZUKU_ADB_SHELL -> stringResource(R.string.privilege_shizuku) to WireLoopViolet
    PrivilegeLevel.SUPERUSER_ROOT -> stringResource(R.string.privilege_root) to WireErrorCoral
}
