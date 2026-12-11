package com.automatetasks.app.core.model

enum class BlockCategory {
    TIME_CALENDAR,
    LOCATION_PROXIMITY,
    CONNECTIVITY,
    DEVICE_SENSORS,
    APPS_UI,
    CALLS_MESSAGING,
    WEBHOOKS_MANUAL,
    FLOW_CONTROL,
    SYSTEM_SETTINGS,
    NOTIFICATIONS_DIALOGS,
    FILES_CLOUD,
    MEDIA_CAMERA,
    WEB_JSON_SHELL,
    AI_STEPS,
    PLUGINS,
}

enum class PowerTier {
    TIER_1_ZERO,
    TIER_2_LOW,
    TIER_3_HIGH,
}

enum class PrivilegeLevel {
    STANDARD_SANDBOX,
    ACCESSIBILITY_SERVICE,
    WRITE_SECURE_SETTINGS,
    SHIZUKU_ADB_SHELL,
    SUPERUSER_ROOT,
}

enum class CollisionPolicy {
    ABORT_NEW,
    ABORT_EXISTING,
    RUN_BOTH_TOGETHER,
}

enum class ActionGroup {
    NORMAL,
    SPEECH,
    JAVASCRIPT,
    FIX,
    VOICE,
    PROXY,
    PROXY_SCENE,
}

enum class LogicOperator {
    AND,
    OR,
    XOR,
    NOT,
}

enum class NodeKind {
    TRIGGER,
    CONDITION,
    ACTION,
    FORK,
    JOIN,
    LOOP,
    PLUGIN,
    AI_STEP,
}

data class CanvasPosition(
    val x: Float,
    val y: Float,
)

data class RuleMetadata(
    val title: String,
    val description: String = "",
    val folderTag: String = "General",
    val isEnabled: Boolean = true,
    val collisionPolicy: CollisionPolicy = CollisionPolicy.ABORT_NEW,
    val lastTriggeredEpochMs: Long = 0L,
    val createdLocale: String = "en",
)

data class TriggerSpec(
    val id: String,
    val blockTypeKey: String,
    val parameters: Map<String, String> = emptyMap(),
    val position: CanvasPosition = CanvasPosition(64f, 80f),
)

data class ConstraintSpec(
    val id: String,
    val blockTypeKey: String,
    val operator: LogicOperator = LogicOperator.AND,
    val negated: Boolean = false,
    val powerTier: PowerTier = PowerTier.TIER_1_ZERO,
    val parameters: Map<String, String> = emptyMap(),
    val position: CanvasPosition = CanvasPosition(64f, 220f),
)

data class DagEdge(
    val fromNodeId: String,
    val toNodeId: String,
    val branchLabel: String = "next",
)

data class DagNode(
    val id: String,
    val kind: NodeKind,
    val blockTypeKey: String,
    val parameters: Map<String, String> = emptyMap(),
    val restoreOnDeactivate: Boolean = false,
    val continueOnError: Boolean = false,
    val actionGroup: ActionGroup = ActionGroup.NORMAL,
    val position: CanvasPosition = CanvasPosition(340f, 140f),
)

data class RootDAGNode(
    val entryNodeIds: List<String>,
    val nodes: List<DagNode>,
    val edges: List<DagEdge>,
)

data class AutomationRuleAST(
    val ruleId: String,
    val metadata: RuleMetadata,
    val triggers: List<TriggerSpec>,
    val constraints: List<ConstraintSpec>,
    val executionGraph: RootDAGNode,
)

/**
 * Canonical parameter keys ensuring cross-locale portability.
 * App-targeting blocks must always store Android `packageName` rather than localized app labels.
 */
object AstParameterKeys {
    const val PACKAGE_NAME = "packageName"
    const val SETTING_KEY = "settingKey"
    const val SETTING_VALUE = "settingValue"
    const val BRANCH_EXPRESSION = "expression"
    const val ITERATIONS = "iterations"
    const val TARGET_VARIABLE = "targetVariable"
    const val URL = "url"
    const val PROMPT = "prompt"
}
