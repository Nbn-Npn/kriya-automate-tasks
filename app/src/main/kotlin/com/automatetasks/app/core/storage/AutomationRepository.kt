package com.automatetasks.app.core.storage

import android.content.Context
import com.automatetasks.app.core.db.AutomateLocalDatabase
import com.automatetasks.app.core.db.SqliteExecutionLogRow
import com.automatetasks.app.core.model.AstJsonCodec
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CommunityFlowItem
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.SceneElementSpec
import com.automatetasks.app.core.model.SceneLayoutType
import com.automatetasks.app.core.model.SimpleSceneSpec
import com.automatetasks.app.core.model.WidgetSize
import com.automatetasks.app.core.model.WidgetStyle
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AppPreferences(
    val languageTag: String = "system",
    val aiBackend: String = "ON_DEVICE_NANO",
    val localAiEndpoint: String = "http://127.0.0.1:11434/v1/chat/completions",
    val localAiModel: String = "gemma4",
    val cloudGeminiApiKey: String = "",
    val cloudThinkingModel: String = "gemini-4-carbon",
    val cloudExecutionModel: String = "gemini-4-hydrogen",
    val googleWebClientId: String = "",
    val webhookServerEnabled: Boolean = false,
    val webhookPort: Int = 8765,
    val webhookBearerToken: String = "",
    val foregroundServiceEnabled: Boolean = true,
    val themeMode: String = "SYSTEM",
    val maxLoopIterations: Int = 100,
    val confirmDestructiveShell: Boolean = true,
    val installedConnectorIds: Set<String> = emptySet(),
    val starredTemplateIds: Set<String> = emptySet(),
    val savedCommunityFlowIds: Set<String> = emptySet(),
    val localProfileName: String = "",
    val localProfileUsername: String = "",
    val localProfileEmail: String = "",
    val localProfileBio: String = "",
    val isPremiumPlan: Boolean = false,
    val pluginCredentials: Map<String, Map<String, String>> = emptyMap(),
)

class AutomationRepository(
    private val storageDir: File,
    private val localDb: AutomateLocalDatabase? = null,
) {

    constructor(context: Context) : this(context.filesDir, AutomateLocalDatabase(context.applicationContext))

    val isSqliteActive: Boolean
        get() = localDb != null

    private val rulesFile = File(storageDir, RULES_FILE_NAME)
    private val prefsFile = File(storageDir, PREFS_FILE_NAME)
    private val globalsFile = File(storageDir, GLOBALS_FILE_NAME)
    private val widgetsFile = File(storageDir, WIDGETS_FILE_NAME)
    private val scenesFile = File(storageDir, SCENES_FILE_NAME)
    private val communityFlowsFile = File(storageDir, COMMUNITY_FLOWS_FILE_NAME)

    private val rulesMutex = Mutex()
    private val prefsMutex = Mutex()
    private val globalsMutex = Mutex()
    private val widgetsMutex = Mutex()
    private val scenesMutex = Mutex()
    private val communityFlowsMutex = Mutex()

    private val _rules = MutableStateFlow<List<AutomationRuleAST>>(emptyList())
    val rules: StateFlow<List<AutomationRuleAST>> = _rules.asStateFlow()

    private val _preferences = MutableStateFlow(AppPreferences())
    val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val _widgets = MutableStateFlow<List<HomeWidgetSpec>>(emptyList())
    val widgets: StateFlow<List<HomeWidgetSpec>> = _widgets.asStateFlow()

    private val _scenes = MutableStateFlow<List<SimpleSceneSpec>>(emptyList())
    val scenes: StateFlow<List<SimpleSceneSpec>> = _scenes.asStateFlow()

    private val _communityFlows = MutableStateFlow<List<CommunityFlowItem>>(emptyList())
    val communityFlows: StateFlow<List<CommunityFlowItem>> = _communityFlows.asStateFlow()

    init {
        storageDir.mkdirs()
        _rules.value = loadWithSqliteMigration(
            loadFromDb = { localDb!!.loadAllRules() },
            loadFromFile = ::loadRulesSync,
            saveToDb = { localDb!!.upsertRule(it) },
        )
        _preferences.value = loadPreferencesSync()
        _widgets.value = loadWithSqliteMigration(
            loadFromDb = { localDb!!.loadAllWidgets() },
            loadFromFile = ::loadWidgetsSync,
            saveToDb = { localDb!!.upsertWidget(it) },
        )
        _scenes.value = loadWithSqliteMigration(
            loadFromDb = { localDb!!.loadAllScenes() },
            loadFromFile = ::loadScenesSync,
            saveToDb = { localDb!!.upsertScene(it) },
        )
        _communityFlows.value = loadWithSqliteMigration(
            loadFromDb = { localDb!!.loadAllCommunityFlows() },
            loadFromFile = ::loadCommunityFlowsSync,
            saveToDb = { localDb!!.upsertCommunityFlow(it) },
        )
    }

    suspend fun upsertRule(rule: AutomationRuleAST) {
        withContext(Dispatchers.IO) {
            rulesMutex.withLock {
                val current = _rules.value
                val existingIndex = current.indexOfFirst { it.ruleId == rule.ruleId }
                val updated = if (existingIndex >= 0) {
                    current.toMutableList().apply { set(existingIndex, rule) }
                } else {
                    current + rule
                }
                localDb?.upsertRule(rule)
                writeTextAtomically(rulesFile, AstJsonCodec.listToJsonString(updated))
                _rules.value = updated
            }
        }
    }

    suspend fun deleteRule(ruleId: String) {
        withContext(Dispatchers.IO) {
            rulesMutex.withLock {
                val current = _rules.value
                val updated = current.filterNot { it.ruleId == ruleId }
                if (updated.size == current.size) return@withLock
                localDb?.deleteRule(ruleId)
                writeTextAtomically(rulesFile, AstJsonCodec.listToJsonString(updated))
                _rules.value = updated
            }
        }
    }

    suspend fun setRuleEnabled(ruleId: String, enabled: Boolean) {
        withContext(Dispatchers.IO) {
            rulesMutex.withLock {
                val current = _rules.value
                var updatedRule: AutomationRuleAST? = null
                val updated = current.map { rule ->
                    if (rule.ruleId == ruleId && rule.metadata.isEnabled != enabled) {
                        rule.copy(metadata = rule.metadata.copy(isEnabled = enabled)).also {
                            updatedRule = it
                        }
                    } else {
                        rule
                    }
                }
                val persistedRule = updatedRule ?: return@withLock
                localDb?.upsertRule(persistedRule)
                writeTextAtomically(rulesFile, AstJsonCodec.listToJsonString(updated))
                _rules.value = updated
            }
        }
    }

    fun getRule(ruleId: String): AutomationRuleAST? =
        _rules.value.firstOrNull { it.ruleId == ruleId }

    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        withContext(Dispatchers.IO) {
            prefsMutex.withLock {
                val current = _preferences.value
                val updated = transform(current)
                if (updated == current) return@withLock
                writeTextAtomically(prefsFile, preferencesToJson(updated).toString())
                _preferences.value = updated
            }
        }
    }

    suspend fun upsertWidget(widget: HomeWidgetSpec) {
        withContext(Dispatchers.IO) {
            widgetsMutex.withLock {
                val current = _widgets.value
                val existingIndex = current.indexOfFirst { it.widgetId == widget.widgetId }
                val updated = if (existingIndex >= 0) {
                    current.toMutableList().apply { set(existingIndex, widget) }
                } else {
                    current + widget
                }
                localDb?.upsertWidget(widget)
                writeTextAtomically(widgetsFile, widgetsToJsonArray(updated).toString())
                _widgets.value = updated
            }
        }
    }

    suspend fun deleteWidget(widgetId: String) {
        withContext(Dispatchers.IO) {
            widgetsMutex.withLock {
                val current = _widgets.value
                val updated = current.filterNot { it.widgetId == widgetId }
                if (updated.size == current.size) return@withLock
                localDb?.deleteWidget(widgetId)
                writeTextAtomically(widgetsFile, widgetsToJsonArray(updated).toString())
                _widgets.value = updated
            }
        }
    }

    suspend fun upsertScene(scene: SimpleSceneSpec) {
        withContext(Dispatchers.IO) {
            scenesMutex.withLock {
                val current = _scenes.value
                val existingIndex = current.indexOfFirst { it.sceneId == scene.sceneId }
                val updated = if (existingIndex >= 0) {
                    current.toMutableList().apply { set(existingIndex, scene) }
                } else {
                    current + scene
                }
                localDb?.upsertScene(scene)
                writeTextAtomically(scenesFile, scenesToJsonArray(updated).toString())
                _scenes.value = updated
            }
        }
    }

    suspend fun deleteScene(sceneId: String) {
        withContext(Dispatchers.IO) {
            scenesMutex.withLock {
                val current = _scenes.value
                val updated = current.filterNot { it.sceneId == sceneId }
                if (updated.size == current.size) return@withLock
                localDb?.deleteScene(sceneId)
                writeTextAtomically(scenesFile, scenesToJsonArray(updated).toString())
                _scenes.value = updated
            }
        }
    }

    suspend fun publishCommunityFlow(item: CommunityFlowItem) {
        withContext(Dispatchers.IO) {
            communityFlowsMutex.withLock {
                val current = _communityFlows.value
                val existingIndex = current.indexOfFirst { it.flowId == item.flowId }
                val updated = if (existingIndex >= 0) {
                    current.toMutableList().apply { set(existingIndex, item) }
                } else {
                    current + item
                }
                localDb?.upsertCommunityFlow(item)
                writeTextAtomically(communityFlowsFile, communityFlowsToJsonArray(updated).toString())
                _communityFlows.value = updated
            }
        }
    }

    suspend fun toggleCommunityFlowStar(flowId: String, increment: Boolean) {
        withContext(Dispatchers.IO) {
            communityFlowsMutex.withLock {
                val current = _communityFlows.value
                var updatedItem: CommunityFlowItem? = null
                val updated = current.map { item ->
                    if (item.flowId == flowId) {
                        val delta = if (increment) 1 else -1
                        val nextStars = (item.starCount + delta).coerceAtLeast(0)
                        if (nextStars != item.starCount) {
                            item.copy(starCount = nextStars).also { updatedItem = it }
                        } else {
                            item
                        }
                    } else {
                        item
                    }
                }
                val persistedItem = updatedItem ?: return@withLock
                localDb?.upsertCommunityFlow(persistedItem)
                writeTextAtomically(communityFlowsFile, communityFlowsToJsonArray(updated).toString())
                _communityFlows.value = updated
            }
        }
    }

    fun exportBackupJson(): String = JSONObject().apply {
        put("version", BACKUP_SCHEMA_VERSION)
        put("exportedAtEpochMs", System.currentTimeMillis())
        put("rules", JSONArray().apply {
            _rules.value.forEach { put(AstJsonCodec.toJsonObject(it)) }
        })
        put("widgets", widgetsToJsonArray(_widgets.value))
        put("scenes", scenesToJsonArray(_scenes.value))
    }.toString(2)

    suspend fun importBackupJson(raw: String): Int = withContext(Dispatchers.IO) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@withContext 0

        val importedRules: List<AutomationRuleAST>
        val importedWidgets: List<HomeWidgetSpec>
        val importedScenes: List<SimpleSceneSpec>

        if (trimmed.startsWith("[")) {
            importedRules = AstJsonCodec.listFromJsonString(trimmed)
            importedWidgets = emptyList()
            importedScenes = emptyList()
        } else {
            val root = JSONObject(trimmed)
            val rulesArr = root.optJSONArray("rules")
            importedRules = if (rulesArr != null) {
                buildList(rulesArr.length()) {
                    for (i in 0 until rulesArr.length()) {
                        add(AstJsonCodec.fromJsonObject(rulesArr.getJSONObject(i)))
                    }
                }
            } else {
                emptyList()
            }
            importedWidgets = widgetsFromJsonArray(root.optJSONArray("widgets"))
            importedScenes = scenesFromJsonArray(root.optJSONArray("scenes"))
        }

        if (importedRules.isNotEmpty()) {
            rulesMutex.withLock {
                val merged = mergeById(_rules.value, importedRules) { it.ruleId }
                importedRules.forEach { localDb?.upsertRule(it) }
                writeTextAtomically(rulesFile, AstJsonCodec.listToJsonString(merged))
                _rules.value = merged
            }
        }

        if (importedWidgets.isNotEmpty()) {
            widgetsMutex.withLock {
                val merged = mergeById(_widgets.value, importedWidgets) { it.widgetId }
                importedWidgets.forEach { localDb?.upsertWidget(it) }
                writeTextAtomically(widgetsFile, widgetsToJsonArray(merged).toString())
                _widgets.value = merged
            }
        }

        if (importedScenes.isNotEmpty()) {
            scenesMutex.withLock {
                val merged = mergeById(_scenes.value, importedScenes) { it.sceneId }
                importedScenes.forEach { localDb?.upsertScene(it) }
                writeTextAtomically(scenesFile, scenesToJsonArray(merged).toString())
                _scenes.value = merged
            }
        }

        importedRules.size + importedWidgets.size + importedScenes.size
    }

    fun recordExecutionLogToDb(
        logId: String,
        ruleId: String,
        status: String,
        durationMs: Long,
        detail: String,
        timestampMs: Long,
    ) {
        val db = localDb ?: return
        try {
            db.insertExecutionLog(
                SqliteExecutionLogRow(
                    logId = logId,
                    ruleId = ruleId,
                    status = status,
                    durationMs = durationMs,
                    detail = detail,
                    timestampMs = timestampMs,
                ),
            )
        } catch (_: Throwable) {
            // Keep execution pipeline non-fatal if SQLite log write fails.
        }
    }

    suspend fun readGlobalsJson(): String = withContext(Dispatchers.IO) {
        globalsMutex.withLock {
            if (!globalsFile.exists()) return@withLock "{}"
            val raw = globalsFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) "{}" else raw
        }
    }

    suspend fun writeGlobalsJson(raw: String) {
        withContext(Dispatchers.IO) {
            globalsMutex.withLock {
                val normalized = raw.trim().ifEmpty { "{}" }
                JSONObject(normalized)
                writeTextAtomically(globalsFile, normalized)
            }
        }
    }

    private inline fun <T> loadWithSqliteMigration(
        loadFromDb: () -> List<T>,
        loadFromFile: () -> List<T>,
        saveToDb: (T) -> Unit,
    ): List<T> {
        if (localDb == null) return loadFromFile()
        val dbItems = loadFromDb()
        if (dbItems.isNotEmpty()) return dbItems
        val fileItems = loadFromFile()
        if (fileItems.isNotEmpty()) {
            fileItems.forEach(saveToDb)
        }
        return fileItems
    }

    private fun loadRulesSync(): List<AutomationRuleAST> {
        if (!rulesFile.exists()) return emptyList()
        return try {
            AstJsonCodec.listFromJsonString(rulesFile.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun loadPreferencesSync(): AppPreferences {
        if (!prefsFile.exists()) return AppPreferences()
        return try {
            val raw = prefsFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) AppPreferences() else preferencesFromJson(JSONObject(raw))
        } catch (_: Throwable) {
            AppPreferences()
        }
    }

    private fun loadWidgetsSync(): List<HomeWidgetSpec> {
        if (!widgetsFile.exists()) return emptyList()
        return try {
            val raw = widgetsFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) emptyList() else widgetsFromJsonArray(JSONArray(raw))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun loadScenesSync(): List<SimpleSceneSpec> {
        if (!scenesFile.exists()) return emptyList()
        return try {
            val raw = scenesFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) emptyList() else scenesFromJsonArray(JSONArray(raw))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun loadCommunityFlowsSync(): List<CommunityFlowItem> {
        if (!communityFlowsFile.exists()) return emptyList()
        return try {
            val raw = communityFlowsFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) emptyList() else communityFlowsFromJsonArray(JSONArray(raw))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun preferencesToJson(prefs: AppPreferences): JSONObject = JSONObject().apply {
        put("languageTag", prefs.languageTag)
        put("aiBackend", prefs.aiBackend)
        put("localAiEndpoint", prefs.localAiEndpoint)
        put("localAiModel", prefs.localAiModel)
        put("cloudGeminiApiKey", prefs.cloudGeminiApiKey)
        put("cloudThinkingModel", prefs.cloudThinkingModel)
        put("cloudExecutionModel", prefs.cloudExecutionModel)
        put("googleWebClientId", prefs.googleWebClientId)
        put("webhookServerEnabled", prefs.webhookServerEnabled)
        put("webhookPort", prefs.webhookPort)
        put("webhookBearerToken", prefs.webhookBearerToken)
        put("foregroundServiceEnabled", prefs.foregroundServiceEnabled)
        put("themeMode", prefs.themeMode)
        put("maxLoopIterations", prefs.maxLoopIterations)
        put("confirmDestructiveShell", prefs.confirmDestructiveShell)
        put("installedConnectorIds", stringSetToJsonArray(prefs.installedConnectorIds))
        put("starredTemplateIds", stringSetToJsonArray(prefs.starredTemplateIds))
        put("savedCommunityFlowIds", stringSetToJsonArray(prefs.savedCommunityFlowIds))
        put("localProfileName", prefs.localProfileName)
        put("localProfileUsername", prefs.localProfileUsername)
        put("localProfileEmail", prefs.localProfileEmail)
        put("localProfileBio", prefs.localProfileBio)
        put("isPremiumPlan", prefs.isPremiumPlan)
        put("pluginCredentials", JSONObject().apply {
            prefs.pluginCredentials.forEach { (pluginId, creds) ->
                put(pluginId, JSONObject().apply {
                    creds.forEach { (k, v) -> put(k, v) }
                })
            }
        })
    }

    private fun preferencesFromJson(obj: JSONObject): AppPreferences {
        val defaults = AppPreferences()
        return AppPreferences(
            languageTag = obj.optString("languageTag", defaults.languageTag),
            aiBackend = obj.optString("aiBackend", defaults.aiBackend),
            localAiEndpoint = obj.optString("localAiEndpoint", defaults.localAiEndpoint),
            localAiModel = obj.optString("localAiModel", defaults.localAiModel),
            cloudGeminiApiKey = obj.optString("cloudGeminiApiKey", defaults.cloudGeminiApiKey),
            cloudThinkingModel = obj.optString("cloudThinkingModel", defaults.cloudThinkingModel),
            cloudExecutionModel = obj.optString("cloudExecutionModel", defaults.cloudExecutionModel),
            googleWebClientId = obj.optString("googleWebClientId", defaults.googleWebClientId),
            webhookServerEnabled = obj.optBoolean("webhookServerEnabled", defaults.webhookServerEnabled),
            webhookPort = obj.optInt("webhookPort", defaults.webhookPort),
            webhookBearerToken = obj.optString("webhookBearerToken", defaults.webhookBearerToken),
            foregroundServiceEnabled = obj.optBoolean("foregroundServiceEnabled", defaults.foregroundServiceEnabled),
            themeMode = obj.optString("themeMode", defaults.themeMode),
            maxLoopIterations = obj.optInt("maxLoopIterations", defaults.maxLoopIterations),
            confirmDestructiveShell = obj.optBoolean("confirmDestructiveShell", defaults.confirmDestructiveShell),
            installedConnectorIds = jsonArrayToStringSet(obj.optJSONArray("installedConnectorIds")),
            starredTemplateIds = jsonArrayToStringSet(obj.optJSONArray("starredTemplateIds")),
            savedCommunityFlowIds = jsonArrayToStringSet(obj.optJSONArray("savedCommunityFlowIds")),
            localProfileName = obj.optString("localProfileName", defaults.localProfileName),
            localProfileUsername = obj.optString("localProfileUsername", defaults.localProfileUsername),
            localProfileEmail = obj.optString("localProfileEmail", defaults.localProfileEmail),
            localProfileBio = obj.optString("localProfileBio", defaults.localProfileBio),
            isPremiumPlan = obj.optBoolean("isPremiumPlan", defaults.isPremiumPlan),
            pluginCredentials = parsePluginCredentials(obj.optJSONObject("pluginCredentials")),
        )
    }

    private fun parsePluginCredentials(obj: JSONObject?): Map<String, Map<String, String>> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, Map<String, String>>()
        val pluginKeys = obj.keys()
        while (pluginKeys.hasNext()) {
            val pluginId = pluginKeys.next()
            val inner = obj.optJSONObject(pluginId) ?: continue
            val map = LinkedHashMap<String, String>()
            val fieldKeys = inner.keys()
            while (fieldKeys.hasNext()) {
                val k = fieldKeys.next()
                val v = inner.optString(k, "")
                if (v.isNotBlank()) map[k] = v
            }
            if (map.isNotEmpty()) result[pluginId] = map
        }
        return result
    }

    private fun widgetsToJsonArray(widgets: List<HomeWidgetSpec>): JSONArray = JSONArray().apply {
        widgets.forEach { widget ->
            put(
                JSONObject().apply {
                    put("widgetId", widget.widgetId)
                    put("title", widget.title)
                    put("linkedRuleId", widget.linkedRuleId)
                    put("size", widget.size.name)
                    put("accentHex", widget.accentHex)
                    put("toggleMode", widget.toggleMode)
                    put("subtitle", widget.subtitle)
                    put("iconKey", widget.iconKey)
                    put("style", widget.style.name)
                    put("cornerRadiusDp", widget.cornerRadiusDp)
                },
            )
        }
    }

    private fun widgetsFromJsonArray(array: JSONArray?): List<HomeWidgetSpec> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    HomeWidgetSpec(
                        widgetId = obj.getString("widgetId"),
                        title = obj.optString("title", ""),
                        linkedRuleId = obj.optString("linkedRuleId", ""),
                        size = parseEnum(obj.optString("size"), WidgetSize.PILL_2X1),
                        accentHex = obj.optLong("accentHex", 0xFF2563EB),
                        toggleMode = obj.optBoolean("toggleMode", false),
                        subtitle = obj.optString("subtitle", ""),
                        iconKey = obj.optString("iconKey", "bolt").ifBlank { "bolt" },
                        style = parseEnum(obj.optString("style"), WidgetStyle.SOLID),
                        cornerRadiusDp = obj.optInt("cornerRadiusDp", 20).coerceIn(8, 32),
                    ),
                )
            }
        }
    }

    private fun scenesToJsonArray(scenes: List<SimpleSceneSpec>): JSONArray = JSONArray().apply {
        scenes.forEach { scene ->
            put(
                JSONObject().apply {
                    put("sceneId", scene.sceneId)
                    put("title", scene.title)
                    put("layoutType", scene.layoutType.name)
                    put("accentHex", scene.accentHex)
                    put(
                        "elements",
                        JSONArray().apply {
                            scene.elements.forEach { el ->
                                put(
                                    JSONObject().apply {
                                        put("id", el.id)
                                        put("kind", el.kind)
                                        put("label", el.label)
                                        put("linkedRuleId", el.linkedRuleId)
                                        put("variableKey", el.variableKey)
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }
    }

    private fun scenesFromJsonArray(array: JSONArray?): List<SimpleSceneSpec> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val elementsArr = obj.optJSONArray("elements")
                val elements = if (elementsArr == null) {
                    emptyList()
                } else {
                    buildList(elementsArr.length()) {
                        for (j in 0 until elementsArr.length()) {
                            val elObj = elementsArr.getJSONObject(j)
                            add(
                                SceneElementSpec(
                                    id = elObj.getString("id"),
                                    kind = elObj.optString("kind", ""),
                                    label = elObj.optString("label", ""),
                                    linkedRuleId = elObj.optString("linkedRuleId", ""),
                                    variableKey = elObj.optString("variableKey", ""),
                                ),
                            )
                        }
                    }
                }
                add(
                    SimpleSceneSpec(
                        sceneId = obj.getString("sceneId"),
                        title = obj.optString("title", ""),
                        layoutType = parseEnum(obj.optString("layoutType"), SceneLayoutType.QUICK_CONTROL_CARD),
                        accentHex = obj.optLong("accentHex", 0xFF059669),
                        elements = elements,
                    ),
                )
            }
        }
    }

    private fun communityFlowsToJsonArray(items: List<CommunityFlowItem>): JSONArray = JSONArray().apply {
        items.forEach { item ->
            put(
                JSONObject().apply {
                    put("flowId", item.flowId)
                    put("authorName", item.authorName)
                    put("title", item.title)
                    put("description", item.description)
                    put("categoryTag", item.categoryTag)
                    put("starCount", item.starCount)
                    put("isTrending", item.isTrending)
                    put("isPopular", item.isPopular)
                    put("accentHex", item.accentHex)
                    put("ast", AstJsonCodec.toJsonObject(item.ast))
                },
            )
        }
    }

    private fun communityFlowsFromJsonArray(array: JSONArray?): List<CommunityFlowItem> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    CommunityFlowItem(
                        flowId = obj.getString("flowId"),
                        authorName = obj.optString("authorName", ""),
                        title = obj.optString("title", ""),
                        description = obj.optString("description", ""),
                        categoryTag = obj.optString("categoryTag", "General"),
                        starCount = obj.optInt("starCount", 1),
                        isTrending = obj.optBoolean("isTrending", false),
                        isPopular = obj.optBoolean("isPopular", false),
                        accentHex = obj.optLong("accentHex", 0xFF4F46E5),
                        ast = AstJsonCodec.fromJsonObject(obj.getJSONObject("ast")),
                    ),
                )
            }
        }
    }

    private fun stringSetToJsonArray(values: Set<String>): JSONArray = JSONArray().apply {
        values.forEach { put(it) }
    }

    private fun jsonArrayToStringSet(array: JSONArray?): Set<String> {
        if (array == null) return emptySet()
        val result = LinkedHashSet<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotEmpty()) result.add(value)
        }
        return result
    }

    private inline fun <T> mergeById(
        existing: List<T>,
        incoming: List<T>,
        crossinline idSelector: (T) -> String,
    ): List<T> {
        val merged = existing.toMutableList()
        for (item in incoming) {
            val itemId = idSelector(item)
            val idx = merged.indexOfFirst { idSelector(it) == itemId }
            if (idx >= 0) {
                merged[idx] = item
            } else {
                merged.add(item)
            }
        }
        return merged
    }

    private inline fun <reified E : Enum<E>> parseEnum(raw: String, fallback: E): E {
        if (raw.isEmpty()) return fallback
        return try {
            enumValueOf<E>(raw)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }

    private fun writeTextAtomically(target: File, content: String) {
        storageDir.mkdirs()
        val tempFile = File(storageDir, "${target.name}.tmp")
        try {
            tempFile.writeText(content, Charsets.UTF_8)
            try {
                Files.move(
                    tempFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private companion object {
        private const val BACKUP_SCHEMA_VERSION = 1
        private const val RULES_FILE_NAME = "rules_v1.json"
        private const val PREFS_FILE_NAME = "prefs_v1.json"
        private const val GLOBALS_FILE_NAME = "globals_v1.json"
        private const val WIDGETS_FILE_NAME = "widgets_v1.json"
        private const val SCENES_FILE_NAME = "scenes_v1.json"
        private const val COMMUNITY_FLOWS_FILE_NAME = "community_flows_v1.json"
    }
}
