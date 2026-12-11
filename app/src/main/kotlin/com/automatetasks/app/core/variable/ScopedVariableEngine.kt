package com.automatetasks.app.core.variable

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

enum class VariableScope {
    STEP_LOCAL,
    RULE_LIFECYCLE,
    GLOBAL_PERSISTENT,
    SYSTEM_READONLY,
}

sealed class AutomationVariable<T>(
    val identifier: String,
    val scope: VariableScope,
    var value: T,
) {
    class StringVariable(id: String, scope: VariableScope, data: String) :
        AutomationVariable<String>(id, scope, data)

    class IntegerVariable(id: String, scope: VariableScope, data: Int) :
        AutomationVariable<Int>(id, scope, data)

    class BooleanVariable(id: String, scope: VariableScope, data: Boolean) :
        AutomationVariable<Boolean>(id, scope, data)

    class JsonObjectVariable(id: String, scope: VariableScope, data: JSONObject) :
        AutomationVariable<JSONObject>(id, scope, data)
}

class ScopedVariableEngine {

    private val lock = Any()

    private val systemVariables = LinkedHashMap<String, AutomationVariable<*>>()
    private val globalVariables = LinkedHashMap<String, AutomationVariable<*>>()
    private val ruleVariables = LinkedHashMap<String, LinkedHashMap<String, AutomationVariable<*>>>()

    private val _observedVariables: MutableStateFlow<List<AutomationVariable<*>>>
    val observedVariables: StateFlow<List<AutomationVariable<*>>>

    init {
        val defaultLocale = Locale.getDefault().toLanguageTag().ifBlank { "en" }
        systemVariables[SYS_BATTERY] =
            AutomationVariable.StringVariable(SYS_BATTERY, VariableScope.SYSTEM_READONLY, "100")
        systemVariables[SYS_CHARGING] =
            AutomationVariable.StringVariable(SYS_CHARGING, VariableScope.SYSTEM_READONLY, "false")
        systemVariables[SYS_WIFI_SSID] =
            AutomationVariable.StringVariable(SYS_WIFI_SSID, VariableScope.SYSTEM_READONLY, "")
        systemVariables[SYS_FOREGROUND_PKG] =
            AutomationVariable.StringVariable(SYS_FOREGROUND_PKG, VariableScope.SYSTEM_READONLY, "")
        systemVariables[SYS_LOCALE] =
            AutomationVariable.StringVariable(SYS_LOCALE, VariableScope.SYSTEM_READONLY, defaultLocale)
        systemVariables[EVT_PAYLOAD] =
            AutomationVariable.StringVariable(EVT_PAYLOAD, VariableScope.SYSTEM_READONLY, "{}")

        _observedVariables = MutableStateFlow(buildSnapshotLocked())
        observedVariables = _observedVariables.asStateFlow()
    }

    fun updateSystemTelemetry(key: String, value: String) {
        synchronized(lock) {
            systemVariables[key] =
                AutomationVariable.StringVariable(key, VariableScope.SYSTEM_READONLY, value)
            _observedVariables.value = buildSnapshotLocked()
        }
    }

    fun putVariable(variable: AutomationVariable<*>, ruleId: String? = null) {
        synchronized(lock) {
            when (variable.scope) {
                VariableScope.SYSTEM_READONLY,
                VariableScope.STEP_LOCAL -> return
                VariableScope.GLOBAL_PERSISTENT -> {
                    globalVariables[variable.identifier] = variable
                }
                VariableScope.RULE_LIFECYCLE -> {
                    if (ruleId.isNullOrBlank()) return
                    val perRule = ruleVariables.getOrPut(ruleId) { LinkedHashMap() }
                    perRule[variable.identifier] = variable
                }
            }
            _observedVariables.value = buildSnapshotLocked()
        }
    }

    fun getVariable(
        identifier: String,
        ruleId: String? = null,
        stepLocals: Map<String, AutomationVariable<*>> = emptyMap(),
    ): AutomationVariable<*>? {
        stepLocals[identifier]?.let { return it }
        synchronized(lock) {
            if (!ruleId.isNullOrBlank()) {
                ruleVariables[ruleId]?.get(identifier)?.let { return it }
            }
            globalVariables[identifier]?.let { return it }
            return systemVariables[identifier]
        }
    }

    fun clearRuleScope(ruleId: String) {
        synchronized(lock) {
            if (ruleVariables.remove(ruleId) != null) {
                _observedVariables.value = buildSnapshotLocked()
            }
        }
    }

    fun resolveJsonPath(root: Any?, path: String): String? {
        val segments = parsePathSegments(path) ?: return null
        var current: Any? = unwrapVariable(root)

        if (segments.isEmpty()) {
            return formatResolvedValue(current)
        }

        for (segment in segments) {
            current = coerceJsonContainer(current)
            if (current == null || current == JSONObject.NULL) return null

            current = when (segment) {
                is PathSegment.Key -> {
                    if (current !is JSONObject || !current.has(segment.name)) return null
                    current.opt(segment.name)
                }
                is PathSegment.Index -> {
                    if (current !is JSONArray || segment.index < 0 || segment.index >= current.length()) {
                        return null
                    }
                    current.opt(segment.index)
                }
            }
        }

        return formatResolvedValue(current)
    }

    fun interpolate(
        template: String,
        ruleId: String? = null,
        stepLocals: Map<String, AutomationVariable<*>> = emptyMap(),
    ): String {
        if (!template.contains("{{")) return template
        return TEMPLATE_TOKEN_REGEX.replace(template) { match ->
            val expr = match.groupValues[1].trim()
            if (expr.isEmpty()) {
                match.value
            } else {
                resolveExpression(expr, ruleId, stepLocals) ?: match.value
            }
        }
    }

    fun exportGlobalsJson(): String {
        synchronized(lock) {
            val array = JSONArray()
            for (variable in globalVariables.values) {
                val entry = JSONObject()
                entry.put(JSON_KEY_ID, variable.identifier)
                when (variable) {
                    is AutomationVariable.StringVariable -> {
                        entry.put(JSON_KEY_TYPE, TYPE_STRING)
                        entry.put(JSON_KEY_VALUE, variable.value)
                    }
                    is AutomationVariable.IntegerVariable -> {
                        entry.put(JSON_KEY_TYPE, TYPE_INTEGER)
                        entry.put(JSON_KEY_VALUE, variable.value)
                    }
                    is AutomationVariable.BooleanVariable -> {
                        entry.put(JSON_KEY_TYPE, TYPE_BOOLEAN)
                        entry.put(JSON_KEY_VALUE, variable.value)
                    }
                    is AutomationVariable.JsonObjectVariable -> {
                        entry.put(JSON_KEY_TYPE, TYPE_JSON)
                        entry.put(JSON_KEY_VALUE, variable.value)
                    }
                }
                array.put(entry)
            }
            return JSONObject().apply {
                put(JSON_KEY_VARIABLES, array)
            }.toString()
        }
    }

    fun importGlobalsJson(raw: String) {
        val trimmed = raw.trim()
        synchronized(lock) {
            if (trimmed.isEmpty()) {
                if (globalVariables.isNotEmpty()) {
                    globalVariables.clear()
                    _observedVariables.value = buildSnapshotLocked()
                }
                return
            }

            val parsedGlobals = LinkedHashMap<String, AutomationVariable<*>>()
            if (trimmed.startsWith("[")) {
                parseArrayGlobals(JSONArray(trimmed), parsedGlobals)
            } else {
                val root = JSONObject(trimmed)
                val variablesArray = root.optJSONArray(JSON_KEY_VARIABLES)
                if (variablesArray != null) {
                    parseArrayGlobals(variablesArray, parsedGlobals)
                } else {
                    parseFlatObjectGlobals(root, parsedGlobals)
                }
            }

            globalVariables.clear()
            globalVariables.putAll(parsedGlobals)
            _observedVariables.value = buildSnapshotLocked()
        }
    }

    private fun resolveExpression(
        expr: String,
        ruleId: String?,
        stepLocals: Map<String, AutomationVariable<*>>,
    ): String? {
        getVariable(expr, ruleId, stepLocals)?.let { direct ->
            return formatResolvedValue(direct.value)
        }

        for (i in expr.indices.reversed()) {
            val ch = expr[i]
            if (ch != '.' && ch != '[') continue
            val candidateId = expr.substring(0, i).trimEnd()
            if (candidateId.isEmpty()) continue
            val baseVariable = getVariable(candidateId, ruleId, stepLocals) ?: continue
            val subPath = if (ch == '.') expr.substring(i + 1) else expr.substring(i)
            val resolved = resolveJsonPath(baseVariable.value, subPath)
            if (resolved != null) return resolved
        }

        return null
    }

    private fun parseArrayGlobals(
        array: JSONArray,
        target: MutableMap<String, AutomationVariable<*>>,
    ) {
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString(JSON_KEY_ID, "").ifBlank {
                obj.optString(JSON_KEY_IDENTIFIER, "")
            }
            if (id.isBlank()) continue
            val type = obj.optString(JSON_KEY_TYPE, TYPE_STRING)
            val rawValue = obj.opt(JSON_KEY_VALUE)
            val variable: AutomationVariable<*> = when (type) {
                TYPE_INTEGER -> AutomationVariable.IntegerVariable(
                    id = id,
                    scope = VariableScope.GLOBAL_PERSISTENT,
                    data = (rawValue as? Number)?.toInt() ?: rawValue?.toString()?.toIntOrNull() ?: 0,
                )
                TYPE_BOOLEAN -> AutomationVariable.BooleanVariable(
                    id = id,
                    scope = VariableScope.GLOBAL_PERSISTENT,
                    data = rawValue as? Boolean ?: rawValue?.toString()?.toBooleanStrictOrNull() ?: false,
                )
                TYPE_JSON -> {
                    val jsonObj = when (rawValue) {
                        is JSONObject -> rawValue
                        is String -> try {
                            JSONObject(rawValue)
                        } catch (_: JSONException) {
                            JSONObject()
                        }
                        else -> JSONObject()
                    }
                    AutomationVariable.JsonObjectVariable(
                        id = id,
                        scope = VariableScope.GLOBAL_PERSISTENT,
                        data = jsonObj,
                    )
                }
                else -> AutomationVariable.StringVariable(
                    id = id,
                    scope = VariableScope.GLOBAL_PERSISTENT,
                    data = if (rawValue == null || rawValue == JSONObject.NULL) "" else rawValue.toString(),
                )
            }
            target[id] = variable
        }
    }

    private fun parseFlatObjectGlobals(
        root: JSONObject,
        target: MutableMap<String, AutomationVariable<*>>,
    ) {
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val value = root.opt(id)
            val variable: AutomationVariable<*> = when (value) {
                is Boolean -> AutomationVariable.BooleanVariable(id, VariableScope.GLOBAL_PERSISTENT, value)
                is Int -> AutomationVariable.IntegerVariable(id, VariableScope.GLOBAL_PERSISTENT, value)
                is Long -> AutomationVariable.IntegerVariable(id, VariableScope.GLOBAL_PERSISTENT, value.toInt())
                is JSONObject -> AutomationVariable.JsonObjectVariable(id, VariableScope.GLOBAL_PERSISTENT, value)
                null, JSONObject.NULL -> AutomationVariable.StringVariable(id, VariableScope.GLOBAL_PERSISTENT, "")
                else -> AutomationVariable.StringVariable(id, VariableScope.GLOBAL_PERSISTENT, value.toString())
            }
            target[id] = variable
        }
    }

    private fun buildSnapshotLocked(): List<AutomationVariable<*>> {
        val snapshot = ArrayList<AutomationVariable<*>>(
            systemVariables.size + globalVariables.size + ruleVariables.values.sumOf { it.size },
        )
        snapshot.addAll(systemVariables.values)
        snapshot.addAll(globalVariables.values)
        for (perRule in ruleVariables.values) {
            snapshot.addAll(perRule.values)
        }
        return snapshot
    }

    private fun unwrapVariable(value: Any?): Any? =
        if (value is AutomationVariable<*>) value.value else value

    private fun coerceJsonContainer(value: Any?): Any? {
        if (value !is String) return value
        val trimmed = value.trim()
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> value
            }
        } catch (_: JSONException) {
            null
        }
    }

    private fun formatResolvedValue(value: Any?): String? {
        if (value == null || value == JSONObject.NULL) return null
        return value.toString()
    }

    private fun parsePathSegments(rawPath: String): List<PathSegment>? {
        val path = rawPath.trim()
        if (path.isEmpty()) return emptyList()

        val segments = ArrayList<PathSegment>()
        var i = 0
        while (i < path.length) {
            when (val ch = path[i]) {
                '.' -> {
                    i++
                }
                '[' -> {
                    i++ // skip '['
                    if (i >= path.length) return null
                    while (i < path.length && path[i].isWhitespace()) i++
                    if (i >= path.length) return null

                    val quote = path[i]
                    if (quote == '\'' || quote == '"') {
                        i++ // skip opening quote
                        val keyBuilder = StringBuilder()
                        var closedQuote = false
                        while (i < path.length) {
                            val c = path[i]
                            if (c == '\\' && i + 1 < path.length) {
                                keyBuilder.append(path[i + 1])
                                i += 2
                            } else if (c == quote) {
                                closedQuote = true
                                i++
                                break
                            } else {
                                keyBuilder.append(c)
                                i++
                            }
                        }
                        if (!closedQuote) return null
                        while (i < path.length && path[i].isWhitespace()) i++
                        if (i >= path.length || path[i] != ']') return null
                        i++ // skip ']'
                        segments.add(PathSegment.Key(keyBuilder.toString()))
                    } else {
                        val closeIdx = path.indexOf(']', i)
                        if (closeIdx < 0) return null
                        val token = path.substring(i, closeIdx).trim()
                        if (token.isEmpty()) return null
                        val index = token.toIntOrNull()
                        if (index != null) {
                            segments.add(PathSegment.Index(index))
                        } else {
                            segments.add(PathSegment.Key(token))
                        }
                        i = closeIdx + 1
                    }
                }
                else -> {
                    val start = i
                    while (i < path.length && path[i] != '.' && path[i] != '[') {
                        i++
                    }
                    val token = path.substring(start, i).trim()
                    if (token.isNotEmpty()) {
                        segments.add(PathSegment.Key(token))
                    } else if (ch.isWhitespace()) {
                        return null
                    }
                }
            }
        }
        return segments
    }

    private sealed interface PathSegment {
        data class Key(val name: String) : PathSegment
        data class Index(val index: Int) : PathSegment
    }

    companion object {
        const val SYS_BATTERY = "sys.battery"
        const val SYS_CHARGING = "sys.charging"
        const val SYS_WIFI_SSID = "sys.wifi_ssid"
        const val SYS_FOREGROUND_PKG = "sys.foreground_pkg"
        const val SYS_LOCALE = "sys.locale"
        const val EVT_PAYLOAD = "evt.payload"

        private val TEMPLATE_TOKEN_REGEX = Regex("""\{\{([^{}]+)\}\}""")

        private const val JSON_KEY_VARIABLES = "variables"
        private const val JSON_KEY_ID = "id"
        private const val JSON_KEY_IDENTIFIER = "identifier"
        private const val JSON_KEY_TYPE = "type"
        private const val JSON_KEY_VALUE = "value"

        private const val TYPE_STRING = "STRING"
        private const val TYPE_INTEGER = "INTEGER"
        private const val TYPE_BOOLEAN = "BOOLEAN"
        private const val TYPE_JSON = "JSON"
    }
}
