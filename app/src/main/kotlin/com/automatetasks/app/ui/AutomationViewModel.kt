package com.automatetasks.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.automatetasks.app.AutomateTasksApp
import com.automatetasks.app.core.auth.AuthState
import com.automatetasks.app.core.cloud.CloudSyncState
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.CollisionPolicy
import com.automatetasks.app.core.model.CommunityFlowItem
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.SimpleSceneSpec
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.plugins.AppConnectorRegistry
import com.automatetasks.app.core.projection.RuleSyncController
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.core.storage.AppPreferences
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.i18n.LocaleController
import com.automatetasks.app.runtime.ai.AiBackend
import com.automatetasks.app.runtime.ai.CompiledFlowDraft
import com.automatetasks.app.runtime.engine.TraceEvent
import com.automatetasks.app.runtime.plugin.DiscoveredPlugin
import com.automatetasks.app.runtime.plugin.LegacyPluginHost
import com.automatetasks.app.runtime.privilege.HealthSnapshot
import com.automatetasks.app.templates.StarterTemplate
import com.automatetasks.app.templates.StarterTemplatesCatalog
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PrimaryTab {
    HOME,
    EXPLORE,
    WIDGETS,
    PROFILE,
}

class AutomationViewModel(val app: AutomateTasksApp) : ViewModel() {

    val syncController: RuleSyncController = RuleSyncController()

    private val _activeTab = MutableStateFlow(PrimaryTab.HOME)
    val activeTab: StateFlow<PrimaryTab> = _activeTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFolder = MutableStateFlow<String?>(null)
    val selectedFolder: StateFlow<String?> = _selectedFolder.asStateFlow()

    private val _isEditorOpen = MutableStateFlow(false)
    val isEditorOpen: StateFlow<Boolean> = _isEditorOpen.asStateFlow()

    private val _isLinearMode = MutableStateFlow(false)
    val isLinearMode: StateFlow<Boolean> = _isLinearMode.asStateFlow()

    private val _focusedNodeId = MutableStateFlow<String?>(null)
    val focusedNodeId: StateFlow<String?> = _focusedNodeId.asStateFlow()

    private val _connectingFromId = MutableStateFlow<String?>(null)
    val connectingFromId: StateFlow<String?> = _connectingFromId.asStateFlow()

    private val _isAiModalOpen = MutableStateFlow(false)
    val isAiModalOpen: StateFlow<Boolean> = _isAiModalOpen.asStateFlow()

    private val _aiModalInitialTab = MutableStateFlow(0)
    val aiModalInitialTab: StateFlow<Int> = _aiModalInitialTab.asStateFlow()

    private val _selectedAiBackend = MutableStateFlow(
        parseAiBackend(app.repository.preferences.value.aiBackend),
    )
    val selectedAiBackend: StateFlow<AiBackend> = _selectedAiBackend.asStateFlow()

    private val _isAiCompiling = MutableStateFlow(false)
    val isAiCompiling: StateFlow<Boolean> = _isAiCompiling.asStateFlow()

    private val _aiDraft = MutableStateFlow<CompiledFlowDraft?>(null)
    val aiDraft: StateFlow<CompiledFlowDraft?> = _aiDraft.asStateFlow()

    val rules: StateFlow<List<AutomationRuleAST>> = app.repository.rules
    val preferences: StateFlow<AppPreferences> = app.repository.preferences
    val widgets: StateFlow<List<HomeWidgetSpec>> = app.repository.widgets
    val scenes: StateFlow<List<SimpleSceneSpec>> = app.repository.scenes
    val communityFlows: StateFlow<List<CommunityFlowItem>> = app.repository.communityFlows
    val authState: StateFlow<AuthState> = app.authManager.authState
    val cloudSyncState: StateFlow<CloudSyncState> = app.cloudSyncRepository.syncState
    val isSqliteActive: Boolean get() = app.repository.isSqliteActive
    val installedConnectorBlocks: StateFlow<List<BlockDefinition>> = app.repository.preferences
        .map { prefs -> AppConnectorRegistry.blocksForInstalled(prefs.installedConnectorIds) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppConnectorRegistry.blocksForInstalled(
                app.repository.preferences.value.installedConnectorIds,
            ),
        )
    val suggestedTemplates: List<StarterTemplate> = StarterTemplatesCatalog.allTemplates().take(8)
    val activeFiberCount: StateFlow<Int> = app.fiberScheduler.activeFiberCount

    init {
        viewModelScope.launch {
            if (app.cloudSyncRepository.isCloudAvailable()) {
                app.cloudSyncRepository.fetchCommunityFlowsFromCloud()
                (app.authManager.authState.value as? AuthState.SignedIn)?.user?.let { user ->
                    app.cloudSyncRepository.syncAll(user)
                }
            }
        }
    }
    val activeDifferentials: StateFlow<List<StateDifferentialEntry>> =
        app.stateSnapshotManager.activeDifferentials
    val observedVariables: StateFlow<List<AutomationVariable<*>>> =
        app.variableEngine.observedVariables
    val traceEvents: StateFlow<List<TraceEvent>> = app.executionInspector.events
    val activeNodeIds: StateFlow<Set<String>> = app.executionInspector.activeNodeIds
    val traversedWires: StateFlow<Set<Pair<String, String>>> =
        app.executionInspector.traversedWires
    val latestNodeDurationsMs: StateFlow<Map<String, Long>> =
        app.executionInspector.latestNodeDurationsMs
    val isWebhookRunning: StateFlow<Boolean> = app.webhookServer.isRunning
    val webhookPort: StateFlow<Int> = app.webhookServer.activePort

    private val _manuallyInstalledTemplateIds = MutableStateFlow<Set<String>>(emptySet())
    val installedTemplateIds: StateFlow<Set<String>> = app.repository.rules
        .map { savedRules ->
            savedRules.mapTo(HashSet()) { it.ruleId } + _manuallyInstalledTemplateIds.value
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = app.repository.rules.value.mapTo(HashSet()) { it.ruleId },
        )

    private val _discoveredPlugins = MutableStateFlow<List<DiscoveredPlugin>>(emptyList())
    val discoveredPlugins: StateFlow<List<DiscoveredPlugin>> = _discoveredPlugins.asStateFlow()

    private val _healthSnapshot = MutableStateFlow(app.healthMonitor.captureSnapshot())
    val healthSnapshot: StateFlow<HealthSnapshot> = _healthSnapshot.asStateFlow()

    init {
        refreshHealthAndPlugins()
    }

    fun selectTab(tab: PrimaryTab) {
        _activeTab.value = tab
        if (tab == PrimaryTab.PROFILE) {
            refreshHealth()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectFolder(folder: String?) {
        _selectedFolder.value = folder
    }

    fun refreshHealthAndPlugins() {
        refreshHealth()
        viewModelScope.launch {
            val plugins = withContext(Dispatchers.IO) {
                runCatching { LegacyPluginHost.scanInstalledPlugins(app) }.getOrDefault(emptyList())
            }
            _discoveredPlugins.value = plugins
        }
    }

    fun refreshHealth() {
        _healthSnapshot.value = app.healthMonitor.captureSnapshot()
    }

    fun syncLanguagePreference(languageTag: String) {
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(languageTag = languageTag) }
        }
    }

    fun createAndOpenNewRule() {
        createNewRule()
    }

    fun createNewRule() {
        val activeTag = LocaleController.getActiveLanguageTag(app)
        val locale = if (activeTag == "system") "en" else activeTag
        val newRule = AutomationRuleAST(
            ruleId = UUID.randomUUID().toString(),
            metadata = RuleMetadata(
                title = "Untitled Rule",
                createdLocale = locale,
            ),
            triggers = emptyList(),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = emptyList(),
                nodes = emptyList(),
                edges = emptyList(),
            ),
        )
        syncController.loadRule(newRule)
        _focusedNodeId.value = null
        _connectingFromId.value = null
        _isEditorOpen.value = true
    }

    fun openRule(ruleId: String) {
        val rule = app.repository.getRule(ruleId) ?: return
        syncController.loadRule(rule)
        _focusedNodeId.value = null
        _connectingFromId.value = null
        _isEditorOpen.value = true
    }

    fun closeEditor() {
        _isEditorOpen.value = false
        _focusedNodeId.value = null
        _connectingFromId.value = null
    }

    fun saveCurrentRule() {
        val current = syncController.currentRule.value
        viewModelScope.launch {
            app.repository.upsertRule(current)
            (app.authManager.authState.value as? AuthState.SignedIn)?.user?.let { user ->
                app.cloudSyncRepository.syncAll(user)
            }
        }
    }

    fun toggleRuleEnabled(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            app.repository.setRuleEnabled(ruleId, enabled)
            if (!enabled) {
                app.fiberScheduler.deactivateRuleState(ruleId)
            }
            com.automatetasks.app.runtime.widget.KriyaAppWidgetProvider.refreshAllWidgets(app)
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            app.fiberScheduler.deactivateRuleState(ruleId)
            app.repository.deleteRule(ruleId)
            if (_isEditorOpen.value && syncController.currentRule.value.ruleId == ruleId) {
                closeEditor()
            }
        }
    }

    fun testRuleById(ruleId: String) {
        val rule = app.repository.getRule(ruleId) ?: return
        app.fiberScheduler.triggerRule(
            rule = rule,
            eventPayload = mapOf("source" to "manual_test"),
            skipConstraints = true,
        )
        viewModelScope.launch {
            app.cloudSyncRepository.recordPostInteraction(ruleId, "runCount")
        }
    }

    fun testCurrentRule() {
        val current = syncController.currentRule.value
        app.fiberScheduler.triggerRule(
            rule = current,
            eventPayload = mapOf("source" to "editor_test"),
            skipConstraints = true,
        )
    }

    fun testNode(nodeId: String) {
        app.fiberScheduler.testSingleNode(syncController.currentRule.value, nodeId)
    }

    fun toggleEditorMode(linear: Boolean) {
        _isLinearMode.value = linear
        _connectingFromId.value = null
    }

    fun updateRuleTitle(title: String) {
        syncController.updateMetadata { it.copy(title = title) }
    }

    fun cycleCollisionPolicy() {
        syncController.updateMetadata { metadata ->
            val nextPolicy = when (metadata.collisionPolicy) {
                CollisionPolicy.ABORT_NEW -> CollisionPolicy.ABORT_EXISTING
                CollisionPolicy.ABORT_EXISTING -> CollisionPolicy.RUN_BOTH_TOGETHER
                CollisionPolicy.RUN_BOTH_TOGETHER -> CollisionPolicy.ABORT_NEW
            }
            metadata.copy(collisionPolicy = nextPolicy)
        }
    }

    fun undo() {
        syncController.undo()
    }

    fun redo() {
        syncController.redo()
    }

    fun addBlockToRule(block: BlockDefinition, explicitKind: NodeKind?) {
        val current = syncController.currentRule.value
        val effectiveKind = explicitKind ?: block.defaultKind

        when {
            effectiveKind == NodeKind.TRIGGER || (explicitKind == null && block.isTrigger) -> {
                val trigger = TriggerSpec(
                    id = "trg_${shortId()}",
                    blockTypeKey = block.key,
                    parameters = block.defaultParameters,
                    position = CanvasPosition(
                        x = 64f,
                        y = 80f + current.triggers.size * 124f,
                    ),
                )
                syncController.addTrigger(trigger)
            }

            effectiveKind == NodeKind.CONDITION &&
                (explicitKind == NodeKind.CONDITION || !block.key.startsWith("flw_")) -> {
                val constraint = ConstraintSpec(
                    id = "cnd_${shortId()}",
                    blockTypeKey = block.key,
                    operator = LogicOperator.AND,
                    negated = false,
                    powerTier = block.powerTier,
                    parameters = block.defaultParameters,
                    position = CanvasPosition(
                        x = 64f,
                        y = 220f + current.constraints.size * 124f,
                    ),
                )
                syncController.addConstraint(constraint)
            }

            else -> {
                val existingNodes = current.executionGraph.nodes
                val nodeKind = if (explicitKind == NodeKind.ACTION) {
                    block.defaultKind.takeUnless { it == NodeKind.TRIGGER } ?: NodeKind.ACTION
                } else {
                    block.defaultKind
                }
                val newNode = DagNode(
                    id = "node_${shortId()}",
                    kind = nodeKind,
                    blockTypeKey = block.key,
                    parameters = block.defaultParameters,
                    restoreOnDeactivate = block.supportsRestore,
                    actionGroup = block.actionGroup,
                    position = CanvasPosition(
                        x = 340f + existingNodes.size * 240f,
                        y = 140f,
                    ),
                )
                val connectFromId = _connectingFromId.value
                    ?: existingNodes.lastOrNull()?.id?.takeIf { _isLinearMode.value }
                syncController.addDagNode(node = newNode, connectFromNodeId = connectFromId)
                _connectingFromId.value = null
            }
        }
    }

    fun startConnect(nodeId: String?) {
        _connectingFromId.value = nodeId
    }

    fun connectNodes(fromNodeId: String, toNodeId: String) {
        syncController.connectNodes(fromNodeId = fromNodeId, toNodeId = toNodeId)
        _connectingFromId.value = null
    }

    fun moveElement(elementId: String, position: CanvasPosition) {
        syncController.moveElementPosition(elementId, position, recordUndo = false)
    }

    fun toggleRestoreOnDeactivate(nodeId: String) {
        syncController.toggleRestoreOnDeactivate(nodeId)
    }

    fun removeTrigger(triggerId: String) {
        syncController.removeTrigger(triggerId)
    }

    fun updateTrigger(trigger: TriggerSpec) {
        syncController.updateTrigger(trigger)
    }

    fun updateConstraint(constraint: ConstraintSpec) {
        syncController.updateConstraint(constraint)
    }

    fun updateDagNode(node: DagNode) {
        syncController.updateDagNode(node)
    }

    fun disconnectWire(fromId: String, toId: String) {
        syncController.disconnectEdge(fromNodeId = fromId, toNodeId = toId)
    }

    fun cycleWireLabel(fromId: String, toId: String, currentLabel: String) {
        val labels = listOf("next", "true", "false", "fork", "loop", "error")
        val idx = labels.indexOf(currentLabel.trim().lowercase())
        val nextLabel = labels[(idx + 1) % labels.size]
        syncController.updateEdgeLabel(
            fromNodeId = fromId,
            toNodeId = toId,
            newLabel = nextLabel,
        )
    }

    fun cycleConstraintOperator(constraint: ConstraintSpec) {
        val nextOperator = when (constraint.operator) {
            LogicOperator.AND -> LogicOperator.OR
            LogicOperator.OR -> LogicOperator.XOR
            LogicOperator.XOR -> LogicOperator.NOT
            LogicOperator.NOT -> LogicOperator.AND
        }
        syncController.updateConstraint(constraint.copy(operator = nextOperator))
    }

    fun removeConstraint(constraintId: String) {
        syncController.removeConstraint(constraintId)
    }

    fun deleteNode(nodeId: String) {
        if (_connectingFromId.value == nodeId) {
            _connectingFromId.value = null
        }
        if (_focusedNodeId.value == nodeId) {
            _focusedNodeId.value = null
        }
        val current = syncController.currentRule.value
        when {
            current.triggers.any { it.id == nodeId } -> syncController.removeTrigger(nodeId)
            current.constraints.any { it.id == nodeId } -> syncController.removeConstraint(nodeId)
            else -> syncController.removeDagNode(nodeId)
        }
    }

    fun jumpToFlowchartNode(nodeId: String) {
        _isLinearMode.value = false
        _focusedNodeId.value = nodeId
        _connectingFromId.value = null
    }

    fun jumpToRuleNode(ruleId: String, nodeId: String) {
        val rule = app.repository.getRule(ruleId) ?: return
        syncController.loadRule(rule)
        _isLinearMode.value = false
        _focusedNodeId.value = nodeId
        _connectingFromId.value = null
        _isEditorOpen.value = true
    }

    fun openAiAssistant(initialTab: Int = 0) {
        _aiModalInitialTab.value = initialTab
        _isAiModalOpen.value = true
    }

    fun openAiModal() {
        openAiAssistant(initialTab = 0)
    }

    fun dismissAiModal() {
        _isAiModalOpen.value = false
    }

    fun selectAiBackend(backend: AiBackend) {
        _selectedAiBackend.value = backend
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(aiBackend = backend.name) }
        }
    }

    fun compileAiGoal(prompt: String, localeTag: String = "en") {
        viewModelScope.launch {
            _isAiCompiling.value = true
            try {
                _aiDraft.value = app.aiRouter.compileGoalToAst(prompt = prompt, localeTag = localeTag)
            } finally {
                _isAiCompiling.value = false
            }
        }
    }

    fun translateAiRecipe(rawRecipe: String, localeTag: String = "en") {
        viewModelScope.launch {
            _isAiCompiling.value = true
            try {
                _aiDraft.value = app.aiRouter.translateRecipeToAst(
                    rawRecipeOrTaskerXml = rawRecipe,
                    localeTag = localeTag,
                )
            } finally {
                _isAiCompiling.value = false
            }
        }
    }

    fun openAiDraftInCanvas(ast: AutomationRuleAST) {
        val normalizedRule = if (ast.ruleId.isBlank()) {
            ast.copy(ruleId = UUID.randomUUID().toString())
        } else {
            ast
        }
        syncController.loadRule(normalizedRule)
        _isAiModalOpen.value = false
        _isLinearMode.value = false
        _focusedNodeId.value = null
        _connectingFromId.value = null
        _isEditorOpen.value = true
    }

    fun installTemplate(
        template: StarterTemplate,
        placeholderArgs: Map<String, String>,
        localeTag: String = "en",
    ) {
        viewModelScope.launch {
            val built = template.buildAst(placeholderArgs)
            val normalizedLocale = if (localeTag == "system") "en" else localeTag
            val localizedRule = built.copy(
                metadata = built.metadata.copy(
                    title = template.localizedTitle(normalizedLocale),
                    description = template.localizedSummary(normalizedLocale),
                    createdLocale = normalizedLocale,
                ),
            )
            app.repository.upsertRule(localizedRule)
            _manuallyInstalledTemplateIds.value =
                _manuallyInstalledTemplateIds.value + template.templateId
        }
    }

    fun toggleStarTemplate(templateId: String) {
        viewModelScope.launch {
            app.repository.updatePreferences { prefs ->
                val next = if (templateId in prefs.starredTemplateIds) {
                    prefs.starredTemplateIds - templateId
                } else {
                    prefs.starredTemplateIds + templateId
                }
                prefs.copy(starredTemplateIds = next)
            }
        }
    }

    fun toggleInstallConnector(connectorId: String) {
        viewModelScope.launch {
            app.repository.updatePreferences { prefs ->
                val next = if (connectorId in prefs.installedConnectorIds) {
                    prefs.installedConnectorIds - connectorId
                } else {
                    prefs.installedConnectorIds + connectorId
                }
                prefs.copy(installedConnectorIds = next)
            }
        }
    }

    fun savePluginCredentials(connectorId: String, credentials: Map<String, String>) {
        viewModelScope.launch {
            val cleaned = credentials
                .mapValues { (_, v) -> v.trim() }
                .filterValues { it.isNotEmpty() }
            app.repository.updatePreferences { prefs ->
                val updated = prefs.pluginCredentials.toMutableMap()
                if (cleaned.isEmpty()) {
                    updated.remove(connectorId)
                } else {
                    updated[connectorId] = cleaned
                }
                prefs.copy(pluginCredentials = updated)
            }
        }
    }

    fun copyCommunityFlow(item: CommunityFlowItem) {
        viewModelScope.launch {
            val copiedRule = item.ast.copy(
                ruleId = UUID.randomUUID().toString(),
                metadata = item.ast.metadata.copy(
                    title = item.ast.metadata.title.ifBlank { item.title },
                    description = item.ast.metadata.description.ifBlank { item.description },
                ),
            )
            app.repository.upsertRule(copiedRule)
            var updatedSaved: Set<String> = emptySet()
            app.repository.updatePreferences { prefs ->
                updatedSaved = prefs.savedCommunityFlowIds + item.flowId
                prefs.copy(savedCommunityFlowIds = updatedSaved)
            }
            val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            if (signedInUser != null) {
                app.cloudSyncRepository.recordCommunitySaveInCloud(signedInUser, item.flowId, updatedSaved)
                app.cloudSyncRepository.syncAll(signedInUser)
            }
        }
    }

    fun toggleStarCommunityFlow(flowId: String) {
        viewModelScope.launch {
            val existing = app.repository.communityFlows.value.firstOrNull { it.flowId == flowId }
            if (existing != null) {
                val alreadyLiked = flowId in app.repository.preferences.value.starredTemplateIds
                val increment = !alreadyLiked
                app.repository.toggleCommunityFlowStar(flowId = flowId, increment = increment)
                var updatedLiked: Set<String> = emptySet()
                app.repository.updatePreferences { prefs ->
                    updatedLiked = if (alreadyLiked) {
                        prefs.starredTemplateIds - flowId
                    } else {
                        prefs.starredTemplateIds + flowId
                    }
                    prefs.copy(starredTemplateIds = updatedLiked)
                }
                val newStarCount = if (increment) existing.starCount + 1 else (existing.starCount - 1).coerceAtLeast(0)
                val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
                if (signedInUser != null) {
                    app.cloudSyncRepository.toggleCommunityLikeInCloud(
                        user = signedInUser,
                        flowId = flowId,
                        newStarCount = newStarCount,
                        likedFlowIds = updatedLiked,
                    )
                }
            }
        }
    }

    fun publishCustomFlow(rule: AutomationRuleAST, authorName: String, categoryTag: String) {
        viewModelScope.launch {
            val prefs = app.repository.preferences.value
            val cleanAuthor = authorName.trim().let {
                if (it.isEmpty()) {
                    prefs.localProfileUsername.ifBlank { prefs.localProfileName }.ifBlank { "user" }
                        .let { u -> if (u.startsWith("@")) u else "@$u" }
                } else if (it.startsWith("@")) it else "@$it"
            }
            val cleanCategory = categoryTag.trim().ifEmpty { "Community" }
            val item = CommunityFlowItem(
                flowId = "comm_${shortId()}",
                authorName = cleanAuthor,
                title = rule.metadata.title.ifBlank { "Shared Flow" },
                description = rule.metadata.description.ifBlank { "Shared custom workflow" },
                categoryTag = cleanCategory,
                starCount = 1,
                isTrending = false,
                isPopular = false,
                accentHex = 0xFF4F46E5,
                ast = rule,
            )
            app.repository.publishCommunityFlow(item)
            val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            if (signedInUser != null) {
                app.cloudSyncRepository.publishCommunityFlowToCloud(
                    user = signedInUser,
                    item = item,
                    authorUsername = prefs.localProfileUsername.ifBlank { cleanAuthor.removePrefix("@") },
                )
            }
        }
    }

    fun signInWithGoogle(activityContext: android.content.Context) {
        viewModelScope.launch {
            val result = app.authManager.signInWithGoogle(activityContext)
            result.onSuccess { user ->
                app.cloudSyncRepository.syncAll(user)
                app.cloudSyncRepository.fetchCommunityFlowsFromCloud()
            }
        }
    }

    fun signUpWithEmail(username: String, displayName: String, email: String, password: String) {
        viewModelScope.launch {
            val cleanUsername = username.trim().removePrefix("@")
            val cleanName = displayName.trim().ifBlank { cleanUsername }
            val result = app.authManager.signUpWithEmail(cleanUsername, cleanName, email, password)
            result.onSuccess { user ->
                app.repository.updatePreferences {
                    it.copy(
                        localProfileUsername = cleanUsername,
                        localProfileName = cleanName,
                        localProfileEmail = user.email,
                    )
                }
                app.cloudSyncRepository.syncAll(user)
                app.cloudSyncRepository.fetchCommunityFlowsFromCloud()
            }
        }
    }

    fun signInWithEmail(email: String, password: String) {
        viewModelScope.launch {
            val result = app.authManager.signInWithEmail(email, password)
            result.onSuccess { user ->
                app.cloudSyncRepository.syncAll(user)
                app.cloudSyncRepository.fetchCommunityFlowsFromCloud()
            }
        }
    }

    fun signOut(activityContext: android.content.Context) {
        viewModelScope.launch {
            app.authManager.signOut(activityContext)
        }
    }

    fun syncCloudNow() {
        viewModelScope.launch {
            val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
                ?: return@launch
            app.cloudSyncRepository.syncAll(signedInUser)
            app.cloudSyncRepository.fetchCommunityFlowsFromCloud()
        }
    }

    fun updateGoogleWebClientId(clientId: String) {
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(googleWebClientId = clientId.trim()) }
        }
    }

    fun updateLocalProfile(
        name: String,
        email: String,
        username: String = "",
        bio: String = "",
    ) {
        viewModelScope.launch {
            val cleanName = name.trim()
            val cleanEmail = email.trim()
            val cleanUsername = username.trim().removePrefix("@")
            val cleanBio = bio.trim()
            app.repository.updatePreferences {
                it.copy(
                    localProfileName = cleanName,
                    localProfileEmail = cleanEmail,
                    localProfileUsername = cleanUsername.ifBlank { it.localProfileUsername },
                    localProfileBio = cleanBio,
                )
            }
            val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            if (signedInUser != null) {
                val prefs = app.repository.preferences.value
                app.cloudSyncRepository.saveUserProfileToCloud(
                    user = signedInUser,
                    username = prefs.localProfileUsername,
                    displayName = prefs.localProfileName,
                    bio = prefs.localProfileBio,
                    isPremium = prefs.isPremiumPlan,
                )
            }
        }
    }

    fun togglePremiumPlan(isPremium: Boolean) {
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(isPremiumPlan = isPremium) }
            val signedInUser = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            if (signedInUser != null) {
                val prefs = app.repository.preferences.value
                app.cloudSyncRepository.saveUserProfileToCloud(
                    user = signedInUser,
                    username = prefs.localProfileUsername,
                    displayName = prefs.localProfileName,
                    bio = prefs.localProfileBio,
                    isPremium = isPremium,
                )
            }
        }
    }

    fun saveWidget(widget: HomeWidgetSpec) {
        viewModelScope.launch {
            app.repository.upsertWidget(widget)
            com.automatetasks.app.runtime.widget.KriyaAppWidgetProvider.refreshAllWidgets(app)
            (app.authManager.authState.value as? AuthState.SignedIn)?.user?.let {
                app.cloudSyncRepository.syncAll(it)
            }
        }
    }

    fun deleteWidget(widgetId: String) {
        viewModelScope.launch {
            app.repository.deleteWidget(widgetId)
            com.automatetasks.app.runtime.widget.KriyaAppWidgetProvider.refreshAllWidgets(app)
        }
    }

    fun shareRulePost(context: android.content.Context, rule: AutomationRuleAST) {
        val shareUrl = "kriya://flow/${rule.ruleId}"
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, rule.metadata.title)
            putExtra(android.content.Intent.EXTRA_TEXT, "${rule.metadata.title}\n$shareUrl")
        }
        val chooser = android.content.Intent.createChooser(shareIntent, "Share Flow").apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }

        viewModelScope.launch {
            val user = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            val prefs = app.repository.preferences.value
            val authorName = user?.displayName?.ifBlank { null }
                ?: prefs.localProfileName.ifBlank { null }
                ?: "Kriya User"
            app.cloudSyncRepository.publishSharedPost(
                postType = "flow",
                itemId = rule.ruleId,
                title = rule.metadata.title,
                description = rule.metadata.description,
                payloadJson = com.automatetasks.app.core.model.AstJsonCodec.toJsonString(rule),
                authorName = authorName,
                authorUid = user?.uid,
            )
            app.cloudSyncRepository.recordPostInteraction(rule.ruleId, "shareCount")
        }
    }

    fun shareWidgetPost(context: android.content.Context, widget: HomeWidgetSpec) {
        val shareUrl = "kriya://widget/${widget.widgetId}"
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, widget.title)
            putExtra(android.content.Intent.EXTRA_TEXT, "${widget.title}\n$shareUrl")
        }
        val chooser = android.content.Intent.createChooser(shareIntent, "Share Widget").apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }

        viewModelScope.launch {
            val user = (app.authManager.authState.value as? AuthState.SignedIn)?.user
            val prefs = app.repository.preferences.value
            val authorName = user?.displayName?.ifBlank { null }
                ?: prefs.localProfileName.ifBlank { null }
                ?: "Kriya User"
            val payload = org.json.JSONObject().apply {
                put("widgetId", widget.widgetId)
                put("title", widget.title)
                put("linkedRuleId", widget.linkedRuleId)
                put("size", widget.size.name)
                put("accentHex", widget.accentHex)
                put("style", widget.style.name)
            }.toString()
            app.cloudSyncRepository.publishSharedPost(
                postType = "widget",
                itemId = widget.widgetId,
                title = widget.title,
                description = widget.subtitle,
                payloadJson = payload,
                authorName = authorName,
                authorUid = user?.uid,
            )
            app.cloudSyncRepository.recordPostInteraction(widget.widgetId, "shareCount")
        }
    }

    fun handleDeepLinkUri(uri: android.net.Uri) {
        if (uri.scheme != "kriya") return
        val id = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return
        when (uri.host) {
            "flow" -> {
                if (app.repository.getRule(id) != null) {
                    openRule(id)
                } else {
                    selectTab(PrimaryTab.EXPLORE)
                }
                viewModelScope.launch {
                    app.cloudSyncRepository.recordPostInteraction(id, "viewCount")
                }
            }
            "widget" -> {
                selectTab(PrimaryTab.WIDGETS)
                viewModelScope.launch {
                    app.cloudSyncRepository.recordPostInteraction(id, "viewCount")
                }
            }
        }
    }

    fun saveScene(scene: SimpleSceneSpec) {
        viewModelScope.launch {
            app.repository.upsertScene(scene)
            (app.authManager.authState.value as? AuthState.SignedIn)?.user?.let {
                app.cloudSyncRepository.syncAll(it)
            }
        }
    }

    fun deleteScene(sceneId: String) {
        viewModelScope.launch {
            app.repository.deleteScene(sceneId)
        }
    }

    fun selectThemeMode(themeMode: String) {
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(themeMode = themeMode) }
        }
    }

    fun updateSafetySettings(maxLoops: Int, confirmShell: Boolean) {
        viewModelScope.launch {
            app.repository.updatePreferences {
                it.copy(
                    maxLoopIterations = maxLoops,
                    confirmDestructiveShell = confirmShell,
                )
            }
        }
    }

    fun exportBackupJson(): String = app.repository.exportBackupJson()

    fun importBackupJson(raw: String) {
        viewModelScope.launch {
            runCatching { app.repository.importBackupJson(raw) }
        }
    }

    fun clearDebuggerLogs() {
        app.executionInspector.clearLogs()
    }

    fun toggleWebhookServer(enabled: Boolean) {
        viewModelScope.launch {
            app.repository.updatePreferences { it.copy(webhookServerEnabled = enabled) }
            app.syncWebhookServer(enabled)
        }
    }

    fun updateAiConfig(aiBackend: String, localUrl: String, geminiKey: String) {
        _selectedAiBackend.value = parseAiBackend(aiBackend)
        viewModelScope.launch {
            app.repository.updatePreferences {
                it.copy(
                    aiBackend = aiBackend,
                    localAiEndpoint = localUrl,
                    cloudGeminiApiKey = geminiKey,
                )
            }
        }
    }

    private fun parseAiBackend(raw: String): AiBackend =
        AiBackend.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: AiBackend.ON_DEVICE_NANO

    private fun shortId(): String = UUID.randomUUID().toString().substringBefore('-')

    companion object {
        fun factory(app: AutomateTasksApp): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AutomationViewModel::class.java)) {
                        return AutomationViewModel(app) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
