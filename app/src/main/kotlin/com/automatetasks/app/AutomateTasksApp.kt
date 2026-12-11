package com.automatetasks.app

import android.app.Application
import com.automatetasks.app.core.auth.GoogleAuthManager
import com.automatetasks.app.core.cloud.FirestoreSyncRepository
import com.automatetasks.app.core.state.StateSnapshotManager
import com.automatetasks.app.core.storage.AutomationRepository
import com.automatetasks.app.core.variable.ScopedVariableEngine
import com.automatetasks.app.runtime.ai.AiProviderRouter
import com.automatetasks.app.runtime.engine.AndroidActionExecutor
import com.automatetasks.app.runtime.engine.ContextEvaluator
import com.automatetasks.app.runtime.engine.ExecutionInspector
import com.automatetasks.app.runtime.engine.FiberScheduler
import com.automatetasks.app.runtime.privilege.PermissionHealthMonitor
import com.automatetasks.app.runtime.privilege.PrivilegeManager
import com.automatetasks.app.runtime.service.AutomationForegroundService
import com.automatetasks.app.runtime.service.OptInAccessibilityService
import com.automatetasks.app.runtime.webhook.LocalWebhookServer
import com.automatetasks.app.templates.StarterTemplatesCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AutomateTasksApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val repository: AutomationRepository by lazy {
        AutomationRepository(applicationContext)
    }

    val authManager: GoogleAuthManager by lazy {
        GoogleAuthManager(
            appContext = applicationContext,
            webClientIdOverrideProvider = { repository.preferences.value.googleWebClientId },
        )
    }

    val cloudSyncRepository: FirestoreSyncRepository by lazy {
        FirestoreSyncRepository(
            appContext = applicationContext,
            repository = repository,
        )
    }

    val variableEngine: ScopedVariableEngine by lazy {
        ScopedVariableEngine()
    }

    val stateSnapshotManager: StateSnapshotManager by lazy {
        StateSnapshotManager()
    }

    val contextEvaluator: ContextEvaluator by lazy {
        ContextEvaluator(variableEngine)
    }

    val executionInspector: ExecutionInspector by lazy {
        ExecutionInspector()
    }

    val privilegeManager: PrivilegeManager by lazy {
        PrivilegeManager(
            context = applicationContext,
            isAccessibilityActiveProvider = { OptInAccessibilityService.isRunning.value },
        )
    }

    val healthMonitor: PermissionHealthMonitor by lazy {
        PermissionHealthMonitor(
            context = applicationContext,
            privilegeManager = privilegeManager,
        )
    }

    val aiRouter: AiProviderRouter by lazy {
        AiProviderRouter(prefsProvider = { repository.preferences.value })
    }

    val androidActionExecutor: AndroidActionExecutor by lazy {
        AndroidActionExecutor(
            context = applicationContext,
            privilegeManager = privilegeManager,
            pluginCredentialsProvider = { repository.preferences.value.pluginCredentials },
        )
    }

    val fiberScheduler: FiberScheduler by lazy {
        FiberScheduler(
            variableEngine = variableEngine,
            stateSnapshotManager = stateSnapshotManager,
            contextEvaluator = contextEvaluator,
            inspector = executionInspector,
            privilegeManager = privilegeManager,
            aiStepExecutor = { operationKey, inputText, instruction ->
                aiRouter.executeInFlowAiStep(
                    operationKey = operationKey,
                    inputText = inputText,
                    instruction = instruction,
                )
            },
            scope = appScope,
        ).apply {
            settingReader = androidActionExecutor::readSystemSetting
            settingWriter = androidActionExecutor::writeSystemSetting
            actionExecutor = { _, node, resolvedParams ->
                androidActionExecutor.executeNodeAction(node, resolvedParams)
            }
        }
    }

    val webhookServer: LocalWebhookServer by lazy {
        LocalWebhookServer(scope = appScope)
    }

    override fun onCreate() {
        super.onCreate()

        appScope.launch(Dispatchers.IO) {
            val repo = repository
            val variables = variableEngine
            val scheduler = fiberScheduler

            runCatching {
                val globalsJson = repo.readGlobalsJson()
                variables.importGlobalsJson(globalsJson)
            }

            if (repo.rules.value.isEmpty()) {
                StarterTemplatesCatalog.allTemplates()
                    .take(SHOWCASE_SEED_COUNT)
                    .forEach { template ->
                        repo.upsertRule(template.buildAst(emptyMap()))
                    }
            }

            AutomationForegroundService.onTriggerDispatched = { triggerKey, payload ->
                repo.rules.value
                    .filter { rule ->
                        rule.metadata.isEnabled &&
                            rule.triggers.any { it.blockTypeKey == triggerKey }
                    }
                    .forEach { rule ->
                        scheduler.triggerRule(rule, payload)
                    }
            }

            val prefs = repo.preferences.value
            syncWebhookServer(prefs.webhookServerEnabled)
        }
    }

    fun syncWebhookServer(enabled: Boolean) {
        if (!enabled) {
            webhookServer.stop()
            return
        }
        val prefs = repository.preferences.value
        webhookServer.start(
            port = prefs.webhookPort,
            bearerToken = prefs.webhookBearerToken,
            onWebhookTriggered = { ruleId, payloadJson ->
                val rule = repository.getRule(ruleId)
                if (rule != null && rule.metadata.isEnabled) {
                    variableEngine.putVariable(
                        com.automatetasks.app.core.variable.AutomationVariable.JsonObjectVariable(
                            "webhook_payload",
                            com.automatetasks.app.core.variable.VariableScope.RULE_LIFECYCLE,
                            payloadJson,
                        ),
                        ruleId = rule.ruleId,
                    )
                    val payload = buildMap {
                        put("payloadJson", payloadJson.toString())
                        val keys = payloadJson.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            put(key, payloadJson.opt(key)?.toString().orEmpty())
                        }
                    }
                    fiberScheduler.triggerRule(rule, payload) != null
                } else {
                    false
                }
            },
        )
    }

    override fun onTerminate() {
        AutomationForegroundService.onTriggerDispatched = null
        webhookServer.stop()
        appScope.cancel()
        super.onTerminate()
    }

    private companion object {
        const val SHOWCASE_SEED_COUNT = 3
    }
}
