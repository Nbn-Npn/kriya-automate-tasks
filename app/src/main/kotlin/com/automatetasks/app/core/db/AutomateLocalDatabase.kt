package com.automatetasks.app.core.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.automatetasks.app.core.model.AstJsonCodec
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CommunityFlowItem
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.SceneElementSpec
import com.automatetasks.app.core.model.SceneLayoutType
import com.automatetasks.app.core.model.SimpleSceneSpec
import com.automatetasks.app.core.model.WidgetSize
import com.automatetasks.app.core.model.WidgetStyle
import org.json.JSONArray
import org.json.JSONObject

data class SqliteExecutionLogRow(
    val logId: String,
    val ruleId: String,
    val status: String,
    val durationMs: Long,
    val detail: String,
    val timestampMs: Long,
)

class AutomateLocalDatabase(
    context: Context,
) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val appContext: Context = context.applicationContext ?: context

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_RULES " +
                "(rule_id TEXT PRIMARY KEY, json_payload TEXT NOT NULL, updated_at_ms INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_WIDGETS " +
                "(widget_id TEXT PRIMARY KEY, json_payload TEXT NOT NULL, updated_at_ms INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_SCENES " +
                "(scene_id TEXT PRIMARY KEY, json_payload TEXT NOT NULL, updated_at_ms INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_COMMUNITY_FLOWS " +
                "(flow_id TEXT PRIMARY KEY, json_payload TEXT NOT NULL, updated_at_ms INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_EXECUTION_LOGS " +
                "(log_id TEXT PRIMARY KEY, rule_id TEXT NOT NULL, status TEXT NOT NULL, " +
                "duration_ms INTEGER NOT NULL, detail TEXT NOT NULL, timestamp_ms INTEGER NOT NULL)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    @Synchronized
    fun loadAllRules(): List<AutomationRuleAST> = loadJsonPayloads(TABLE_RULES) { payload ->
        AstJsonCodec.fromJsonString(payload)
    }

    @Synchronized
    fun upsertRule(rule: AutomationRuleAST) {
        upsertJsonRow(
            table = TABLE_RULES,
            idColumn = "rule_id",
            idValue = rule.ruleId,
            jsonPayload = AstJsonCodec.toJsonString(rule),
        )
    }

    @Synchronized
    fun deleteRule(ruleId: String) {
        writableDatabase.delete(TABLE_RULES, "rule_id = ?", arrayOf(ruleId))
    }

    @Synchronized
    fun loadAllWidgets(): List<HomeWidgetSpec> = loadJsonPayloads(TABLE_WIDGETS) { payload ->
        widgetFromJson(JSONObject(payload))
    }

    @Synchronized
    fun upsertWidget(widget: HomeWidgetSpec) {
        upsertJsonRow(
            table = TABLE_WIDGETS,
            idColumn = "widget_id",
            idValue = widget.widgetId,
            jsonPayload = widgetToJson(widget).toString(),
        )
    }

    @Synchronized
    fun deleteWidget(widgetId: String) {
        writableDatabase.delete(TABLE_WIDGETS, "widget_id = ?", arrayOf(widgetId))
    }

    @Synchronized
    fun loadAllScenes(): List<SimpleSceneSpec> = loadJsonPayloads(TABLE_SCENES) { payload ->
        sceneFromJson(JSONObject(payload))
    }

    @Synchronized
    fun upsertScene(scene: SimpleSceneSpec) {
        upsertJsonRow(
            table = TABLE_SCENES,
            idColumn = "scene_id",
            idValue = scene.sceneId,
            jsonPayload = sceneToJson(scene).toString(),
        )
    }

    @Synchronized
    fun deleteScene(sceneId: String) {
        writableDatabase.delete(TABLE_SCENES, "scene_id = ?", arrayOf(sceneId))
    }

    @Synchronized
    fun loadAllCommunityFlows(): List<CommunityFlowItem> = loadJsonPayloads(TABLE_COMMUNITY_FLOWS) { payload ->
        communityFlowFromJson(JSONObject(payload))
    }

    @Synchronized
    fun upsertCommunityFlow(item: CommunityFlowItem) {
        upsertJsonRow(
            table = TABLE_COMMUNITY_FLOWS,
            idColumn = "flow_id",
            idValue = item.flowId,
            jsonPayload = communityFlowToJson(item).toString(),
        )
    }

    @Synchronized
    fun insertExecutionLog(row: SqliteExecutionLogRow) {
        val values = ContentValues().apply {
            put("log_id", row.logId)
            put("rule_id", row.ruleId)
            put("status", row.status)
            put("duration_ms", row.durationMs)
            put("detail", row.detail)
            put("timestamp_ms", row.timestampMs)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_EXECUTION_LOGS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    @Synchronized
    fun queryRecentLogs(limit: Int = 100): List<SqliteExecutionLogRow> {
        val safeLimit = limit.coerceIn(1, MAX_LOG_QUERY_LIMIT)
        val rows = ArrayList<SqliteExecutionLogRow>()
        readableDatabase.rawQuery(
            "SELECT log_id, rule_id, status, duration_ms, detail, timestamp_ms " +
                "FROM $TABLE_EXECUTION_LOGS ORDER BY timestamp_ms DESC LIMIT ?",
            arrayOf(safeLimit.toString()),
        ).use { cursor ->
            val logIdIdx = cursor.getColumnIndexOrThrow("log_id")
            val ruleIdIdx = cursor.getColumnIndexOrThrow("rule_id")
            val statusIdx = cursor.getColumnIndexOrThrow("status")
            val durationIdx = cursor.getColumnIndexOrThrow("duration_ms")
            val detailIdx = cursor.getColumnIndexOrThrow("detail")
            val timestampIdx = cursor.getColumnIndexOrThrow("timestamp_ms")
            while (cursor.moveToNext()) {
                rows.add(
                    SqliteExecutionLogRow(
                        logId = cursor.getString(logIdIdx),
                        ruleId = cursor.getString(ruleIdIdx),
                        status = cursor.getString(statusIdx),
                        durationMs = cursor.getLong(durationIdx),
                        detail = cursor.getString(detailIdx),
                        timestampMs = cursor.getLong(timestampIdx),
                    ),
                )
            }
        }
        return rows
    }

    @Synchronized
    fun clearExecutionLogs() {
        writableDatabase.delete(TABLE_EXECUTION_LOGS, null, null)
    }

    @Synchronized
    fun databaseStats(): Pair<Int, Long> {
        var totalRows = 0
        val tables = listOf(
            TABLE_RULES,
            TABLE_WIDGETS,
            TABLE_SCENES,
            TABLE_COMMUNITY_FLOWS,
            TABLE_EXECUTION_LOGS,
        )
        for (table in tables) {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                if (cursor.moveToFirst()) {
                    totalRows += cursor.getInt(0)
                }
            }
        }
        val dbFile = appContext.getDatabasePath(DB_NAME)
        val sizeBytes = if (dbFile != null && dbFile.exists()) dbFile.length() else 0L
        return totalRows to sizeBytes
    }

    private fun upsertJsonRow(
        table: String,
        idColumn: String,
        idValue: String,
        jsonPayload: String,
    ) {
        val values = ContentValues().apply {
            put(idColumn, idValue)
            put("json_payload", jsonPayload)
            put("updated_at_ms", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            table,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private inline fun <T> loadJsonPayloads(
        table: String,
        crossinline decode: (String) -> T,
    ): List<T> {
        val items = ArrayList<T>()
        readableDatabase.query(
            table,
            arrayOf("json_payload"),
            null,
            null,
            null,
            null,
            "rowid ASC",
        ).use { cursor ->
            val payloadIdx = cursor.getColumnIndexOrThrow("json_payload")
            while (cursor.moveToNext()) {
                val raw = cursor.getString(payloadIdx) ?: continue
                try {
                    items.add(decode(raw))
                } catch (_: Throwable) {
                    // Skip malformed row without failing full table read.
                }
            }
        }
        return items
    }

    private fun widgetToJson(widget: HomeWidgetSpec): JSONObject = JSONObject().apply {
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
    }

    private fun widgetFromJson(obj: JSONObject): HomeWidgetSpec = HomeWidgetSpec(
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
    )

    private fun sceneToJson(scene: SimpleSceneSpec): JSONObject = JSONObject().apply {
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
    }

    private fun sceneFromJson(obj: JSONObject): SimpleSceneSpec {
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
        return SimpleSceneSpec(
            sceneId = obj.getString("sceneId"),
            title = obj.optString("title", ""),
            layoutType = parseEnum(obj.optString("layoutType"), SceneLayoutType.QUICK_CONTROL_CARD),
            accentHex = obj.optLong("accentHex", 0xFF059669),
            elements = elements,
        )
    }

    private fun communityFlowToJson(item: CommunityFlowItem): JSONObject = JSONObject().apply {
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
    }

    private fun communityFlowFromJson(obj: JSONObject): CommunityFlowItem = CommunityFlowItem(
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
    )

    private inline fun <reified E : Enum<E>> parseEnum(raw: String, fallback: E): E {
        if (raw.isEmpty()) return fallback
        return try {
            enumValueOf<E>(raw)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }

    companion object {
        const val DB_NAME = "automate_tasks.db"
        const val DB_VERSION = 1

        private const val TABLE_RULES = "rules"
        private const val TABLE_WIDGETS = "widgets"
        private const val TABLE_SCENES = "scenes"
        private const val TABLE_COMMUNITY_FLOWS = "community_flows"
        private const val TABLE_EXECUTION_LOGS = "execution_logs"
        private const val MAX_LOG_QUERY_LIMIT = 1000
    }
}
