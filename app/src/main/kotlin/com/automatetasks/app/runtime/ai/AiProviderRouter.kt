package com.automatetasks.app.runtime.ai

import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.CollisionPolicy
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.core.storage.AppPreferences
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource

enum class AiBackend {
    ON_DEVICE_NANO,
    LOCAL_HOSTED,
    CLOUD_GEMINI,
}

data class CompiledFlowDraft(
    val ast: AutomationRuleAST,
    val warnings: List<String>,
    val requiredPrivileges: List<PrivilegeLevel>,
    val placeholders: List<String>,
    val modelBadge: String,
)

/**
 * Routes natural-language flow compilation, Tasker XML/recipe translation, and in-flow AI steps
 * across Gemini Cloud, local OpenAI-compatible endpoints, and an offline multilingual compiler.
 *
 * Strictly decoupled from UI automation services: produces static [AutomationRuleAST] drafts for
 * user review or structured [JSONObject] data for mid-flow steps.
 */
class AiProviderRouter(
    private val prefsProvider: () -> AppPreferences,
) {

    suspend fun compileGoalToAst(
        prompt: String,
        localeTag: String = "en",
    ): CompiledFlowDraft {
        val prefs = prefsProvider()
        val trimmedPrompt = prompt.trim()
        if (trimmedPrompt.isEmpty()) {
            return compileWithOnDeviceNano(
                prompt = "",
                localeTag = localeTag,
                extraWarning = "Empty prompt provided; generated a minimal template draft.",
                badgeOverride = BADGE_ON_DEVICE_NANO,
            )
        }

        return when (resolveBackend(prefs.aiBackend)) {
            AiBackend.CLOUD_GEMINI -> {
                if (prefs.cloudGeminiApiKey.isBlank()) {
                    compileWithOnDeviceNano(
                        prompt = trimmedPrompt,
                        localeTag = localeTag,
                        extraWarning = "Cloud Gemini API key is not configured; compiled offline with On-Device Nano.",
                        badgeOverride = BADGE_ON_DEVICE_FALLBACK,
                    )
                } else {
                    val model = prefs.cloudThinkingModel.ifBlank { DEFAULT_THINKING_MODEL }
                    runCatching {
                        val rawJson = requestGeminiJson(
                            apiKey = prefs.cloudGeminiApiKey.trim(),
                            model = model,
                            systemInstruction = buildAstCompilerSystemPrompt(),
                            userPrompt = buildGoalUserPrompt(trimmedPrompt, localeTag),
                            responseSchema = astDraftResponseSchema(),
                        )
                        buildDraftFromLlmJson(
                            raw = rawJson,
                            fallbackTitle = summarizeTitle(trimmedPrompt),
                            localeTag = localeTag,
                            modelBadge = "Gemini ($model)",
                        )
                    }.getOrElse { err ->
                        compileWithOnDeviceNano(
                            prompt = trimmedPrompt,
                            localeTag = localeTag,
                            extraWarning = "Cloud Gemini unavailable (${err.message ?: "network error"}); fell back to On-Device Nano.",
                            badgeOverride = BADGE_ON_DEVICE_FALLBACK,
                        )
                    }
                }
            }

            AiBackend.LOCAL_HOSTED -> {
                val model = prefs.localAiModel.ifBlank { DEFAULT_LOCAL_MODEL }
                runCatching {
                    val rawJson = requestLocalOpenAiJson(
                        endpoint = prefs.localAiEndpoint,
                        model = model,
                        systemInstruction = buildAstCompilerSystemPrompt(),
                        userPrompt = buildGoalUserPrompt(trimmedPrompt, localeTag),
                    )
                    buildDraftFromLlmJson(
                        raw = rawJson,
                        fallbackTitle = summarizeTitle(trimmedPrompt),
                        localeTag = localeTag,
                        modelBadge = "Local AI ($model)",
                    )
                }.getOrElse { err ->
                    compileWithOnDeviceNano(
                        prompt = trimmedPrompt,
                        localeTag = localeTag,
                        extraWarning = "Local AI offline (${err.message ?: "connection failed"}); fell back to On-Device Nano.",
                        badgeOverride = BADGE_ON_DEVICE_FALLBACK,
                    )
                }
            }

            AiBackend.ON_DEVICE_NANO -> compileWithOnDeviceNano(
                prompt = trimmedPrompt,
                localeTag = localeTag,
                extraWarning = null,
                badgeOverride = BADGE_ON_DEVICE_NANO,
            )
        }
    }

    suspend fun translateRecipeToAst(
        rawRecipeOrTaskerXml: String,
        localeTag: String = "en",
    ): CompiledFlowDraft {
        val prefs = prefsProvider()
        val trimmed = rawRecipeOrTaskerXml.trim()
        if (trimmed.isEmpty()) {
            return compileWithOnDeviceNano(
                prompt = "",
                localeTag = localeTag,
                extraWarning = "Empty recipe input; generated an empty template rule.",
                badgeOverride = BADGE_ON_DEVICE_NANO,
            )
        }

        val backend = resolveBackend(prefs.aiBackend)
        if (backend == AiBackend.CLOUD_GEMINI && prefs.cloudGeminiApiKey.isNotBlank()) {
            val model = prefs.cloudThinkingModel.ifBlank { DEFAULT_THINKING_MODEL }
            val cloudAttempt = runCatching {
                val rawJson = requestGeminiJson(
                    apiKey = prefs.cloudGeminiApiKey.trim(),
                    model = model,
                    systemInstruction = buildRecipeTranslatorSystemPrompt(),
                    userPrompt = buildRecipeUserPrompt(trimmed, localeTag),
                    responseSchema = astDraftResponseSchema(),
                )
                buildDraftFromLlmJson(
                    raw = rawJson,
                    fallbackTitle = extractRecipeTitle(trimmed),
                    localeTag = localeTag,
                    modelBadge = "Gemini ($model)",
                )
            }
            if (cloudAttempt.isSuccess) return cloudAttempt.getOrThrow()
            return translateRecipeOffline(
                rawInput = trimmed,
                localeTag = localeTag,
                extraWarning = "Cloud Gemini translation failed (${cloudAttempt.exceptionOrNull()?.message ?: "error"}); used offline Tasker/recipe parser.",
                badgeOverride = BADGE_OFFLINE_PARSER_FALLBACK,
            )
        }

        if (backend == AiBackend.LOCAL_HOSTED) {
            val model = prefs.localAiModel.ifBlank { DEFAULT_LOCAL_MODEL }
            val localAttempt = runCatching {
                val rawJson = requestLocalOpenAiJson(
                    endpoint = prefs.localAiEndpoint,
                    model = model,
                    systemInstruction = buildRecipeTranslatorSystemPrompt(),
                    userPrompt = buildRecipeUserPrompt(trimmed, localeTag),
                )
                buildDraftFromLlmJson(
                    raw = rawJson,
                    fallbackTitle = extractRecipeTitle(trimmed),
                    localeTag = localeTag,
                    modelBadge = "Local AI ($model)",
                )
            }
            if (localAttempt.isSuccess) return localAttempt.getOrThrow()
            return translateRecipeOffline(
                rawInput = trimmed,
                localeTag = localeTag,
                extraWarning = "Local AI unavailable; used offline Tasker/recipe parser.",
                badgeOverride = BADGE_OFFLINE_PARSER_FALLBACK,
            )
        }

        return translateRecipeOffline(
            rawInput = trimmed,
            localeTag = localeTag,
            extraWarning = null,
            badgeOverride = BADGE_OFFLINE_PARSER,
        )
    }

    suspend fun executeInFlowAiStep(
        operationKey: String,
        inputText: String,
        instruction: String = "",
    ): JSONObject {
        val prefs = prefsProvider()
        val normalizedOp = operationKey.trim().ifEmpty { OP_SUMMARIZE }
        val backend = resolveBackend(prefs.aiBackend)

        if (backend == AiBackend.CLOUD_GEMINI && prefs.cloudGeminiApiKey.isNotBlank()) {
            val model = prefs.cloudExecutionModel.ifBlank { DEFAULT_EXECUTION_MODEL }
            val cloudResult = runCatching {
                val json = requestGeminiJson(
                    apiKey = prefs.cloudGeminiApiKey.trim(),
                    model = model,
                    systemInstruction = buildInFlowStepSystemPrompt(normalizedOp),
                    userPrompt = buildInFlowStepUserPrompt(normalizedOp, inputText, instruction),
                    responseSchema = inFlowStepResponseSchema(normalizedOp),
                )
                enrichInFlowResult(json, normalizedOp, AiBackend.CLOUD_GEMINI.name, model)
            }
            if (cloudResult.isSuccess) return cloudResult.getOrThrow()
        }

        if (backend == AiBackend.LOCAL_HOSTED) {
            val model = prefs.localAiModel.ifBlank { DEFAULT_LOCAL_MODEL }
            val localResult = runCatching {
                val json = requestLocalOpenAiJson(
                    endpoint = prefs.localAiEndpoint,
                    model = model,
                    systemInstruction = buildInFlowStepSystemPrompt(normalizedOp),
                    userPrompt = buildInFlowStepUserPrompt(normalizedOp, inputText, instruction),
                )
                enrichInFlowResult(json, normalizedOp, AiBackend.LOCAL_HOSTED.name, model)
            }
            if (localResult.isSuccess) return localResult.getOrThrow()
        }

        return executeInFlowOffline(normalizedOp, inputText, instruction)
    }

    private fun compileWithOnDeviceNano(
        prompt: String,
        localeTag: String,
        extraWarning: String?,
        badgeOverride: String,
    ): CompiledFlowDraft {
        val lower = prompt.lowercase(Locale.ROOT)
        val warnings = mutableListOf<String>()
        if (!extraWarning.isNullOrBlank()) warnings.add(extraWarning)
        val placeholders = LinkedHashSet<String>()

        val triggers = mutableListOf<TriggerSpec>()
        val constraints = mutableListOf<ConstraintSpec>()
        val actions = mutableListOf<DagNode>()

        val hasBattery = containsAny(lower, BATTERY_KEYWORDS)
        val hasCharging = containsAny(lower, CHARGING_KEYWORDS)
        val hasWifi = containsAny(lower, WIFI_KEYWORDS)
        val hasBt = containsAny(lower, BT_KEYWORDS)
        val hasTimeWindow = containsAny(lower, TIME_KEYWORDS) || TIME_RANGE_REGEX.containsMatchIn(lower)
        val hasSms = containsAny(lower, SMS_KEYWORDS)
        val hasWebhook = containsAny(lower, WEBHOOK_KEYWORDS)

        val matchedApps = detectAppPackages(lower)

        if (hasBattery) {
            val threshold = extractNumberNearKeywords(lower, BATTERY_KEYWORDS, 1..100) ?: 20
            val op = if (containsAny(lower, HIGH_OR_ABOVE_KEYWORDS)) "gt" else "lt"
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_battery_level",
                    parameters = mapOf("threshold" to threshold.toString(), "operator" to op),
                    position = triggerPos(triggers.size),
                ),
            )
        }

        if (hasWifi) {
            val ssid = extractQuotedValue(prompt) ?: PLACEHOLDER_WIFI_SSID
            if (ssid == PLACEHOLDER_WIFI_SSID) placeholders.add(PLACEHOLDER_WIFI_SSID)
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_wifi_connected",
                    parameters = mapOf("ssid" to ssid),
                    position = triggerPos(triggers.size),
                ),
            )
        }

        if (hasBt) {
            val deviceName = extractQuotedValue(prompt) ?: PLACEHOLDER_BT_DEVICE
            if (deviceName == PLACEHOLDER_BT_DEVICE) placeholders.add(PLACEHOLDER_BT_DEVICE)
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_bt_connected",
                    parameters = mapOf("deviceName" to deviceName),
                    position = triggerPos(triggers.size),
                ),
            )
        }

        if (hasSms) {
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_sms_received",
                    parameters = mapOf("sender" to PLACEHOLDER_SMS_SENDER),
                    position = triggerPos(triggers.size),
                ),
            )
            placeholders.add(PLACEHOLDER_SMS_SENDER)
        }

        val extractedUrl = URL_REGEX.find(prompt)?.value
        val webhookAsTrigger = hasWebhook && (
            containsAny(lower, INBOUND_KEYWORDS) ||
                (triggers.isEmpty() && !containsAny(lower, OUTBOUND_HTTP_KEYWORDS))
            )
        if (webhookAsTrigger) {
            val path = extractedUrl ?: PLACEHOLDER_WEBHOOK_URL
            if (path == PLACEHOLDER_WEBHOOK_URL) placeholders.add(PLACEHOLDER_WEBHOOK_URL)
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_webhook_inbound",
                    parameters = mapOf(AstParameterKeys.URL to path),
                    position = triggerPos(triggers.size),
                ),
            )
        }

        if (hasCharging) {
            val isUnplugged = containsAny(lower, UNPLUGGED_KEYWORDS)
            val useAsConstraint = triggers.isNotEmpty() && containsAny(lower, WHILE_KEYWORDS)
            if (useAsConstraint) {
                constraints.add(
                    ConstraintSpec(
                        id = nextId("cnd", constraints.size + 1),
                        blockTypeKey = "cnd_charging",
                        operator = LogicOperator.AND,
                        powerTier = PowerTier.TIER_1_ZERO,
                        parameters = mapOf("expected" to (!isUnplugged).toString()),
                    ),
                )
            } else {
                triggers.add(
                    TriggerSpec(
                        id = nextId("trg", triggers.size + 1),
                        blockTypeKey = "trg_charging_state",
                        parameters = mapOf("state" to if (isUnplugged) "unplugged" else "plugged"),
                        position = triggerPos(triggers.size),
                    ),
                )
            }
        }

        if (hasTimeWindow) {
            val (startHour, endHour) = extractTimeWindow(lower)
            val timeParams = mapOf("startHour" to startHour.toString(), "endHour" to endHour.toString())
            if (triggers.isEmpty()) {
                triggers.add(
                    TriggerSpec(
                        id = nextId("trg", triggers.size + 1),
                        blockTypeKey = "trg_time_window",
                        parameters = timeParams,
                        position = triggerPos(triggers.size),
                    ),
                )
            } else {
                constraints.add(
                    ConstraintSpec(
                        id = nextId("cnd", constraints.size + 1),
                        blockTypeKey = "cnd_time_window",
                        operator = LogicOperator.AND,
                        powerTier = PowerTier.TIER_1_ZERO,
                        parameters = timeParams,
                    ),
                )
            }
        }

        val appTriggerMatches = mutableListOf<String>()
        val appLaunchActions = mutableListOf<String>()
        for (appMatch in matchedApps) {
            val isTrigger = isAppUsedAsTrigger(lower, appMatch.matchedTerm, triggers.isEmpty())
            if (isTrigger) {
                appTriggerMatches.add(appMatch.packageName)
            } else {
                appLaunchActions.add(appMatch.packageName)
            }
        }

        for (pkg in appTriggerMatches.distinct()) {
            triggers.add(
                TriggerSpec(
                    id = nextId("trg", triggers.size + 1),
                    blockTypeKey = "trg_app_launched",
                    parameters = mapOf(AstParameterKeys.PACKAGE_NAME to pkg),
                    position = triggerPos(triggers.size),
                ),
            )
        }

        val hasDnd = containsAny(lower, DND_MUTE_KEYWORDS)
        val hasVolume = containsAny(lower, VOLUME_KEYWORDS)
        val hasBrightness = containsAny(lower, BRIGHTNESS_KEYWORDS)
        val hasAiSummarize = containsAny(lower, SUMMARIZE_KEYWORDS)
        val hasNotification = containsAny(lower, NOTIFICATION_KEYWORDS)
        val hasOutboundHttp = hasWebhook && !webhookAsTrigger

        if (hasDnd) {
            val dndMode = if (containsAny(lower, SILENT_KEYWORDS)) "total_silence" else "priority"
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_dnd_mode",
                    parameters = mapOf(
                        AstParameterKeys.SETTING_KEY to "dnd_mode",
                        AstParameterKeys.SETTING_VALUE to dndMode,
                    ),
                    restoreOnDeactivate = true,
                    index = actions.size,
                ),
            )
        }

        if (hasVolume) {
            val volLevel = extractVolumeLevel(lower)
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_volume_media",
                    parameters = mapOf(
                        AstParameterKeys.SETTING_KEY to "volume_music",
                        AstParameterKeys.SETTING_VALUE to volLevel.toString(),
                    ),
                    restoreOnDeactivate = true,
                    index = actions.size,
                ),
            )
        }

        if (hasBrightness) {
            val brightnessValue = extractBrightnessLevel(lower)
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_brightness",
                    parameters = mapOf(
                        AstParameterKeys.SETTING_KEY to "screen_brightness",
                        AstParameterKeys.SETTING_VALUE to brightnessValue.toString(),
                    ),
                    restoreOnDeactivate = true,
                    index = actions.size,
                ),
            )
        }

        for (pkg in appLaunchActions.distinct()) {
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_launch_app",
                    parameters = mapOf(AstParameterKeys.PACKAGE_NAME to pkg),
                    restoreOnDeactivate = false,
                    index = actions.size,
                ),
            )
        }

        if (hasAiSummarize) {
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_ai_summarize",
                    parameters = mapOf(
                        AstParameterKeys.PROMPT to "Summarize incoming content clearly.",
                        AstParameterKeys.TARGET_VARIABLE to "summary",
                    ),
                    restoreOnDeactivate = false,
                    index = actions.size,
                ),
            )
        }

        if (hasOutboundHttp) {
            val targetUrl = extractedUrl ?: PLACEHOLDER_WEBHOOK_URL
            if (targetUrl == PLACEHOLDER_WEBHOOK_URL) placeholders.add(PLACEHOLDER_WEBHOOK_URL)
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_http_request",
                    parameters = mapOf(
                        AstParameterKeys.URL to targetUrl,
                        "method" to "POST",
                    ),
                    restoreOnDeactivate = false,
                    index = actions.size,
                ),
            )
        }

        if (hasNotification || actions.isEmpty()) {
            if (actions.isEmpty() && prompt.isNotBlank()) {
                warnings.add("No device-setting action matched directly; added a summary notification action.")
            }
            val message = if (hasAiSummarize) "\${summary}" else prompt.ifBlank { "Automation triggered" }
            actions.add(
                buildDagNode(
                    id = nextId("act", actions.size + 1),
                    blockTypeKey = "act_notification_show",
                    parameters = mapOf(
                        "title" to summarizeTitle(prompt),
                        "message" to message.take(160),
                    ),
                    restoreOnDeactivate = false,
                    index = actions.size,
                ),
            )
        }

        if (triggers.isEmpty()) {
            warnings.add("No explicit trigger detected; defaulted to a time-window trigger.")
            triggers.add(
                TriggerSpec(
                    id = "trg_1",
                    blockTypeKey = "trg_time_window",
                    parameters = mapOf("startHour" to "9", "endHour" to "17"),
                    position = triggerPos(0),
                ),
            )
        }

        val positionedConstraints = layoutConstraints(constraints, triggers.size)
        val edges = chainSequentialEdges(actions)
        val ast = AutomationRuleAST(
            ruleId = "rule_${UUID.randomUUID().toString().take(8)}",
            metadata = RuleMetadata(
                title = summarizeTitle(prompt),
                description = prompt.take(240),
                folderTag = inferFolderTag(triggers, actions),
                isEnabled = true,
                collisionPolicy = CollisionPolicy.ABORT_NEW,
                createdLocale = localeTag.ifBlank { "en" },
            ),
            triggers = triggers,
            constraints = positionedConstraints,
            executionGraph = RootDAGNode(
                entryNodeIds = listOf(actions.first().id),
                nodes = actions,
                edges = edges,
            ),
        )

        val requiredPrivileges = computePrivileges(ast)
        if (PrivilegeLevel.ACCESSIBILITY_SERVICE in requiredPrivileges) {
            warnings.add("Draft includes an Accessibility-privileged block; review permissions before enabling.")
        }

        return CompiledFlowDraft(
            ast = ast,
            warnings = warnings.distinct(),
            requiredPrivileges = requiredPrivileges,
            placeholders = placeholders.toList(),
            modelBadge = badgeOverride,
        )
    }

    private fun translateRecipeOffline(
        rawInput: String,
        localeTag: String,
        extraWarning: String?,
        badgeOverride: String,
    ): CompiledFlowDraft {
        val looksLikeXml = rawInput.contains("<TaskerData", ignoreCase = true) ||
            rawInput.contains("<Profile", ignoreCase = true) ||
            rawInput.contains("<Task", ignoreCase = true) ||
            rawInput.contains("<Action", ignoreCase = true)

        if (!looksLikeXml) {
            return parsePlainTextRecipeOffline(rawInput, localeTag, extraWarning, badgeOverride)
        }

        val warnings = mutableListOf<String>()
        if (!extraWarning.isNullOrBlank()) warnings.add(extraWarning)
        val placeholders = LinkedHashSet<String>()

        val triggers = mutableListOf<TriggerSpec>()
        val constraints = mutableListOf<ConstraintSpec>()
        val actions = mutableListOf<DagNode>()
        var ruleTitle = "Imported Tasker Recipe"

        val parsedDom = runCatching {
            val wrapped = if (rawInput.contains("<TaskerData", ignoreCase = true)) {
                rawInput
            } else {
                "<TaskerData>$rawInput</TaskerData>"
            }
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                isExpandEntityReferences = false
            }
            factory.newDocumentBuilder().parse(InputSource(StringReader(wrapped)))
        }.getOrNull()

        if (parsedDom != null) {
            val root = parsedDom.documentElement
            val profileNodes = root.getElementsByTagName("Profile")
            if (profileNodes.length > 0) {
                val profileEl = profileNodes.item(0) as? Element
                val profileName = profileEl?.firstChildText("nme")
                if (!profileName.isNullOrBlank()) ruleTitle = profileName
            }
            val taskNodes = root.getElementsByTagName("Task")
            if (ruleTitle == "Imported Tasker Recipe" && taskNodes.length > 0) {
                val taskEl = taskNodes.item(0) as? Element
                val taskName = taskEl?.firstChildText("nme")
                if (!taskName.isNullOrBlank()) ruleTitle = taskName
            }

            // Parse Tasker <State>, <Event>, <Time>, <App> blocks inside Profile
            for (tag in listOf("State", "Event")) {
                val nodes = root.getElementsByTagName(tag)
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val code = el.firstChildText("code")?.toIntOrNull()
                    val strArgs = el.collectStrValues()
                    val pkg = el.firstChildText("appPkg") ?: el.nestedTagText("App", "appPkg")
                    mapTaskerTriggerCode(code, strArgs, pkg, triggers, placeholders)
                }
            }

            val timeNodes = root.getElementsByTagName("Time")
            for (i in 0 until timeNodes.length) {
                val el = timeNodes.item(i) as? Element ?: continue
                val startH = el.firstChildText("fh")?.toIntOrNull()?.coerceIn(0, 23) ?: 22
                val endH = el.firstChildText("th")?.toIntOrNull()?.coerceIn(0, 23) ?: 7
                val params = mapOf("startHour" to startH.toString(), "endHour" to endH.toString())
                if (triggers.isEmpty()) {
                    triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_time_window", params, triggerPos(triggers.size)))
                } else {
                    constraints.add(ConstraintSpec(nextId("cnd", constraints.size + 1), "cnd_time_window", parameters = params))
                }
            }

            // Parse Tasker <Action> elements
            val actionNodes = root.getElementsByTagName("Action")
            for (i in 0 until actionNodes.length) {
                val el = actionNodes.item(i) as? Element ?: continue
                val code = el.firstChildText("code")?.toIntOrNull()
                val strArgs = el.collectStrValues()
                val intArgs = el.collectIntValues()
                val pkg = el.firstChildText("appPkg") ?: el.nestedTagText("App", "appPkg")
                mapTaskerActionCode(code, strArgs, intArgs, pkg, actions, placeholders, warnings)
            }
        } else {
            warnings.add("XML snippet was malformed; extracted Tasker codes and strings heuristically.")
            extractTaskerRegexFallback(rawInput, triggers, actions, placeholders, warnings)
        }

        if (triggers.isEmpty()) {
            triggers.add(
                TriggerSpec(
                    id = "trg_1",
                    blockTypeKey = "trg_webhook_inbound",
                    parameters = mapOf(AstParameterKeys.URL to PLACEHOLDER_WEBHOOK_URL),
                    position = triggerPos(0),
                ),
            )
            placeholders.add(PLACEHOLDER_WEBHOOK_URL)
            warnings.add("Tasker snippet had no profile trigger; added an inbound webhook trigger.")
        }

        if (actions.isEmpty()) {
            actions.add(
                buildDagNode(
                    id = "act_1",
                    blockTypeKey = "act_notification_show",
                    parameters = mapOf("title" to ruleTitle, "message" to "Imported Tasker task"),
                    restoreOnDeactivate = false,
                    index = 0,
                ),
            )
            warnings.add("No Tasker <Action> codes mapped; added a fallback notification action.")
        }

        val ast = AutomationRuleAST(
            ruleId = "rule_${UUID.randomUUID().toString().take(8)}",
            metadata = RuleMetadata(
                title = ruleTitle,
                description = "Translated from Tasker XML",
                folderTag = inferFolderTag(triggers, actions),
                isEnabled = true,
                collisionPolicy = CollisionPolicy.ABORT_NEW,
                createdLocale = localeTag.ifBlank { "en" },
            ),
            triggers = triggers,
            constraints = layoutConstraints(constraints, triggers.size),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf(actions.first().id),
                nodes = actions,
                edges = chainSequentialEdges(actions),
            ),
        )

        return CompiledFlowDraft(
            ast = ast,
            warnings = warnings.distinct(),
            requiredPrivileges = computePrivileges(ast),
            placeholders = placeholders.toList(),
            modelBadge = badgeOverride,
        )
    }

    private fun parsePlainTextRecipeOffline(
        rawText: String,
        localeTag: String,
        extraWarning: String?,
        badgeOverride: String,
    ): CompiledFlowDraft {
        val lines = rawText.lines()
            .map { it.trim().replace(STEP_PREFIX_REGEX, "") }
            .filter { it.isNotEmpty() }

        val combinedDraft = compileWithOnDeviceNano(
            prompt = rawText,
            localeTag = localeTag,
            extraWarning = extraWarning,
            badgeOverride = badgeOverride,
        )
        if (lines.size <= 1) return combinedDraft

        // Compile step-by-step for multi-line tutorials to preserve action order and duplicates if intentional
        val stepNodes = mutableListOf<DagNode>()
        val placeholders = LinkedHashSet(combinedDraft.placeholders)
        val warnings = combinedDraft.warnings.toMutableList()
        val triggers = combinedDraft.triggersForSteps(lines, placeholders)
        val constraints = combinedDraft.ast.constraints

        for (line in lines) {
            val stepCompiled = compileWithOnDeviceNano(line, localeTag, null, badgeOverride)
            val isPureTriggerLine = containsAny(line.lowercase(Locale.ROOT), TRIGGER_ONLY_MARKERS) &&
                !containsAny(line.lowercase(Locale.ROOT), ACTION_MARKERS)
            if (isPureTriggerLine && stepCompiled.ast.executionGraph.nodes.all { it.blockTypeKey == "act_notification_show" }) {
                continue
            }
            for (node in stepCompiled.ast.executionGraph.nodes) {
                val id = nextId("act", stepNodes.size + 1)
                stepNodes.add(node.copy(id = id, position = nodePos(stepNodes.size)))
            }
            placeholders.addAll(stepCompiled.placeholders)
        }

        val finalNodes = if (stepNodes.isNotEmpty()) stepNodes else combinedDraft.ast.executionGraph.nodes
        val ast = combinedDraft.ast.copy(
            metadata = combinedDraft.ast.metadata.copy(title = extractRecipeTitle(rawText)),
            triggers = triggers,
            constraints = layoutConstraints(constraints, triggers.size),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf(finalNodes.first().id),
                nodes = finalNodes,
                edges = chainSequentialEdges(finalNodes),
            ),
        )
        return CompiledFlowDraft(
            ast = ast,
            warnings = warnings.distinct(),
            requiredPrivileges = computePrivileges(ast),
            placeholders = placeholders.toList(),
            modelBadge = badgeOverride,
        )
    }

    private fun CompiledFlowDraft.triggersForSteps(
        lines: List<String>,
        placeholders: LinkedHashSet<String>,
    ): List<TriggerSpec> {
        if (ast.triggers.isNotEmpty()) return ast.triggers
        val firstLineDraft = compileWithOnDeviceNano(lines.first(), ast.metadata.createdLocale, null, modelBadge)
        placeholders.addAll(firstLineDraft.placeholders)
        return firstLineDraft.ast.triggers
    }

    private fun mapTaskerTriggerCode(
        code: Int?,
        strArgs: List<String>,
        pkg: String?,
        triggers: MutableList<TriggerSpec>,
        placeholders: LinkedHashSet<String>,
    ) {
        val hint = strArgs.joinToString(" ").lowercase(Locale.ROOT)
        when (code) {
            160 -> {
                val ssid = strArgs.firstOrNull { it.isNotBlank() && !it.startsWith("%") } ?: PLACEHOLDER_WIFI_SSID
                if (ssid == PLACEHOLDER_WIFI_SSID) placeholders.add(PLACEHOLDER_WIFI_SSID)
                triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_wifi_connected", mapOf("ssid" to ssid), triggerPos(triggers.size)))
            }
            3, 30 -> {
                val dev = strArgs.firstOrNull { it.isNotBlank() && !it.startsWith("%") } ?: PLACEHOLDER_BT_DEVICE
                if (dev == PLACEHOLDER_BT_DEVICE) placeholders.add(PLACEHOLDER_BT_DEVICE)
                triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_bt_connected", mapOf("deviceName" to dev), triggerPos(triggers.size)))
            }
            10 -> {
                triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_charging_state", mapOf("state" to "plugged"), triggerPos(triggers.size)))
            }
            140 -> {
                val level = strArgs.firstOrNull()?.toIntOrNull()?.toString() ?: "20"
                triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_battery_level", mapOf("threshold" to level, "operator" to "lt"), triggerPos(triggers.size)))
            }
            7 -> {
                triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_sms_received", mapOf("sender" to (strArgs.firstOrNull().orEmpty())), triggerPos(triggers.size)))
            }
            else -> {
                when {
                    !pkg.isNullOrBlank() -> triggers.add(
                        TriggerSpec(nextId("trg", triggers.size + 1), "trg_app_launched", mapOf(AstParameterKeys.PACKAGE_NAME to pkg), triggerPos(triggers.size)),
                    )
                    hint.contains("wifi") || hint.contains("wlan") -> {
                        placeholders.add(PLACEHOLDER_WIFI_SSID)
                        triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_wifi_connected", mapOf("ssid" to PLACEHOLDER_WIFI_SSID), triggerPos(triggers.size)))
                    }
                    hint.contains("bluetooth") -> {
                        placeholders.add(PLACEHOLDER_BT_DEVICE)
                        triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_bt_connected", mapOf("deviceName" to PLACEHOLDER_BT_DEVICE), triggerPos(triggers.size)))
                    }
                    hint.contains("http") || hint.contains("webhook") -> {
                        placeholders.add(PLACEHOLDER_WEBHOOK_URL)
                        triggers.add(TriggerSpec(nextId("trg", triggers.size + 1), "trg_webhook_inbound", mapOf(AstParameterKeys.URL to PLACEHOLDER_WEBHOOK_URL), triggerPos(triggers.size)))
                    }
                }
            }
        }
    }

    private fun mapTaskerActionCode(
        code: Int?,
        strArgs: List<String>,
        intArgs: List<Int>,
        pkg: String?,
        actions: MutableList<DagNode>,
        placeholders: LinkedHashSet<String>,
        warnings: MutableList<String>,
    ) {
        val joined = strArgs.joinToString(" ").lowercase(Locale.ROOT)
        when (code) {
            307 -> {
                val level = intArgs.firstOrNull()?.coerceIn(0, 100) ?: 50
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_volume_media",
                        parameters = mapOf(AstParameterKeys.SETTING_KEY to "volume_music", AstParameterKeys.SETTING_VALUE to level.toString()),
                        restoreOnDeactivate = true,
                        index = actions.size,
                    ),
                )
            }
            312 -> {
                val mode = if (intArgs.firstOrNull() == 0) "off" else "priority"
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_dnd_mode",
                        parameters = mapOf(AstParameterKeys.SETTING_KEY to "dnd_mode", AstParameterKeys.SETTING_VALUE to mode),
                        restoreOnDeactivate = true,
                        index = actions.size,
                    ),
                )
            }
            810 -> {
                val level = intArgs.firstOrNull()?.coerceIn(0, 255) ?: 128
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_brightness",
                        parameters = mapOf(AstParameterKeys.SETTING_KEY to "screen_brightness", AstParameterKeys.SETTING_VALUE to level.toString()),
                        restoreOnDeactivate = true,
                        index = actions.size,
                    ),
                )
            }
            20 -> {
                val packageName = pkg?.takeIf { it.isNotBlank() }
                    ?: strArgs.firstOrNull { it.contains('.') }
                    ?: PLACEHOLDER_PACKAGE_NAME
                if (packageName == PLACEHOLDER_PACKAGE_NAME) placeholders.add(PLACEHOLDER_PACKAGE_NAME)
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_launch_app",
                        parameters = mapOf(AstParameterKeys.PACKAGE_NAME to packageName),
                        restoreOnDeactivate = false,
                        index = actions.size,
                    ),
                )
            }
            118, 339 -> {
                val url = strArgs.firstOrNull { it.startsWith("http", ignoreCase = true) } ?: PLACEHOLDER_WEBHOOK_URL
                if (url == PLACEHOLDER_WEBHOOK_URL) placeholders.add(PLACEHOLDER_WEBHOOK_URL)
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_http_request",
                        parameters = mapOf(AstParameterKeys.URL to url, "method" to if (code == 339) "POST" else "GET"),
                        restoreOnDeactivate = false,
                        index = actions.size,
                    ),
                )
            }
            523, 548, 559 -> {
                val title = strArgs.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "Tasker Alert"
                val message = strArgs.getOrNull(1)?.takeIf { it.isNotBlank() } ?: title
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_notification_show",
                        parameters = mapOf("title" to title, "message" to message),
                        restoreOnDeactivate = false,
                        index = actions.size,
                    ),
                )
            }
            425 -> {
                val enabled = intArgs.firstOrNull() != 0
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_wifi_toggle",
                        parameters = mapOf(AstParameterKeys.SETTING_KEY to "wifi_enabled", AstParameterKeys.SETTING_VALUE to enabled.toString()),
                        restoreOnDeactivate = true,
                        index = actions.size,
                    ),
                )
            }
            294 -> {
                val enabled = intArgs.firstOrNull() != 0
                actions.add(
                    buildDagNode(
                        id = nextId("act", actions.size + 1),
                        blockTypeKey = "act_bt_toggle",
                        parameters = mapOf(AstParameterKeys.SETTING_KEY to "bluetooth_enabled", AstParameterKeys.SETTING_VALUE to enabled.toString()),
                        restoreOnDeactivate = true,
                        index = actions.size,
                    ),
                )
            }
            else -> {
                if (!pkg.isNullOrBlank()) {
                    actions.add(
                        buildDagNode(
                            id = nextId("act", actions.size + 1),
                            blockTypeKey = "act_launch_app",
                            parameters = mapOf(AstParameterKeys.PACKAGE_NAME to pkg),
                            restoreOnDeactivate = false,
                            index = actions.size,
                        ),
                    )
                } else if (joined.isNotBlank()) {
                    val url = URL_REGEX.find(joined)?.value
                    if (url != null) {
                        actions.add(
                            buildDagNode(
                                id = nextId("act", actions.size + 1),
                                blockTypeKey = "act_http_request",
                                parameters = mapOf(AstParameterKeys.URL to url),
                                restoreOnDeactivate = false,
                                index = actions.size,
                            ),
                        )
                    } else {
                        if (code != null) {
                            warnings.add("Tasker action code $code mapped to notification fallback.")
                        }
                        actions.add(
                            buildDagNode(
                                id = nextId("act", actions.size + 1),
                                blockTypeKey = "act_notification_show",
                                parameters = mapOf("title" to "Tasker Step", "message" to strArgs.firstOrNull().orEmpty().take(120)),
                                restoreOnDeactivate = false,
                                index = actions.size,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun extractTaskerRegexFallback(
        rawXml: String,
        triggers: MutableList<TriggerSpec>,
        actions: MutableList<DagNode>,
        placeholders: LinkedHashSet<String>,
        warnings: MutableList<String>,
    ) {
        val strMatches = Regex("<Str[^>]*>([^<]*)</Str>").findAll(rawXml).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        val codeMatches = Regex("<code>(\\d+)</code>").findAll(rawXml).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        val pkgMatches = Regex("<appPkg>([^<]+)</appPkg>").findAll(rawXml).map { it.groupValues[1].trim() }.toList()

        for (code in codeMatches) {
            if (code in setOf(160, 3, 30, 10, 140, 7)) {
                mapTaskerTriggerCode(code, strMatches, pkgMatches.firstOrNull(), triggers, placeholders)
            } else {
                mapTaskerActionCode(code, strMatches, emptyList(), pkgMatches.firstOrNull(), actions, placeholders, warnings)
            }
        }
    }

    private fun executeInFlowOffline(
        operationKey: String,
        inputText: String,
        instruction: String,
    ): JSONObject {
        val cleanInput = inputText.trim()
        val result = when {
            operationKey.contains("classify", ignoreCase = true) ||
                operationKey.contains("route", ignoreCase = true) ||
                operationKey.contains("sentiment", ignoreCase = true) -> {
                classifyOffline(cleanInput, instruction)
            }
            operationKey.contains("extract", ignoreCase = true) ||
                operationKey.contains("ner", ignoreCase = true) -> {
                extractJsonOffline(cleanInput, instruction)
            }
            else -> summarizeOffline(cleanInput)
        }
        return enrichInFlowResult(
            obj = result,
            operationKey = operationKey,
            backend = AiBackend.ON_DEVICE_NANO.name,
            model = "on-device-nano-deterministic",
        )
    }

    private fun summarizeOffline(text: String): JSONObject {
        if (text.isEmpty()) {
            return JSONObject().apply {
                put("summary", "")
                put("keyPoints", JSONArray())
                put("wordCount", 0)
            }
        }
        val words = text.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        val sentences = text.split(SENTENCE_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val ranked = if (sentences.size <= 2) {
            sentences
        } else {
            val freq = HashMap<String, Int>()
            for (w in words) {
                val norm = w.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }
                if (norm.length >= 3 && norm !in STOPWORDS) {
                    freq[norm] = (freq[norm] ?: 0) + 1
                }
            }
            sentences.mapIndexed { index, sentence ->
                val tokens = sentence.lowercase(Locale.ROOT).split(WHITESPACE_REGEX)
                val keywordScore = tokens.sumOf { tok -> freq[tok.trim { !it.isLetterOrDigit() }] ?: 0 }
                val positionBonus = if (index == 0) 3 else 0
                Triple(index, keywordScore + positionBonus, sentence)
            }
                .sortedByDescending { it.second }
                .take(2)
                .sortedBy { it.first }
                .map { it.third }
        }

        val summary = ranked.joinToString(" ").take(280)
        val keyPoints = JSONArray().apply {
            ranked.forEach { put(it.take(140)) }
        }
        return JSONObject().apply {
            put("summary", summary)
            put("keyPoints", keyPoints)
            put("wordCount", words.size)
        }
    }

    private fun classifyOffline(text: String, instruction: String): JSONObject {
        val lower = text.lowercase(Locale.ROOT)
        val candidates = parseCandidateLabels(instruction)

        if (candidates.isNotEmpty()) {
            var bestLabel = candidates.first()
            var bestScore = -1
            val matchedLabels = JSONArray()
            for (label in candidates) {
                val labelTokens = label.lowercase(Locale.ROOT).split(Regex("[\\s_-]+")).filter { it.isNotBlank() }
                val score = labelTokens.count { lower.contains(it) }
                if (score > 0) matchedLabels.put(label)
                if (score > bestScore) {
                    bestScore = score
                    bestLabel = label
                }
            }
            val confidence = if (bestScore > 0) (0.65 + (bestScore * 0.1).coerceAtMost(0.30)) else 0.50
            return JSONObject().apply {
                put("category", bestLabel)
                put("confidence", confidence)
                put("labels", if (matchedLabels.length() > 0) matchedLabels else JSONArray().put(bestLabel))
            }
        }

        val scores = linkedMapOf(
            "URGENT" to countHits(lower, listOf("urgent", "asap", "immediately", "alert", "critical", "error", "failed", "dringend", "عاجل", "דחוף")),
            "FINANCE" to countHits(lower, listOf("invoice", "payment", "bank", "receipt", "usd", "eur", "$", "rechnung", "فاتورة", "חשבונית", "תשלום")),
            "WORK" to countHits(lower, listOf("meeting", "calendar", "project", "deadline", "deploy", "ticket", "arbeit", "اجتماع", "עבודה", "פגישה")),
            "TRAVEL" to countHits(lower, listOf("flight", "hotel", "train", "gate", "ride", "maps", "reise", "رحلة", "טיסה", "נסיעה")),
            "SOCIAL" to countHits(lower, listOf("hey", "dinner", "party", "weekend", "whatsapp", "chat", "hallo", "مرحبا", "שלום")),
        )
        val top = scores.maxByOrNull { it.value }
        val category = if (top != null && top.value > 0) top.key else "GENERAL"
        val confidence = if (top != null && top.value > 0) (0.65 + (top.value * 0.08).coerceAtMost(0.30)) else 0.55
        val activeLabels = JSONArray().apply {
            scores.filterValues { it > 0 }.keys.forEach { put(it) }
            if (length() == 0) put("GENERAL")
        }
        return JSONObject().apply {
            put("category", category)
            put("confidence", confidence)
            put("labels", activeLabels)
        }
    }

    private fun extractJsonOffline(text: String, instruction: String): JSONObject {
        val extracted = JSONObject()

        // 1. Key-value lines such as "Order ID: 12345" or "amount=49.99"
        for (line in text.lines()) {
            val match = KEY_VALUE_LINE_REGEX.matchEntire(line.trim()) ?: continue
            val rawKey = match.groupValues[1].trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
            val value = match.groupValues[2].trim()
            if (rawKey.isNotEmpty() && value.isNotEmpty()) {
                extracted.put(rawKey, value)
            }
        }

        // 2. Typed entity extraction
        val urls = URL_REGEX.findAll(text).map { it.value }.distinct().toList()
        if (urls.isNotEmpty()) extracted.put("urls", JSONArray(urls))

        val emails = EMAIL_REGEX.findAll(text).map { it.value }.distinct().toList()
        if (emails.isNotEmpty()) extracted.put("emails", JSONArray(emails))

        val numbers = NUMBER_REGEX.findAll(text).map { it.value }.distinct().toList()
        if (numbers.isNotEmpty()) extracted.put("numbers", JSONArray(numbers))

        val dates = DATE_OR_TIME_REGEX.findAll(text).map { it.value }.distinct().toList()
        if (dates.isNotEmpty()) extracted.put("datesOrTimes", JSONArray(dates))

        // 3. Map requested keys from instruction if provided and missing
        val requestedKeys = parseCandidateLabels(instruction)
        for (reqKey in requestedKeys) {
            val normKey = reqKey.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            if (normKey.isEmpty() || extracted.has(normKey)) continue
            when {
                normKey.contains("url") || normKey.contains("link") -> if (urls.isNotEmpty()) extracted.put(normKey, urls.first())
                normKey.contains("email") || normKey.contains("mail") -> if (emails.isNotEmpty()) extracted.put(normKey, emails.first())
                normKey.contains("date") || normKey.contains("time") -> if (dates.isNotEmpty()) extracted.put(normKey, dates.first())
                normKey.contains("amount") || normKey.contains("price") || normKey.contains("count") || normKey.contains("number") ->
                    if (numbers.isNotEmpty()) extracted.put(normKey, numbers.first())
            }
        }

        return JSONObject().apply {
            put("extracted", extracted)
            put("rawLength", text.length)
        }
    }

    private fun enrichInFlowResult(
        obj: JSONObject,
        operationKey: String,
        backend: String,
        model: String,
    ): JSONObject = JSONObject(obj.toString()).apply {
        if (has("entries") && !has("extracted")) {
            val extractedObj = JSONObject()
            val entries = optJSONArray("entries")
            if (entries != null) {
                for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    val key = entry.optString("key").trim()
                    if (key.isNotEmpty()) {
                        extractedObj.put(key, entry.optString("value", ""))
                    }
                }
            }
            put("extracted", extractedObj)
        }
        put("ok", true)
        put("operationKey", operationKey)
        put("backend", backend)
        put("model", model)
    }

    private suspend fun requestGeminiJson(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userPrompt: String,
        responseSchema: JSONObject,
    ): JSONObject = withContext(Dispatchers.IO) {
        val encodedModel = URLEncoder.encode(model, Charsets.UTF_8.name())
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent")

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction)),
                ),
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    },
                ),
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchema)
                },
            )
        }

        val responseBody = executeHttpPostJson(
            url = url,
            body = payload.toString(),
            headers = mapOf("x-goog-api-key" to apiKey),
        )
        val root = JSONObject(responseBody)
        val candidates = root.optJSONArray("candidates")
            ?: throw IllegalStateException("Gemini response missing candidates")
        if (candidates.length() == 0) {
            throw IllegalStateException("Gemini returned empty candidates")
        }
        val text = candidates.getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        parseJsonObjectRobust(text)
    }

    private suspend fun requestLocalOpenAiJson(
        endpoint: String,
        model: String,
        systemInstruction: String,
        userPrompt: String,
    ): JSONObject = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeOpenAiEndpoint(endpoint)
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.1)
            put("response_format", JSONObject().put("type", "json_object"))
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemInstruction))
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                },
            )
        }

        val responseBody = executeHttpPostJson(
            url = URL(normalizedUrl),
            body = payload.toString(),
            headers = emptyMap(),
        )
        val root = JSONObject(responseBody)
        val choices = root.optJSONArray("choices")
            ?: throw IllegalStateException("Local AI response missing choices")
        if (choices.length() == 0) {
            throw IllegalStateException("Local AI returned empty choices")
        }
        val content = choices.getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
        parseJsonObjectRobust(content)
    }

    private fun executeHttpPostJson(
        url: URL,
        body: String,
        headers: Map<String, String>,
    ): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
            doInput = true
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { os ->
                os.write(body.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${text.take(200)}")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun buildDraftFromLlmJson(
        raw: JSONObject,
        fallbackTitle: String,
        localeTag: String,
        modelBadge: String,
    ): CompiledFlowDraft {
        val warnings = jsonStringList(raw.optJSONArray("warnings")).toMutableList()
        val placeholders = LinkedHashSet(jsonStringList(raw.optJSONArray("placeholders")))

        val title = raw.optString("title").ifBlank {
            raw.optJSONObject("metadata")?.optString("title").orEmpty().ifBlank { fallbackTitle }
        }
        val description = raw.optString("description").ifBlank {
            raw.optJSONObject("metadata")?.optString("description").orEmpty()
        }
        val folderTag = raw.optString("folderTag").ifBlank {
            raw.optJSONObject("metadata")?.optString("folderTag").orEmpty().ifBlank { "General" }
        }

        val rawTriggers = raw.optJSONArray("triggers")
        val triggers = mutableListOf<TriggerSpec>()
        if (rawTriggers != null) {
            for (i in 0 until rawTriggers.length()) {
                val tObj = rawTriggers.optJSONObject(i) ?: continue
                val key = tObj.optString("blockTypeKey").trim()
                if (key.isEmpty()) continue
                val params = extractParametersMap(tObj)
                collectPlaceholdersFromMap(params, placeholders)
                triggers.add(
                    TriggerSpec(
                        id = tObj.optString("id").ifBlank { nextId("trg", triggers.size + 1) },
                        blockTypeKey = key,
                        parameters = params,
                        position = triggerPos(triggers.size),
                    ),
                )
            }
        }
        if (triggers.isEmpty()) {
            warnings.add("Model returned no trigger; defaulted to time window trigger.")
            triggers.add(
                TriggerSpec(
                    id = "trg_1",
                    blockTypeKey = "trg_time_window",
                    parameters = mapOf("startHour" to "9", "endHour" to "17"),
                    position = triggerPos(0),
                ),
            )
        }

        val rawConstraints = raw.optJSONArray("constraints")
        val constraints = mutableListOf<ConstraintSpec>()
        if (rawConstraints != null) {
            for (i in 0 until rawConstraints.length()) {
                val cObj = rawConstraints.optJSONObject(i) ?: continue
                val key = cObj.optString("blockTypeKey").trim()
                if (key.isEmpty()) continue
                val params = extractParametersMap(cObj)
                collectPlaceholdersFromMap(params, placeholders)
                val def = BlockRegistry.getByKey(key)
                constraints.add(
                    ConstraintSpec(
                        id = cObj.optString("id").ifBlank { nextId("cnd", constraints.size + 1) },
                        blockTypeKey = key,
                        operator = parseEnumSafe(cObj.optString("operator"), LogicOperator.AND),
                        negated = cObj.optBoolean("negated", false),
                        powerTier = def?.powerTier ?: PowerTier.TIER_1_ZERO,
                        parameters = params,
                    ),
                )
            }
        }

        val graphObj = raw.optJSONObject("executionGraph")
        val rawNodes = raw.optJSONArray("nodes") ?: graphObj?.optJSONArray("nodes")
        val nodes = mutableListOf<DagNode>()
        if (rawNodes != null) {
            for (i in 0 until rawNodes.length()) {
                val nObj = rawNodes.optJSONObject(i) ?: continue
                val key = nObj.optString("blockTypeKey").trim()
                if (key.isEmpty()) continue
                val params = extractParametersMap(nObj)
                collectPlaceholdersFromMap(params, placeholders)
                val def = BlockRegistry.getByKey(key)
                if (def == null) {
                    warnings.add("Unrecognized block key '$key' returned by model.")
                }
                val kind = def?.defaultKind ?: parseEnumSafe(nObj.optString("kind"), NodeKind.ACTION)
                val restore = if (nObj.has("restoreOnDeactivate")) {
                    nObj.optBoolean("restoreOnDeactivate", false)
                } else {
                    def?.supportsRestore == true
                }
                nodes.add(
                    DagNode(
                        id = nObj.optString("id").ifBlank { nextId("act", nodes.size + 1) },
                        kind = kind,
                        blockTypeKey = key,
                        parameters = params,
                        restoreOnDeactivate = restore,
                        continueOnError = nObj.optBoolean("continueOnError", false),
                        actionGroup = def?.actionGroup ?: ActionGroup.NORMAL,
                        position = nodePos(nodes.size),
                    ),
                )
            }
        }
        if (nodes.isEmpty()) {
            warnings.add("Model returned no action nodes; added a fallback notification.")
            nodes.add(
                buildDagNode(
                    id = "act_1",
                    blockTypeKey = "act_notification_show",
                    parameters = mapOf("title" to title, "message" to description.ifBlank { title }),
                    restoreOnDeactivate = false,
                    index = 0,
                ),
            )
        }

        val rawEdges = raw.optJSONArray("edges") ?: graphObj?.optJSONArray("edges")
        val nodeIds = nodes.map { it.id }.toSet()
        val edges = mutableListOf<DagEdge>()
        if (rawEdges != null) {
            for (i in 0 until rawEdges.length()) {
                val eObj = rawEdges.optJSONObject(i) ?: continue
                val from = eObj.optString("fromNodeId")
                val to = eObj.optString("toNodeId")
                if (from in nodeIds && to in nodeIds && from != to) {
                    edges.add(DagEdge(from, to, eObj.optString("branchLabel", "next")))
                }
            }
        }
        if (edges.isEmpty() && nodes.size > 1) {
            edges.addAll(chainSequentialEdges(nodes))
        }

        val incoming = edges.map { it.toNodeId }.toSet()
        val entryIds = nodes.filter { it.id !in incoming }.map { it.id }.ifEmpty { listOf(nodes.first().id) }

        val ast = AutomationRuleAST(
            ruleId = raw.optString("ruleId").ifBlank { "rule_${UUID.randomUUID().toString().take(8)}" },
            metadata = RuleMetadata(
                title = title,
                description = description,
                folderTag = folderTag,
                isEnabled = true,
                collisionPolicy = CollisionPolicy.ABORT_NEW,
                createdLocale = localeTag.ifBlank { "en" },
            ),
            triggers = triggers,
            constraints = layoutConstraints(constraints, triggers.size),
            executionGraph = RootDAGNode(
                entryNodeIds = entryIds,
                nodes = nodes,
                edges = edges,
            ),
        )

        val privileges = computePrivileges(ast)
        if (PrivilegeLevel.ACCESSIBILITY_SERVICE in privileges) {
            warnings.add("Draft includes an Accessibility-privileged block; review permissions before enabling.")
        }

        return CompiledFlowDraft(
            ast = ast,
            warnings = warnings.distinct(),
            requiredPrivileges = privileges,
            placeholders = placeholders.toList(),
            modelBadge = modelBadge,
        )
    }

    private fun extractParametersMap(obj: JSONObject): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val paramObj = obj.optJSONObject("parameters")
        if (paramObj != null) {
            val keys = paramObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                result[key] = paramObj.optString(key, "")
            }
        }
        val entries = obj.optJSONArray("parameterEntries")
        if (entries != null) {
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val key = entry.optString("key").trim()
                if (key.isNotEmpty()) {
                    result[key] = entry.optString("value", "")
                }
            }
        }
        return result
    }

    private fun collectPlaceholdersFromMap(params: Map<String, String>, target: MutableSet<String>) {
        for (value in params.values) {
            PLACEHOLDER_REGEX.findAll(value).forEach { match ->
                target.add(match.value)
            }
        }
    }

    private fun computePrivileges(ast: AutomationRuleAST): List<PrivilegeLevel> {
        val set = LinkedHashSet<PrivilegeLevel>()
        ast.triggers.forEach { set.add(BlockRegistry.getByKey(it.blockTypeKey)?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX) }
        ast.constraints.forEach { set.add(BlockRegistry.getByKey(it.blockTypeKey)?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX) }
        ast.executionGraph.nodes.forEach { set.add(BlockRegistry.getByKey(it.blockTypeKey)?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX) }
        return if (set.isEmpty()) listOf(PrivilegeLevel.STANDARD_SANDBOX) else set.toList()
    }

    private fun buildDagNode(
        id: String,
        blockTypeKey: String,
        parameters: Map<String, String>,
        restoreOnDeactivate: Boolean,
        index: Int,
    ): DagNode {
        val def = BlockRegistry.getByKey(blockTypeKey)
        return DagNode(
            id = id,
            kind = def?.defaultKind ?: NodeKind.ACTION,
            blockTypeKey = blockTypeKey,
            parameters = parameters,
            restoreOnDeactivate = restoreOnDeactivate,
            continueOnError = false,
            actionGroup = def?.actionGroup ?: ActionGroup.NORMAL,
            position = nodePos(index),
        )
    }

    private fun layoutConstraints(constraints: List<ConstraintSpec>, triggerCount: Int): List<ConstraintSpec> {
        val baseY = 80f + maxOf(1, triggerCount) * 140f
        return constraints.mapIndexed { index, spec ->
            spec.copy(position = CanvasPosition(64f, baseY + index * 120f))
        }
    }

    private fun chainSequentialEdges(nodes: List<DagNode>): List<DagEdge> {
        if (nodes.size < 2) return emptyList()
        return (0 until nodes.lastIndex).map { idx ->
            DagEdge(
                fromNodeId = nodes[idx].id,
                toNodeId = nodes[idx + 1].id,
                branchLabel = "next",
            )
        }
    }

    private fun triggerPos(index: Int) = CanvasPosition(64f, 80f + index * 140f)
    private fun nodePos(index: Int) = CanvasPosition(360f + index * 260f, 140f)
    private fun nextId(prefix: String, index: Int) = "${prefix}_$index"

    private fun detectAppPackages(lowerPrompt: String): List<AppMatch> {
        val matches = mutableListOf<AppMatch>()
        for ((terms, pkg) in APP_KEYWORD_TO_PACKAGE) {
            val hit = terms.firstOrNull { lowerPrompt.contains(it) }
            if (hit != null) {
                matches.add(AppMatch(hit, pkg))
            }
        }
        return matches
    }

    private fun isAppUsedAsTrigger(lowerPrompt: String, matchedTerm: String, noTriggersYet: Boolean): Boolean {
        val idx = lowerPrompt.indexOf(matchedTerm)
        if (idx < 0) return false
        val clauseBreakBefore = maxOf(
            lowerPrompt.lastIndexOf(',', idx),
            lowerPrompt.lastIndexOf(';', idx),
            lowerPrompt.lastIndexOf('\n', idx),
        )
        val clauseStart = if (clauseBreakBefore >= 0) clauseBreakBefore + 1 else 0
        val clausePrefix = lowerPrompt.substring(clauseStart, idx)
        if (containsAny(clausePrefix, APP_TRIGGER_CONTEXT_VERBS)) return true
        if (containsAny(clausePrefix, APP_LAUNCH_ACTION_VERBS)) return false
        return noTriggersYet && containsAny(lowerPrompt, DND_MUTE_KEYWORDS + VOLUME_KEYWORDS + BRIGHTNESS_KEYWORDS)
    }

    private fun extractTimeWindow(lower: String): Pair<Int, Int> {
        val rangeMatch = TIME_RANGE_REGEX.find(lower)
        if (rangeMatch != null) {
            val start = rangeMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 22
            val end = rangeMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 23) ?: 7
            return start to end
        }
        return when {
            containsAny(lower, MORNING_KEYWORDS) -> 7 to 9
            containsAny(lower, EVENING_KEYWORDS) -> 18 to 22
            else -> 22 to 7
        }
    }

    private fun extractVolumeLevel(lower: String): Int {
        val explicit = extractNumberNearKeywords(lower, VOLUME_KEYWORDS, 0..100)
        if (explicit != null) return explicit
        return when {
            containsAny(lower, LOW_LEVEL_KEYWORDS) -> 15
            containsAny(lower, HIGH_OR_ABOVE_KEYWORDS) -> 85
            else -> 50
        }
    }

    private fun extractBrightnessLevel(lower: String): Int {
        val nearPercent = extractPercentNearKeywords(lower, BRIGHTNESS_KEYWORDS)
        if (nearPercent != null) {
            return ((nearPercent.coerceIn(0, 100) * 255) / 100).coerceIn(1, 255)
        }
        val explicit = extractNumberNearKeywords(lower, BRIGHTNESS_KEYWORDS, 1..255)
        if (explicit != null) {
            return if (explicit <= 100 && containsAny(lower, BRIGHTNESS_KEYWORDS)) {
                ((explicit * 255) / 100).coerceIn(1, 255)
            } else {
                explicit.coerceIn(1, 255)
            }
        }
        return when {
            containsAny(lower, LOW_LEVEL_KEYWORDS) -> 40
            containsAny(lower, HIGH_OR_ABOVE_KEYWORDS) -> 230
            else -> 128
        }
    }

    private fun extractPercentNearKeywords(text: String, keywords: List<String>): Int? {
        for (kw in keywords) {
            val idx = text.indexOf(kw)
            if (idx < 0) continue
            val end = (idx + kw.length + 28).coerceAtMost(text.length)
            val start = (idx - 16).coerceAtLeast(0)
            val slice = text.substring(start, end)
            val match = Regex("(\\d{1,3})\\s*%").find(slice)?.groupValues?.get(1)?.toIntOrNull()
            if (match != null) return match
        }
        return Regex("(\\d{1,3})\\s*%").find(text)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun extractNumberNearKeywords(text: String, keywords: List<String>, range: IntRange): Int? {
        for (kw in keywords) {
            val idx = text.indexOf(kw)
            if (idx < 0) continue
            val start = (idx - 12).coerceAtLeast(0)
            val end = (idx + kw.length + 28).coerceAtMost(text.length)
            val near = extractPercentOrNumber(text.substring(start, end), range)
            if (near != null) return near
        }
        return extractPercentOrNumber(text, range)
    }

    private fun extractPercentOrNumber(text: String, range: IntRange): Int? {
        val matches = NUMBER_REGEX.findAll(text).mapNotNull { it.value.toIntOrNull() }.toList()
        return matches.firstOrNull { it in range }
    }

    private fun extractQuotedValue(text: String): String? {
        val match = QUOTED_VALUE_REGEX.find(text) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
    }

    private fun summarizeTitle(prompt: String): String {
        val clean = prompt.trim().replace(WHITESPACE_REGEX, " ")
        if (clean.isEmpty()) return "New Automation Rule"
        return if (clean.length <= 48) clean else clean.take(45).trimEnd() + "..."
    }

    private fun extractRecipeTitle(raw: String): String {
        val xmlTitle = Regex("<nme>([^<]+)</nme>").find(raw)?.groupValues?.get(1)?.trim()
        if (!xmlTitle.isNullOrEmpty()) return xmlTitle
        val firstLine = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        return summarizeTitle(firstLine.ifEmpty { "Imported Recipe" })
    }

    private fun inferFolderTag(triggers: List<TriggerSpec>, actions: List<DagNode>): String {
        val keys = triggers.map { it.blockTypeKey } + actions.map { it.blockTypeKey }
        return when {
            keys.any { it.contains("ai_") } -> "AI Flows"
            keys.any { it.contains("battery") || it.contains("charging") } -> "Power"
            keys.any { it.contains("wifi") || it.contains("bt") } -> "Connectivity"
            keys.any { it.contains("webhook") || it.contains("http") } -> "Webhooks"
            keys.any { it.contains("dnd") || it.contains("time") } -> "Schedules"
            else -> "General"
        }
    }

    private fun normalizeOpenAiEndpoint(rawEndpoint: String): String {
        val trimmed = rawEndpoint.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_LOCAL_ENDPOINT
        return when {
            trimmed.endsWith("/chat/completions", ignoreCase = true) -> trimmed
            trimmed.endsWith("/v1", ignoreCase = true) -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    private fun parseJsonObjectRobust(rawText: String): JSONObject {
        val stripped = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) stripped.substring(start, end + 1) else stripped
        return JSONObject(slice)
    }

    private fun jsonStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { idx ->
            array.optString(idx).trim().takeIf { it.isNotEmpty() }
        }
    }

    private inline fun <reified E : Enum<E>> parseEnumSafe(raw: String, fallback: E): E {
        if (raw.isBlank()) return fallback
        return try {
            enumValueOf<E>(raw.trim().uppercase(Locale.ROOT))
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }

    private fun resolveBackend(raw: String): AiBackend =
        AiBackend.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: AiBackend.ON_DEVICE_NANO

    private fun containsAny(text: String, keywords: List<String>): Boolean =
        keywords.any { text.contains(it) }

    private fun countHits(text: String, keywords: List<String>): Int =
        keywords.count { text.contains(it) }

    private fun parseCandidateLabels(instruction: String): List<String> {
        if (instruction.isBlank()) return emptyList()
        val cleaned = instruction
            .replace(Regex("(?i)(categories|labels|fields|keys|extract|classify into)\\s*[:=]?"), "")
        return cleaned.split(',', '|', ';', '/')
            .map { it.trim() }
            .filter { it.length in 2..36 }
            .distinct()
    }

    private fun buildAstCompilerSystemPrompt(): String = """
        You compile Android automation goals into a static AutomationRuleAST JSON draft for user review.
        Use canonical blockTypeKey values:
        Triggers: trg_battery_level, trg_charging_state, trg_wifi_connected, trg_bt_connected, trg_time_window, trg_sms_received, trg_webhook_inbound, trg_app_launched.
        Conditions: cnd_time_window, cnd_charging, cnd_wifi_connected, cnd_battery_above, cnd_battery_below.
        Actions: act_dnd_mode, act_volume_media, act_brightness, act_launch_app, act_notification_show, act_http_request, act_ai_summarize, act_ai_classify, act_ai_extract_json, act_wifi_toggle, act_bt_toggle.
        Always store Android packageName (e.g. com.whatsapp, com.spotify.music, com.google.android.apps.maps, com.google.android.youtube) for app blocks.
        Set restoreOnDeactivate=true on temporary state actions (DND, volume, brightness).
        Use placeholders like <WIFI_SSID>, <BT_DEVICE>, <WEBHOOK_URL> for missing device specifics and list them in placeholders.
        Never invoke or reference AccessibilityService unless strictly unavoidable, and flag any privileged requirement in warnings.
    """.trimIndent()

    private fun buildGoalUserPrompt(prompt: String, localeTag: String): String =
        "Locale: $localeTag\nUser automation goal:\n$prompt"

    private fun buildRecipeTranslatorSystemPrompt(): String = """
        You translate Tasker XML (<TaskerData>, <Profile>, <Task>, <Action>) or plain-text automation tutorials into a native AutomationRuleAST JSON draft.
        Map Tasker codes and text steps into canonical blockTypeKey values (trg_*, cnd_*, act_*).
        Preserve sequential action order with edges. Use placeholders like <WIFI_SSID> or <BT_DEVICE> when device-specific values are absent.
    """.trimIndent()

    private fun buildRecipeUserPrompt(rawRecipe: String, localeTag: String): String =
        "Locale: $localeTag\nInput recipe or Tasker XML:\n$rawRecipe"

    private fun buildInFlowStepSystemPrompt(operationKey: String): String = when {
        operationKey.contains("classify", ignoreCase = true) ->
            "Classify the input text concisely. Return JSON with category (string), confidence (number 0..1), and labels (string array)."
        operationKey.contains("extract", ignoreCase = true) ->
            "Extract structured key-value facts from the input text. Return JSON with an 'extracted' object."
        else ->
            "Summarize the input text concisely. Return JSON with summary (string), keyPoints (string array), and wordCount (integer)."
    }

    private fun buildInFlowStepUserPrompt(
        operationKey: String,
        inputText: String,
        instruction: String,
    ): String = buildString {
        append("Operation: ").append(operationKey).append('\n')
        if (instruction.isNotBlank()) append("Instruction: ").append(instruction).append('\n')
        append("Input:\n").append(inputText)
    }

    private fun astDraftResponseSchema(): JSONObject {
        val paramEntrySchema = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("key", JSONObject().put("type", "STRING"))
                    put("value", JSONObject().put("type", "STRING"))
                },
            )
            put("required", JSONArray().put("key").put("value"))
        }
        val paramEntriesArray = JSONObject().apply {
            put("type", "ARRAY")
            put("items", paramEntrySchema)
        }
        return JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("title", JSONObject().put("type", "STRING"))
                    put("description", JSONObject().put("type", "STRING"))
                    put("folderTag", JSONObject().put("type", "STRING"))
                    put(
                        "triggers",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("id", JSONObject().put("type", "STRING"))
                                            put("blockTypeKey", JSONObject().put("type", "STRING"))
                                            put("parameterEntries", paramEntriesArray)
                                        },
                                    )
                                    put("required", JSONArray().put("id").put("blockTypeKey"))
                                },
                            )
                        },
                    )
                    put(
                        "constraints",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("id", JSONObject().put("type", "STRING"))
                                            put("blockTypeKey", JSONObject().put("type", "STRING"))
                                            put("operator", JSONObject().put("type", "STRING"))
                                            put("negated", JSONObject().put("type", "BOOLEAN"))
                                            put("parameterEntries", paramEntriesArray)
                                        },
                                    )
                                    put("required", JSONArray().put("id").put("blockTypeKey"))
                                },
                            )
                        },
                    )
                    put(
                        "nodes",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("id", JSONObject().put("type", "STRING"))
                                            put("kind", JSONObject().put("type", "STRING"))
                                            put("blockTypeKey", JSONObject().put("type", "STRING"))
                                            put("restoreOnDeactivate", JSONObject().put("type", "BOOLEAN"))
                                            put("continueOnError", JSONObject().put("type", "BOOLEAN"))
                                            put("parameterEntries", paramEntriesArray)
                                        },
                                    )
                                    put("required", JSONArray().put("id").put("kind").put("blockTypeKey"))
                                },
                            )
                        },
                    )
                    put(
                        "edges",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("fromNodeId", JSONObject().put("type", "STRING"))
                                            put("toNodeId", JSONObject().put("type", "STRING"))
                                            put("branchLabel", JSONObject().put("type", "STRING"))
                                        },
                                    )
                                    put("required", JSONArray().put("fromNodeId").put("toNodeId"))
                                },
                            )
                        },
                    )
                    put("warnings", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                    put("placeholders", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                },
            )
            put("required", JSONArray().put("title").put("triggers").put("nodes"))
        }
    }

    private fun inFlowStepResponseSchema(operationKey: String): JSONObject = when {
        operationKey.contains("classify", ignoreCase = true) -> JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("category", JSONObject().put("type", "STRING"))
                    put("confidence", JSONObject().put("type", "NUMBER"))
                    put("labels", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                },
            )
            put("required", JSONArray().put("category").put("confidence").put("labels"))
        }
        operationKey.contains("extract", ignoreCase = true) -> JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put(
                        "entries",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("key", JSONObject().put("type", "STRING"))
                                            put("value", JSONObject().put("type", "STRING"))
                                        },
                                    )
                                    put("required", JSONArray().put("key").put("value"))
                                },
                            )
                        },
                    )
                },
            )
            put("required", JSONArray().put("entries"))
        }
        else -> JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("summary", JSONObject().put("type", "STRING"))
                    put("keyPoints", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                    put("wordCount", JSONObject().put("type", "INTEGER"))
                },
            )
            put("required", JSONArray().put("summary").put("keyPoints"))
        }
    }.let { schema ->
        // Normalize Gemini `entries` extraction schema if needed when parsed in enrichInFlowResult
        schema
    }

    private fun Element.firstChildText(tagName: String): String? {
        val list = getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun Element.nestedTagText(parentTag: String, childTag: String): String? {
        val parents = getElementsByTagName(parentTag)
        for (i in 0 until parents.length) {
            val parent = parents.item(i) as? Element ?: continue
            val value = parent.firstChildText(childTag)
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    private fun Element.collectStrValues(): List<String> {
        val list = getElementsByTagName("Str")
        return (0 until list.length).mapNotNull { idx ->
            list.item(idx)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun Element.collectIntValues(): List<Int> {
        val list = getElementsByTagName("Int")
        return (0 until list.length).mapNotNull { idx ->
            val el = list.item(idx) as? Element ?: return@mapNotNull null
            el.getAttribute("val").toIntOrNull() ?: el.textContent.trim().toIntOrNull()
        }
    }

    private data class AppMatch(
        val matchedTerm: String,
        val packageName: String,
    )

    private companion object {
        private const val HTTP_TIMEOUT_MS = 8_000
        private const val DEFAULT_THINKING_MODEL = "gemini-4-carbon"
        private const val DEFAULT_EXECUTION_MODEL = "gemini-4-hydrogen"
        private const val DEFAULT_LOCAL_MODEL = "gemma4"
        private const val DEFAULT_LOCAL_ENDPOINT = "http://127.0.0.1:11434/v1/chat/completions"

        private const val OP_SUMMARIZE = "act_ai_summarize"
        private const val BADGE_ON_DEVICE_NANO = "On-Device Nano (Offline)"
        private const val BADGE_ON_DEVICE_FALLBACK = "On-Device Nano (Fallback)"
        private const val BADGE_OFFLINE_PARSER = "Offline Recipe Parser"
        private const val BADGE_OFFLINE_PARSER_FALLBACK = "Offline Recipe Parser (Fallback)"

        private const val PLACEHOLDER_WIFI_SSID = "<WIFI_SSID>"
        private const val PLACEHOLDER_BT_DEVICE = "<BT_DEVICE>"
        private const val PLACEHOLDER_WEBHOOK_URL = "<WEBHOOK_URL>"
        private const val PLACEHOLDER_SMS_SENDER = "<SMS_SENDER>"
        private const val PLACEHOLDER_PACKAGE_NAME = "<APP_PACKAGE>"

        private val PLACEHOLDER_REGEX = Regex("<[A-Z0-9_]+>")
        private val URL_REGEX = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
        private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        private val NUMBER_REGEX = Regex("\\b\\d+(?:\\.\\d+)?\\b")
        private val DATE_OR_TIME_REGEX = Regex("\\b(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}:\\d{2}(?:\\s?[ap]m)?)\\b", RegexOption.IGNORE_CASE)
        private val TIME_RANGE_REGEX = Regex("\\b(\\d{1,2})(?::\\d{2})?\\s*(?:-|to|bis|until|إلى|حتى|עד)\\s*(\\d{1,2})(?::\\d{2})?\\b", RegexOption.IGNORE_CASE)
        private val QUOTED_VALUE_REGEX = Regex("\"([^\"]+)\"|'([^']+)'|«([^»]+)»")
        private val KEY_VALUE_LINE_REGEX = Regex("^([A-Za-z0-9 _-]{2,32})\\s*[:=]\\s*(.+)$")
        private val STEP_PREFIX_REGEX = Regex("^(?:\\d+[.)]|[-*•]|step\\s+\\d+[:.])\\s*", RegexOption.IGNORE_CASE)
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val SENTENCE_SPLIT_REGEX = Regex("[.!?؟。\n]+")

        private val STOPWORDS = setOf(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
            "der", "die", "das", "und", "mit", "für", "von", "ist", "ein", "eine",
        )

        private val BATTERY_KEYWORDS = listOf("battery", "akku", "batterie", "بطارية", "البطارية", "סוללה", "הסוללה")
        private val CHARGING_KEYWORDS = listOf("charging", "charger", "plug", "laden", "ladegerät", "aufladen", "شحن", "شاحن", "يشحن", "טעינה", "מטען", "נטען")
        private val UNPLUGGED_KEYWORDS = listOf("unplug", "disconnect", "not charging", "abziehen", "nicht laden", "فصل", "غير متصل", "ניתוק", "לא נטען")
        private val WHILE_KEYWORDS = listOf("while", "during", "während", "beim", "أثناء", "خلال", "בזמן", "תוך כדי")
        private val WIFI_KEYWORDS = listOf("wi-fi", "wifi", "wlan", "واي فاي", "واي-فاي", "ווי-פי", "וויפי", "ויי-פיי")
        private val BT_KEYWORDS = listOf("bluetooth", "headset", "headphones", "بلوتوث", "سماعة", "בלוטות", "בלוטוס", "אוזניות")
        private val TIME_KEYWORDS = listOf("night", "sleep", "bedtime", "evening", "morning", "nacht", "schlaf", "schlafen", "abend", "morgen", "ليل", "ليلاً", "نوم", "مساء", "صباح", "לילה", "שינה", "ערב", "בוקר")
        private val MORNING_KEYWORDS = listOf("morning", "morgen", "صباح", "בוקר")
        private val EVENING_KEYWORDS = listOf("evening", "abend", "مساء", "ערב")
        private val DND_MUTE_KEYWORDS = listOf("dnd", "do not disturb", "mute", "silent", "quiet", "stumm", "lautlos", "nicht stören", "صامت", "كتم", "عدم الإزعاج", "השתק", "שקט", "נא לא להפריע")
        private val SILENT_KEYWORDS = listOf("silent", "mute", "stumm", "lautlos", "صامت", "كتم", "השתק", "שקט")
        private val VOLUME_KEYWORDS = listOf("volume", "lautstärke", "صوت", "مستوى الصوت", "עוצמה", "ווליום")
        private val BRIGHTNESS_KEYWORDS = listOf("brightness", "dim", "helligkeit", "dunkel", "سطوع", "إضاءة", "בהירות", "תאורה")
        private val WEBHOOK_KEYWORDS = listOf("webhook", "http", "api", "url", "ويب هوك", "وובהوك", "וובהוק")
        private val INBOUND_KEYWORDS = listOf("inbound", "receive", "incoming", "triggered by", "eingehend", "empfangen", "استلام", "وارد", "מתקבל", "נכנס")
        private val OUTBOUND_HTTP_KEYWORDS = listOf("send", "post", "call", "request", "fetch", "senden", "أرسل", "طلب", "שלח", "בקשה")
        private val SMS_KEYWORDS = listOf("sms", "text message", "nachricht", "رسالة", "رسائل", "הודעה", "סמס")
        private val SUMMARIZE_KEYWORDS = listOf("summarize", "summary", "digest", "zusammenfassen", "zusammenfassung", "لخص", "ملخص", "تلخيص", "סכם", "סיכום", "תקציר")
        private val NOTIFICATION_KEYWORDS = listOf("notify", "notification", "alert", "remind", "benachrichtigung", "إشعار", "تنبيه", "התראה", "תזכורת")
        private val HIGH_OR_ABOVE_KEYWORDS = listOf("above", "over", "high", "max", "full", "über", "hoch", "voll", "أعلى", "فوق", "مرتفع", "عالي", "مكتمل", "מעל", "גבוה", "מלא")
        private val LOW_LEVEL_KEYWORDS = listOf("low", "dim", "dark", "quiet", "down", "niedrig", "dunkel", "leise", "منخفض", "مظلم", "נמוך", "חשוך")
        private val TRIGGER_ONLY_MARKERS = listOf("when ", "if ", "whenever ", "on ", "wenn ", "falls ", "عند ", "عندما ", "כאשר ", "אם ")
        private val ACTION_MARKERS = listOf("set ", "mute", "open ", "launch ", "notify", "send ", "summarize", "dim ", "öffne", "stumm", "افتح", "لخص", "פתח", "השתק", "סכם")
        private val APP_TRIGGER_CONTEXT_VERBS = listOf("when ", "if ", "whenever ", "while ", "wenn ", "beim ", "عند فتح", "عندما ", "כאשר ", "בזמן ")
        private val APP_LAUNCH_ACTION_VERBS = listOf("open ", "launch ", "start ", "play ", "öffne ", "starte ", "افتح ", "شغل ", "פתח ", "הפעל ")

        private val APP_KEYWORD_TO_PACKAGE: List<Pair<List<String>, String>> = listOf(
            listOf("whatsapp", "واتساب", "واتس اب", "وואטסאפ") to "com.whatsapp",
            listOf("spotify", "سبوتيفاي", "ספוטיפיי") to "com.spotify.music",
            listOf("google maps", "maps", "driving", "navigation", "fahren", "karten", "خرائط", "قيادة", "ملاحة", "מפות", "נהיגה", "ניווט") to "com.google.android.apps.maps",
            listOf("youtube", "يوتيوب", "יוטיוב") to "com.google.android.youtube",
        )
    }
}
