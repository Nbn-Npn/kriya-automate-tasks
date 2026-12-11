package com.automatetasks.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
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
import com.automatetasks.app.runtime.service.EventCaptureManager
import com.automatetasks.app.runtime.service.GeofenceMonitor
import com.automatetasks.app.runtime.service.OptInAccessibilityService
import com.automatetasks.app.runtime.service.TimeTriggerScheduler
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
        ContextEvaluator(
            variableEngine = variableEngine,
            liveSystemProbe = ::probeLiveSystemState,
        )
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

    private val alarmCaptureManager: EventCaptureManager by lazy {
        EventCaptureManager(
            context = applicationContext,
            privilegeManager = privilegeManager,
        )
    }

    val geofenceMonitor: GeofenceMonitor by lazy {
        GeofenceMonitor(
            context = applicationContext,
            onRuleGeofenceEntered = { rule, payload ->
                fiberScheduler.triggerRule(rule, payload)
            },
        )
    }

    val timeTriggerScheduler: TimeTriggerScheduler by lazy {
        TimeTriggerScheduler(
            scheduleAlarm = { triggerAtMillis, ruleId, exact, requestCode ->
                alarmCaptureManager.scheduleNextTriggerAlarm(
                    triggerAtMillis = triggerAtMillis,
                    ruleId = ruleId,
                    exact = exact,
                    requestCode = requestCode,
                )
            },
            cancelAlarm = { ruleId, requestCode ->
                alarmCaptureManager.cancelTriggerAlarm(ruleId, requestCode)
            },
        )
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

            val dispatchTrigger: (String, Map<String, String>) -> Unit = { triggerKey, payload ->
                val targetRuleId = payload["ruleId"]?.trim().orEmpty()
                repo.rules.value
                    .filter { rule ->
                        rule.metadata.isEnabled &&
                            (targetRuleId.isEmpty() || rule.ruleId == targetRuleId) &&
                            rule.triggers.any { trigger ->
                                trigger.blockTypeKey == triggerKey &&
                                    matchesTriggerParameters(trigger.parameters, payload)
                            }
                    }
                    .forEach { rule ->
                        scheduler.triggerRule(rule, payload)
                    }
                if (triggerKey == "trg_time_exact" || triggerKey == "trg_time_window") {
                    timeTriggerScheduler.syncRules(repo.rules.value)
                }
            }
            AutomationForegroundService.onTriggerDispatched = dispatchTrigger
            OptInAccessibilityService.setDeterministicEventListener(dispatchTrigger)

            appScope.launch(Dispatchers.IO) {
                repo.rules.collect { currentRules ->
                    timeTriggerScheduler.syncRules(currentRules)
                    geofenceMonitor.syncRules(currentRules)
                }
            }

            val prefs = repo.preferences.value
            syncWebhookServer(prefs.webhookServerEnabled)
            if (prefs.foregroundServiceEnabled) {
                runCatching {
                    val fgsIntent = Intent(applicationContext, AutomationForegroundService::class.java).apply {
                        action = AutomationForegroundService.ACTION_START
                    }
                    ContextCompat.startForegroundService(applicationContext, fgsIntent)
                }
            }
        }
    }

    private fun probeLiveSystemState(key: String): String? = when (key) {
        ScopedVariableEngine.SYS_BATTERY -> {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }?.toString()
        }
        ScopedVariableEngine.SYS_CHARGING -> {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.isCharging?.toString()
        }
        ScopedVariableEngine.SYS_FOREGROUND_PKG -> {
            OptInAccessibilityService.activeForegroundPackage.value.takeIf { it.isNotBlank() }
        }
        "sys.screen_on" -> {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive?.toString()
        }
        ScopedVariableEngine.SYS_WIFI_SSID -> {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                @Suppress("DEPRECATION")
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val rawSsid = wm?.connectionInfo?.ssid?.trim('"').orEmpty()
                rawSsid.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: "wifi_connected"
            } else {
                ""
            }
        }
        "sys.location" -> geofenceMonitor.latestLocationString() ?: probeLastKnownLocation()
        else -> null
    }

    @SuppressLint("MissingPermission")
    private fun probeLastKnownLocation(): String? {
        val hasFine = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = buildList {
            if (hasFine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best?.let { "${it.latitude},${it.longitude}" }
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
        OptInAccessibilityService.setDeterministicEventListener(null)
        geofenceMonitor.stopListening()
        webhookServer.stop()
        appScope.cancel()
        super.onTerminate()
    }

    internal companion object {
        const val SHOWCASE_SEED_COUNT = 3

        fun matchesTriggerParameters(
            params: Map<String, String>,
            payload: Map<String, String>,
        ): Boolean {
            val expectedPkg = params["packageName"]?.trim().orEmpty()
            if (expectedPkg.isNotEmpty()) {
                val actualPkg = payload["packageName"]?.trim().orEmpty()
                val allowed = expectedPkg.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (allowed.none { it.equals(actualPkg, ignoreCase = true) }) {
                    return false
                }
            }

            val expectedSsid = (params["ssid"] ?: params["targetName"])?.trim().orEmpty()
            val actualSsid = payload["ssid"]?.trim().orEmpty()
            if (expectedSsid.isNotEmpty() && actualSsid.isNotEmpty() &&
                !expectedSsid.equals(actualSsid, ignoreCase = true)
            ) {
                return false
            }

            val expectedCharging = params["charging"]?.trim().orEmpty()
            val actualCharging = payload["charging"]?.trim().orEmpty()
            if (expectedCharging.isNotEmpty() && actualCharging.isNotEmpty() &&
                !expectedCharging.equals(actualCharging, ignoreCase = true)
            ) {
                return false
            }

            val expectedSender = params["sender"]?.trim().orEmpty()
            if (expectedSender.isNotEmpty()) {
                val actualSender = payload["sender"]?.trim().orEmpty()
                if (!actualSender.contains(expectedSender, ignoreCase = true)) {
                    return false
                }
            }

            val expectedMessage = (params["message"] ?: params["body"])?.trim().orEmpty()
            if (expectedMessage.isNotEmpty()) {
                val actualMessage = payload["message"]?.trim().orEmpty()
                if (!actualMessage.contains(expectedMessage, ignoreCase = true)) {
                    return false
                }
            }

            val expectedTagId = params["tagId"]?.trim().orEmpty()
            if (expectedTagId.isNotEmpty()) {
                val actualTagId = payload["tagId"]?.trim().orEmpty()
                if (!actualTagId.equals(expectedTagId, ignoreCase = true)) {
                    return false
                }
            }

            return true
        }
    }
}
