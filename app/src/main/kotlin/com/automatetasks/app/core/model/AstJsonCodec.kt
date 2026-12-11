package com.automatetasks.app.core.model

import org.json.JSONArray
import org.json.JSONObject

object AstJsonCodec {

    fun toJsonObject(rule: AutomationRuleAST): JSONObject = JSONObject().apply {
        put("ruleId", rule.ruleId)
        put("metadata", metadataToJson(rule.metadata))
        put("triggers", JSONArray().apply {
            rule.triggers.forEach { put(triggerToJson(it)) }
        })
        put("constraints", JSONArray().apply {
            rule.constraints.forEach { put(constraintToJson(it)) }
        })
        put("executionGraph", rootDagToJson(rule.executionGraph))
    }

    fun toJsonString(rule: AutomationRuleAST): String = toJsonObject(rule).toString()

    fun fromJsonObject(obj: JSONObject): AutomationRuleAST = AutomationRuleAST(
        ruleId = obj.getString("ruleId"),
        metadata = metadataFromJson(obj.getJSONObject("metadata")),
        triggers = jsonArrayToList(obj.optJSONArray("triggers")) { triggerFromJson(it) },
        constraints = jsonArrayToList(obj.optJSONArray("constraints")) { constraintFromJson(it) },
        executionGraph = rootDagFromJson(obj.getJSONObject("executionGraph")),
    )

    fun fromJsonString(raw: String): AutomationRuleAST = fromJsonObject(JSONObject(raw))

    fun listToJsonString(rules: List<AutomationRuleAST>): String = JSONArray().apply {
        rules.forEach { put(toJsonObject(it)) }
    }.toString()

    fun listFromJsonString(raw: String): List<AutomationRuleAST> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = if (trimmed.startsWith("{")) {
            JSONObject(trimmed).optJSONArray("rules") ?: JSONArray()
        } else {
            JSONArray(trimmed)
        }
        return jsonArrayToList(array) { fromJsonObject(it) }
    }

    private fun metadataToJson(meta: RuleMetadata): JSONObject = JSONObject().apply {
        put("title", meta.title)
        put("description", meta.description)
        put("folderTag", meta.folderTag)
        put("isEnabled", meta.isEnabled)
        put("collisionPolicy", meta.collisionPolicy.name)
        put("lastTriggeredEpochMs", meta.lastTriggeredEpochMs)
        put("createdLocale", meta.createdLocale)
    }

    private fun metadataFromJson(obj: JSONObject): RuleMetadata = RuleMetadata(
        title = obj.getString("title"),
        description = obj.optString("description", ""),
        folderTag = obj.optString("folderTag", "General"),
        isEnabled = obj.optBoolean("isEnabled", true),
        collisionPolicy = parseEnum(obj.optString("collisionPolicy"), CollisionPolicy.ABORT_NEW),
        lastTriggeredEpochMs = obj.optLong("lastTriggeredEpochMs", 0L),
        createdLocale = obj.optString("createdLocale", "en"),
    )

    private fun triggerToJson(trigger: TriggerSpec): JSONObject = JSONObject().apply {
        put("id", trigger.id)
        put("blockTypeKey", trigger.blockTypeKey)
        put("parameters", mapToJson(trigger.parameters))
        put("position", positionToJson(trigger.position))
    }

    private fun triggerFromJson(obj: JSONObject): TriggerSpec = TriggerSpec(
        id = obj.getString("id"),
        blockTypeKey = obj.getString("blockTypeKey"),
        parameters = mapFromJson(obj.optJSONObject("parameters")),
        position = positionFromJson(obj.optJSONObject("position"), 64f, 80f),
    )

    private fun constraintToJson(constraint: ConstraintSpec): JSONObject = JSONObject().apply {
        put("id", constraint.id)
        put("blockTypeKey", constraint.blockTypeKey)
        put("operator", constraint.operator.name)
        put("negated", constraint.negated)
        put("powerTier", constraint.powerTier.name)
        put("parameters", mapToJson(constraint.parameters))
        put("position", positionToJson(constraint.position))
    }

    private fun constraintFromJson(obj: JSONObject): ConstraintSpec = ConstraintSpec(
        id = obj.getString("id"),
        blockTypeKey = obj.getString("blockTypeKey"),
        operator = parseEnum(obj.optString("operator"), LogicOperator.AND),
        negated = obj.optBoolean("negated", false),
        powerTier = parseEnum(obj.optString("powerTier"), PowerTier.TIER_1_ZERO),
        parameters = mapFromJson(obj.optJSONObject("parameters")),
        position = positionFromJson(obj.optJSONObject("position"), 64f, 220f),
    )

    private fun rootDagToJson(dag: RootDAGNode): JSONObject = JSONObject().apply {
        put("entryNodeIds", JSONArray().apply {
            dag.entryNodeIds.forEach { put(it) }
        })
        put("nodes", JSONArray().apply {
            dag.nodes.forEach { put(dagNodeToJson(it)) }
        })
        put("edges", JSONArray().apply {
            dag.edges.forEach { put(dagEdgeToJson(it)) }
        })
    }

    private fun rootDagFromJson(obj: JSONObject): RootDAGNode {
        val entries = mutableListOf<String>()
        val entryArr = obj.optJSONArray("entryNodeIds")
        if (entryArr != null) {
            for (i in 0 until entryArr.length()) {
                entries.add(entryArr.getString(i))
            }
        }
        return RootDAGNode(
            entryNodeIds = entries,
            nodes = jsonArrayToList(obj.optJSONArray("nodes")) { dagNodeFromJson(it) },
            edges = jsonArrayToList(obj.optJSONArray("edges")) { dagEdgeFromJson(it) },
        )
    }

    private fun dagNodeToJson(node: DagNode): JSONObject = JSONObject().apply {
        put("id", node.id)
        put("kind", node.kind.name)
        put("blockTypeKey", node.blockTypeKey)
        put("parameters", mapToJson(node.parameters))
        put("restoreOnDeactivate", node.restoreOnDeactivate)
        put("continueOnError", node.continueOnError)
        put("actionGroup", node.actionGroup.name)
        put("position", positionToJson(node.position))
    }

    private fun dagNodeFromJson(obj: JSONObject): DagNode = DagNode(
        id = obj.getString("id"),
        kind = parseEnum(obj.getString("kind"), NodeKind.ACTION),
        blockTypeKey = obj.getString("blockTypeKey"),
        parameters = mapFromJson(obj.optJSONObject("parameters")),
        restoreOnDeactivate = obj.optBoolean("restoreOnDeactivate", false),
        continueOnError = obj.optBoolean("continueOnError", false),
        actionGroup = parseEnum(obj.optString("actionGroup"), ActionGroup.NORMAL),
        position = positionFromJson(obj.optJSONObject("position"), 340f, 140f),
    )

    private fun dagEdgeToJson(edge: DagEdge): JSONObject = JSONObject().apply {
        put("fromNodeId", edge.fromNodeId)
        put("toNodeId", edge.toNodeId)
        put("branchLabel", edge.branchLabel)
    }

    private fun dagEdgeFromJson(obj: JSONObject): DagEdge = DagEdge(
        fromNodeId = obj.getString("fromNodeId"),
        toNodeId = obj.getString("toNodeId"),
        branchLabel = obj.optString("branchLabel", "next"),
    )

    private fun positionToJson(pos: CanvasPosition): JSONObject = JSONObject().apply {
        put("x", if (pos.x.isFinite()) pos.x.toDouble() else 0.0)
        put("y", if (pos.y.isFinite()) pos.y.toDouble() else 0.0)
    }

    private fun positionFromJson(obj: JSONObject?, defaultX: Float, defaultY: Float): CanvasPosition {
        if (obj == null) return CanvasPosition(defaultX, defaultY)
        return CanvasPosition(
            x = obj.optDouble("x", defaultX.toDouble()).toFloat(),
            y = obj.optDouble("y", defaultY.toDouble()).toFloat(),
        )
    }

    private fun mapToJson(map: Map<String, String>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }

    private fun mapFromJson(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, String>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = obj.optString(key, "")
        }
        return result
    }

    private inline fun <T> jsonArrayToList(array: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (array == null) return emptyList()
        val list = ArrayList<T>(array.length())
        for (i in 0 until array.length()) {
            list.add(mapper(array.getJSONObject(i)))
        }
        return list
    }

    private inline fun <reified E : Enum<E>> parseEnum(raw: String, fallback: E): E {
        if (raw.isEmpty()) return fallback
        return try {
            enumValueOf<E>(raw)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }
}
