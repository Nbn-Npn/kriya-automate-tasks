package com.automatetasks.app.core.model

enum class WidgetSize {
    COMPACT_1X1,
    PILL_2X1,
    CARD_2X2,
    CARD_4X1,
}

enum class WidgetStyle {
    SOLID,
    GRADIENT,
    GLASS,
    OUTLINE,
}

data class HomeWidgetSpec(
    val widgetId: String,
    val title: String,
    val linkedRuleId: String,
    val size: WidgetSize = WidgetSize.PILL_2X1,
    val accentHex: Long = 0xFF2563EB,
    val toggleMode: Boolean = false,
    val subtitle: String = "",
    val iconKey: String = "bolt",
    val style: WidgetStyle = WidgetStyle.SOLID,
    val cornerRadiusDp: Int = 20,
)

enum class SceneLayoutType {
    QUICK_CONTROL_CARD,
    FLOATING_BAR,
    STATUS_BANNER,
    INPUT_PROMPT,
}

data class SceneElementSpec(
    val id: String,
    val kind: String,
    val label: String,
    val linkedRuleId: String = "",
    val variableKey: String = "",
)

data class SimpleSceneSpec(
    val sceneId: String,
    val title: String,
    val layoutType: SceneLayoutType = SceneLayoutType.QUICK_CONTROL_CARD,
    val accentHex: Long = 0xFF059669,
    val elements: List<SceneElementSpec> = emptyList(),
)

data class CommunityFlowItem(
    val flowId: String,
    val authorName: String,
    val title: String,
    val description: String,
    val categoryTag: String,
    val starCount: Int = 1,
    val isTrending: Boolean = false,
    val isPopular: Boolean = false,
    val accentHex: Long = 0xFF4F46E5,
    val ast: AutomationRuleAST,
)
