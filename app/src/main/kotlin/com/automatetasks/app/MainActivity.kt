package com.automatetasks.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.i18n.LocaleController
import com.automatetasks.app.runtime.privilege.AppPermissionKind
import com.automatetasks.app.runtime.privilege.AppPermissionManager
import com.automatetasks.app.runtime.privilege.AppPermissionStatus
import com.automatetasks.app.ui.AutomationViewModel
import com.automatetasks.app.ui.PrimaryTab
import com.automatetasks.app.ui.components.FloatingSpeedDialFab
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.editor.*
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.screens.*
import com.automatetasks.app.ui.theme.AutomateTasksTheme
import com.automatetasks.app.ui.theme.HairlineAlpha
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private lateinit var runtimePermissionsLauncher: ActivityResultLauncher<Array<String>>

    private val viewModel: AutomationViewModel by viewModels {
        AutomationViewModel.factory(application as AutomateTasksApp)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleController.wrapContextForLegacyApi(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runtimePermissionsLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) {
            permissionRefreshTick++
            viewModel.refreshHealth()
        }
        handleShortcutIntent(intent)
        promptInitialNotificationPermissionIfNeeded()

        setContent {
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current

            var activeLanguageTag by remember {
                mutableStateOf(LocaleController.getActiveLanguageTag(context))
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        activeLanguageTag = LocaleController.getActiveLanguageTag(context)
                        viewModel.refreshHealthAndPlugins()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val effectiveLanguageTag = remember(activeLanguageTag) {
                if (activeLanguageTag == "system") {
                    Locale.getDefault().toLanguageTag().ifBlank { "en" }
                } else {
                    activeLanguageTag
                }
            }
            val isRtl = remember(effectiveLanguageTag) {
                LocaleController.isRtlLanguage(effectiveLanguageTag)
            }
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (preferences.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }

            AutomateTasksTheme(darkTheme = darkTheme, isRtl = isRtl) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        AutomateTasksRoot(
                            viewModel = viewModel,
                            activeLanguageTag = activeLanguageTag,
                            effectiveLanguageTag = effectiveLanguageTag,
                            onSelectLanguage = { selectedTag ->
                                LocaleController.applyAppLocale(context, selectedTag)
                                activeLanguageTag = selectedTag
                                viewModel.syncLanguagePreference(selectedTag)
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                    recreate()
                                }
                            },
                            onRequestBatteryExemption = { openBatteryExemptionSettings() },
                            onOpenAccessibilitySettings = { openAccessibilitySettings() },
                            onOpenAppInfoSettings = { openAppInfoSettings() },
                            permissionRefreshTick = permissionRefreshTick,
                            onRequestPermissionStatus = { requestPermissionStatus(it) },
                            onRequestAllRuntimePermissions = { requestAllMissingRuntimePermissions() },
                        )

                        val pendingConfirm by com.automatetasks.app.runtime.engine.InFlowDialogBus
                            .pendingRequest.collectAsStateWithLifecycle()
                        pendingConfirm?.let { req ->
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = {
                                    com.automatetasks.app.runtime.engine.InFlowDialogBus.resolve(req.id, false)
                                },
                                title = { Text(req.title) },
                                text = { Text(req.body) },
                                confirmButton = {
                                    androidx.compose.material3.Button(
                                        onClick = {
                                            com.automatetasks.app.runtime.engine.InFlowDialogBus.resolve(req.id, true)
                                        },
                                    ) {
                                        Text("Confirm")
                                    }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            com.automatetasks.app.runtime.engine.InFlowDialogBus.resolve(req.id, false)
                                        },
                                    ) {
                                        Text("Cancel")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionRefreshTick++
        viewModel.refreshHealth()
    }

    private fun promptInitialNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        val prefs = getSharedPreferences("kriya_permissions_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("prompted_post_notifications", false)) {
            prefs.edit().putBoolean("prompted_post_notifications", true).apply()
            runtimePermissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun requestPermissionStatus(status: AppPermissionStatus) {
        if (status.kind == AppPermissionKind.RUNTIME_GROUP) {
            val perms = status.manifestPermissions.toTypedArray()
            if (perms.isNotEmpty()) {
                runtimePermissionsLauncher.launch(perms)
            } else {
                openAppInfoSettings()
            }
        } else {
            AppPermissionManager.openSpecialPermissionSettings(this, status.kind)
        }
    }

    private fun requestAllMissingRuntimePermissions() {
        val missing = AppPermissionManager.missingRuntimePermissions(this)
        if (missing.isNotEmpty()) {
            runtimePermissionsLauncher.launch(missing.toTypedArray())
        } else {
            Toast.makeText(this, "All runtime permissions granted", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBatteryExemptionSettings() {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(directIntent) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    private fun openAccessibilitySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    private fun openAppInfoSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(intent) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(launchIntent: Intent?) {
        val action = launchIntent?.action
        if (action == android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED ||
            action == android.nfc.NfcAdapter.ACTION_TECH_DISCOVERED ||
            action == android.nfc.NfcAdapter.ACTION_TAG_DISCOVERED
        ) {
            val tagId = launchIntent.getByteArrayExtra(android.nfc.NfcAdapter.EXTRA_ID)
                ?.joinToString("") { "%02X".format(it) }
                .orEmpty()
            @Suppress("DEPRECATION")
            val rawMsgs = launchIntent.getParcelableArrayExtra(android.nfc.NfcAdapter.EXTRA_NDEF_MESSAGES)
            val ndefText = rawMsgs
                ?.mapNotNull { it as? android.nfc.NdefMessage }
                ?.flatMap { it.records.toList() }
                ?.joinToString(" ") { record ->
                    val payloadBytes = record.payload
                    if (payloadBytes.size > 1 && record.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN) {
                        val langLen = payloadBytes[0].toInt() and 0x3F
                        if (1 + langLen <= payloadBytes.size) {
                            String(payloadBytes, 1 + langLen, payloadBytes.size - 1 - langLen, Charsets.UTF_8)
                        } else {
                            String(payloadBytes, Charsets.UTF_8)
                        }
                    } else {
                        String(payloadBytes, Charsets.UTF_8)
                    }
                }
                .orEmpty()
                .trim()
            com.automatetasks.app.runtime.service.AutomationForegroundService.onTriggerDispatched?.invoke(
                "trg_nfc_scanned",
                mapOf(
                    "tagId" to tagId,
                    "nfcPayload" to ndefText,
                ),
            )
            launchIntent.action = null
            return
        }
        val dataUri = launchIntent?.data
        if (dataUri != null && dataUri.scheme == "kriya") {
            if (dataUri.host == "oauth") {
                val app = application as AutomateTasksApp
                lifecycleScope.launch {
                    val exchanged = com.automatetasks.app.core.auth.OAuth2ConnectorManager.handleRedirectUri(dataUri)
                    if (exchanged != null) {
                        val (connectorId, token) = exchanged
                        val existing = app.repository.preferences.value.pluginCredentials[connectorId].orEmpty()
                        viewModel.savePluginCredentials(connectorId, existing + ("accessToken" to token))
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Connected $connectorId via OAuth2",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            } else {
                viewModel.handleDeepLinkUri(dataUri)
            }
            launchIntent.data = null
            return
        }
        val linkedRuleId = launchIntent?.getStringExtra("linked_rule_id")?.takeIf { it.isNotBlank() } ?: return
        viewModel.testRuleById(linkedRuleId)
        launchIntent.removeExtra("linked_rule_id")
    }
}

@Composable
private fun AutomateTasksRoot(
    viewModel: AutomationViewModel,
    activeLanguageTag: String,
    effectiveLanguageTag: String,
    onSelectLanguage: (String) -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    permissionRefreshTick: Int = 0,
    onRequestPermissionStatus: (AppPermissionStatus) -> Unit = {},
    onRequestAllRuntimePermissions: () -> Unit = {},
) {
    val context = LocalContext.current
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val widgets by viewModel.widgets.collectAsStateWithLifecycle()
    val scenes by viewModel.scenes.collectAsStateWithLifecycle()
    val communityFlows by viewModel.communityFlows.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    val activeFiberCount by viewModel.activeFiberCount.collectAsStateWithLifecycle()
    val activeDifferentials by viewModel.activeDifferentials.collectAsStateWithLifecycle()
    val observedVariables by viewModel.observedVariables.collectAsStateWithLifecycle()
    val traceEvents by viewModel.traceEvents.collectAsStateWithLifecycle()
    val installedTemplateIds by viewModel.installedTemplateIds.collectAsStateWithLifecycle()
    val installedConnectorBlocks by viewModel.installedConnectorBlocks.collectAsStateWithLifecycle()
    val healthSnapshot by viewModel.healthSnapshot.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isWebhookRunning by viewModel.isWebhookRunning.collectAsStateWithLifecycle()
    val webhookPort by viewModel.webhookPort.collectAsStateWithLifecycle()

    val isEditorOpen by viewModel.isEditorOpen.collectAsStateWithLifecycle()
    val isLinearMode by viewModel.isLinearMode.collectAsStateWithLifecycle()
    val focusedNodeId by viewModel.focusedNodeId.collectAsStateWithLifecycle()
    val connectingFromId by viewModel.connectingFromId.collectAsStateWithLifecycle()
    val editorRule by viewModel.syncController.currentRule.collectAsStateWithLifecycle()
    val flowchartProjection by viewModel.syncController.flowchartProjection.collectAsStateWithLifecycle()
    val linearCardProjection by viewModel.syncController.linearCardProjection.collectAsStateWithLifecycle()
    val canUndo by viewModel.syncController.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.syncController.canRedo.collectAsStateWithLifecycle()
    val activeNodeIds by viewModel.activeNodeIds.collectAsStateWithLifecycle()
    val traversedWires by viewModel.traversedWires.collectAsStateWithLifecycle()
    val nodeDurationsMs by viewModel.latestNodeDurationsMs.collectAsStateWithLifecycle()
    val discoveredPlugins by viewModel.discoveredPlugins.collectAsStateWithLifecycle()

    val isAiModalOpen by viewModel.isAiModalOpen.collectAsStateWithLifecycle()
    val aiModalInitialTab by viewModel.aiModalInitialTab.collectAsStateWithLifecycle()
    val selectedAiBackend by viewModel.selectedAiBackend.collectAsStateWithLifecycle()
    val isAiCompiling by viewModel.isAiCompiling.collectAsStateWithLifecycle()
    val aiDraft by viewModel.aiDraft.collectAsStateWithLifecycle()

    var isFabExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(activeTab, isEditorOpen) {
        isFabExpanded = false
    }

    val activeDifferentialRuleIds = remember(activeDifferentials) {
        activeDifferentials.mapTo(HashSet()) { it.ruleId }
    }
    val sampleWebhookUrl = remember(rules, isWebhookRunning, webhookPort, preferences.webhookPort) {
        val sampleId = rules.firstOrNull()?.ruleId ?: "example_rule_id"
        val resolvedPort = if (webhookPort > 0) webhookPort else preferences.webhookPort
        viewModel.app.webhookServer.endpointUrlForRule(ruleId = sampleId, port = resolvedPort)
    }

    BackHandler(enabled = isEditorOpen) {
        viewModel.closeEditor()
    }

    if (isEditorOpen) {
        WorkflowEditorScreen(
            rule = editorRule,
            flowchartProjection = flowchartProjection,
            linearCardProjection = linearCardProjection,
            isLinearMode = isLinearMode,
            canUndo = canUndo,
            canRedo = canRedo,
            activeNodeIds = activeNodeIds,
            traversedWires = traversedWires,
            nodeDurationsMs = nodeDurationsMs,
            activeDifferentials = activeDifferentials,
            variables = observedVariables,
            discoveredPlugins = discoveredPlugins,
            focusedNodeId = focusedNodeId,
            connectingFromId = connectingFromId,
            onBack = viewModel::closeEditor,
            onSave = viewModel::saveCurrentRule,
            onTestRule = viewModel::testCurrentRule,
            onToggleMode = viewModel::toggleEditorMode,
            onUpdateTitle = viewModel::updateRuleTitle,
            onCycleCollisionPolicy = viewModel::cycleCollisionPolicy,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onSelectBlockToAdd = viewModel::addBlockToRule,
            onStartConnect = viewModel::startConnect,
            onConnectTo = viewModel::connectNodes,
            onMoveElement = viewModel::moveElement,
            onToggleRestore = viewModel::toggleRestoreOnDeactivate,
            onTestNode = viewModel::testNode,
            onRemoveTrigger = viewModel::removeTrigger,
            onCycleConstraintOperator = viewModel::cycleConstraintOperator,
            onRemoveConstraint = viewModel::removeConstraint,
            onDeleteNode = viewModel::deleteNode,
            onJumpToFlowchartNode = viewModel::jumpToFlowchartNode,
            modifier = Modifier.fillMaxSize(),
            extraBlockDefinitions = installedConnectorBlocks,
            onDisconnectWire = viewModel::disconnectWire,
            onUpdateTrigger = viewModel::updateTrigger,
            onUpdateConstraint = viewModel::updateConstraint,
            onUpdateDagNode = viewModel::updateDagNode,
            onCycleWireLabel = viewModel::cycleWireLabel,
            onOpenPermissionSettings = onOpenAppInfoSettings,
            isAccessibilityEnabled = healthSnapshot.isAccessibilityEnabled,
            isShizukuReady = healthSnapshot.isShizukuReady,
            hasWriteSecureSettings = healthSnapshot.hasWriteSecureSettings,
            permissionRefreshTick = permissionRefreshTick,
            onRequestPermissionStatus = onRequestPermissionStatus,
        )
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                AppBottomNavigationBar(
                    activeTab = activeTab,
                    onSelectTab = { tab ->
                        isFabExpanded = false
                        viewModel.selectTab(tab)
                    },
                )
            },
        ) { innerPadding ->
            val tabs = PrimaryTab.entries
            val pagerState = rememberPagerState(
                initialPage = tabs.indexOf(activeTab).coerceAtLeast(0),
                pageCount = { tabs.size },
            )
            LaunchedEffect(activeTab) {
                val targetPage = tabs.indexOf(activeTab)
                if (targetPage >= 0 && pagerState.currentPage != targetPage) {
                    pagerState.animateScrollToPage(targetPage)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.collect { page ->
                    val swipedTab = tabs.getOrNull(page)
                    if (swipedTab != null && swipedTab != activeTab) {
                        viewModel.selectTab(swipedTab)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 3,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (tabs[page]) {
                    PrimaryTab.HOME -> androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        AppTopBar()
                        HomeDashboardScreen(
                            rules = rules,
                            activeFiberCount = activeFiberCount,
                            activeDifferentialRuleIds = activeDifferentialRuleIds,
                            suggestedTemplates = viewModel.suggestedTemplates,
                            activeLanguageTag = effectiveLanguageTag,
                            searchQuery = searchQuery,
                            onSearchChange = viewModel::updateSearchQuery,
                            onOpenRule = viewModel::openRule,
                            onToggleRuleEnabled = viewModel::toggleRuleEnabled,
                            onTestRule = viewModel::testRuleById,
                            onDeleteRule = viewModel::deleteRule,
                            onInstallSuggestedTemplate = { template ->
                                viewModel.installTemplate(template, emptyMap(), effectiveLanguageTag)
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onShareRule = { rule -> viewModel.shareRulePost(context, rule) },
                        )
                    }

                    PrimaryTab.EXPLORE -> ExploreScreen(
                        activeLanguageTag = effectiveLanguageTag,
                        userRules = rules,
                        communityFlows = communityFlows,
                        installedTemplateIds = installedTemplateIds,
                        starredTemplateIds = preferences.starredTemplateIds,
                        installedConnectorIds = preferences.installedConnectorIds,
                        onInstallTemplate = { template, args ->
                            viewModel.installTemplate(template, args, effectiveLanguageTag)
                        },
                        onToggleStarTemplate = viewModel::toggleStarTemplate,
                        onCopyCommunityFlow = viewModel::copyCommunityFlow,
                        onToggleStarCommunityFlow = viewModel::toggleStarCommunityFlow,
                        onPublishCustomFlow = viewModel::publishCustomFlow,
                        onToggleInstallConnector = viewModel::toggleInstallConnector,
                        modifier = Modifier.fillMaxSize(),
                        pluginCredentials = preferences.pluginCredentials,
                        onSavePluginCredentials = viewModel::savePluginCredentials,
                    )

                    PrimaryTab.WIDGETS -> WidgetsScenesScreen(
                        rules = rules,
                        widgets = widgets,
                        scenes = scenes,
                        onSaveWidget = viewModel::saveWidget,
                        onDeleteWidget = viewModel::deleteWidget,
                        onPinWidgetToHome = { widget -> pinWidgetToHome(context, widget) },
                        onSaveScene = viewModel::saveScene,
                        onDeleteScene = viewModel::deleteScene,
                        onRunLinkedRule = viewModel::testRuleById,
                        modifier = Modifier.fillMaxSize(),
                        onShareWidget = { widget -> viewModel.shareWidgetPost(context, widget) },
                    )

                    PrimaryTab.PROFILE -> ProfileScreen(
                        preferences = preferences,
                        activeLanguageTag = activeLanguageTag,
                        health = healthSnapshot,
                        isWebhookRunning = isWebhookRunning,
                        sampleWebhookUrl = sampleWebhookUrl,
                        activeDifferentials = activeDifferentials,
                        observedVariables = observedVariables,
                        traceEvents = traceEvents,
                        installedConnectorCount = preferences.installedConnectorIds.size,
                        onSelectThemeMode = viewModel::selectThemeMode,
                        onSelectLanguage = onSelectLanguage,
                        onRequestBatteryExemption = onRequestBatteryExemption,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenAppInfoSettings = onOpenAppInfoSettings,
                        onToggleWebhookServer = viewModel::toggleWebhookServer,
                        onUpdateAiConfig = viewModel::updateAiConfig,
                        onUpdateSafetySettings = viewModel::updateSafetySettings,
                        onExportBackupJson = viewModel::exportBackupJson,
                        onImportBackupJson = viewModel::importBackupJson,
                        onClearTraceLogs = viewModel::clearDebuggerLogs,
                        onJumpToRuleNode = viewModel::jumpToRuleNode,
                        onOpenPluginsInExplore = { viewModel.selectTab(PrimaryTab.EXPLORE) },
                        modifier = Modifier.fillMaxSize(),
                        authState = authState,
                        cloudSyncState = cloudSyncState,
                        isSqliteActive = viewModel.isSqliteActive,
                        onSignInWithGoogle = { viewModel.signInWithGoogle(context) },
                        onSignUpWithEmail = viewModel::signUpWithEmail,
                        onSignInWithEmail = viewModel::signInWithEmail,
                        onSignOut = { viewModel.signOut(context) },
                        onSyncCloudNow = viewModel::syncCloudNow,
                        onUpdateGoogleWebClientId = viewModel::updateGoogleWebClientId,
                        onUpdateLocalProfile = viewModel::updateLocalProfile,
                        onTogglePremiumPlan = viewModel::togglePremiumPlan,
                        permissionRefreshTick = permissionRefreshTick,
                        onRequestPermissionStatus = onRequestPermissionStatus,
                        onRequestAllRuntimePermissions = onRequestAllRuntimePermissions,
                    )
                    }
                }

                if (isFabExpanded) {
                    BackHandler { isFabExpanded = false }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { isFabExpanded = false },
                            ),
                    )
                }

                FloatingSpeedDialFab(
                    expanded = isFabExpanded,
                    onExpandedChange = { isFabExpanded = it },
                    onAiModeClick = {
                        isFabExpanded = false
                        viewModel.openAiAssistant(initialTab = 0)
                    },
                    onManualModeClick = {
                        isFabExpanded = false
                        viewModel.createAndOpenNewRule()
                    },
                    onImportClick = {
                        isFabExpanded = false
                        viewModel.openAiAssistant(initialTab = 1)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp),
                )
            }
        }
    }

    if (isAiModalOpen) {
        AiFlowAssistantModal(
            selectedBackend = selectedAiBackend,
            isCompiling = isAiCompiling,
            draft = aiDraft,
            onSelectBackend = viewModel::selectAiBackend,
            onCompileGoal = { prompt -> viewModel.compileAiGoal(prompt, effectiveLanguageTag) },
            onTranslateRecipe = { recipe ->
                viewModel.translateAiRecipe(recipe, effectiveLanguageTag)
            },
            onOpenDraftInCanvas = viewModel::openAiDraftInCanvas,
            onDismiss = viewModel::dismissAiModal,
            initialTabIndex = aiModalInitialTab,
        )
    }
}

@Composable
private fun AppTopBar() {
    val context = LocalContext.current
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val appIconBitmap = remember(context) {
        runCatching {
            context.packageManager.getApplicationIcon(context.applicationInfo)
                .toBitmap(96, 96)
                .asImageBitmap()
        }.getOrNull()
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (appIconBitmap != null) {
                    Image(
                        bitmap = appIconBitmap,
                        contentDescription = null,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(
                modifier = Modifier.align(Alignment.BottomCenter),
                color = hairlineColor,
            )
        }
    }
}

@Composable
private fun AppBottomNavigationBar(
    activeTab: PrimaryTab,
    onSelectTab: (PrimaryTab) -> Unit,
) {
    val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    Box(modifier = Modifier.fillMaxWidth()) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
        ) {
            NavigationBarItem(
                selected = activeTab == PrimaryTab.HOME,
                onClick = { onSelectTab(PrimaryTab.HOME) },
                icon = {
                    Icon(
                        imageVector = AppIcons.Home,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.nav_home),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            NavigationBarItem(
                selected = activeTab == PrimaryTab.EXPLORE,
                onClick = { onSelectTab(PrimaryTab.EXPLORE) },
                icon = {
                    Icon(
                        imageVector = AppIcons.Explore,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.nav_explore),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            NavigationBarItem(
                selected = activeTab == PrimaryTab.WIDGETS,
                onClick = { onSelectTab(PrimaryTab.WIDGETS) },
                icon = {
                    Icon(
                        imageVector = AppIcons.Widgets,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.nav_widgets),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            NavigationBarItem(
                selected = activeTab == PrimaryTab.PROFILE,
                onClick = { onSelectTab(PrimaryTab.PROFILE) },
                icon = {
                    Icon(
                        imageVector = AppIcons.Profile,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.nav_profile),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        HorizontalDivider(
            modifier = Modifier.align(Alignment.TopCenter),
            color = hairlineColor,
        )
    }
}

@Composable
private fun languageDisplayLabel(tag: String): String {
    val primary = tag.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    return when (primary) {
        "system", "" -> stringResource(R.string.lang_system)
        "en" -> stringResource(R.string.lang_en)
        "de" -> stringResource(R.string.lang_de)
        "ar" -> stringResource(R.string.lang_ar)
        "he", "iw" -> stringResource(R.string.lang_he)
        else -> tag
    }
}

private fun isLocaleSelected(activeTag: String, candidateTag: String): Boolean {
    val activePrimary = activeTag.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    val candidatePrimary = candidateTag.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    if (activePrimary == "iw" && candidatePrimary == "he") return true
    return activePrimary == candidatePrimary
}

private fun pinWidgetToHome(context: Context, widget: HomeWidgetSpec) {
    when (com.automatetasks.app.runtime.widget.KriyaAppWidgetProvider.requestPinWidget(context, widget)) {
        com.automatetasks.app.runtime.widget.PinRequestOutcome.PROMPT_SHOWN -> {
            Toast.makeText(
                context,
                R.string.widget_pin_prompt_shown,
                Toast.LENGTH_LONG,
            ).show()
        }

        com.automatetasks.app.runtime.widget.PinRequestOutcome.ALREADY_PINNED_UPDATED -> {
            Toast.makeText(
                context,
                R.string.widget_pinned_confirmed,
                Toast.LENGTH_SHORT,
            ).show()
        }

        com.automatetasks.app.runtime.widget.PinRequestOutcome.LAUNCHER_UNSUPPORTED -> {
            Toast.makeText(
                context,
                R.string.widget_pin_unsupported,
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
