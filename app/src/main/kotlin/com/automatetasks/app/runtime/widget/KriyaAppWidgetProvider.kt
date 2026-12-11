package com.automatetasks.app.runtime.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import com.automatetasks.app.AutomateTasksApp
import com.automatetasks.app.MainActivity
import com.automatetasks.app.R
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.WidgetSize
import com.automatetasks.app.core.model.WidgetStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PinRequestOutcome {
    PROMPT_SHOWN,
    ALREADY_PINNED_UPDATED,
    LAUNCHER_UNSUPPORTED,
}

class KriyaAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateAppWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { id -> prefs.remove(bindingKey(id)) }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_PINNED -> handleWidgetPinnedCallback(context, intent)
            ACTION_WIDGET_TRIGGER -> handleWidgetTrigger(context, intent)
        }
    }

    private fun handleWidgetPinnedCallback(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val widgetId = intent.getStringExtra(EXTRA_WIDGET_ID).orEmpty()
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && widgetId.isNotBlank()) {
            saveBinding(context, appWidgetId, widgetId)
            updateAppWidget(context, AppWidgetManager.getInstance(context), appWidgetId)
        }
        refreshAllWidgets(context)
        Toast.makeText(
            context,
            context.getString(R.string.widget_pinned_confirmed),
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun handleWidgetTrigger(context: Context, intent: Intent) {
        val widgetId = intent.getStringExtra(EXTRA_WIDGET_ID).orEmpty()
        val ruleId = intent.getStringExtra(EXTRA_RULE_ID).orEmpty()
        val app = context.applicationContext as? AutomateTasksApp ?: return

        if (ruleId.isBlank()) {
            openMainApp(context, widgetId, ruleId)
            return
        }

        val rule = app.repository.getRule(ruleId)
        if (rule == null) {
            Toast.makeText(context, "Linked flow not found", Toast.LENGTH_SHORT).show()
            openMainApp(context, widgetId, ruleId)
            return
        }

        val widget = app.repository.widgets.value.firstOrNull { it.widgetId == widgetId }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (widget?.toggleMode == true) {
                    val nextEnabled = !rule.metadata.isEnabled
                    app.repository.setRuleEnabled(rule.ruleId, nextEnabled)
                    if (!nextEnabled) {
                        app.fiberScheduler.deactivateRuleState(rule.ruleId)
                    } else {
                        app.fiberScheduler.triggerRule(
                            rule = rule,
                            eventPayload = mapOf("source" to "home_widget_toggle", "widgetId" to widgetId),
                            skipConstraints = true,
                        )
                    }
                    withContext(Dispatchers.Main) {
                        val stateLabel = if (nextEnabled) "ON" else "OFF"
                        Toast.makeText(
                            context,
                            "${rule.metadata.title}: $stateLabel",
                            Toast.LENGTH_SHORT,
                        ).show()
                        refreshAllWidgets(context)
                    }
                } else {
                    app.fiberScheduler.triggerRule(
                        rule = rule,
                        eventPayload = mapOf("source" to "home_widget", "widgetId" to widgetId),
                        skipConstraints = true,
                    )
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            "Ran ${rule.metadata.title}",
                            Toast.LENGTH_SHORT,
                        ).show()
                        refreshAllWidgets(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun openMainApp(context: Context, widgetId: String, ruleId: String) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("widget_id", widgetId)
            putExtra("linked_rule_id", ruleId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        context.startActivity(launchIntent)
    }

    companion object {
        const val ACTION_WIDGET_TRIGGER = "com.automatetasks.app.action.WIDGET_TRIGGER"
        const val ACTION_WIDGET_PINNED = "com.automatetasks.app.action.WIDGET_PINNED"
        const val EXTRA_WIDGET_ID = "extra_widget_id"
        const val EXTRA_RULE_ID = "extra_rule_id"

        private const val PREFS_NAME = "kriya_widget_bindings"
        private const val KEY_PREFIX = "appwidget_"

        private fun bindingKey(appWidgetId: Int): String = "$KEY_PREFIX$appWidgetId"

        private fun saveBinding(context: Context, appWidgetId: Int, widgetId: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(bindingKey(appWidgetId), widgetId)
                .apply()
        }

        private fun loadBoundWidgetId(context: Context, appWidgetId: Int): String? =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(bindingKey(appWidgetId), null)

        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, KriyaAppWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { appWidgetId ->
                updateAppWidget(context, manager, appWidgetId)
            }
        }

        fun requestPinWidget(context: Context, widget: HomeWidgetSpec): PinRequestOutcome {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return PinRequestOutcome.LAUNCHER_UNSUPPORTED
            }
            val manager = AppWidgetManager.getInstance(context)
                ?: return PinRequestOutcome.LAUNCHER_UNSUPPORTED
            if (!manager.isRequestPinAppWidgetSupported) {
                return PinRequestOutcome.LAUNCHER_UNSUPPORTED
            }

            // Refresh existing pinned instance if this widget spec is already on home screen.
            val provider = ComponentName(context, KriyaAppWidgetProvider::class.java)
            val existingIds = manager.getAppWidgetIds(provider)
            val boundExistingId = existingIds.firstOrNull { id ->
                loadBoundWidgetId(context, id) == widget.widgetId
            }
            if (boundExistingId != null) {
                updateAppWidget(context, manager, boundExistingId)
                return PinRequestOutcome.ALREADY_PINNED_UPDATED
            }

            val previewViews = buildRemoteViews(
                context = context,
                widget = widget,
                appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID,
                isRuleEnabled = true,
                ruleTitleFallback = null,
            )
            val extras = Bundle().apply {
                putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, previewViews)
            }
            val callbackIntent = Intent(context, KriyaAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_PINNED
                putExtra(EXTRA_WIDGET_ID, widget.widgetId)
                putExtra(EXTRA_RULE_ID, widget.linkedRuleId)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val successCallback = PendingIntent.getBroadcast(
                context,
                widget.widgetId.hashCode(),
                callbackIntent,
                flags,
            )
            val requested = runCatching {
                manager.requestPinAppWidget(provider, extras, successCallback)
            }.getOrDefault(false)

            return if (requested) {
                PinRequestOutcome.PROMPT_SHOWN
            } else {
                PinRequestOutcome.LAUNCHER_UNSUPPORTED
            }
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val app = context.applicationContext as? AutomateTasksApp
            val widgets = app?.repository?.widgets?.value.orEmpty()
            val boundWidgetId = loadBoundWidgetId(context, appWidgetId)
            val spec = widgets.firstOrNull { it.widgetId == boundWidgetId }
                ?: widgets.firstOrNull()
                ?: HomeWidgetSpec(
                    widgetId = "default",
                    title = context.getString(R.string.app_name),
                    linkedRuleId = "",
                    size = WidgetSize.PILL_2X1,
                    subtitle = "Tap to open Kriya",
                )
            val linkedRule = if (spec.linkedRuleId.isNotBlank()) {
                app?.repository?.getRule(spec.linkedRuleId)
            } else {
                null
            }
            val views = buildRemoteViews(
                context = context,
                widget = spec,
                appWidgetId = appWidgetId,
                isRuleEnabled = linkedRule?.metadata?.isEnabled ?: true,
                ruleTitleFallback = linkedRule?.metadata?.title,
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun buildRemoteViews(
            context: Context,
            widget: HomeWidgetSpec,
            appWidgetId: Int,
            isRuleEnabled: Boolean,
            ruleTitleFallback: String?,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_kriya_home)
            val accentColor = widget.accentHex.toInt()
            val bgBitmap = renderBackgroundBitmap(widget, accentColor, isRuleEnabled)
            val iconBitmap = renderIconBitmap(widget.iconKey, accentColor, widget.style)

            views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)
            views.setImageViewBitmap(R.id.widget_icon, iconBitmap)

            val resolvedTitle = widget.title.ifBlank { ruleTitleFallback ?: "Kriya Flow" }
            views.setTextViewText(R.id.widget_title, resolvedTitle)

            val subtitleText = widget.subtitle.ifBlank {
                when {
                    widget.linkedRuleId.isBlank() -> "Tap to configure"
                    widget.toggleMode && isRuleEnabled -> "Active - Tap to turn off"
                    widget.toggleMode && !isRuleEnabled -> "Paused - Tap to turn on"
                    else -> ruleTitleFallback?.let { "Run: $it" } ?: "Tap to run"
                }
            }
            views.setTextViewText(R.id.widget_subtitle, subtitleText)

            val badgeText = when {
                widget.toggleMode && isRuleEnabled -> "ON"
                widget.toggleMode && !isRuleEnabled -> "OFF"
                else -> "RUN"
            }
            views.setTextViewText(R.id.widget_badge, badgeText)

            val showSubtitle = widget.size != WidgetSize.COMPACT_1X1
            val showBadge = widget.size != WidgetSize.COMPACT_1X1
            views.setViewVisibility(R.id.widget_subtitle, if (showSubtitle) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_badge, if (showBadge) View.VISIBLE else View.GONE)

            val textColor = when (widget.style) {
                WidgetStyle.GLASS, WidgetStyle.OUTLINE -> Color.WHITE
                WidgetStyle.SOLID, WidgetStyle.GRADIENT -> Color.WHITE
            }
            val subTextColor = Color.argb(218, 241, 245, 249)
            views.setTextColor(R.id.widget_title, textColor)
            views.setTextColor(R.id.widget_subtitle, subTextColor)
            views.setTextColor(R.id.widget_badge, textColor)

            val clickIntent = if (widget.linkedRuleId.isNotBlank()) {
                Intent(context, KriyaAppWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_TRIGGER
                    putExtra(EXTRA_WIDGET_ID, widget.widgetId)
                    putExtra(EXTRA_RULE_ID, widget.linkedRuleId)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra("widget_id", widget.widgetId)
                }
            }

            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val clickPendingIntent = if (widget.linkedRuleId.isNotBlank()) {
                PendingIntent.getBroadcast(
                    context,
                    (widget.widgetId + "_" + appWidgetId).hashCode(),
                    clickIntent,
                    pendingFlags,
                )
            } else {
                PendingIntent.getActivity(
                    context,
                    (widget.widgetId + "_" + appWidgetId).hashCode(),
                    clickIntent,
                    pendingFlags,
                )
            }
            views.setOnClickPendingIntent(R.id.widget_container, clickPendingIntent)
            return views
        }

        private fun renderBackgroundBitmap(
            widget: HomeWidgetSpec,
            accentColor: Int,
            isEnabled: Boolean,
        ): Bitmap {
            val width = 420
            val height = 220
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val rect = RectF(4f, 4f, width - 4f, height - 4f)
            val radius = (widget.cornerRadiusDp.coerceIn(8, 32) * 2.2f)

            val effectiveAccent = if (widget.toggleMode && !isEnabled) {
                blendColors(accentColor, Color.rgb(51, 65, 85), 0.65f)
            } else {
                accentColor
            }

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            when (widget.style) {
                WidgetStyle.SOLID -> {
                    fillPaint.color = effectiveAccent
                    canvas.drawRoundRect(rect, radius, radius, fillPaint)
                }

                WidgetStyle.GRADIENT -> {
                    val endColor = blendColors(effectiveAccent, Color.rgb(15, 23, 42), 0.42f)
                    fillPaint.shader = LinearGradient(
                        0f,
                        0f,
                        width.toFloat(),
                        height.toFloat(),
                        effectiveAccent,
                        endColor,
                        Shader.TileMode.CLAMP,
                    )
                    canvas.drawRoundRect(rect, radius, radius, fillPaint)
                }

                WidgetStyle.GLASS -> {
                    val glassBase = blendColors(Color.argb(226, 15, 23, 42), effectiveAccent, 0.25f)
                    fillPaint.color = glassBase
                    canvas.drawRoundRect(rect, radius, radius, fillPaint)

                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 4f
                        color = blendColors(Color.argb(145, 255, 255, 255), effectiveAccent, 0.35f)
                    }
                    canvas.drawRoundRect(rect, radius, radius, strokePaint)
                }

                WidgetStyle.OUTLINE -> {
                    fillPaint.color = Color.argb(238, 15, 23, 42)
                    canvas.drawRoundRect(rect, radius, radius, fillPaint)

                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                        color = effectiveAccent
                    }
                    canvas.drawRoundRect(rect, radius, radius, strokePaint)
                }
            }
            return bitmap
        }

        private fun renderIconBitmap(
            iconKey: String,
            accentColor: Int,
            widgetStyle: WidgetStyle,
        ): Bitmap {
            val size = 72
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = when (widgetStyle) {
                    WidgetStyle.SOLID, WidgetStyle.GRADIENT -> Color.argb(56, 255, 255, 255)
                    WidgetStyle.GLASS, WidgetStyle.OUTLINE -> Color.argb(
                        72,
                        Color.red(accentColor),
                        Color.green(accentColor),
                        Color.blue(accentColor),
                    )
                }
            }
            canvas.drawCircle(size / 2f, size / 2f, size * 0.45f, badgeBgPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 4.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }

            val cx = size / 2f
            val cy = size / 2f
            when (iconKey) {
                "play" -> {
                    val path = Path().apply {
                        moveTo(cx - 8f, cy - 12f)
                        lineTo(cx + 12f, cy)
                        lineTo(cx - 8f, cy + 12f)
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                }

                "moon" -> {
                    canvas.drawCircle(cx, cy, 13f, strokePaint)
                    canvas.drawCircle(cx - 5f, cy - 3f, 5f, fillPaint)
                }

                "wifi" -> {
                    canvas.drawArc(RectF(cx - 15f, cy - 12f, cx + 15f, cy + 18f), 225f, 90f, false, strokePaint)
                    canvas.drawArc(RectF(cx - 9f, cy - 4f, cx + 9f, cy + 14f), 225f, 90f, false, strokePaint)
                    canvas.drawCircle(cx, cy + 11f, 3f, fillPaint)
                }

                "bell" -> {
                    val path = Path().apply {
                        moveTo(cx - 10f, cy + 7f)
                        lineTo(cx + 10f, cy + 7f)
                        lineTo(cx + 7f, cy - 6f)
                        cubicTo(cx + 7f, cy - 13f, cx - 7f, cy - 13f, cx - 7f, cy - 6f)
                        close()
                    }
                    canvas.drawPath(path, strokePaint)
                    canvas.drawCircle(cx, cy + 12f, 2.5f, fillPaint)
                }

                "shield" -> {
                    val path = Path().apply {
                        moveTo(cx, cy - 14f)
                        lineTo(cx + 12f, cy - 8f)
                        lineTo(cx + 10f, cy + 4f)
                        lineTo(cx, cy + 14f)
                        lineTo(cx - 10f, cy + 4f)
                        lineTo(cx - 12f, cy - 8f)
                        close()
                    }
                    canvas.drawPath(path, strokePaint)
                }

                "sun" -> {
                    canvas.drawCircle(cx, cy, 8f, fillPaint)
                    val r1 = 12f
                    val r2 = 16f
                    for (deg in 0 until 360 step 45) {
                        val rad = Math.toRadians(deg.toDouble())
                        canvas.drawLine(
                            cx + (r1 * kotlin.math.cos(rad)).toFloat(),
                            cy + (r1 * kotlin.math.sin(rad)).toFloat(),
                            cx + (r2 * kotlin.math.cos(rad)).toFloat(),
                            cy + (r2 * kotlin.math.sin(rad)).toFloat(),
                            strokePaint,
                        )
                    }
                }

                "battery" -> {
                    canvas.drawRoundRect(RectF(cx - 12f, cy - 8f, cx + 10f, cy + 8f), 3f, 3f, strokePaint)
                    canvas.drawRect(RectF(cx + 10f, cy - 3f, cx + 14f, cy + 3f), fillPaint)
                    canvas.drawRect(RectF(cx - 8f, cy - 4f, cx + 3f, cy + 4f), fillPaint)
                }

                "sliders" -> {
                    canvas.drawLine(cx - 12f, cy - 8f, cx + 12f, cy - 8f, strokePaint)
                    canvas.drawLine(cx - 12f, cy, cx + 12f, cy, strokePaint)
                    canvas.drawLine(cx - 12f, cy + 8f, cx + 12f, cy + 8f, strokePaint)
                    canvas.drawCircle(cx - 4f, cy - 8f, 3.5f, fillPaint)
                    canvas.drawCircle(cx + 5f, cy, 3.5f, fillPaint)
                    canvas.drawCircle(cx - 2f, cy + 8f, 3.5f, fillPaint)
                }

                "sparkles" -> {
                    val path = Path().apply {
                        moveTo(cx, cy - 14f)
                        lineTo(cx + 3f, cy - 3f)
                        lineTo(cx + 14f, cy)
                        lineTo(cx + 3f, cy + 3f)
                        lineTo(cx, cy + 14f)
                        lineTo(cx - 3f, cy + 3f)
                        lineTo(cx - 14f, cy)
                        lineTo(cx - 3f, cy - 3f)
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                }

                else -> {
                    // Default: crisp lightning bolt
                    val bolt = Path().apply {
                        moveTo(cx + 2f, cy - 14f)
                        lineTo(cx - 10f, cy + 2f)
                        lineTo(cx - 1f, cy + 2f)
                        lineTo(cx - 4f, cy + 14f)
                        lineTo(cx + 10f, cy - 2f)
                        lineTo(cx + 1f, cy - 2f)
                        close()
                    }
                    canvas.drawPath(bolt, fillPaint)
                }
            }
            return bitmap
        }

        private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
            val inv = 1f - ratio
            val a = (Color.alpha(c1) * inv + Color.alpha(c2) * ratio).toInt().coerceIn(0, 255)
            val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
            val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
            val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
            return Color.argb(a, r, g, b)
        }
    }
}
