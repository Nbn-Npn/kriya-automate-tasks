package com.automatetasks.app.runtime.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Strictly opt-in AccessibilityService used exclusively for deterministic
 * user-configured automation triggers and global UI actions.
 *
 * Intentionally decoupled from any AI flow compilation or screen scraping
 * to preserve Google Play AccessibilityService policy compliance.
 */
class OptInAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = event.packageName?.toString()?.trim().orEmpty()
                if (pkg.isNotEmpty()) {
                    val previousPkg = _activeForegroundPackage.value
                    _activeForegroundPackage.value = pkg
                    if (pkg != previousPkg) {
                        deterministicEventListener?.invoke(
                            TRIGGER_APP_LAUNCHED,
                            mapOf(
                                "packageName" to pkg,
                                "previousPackage" to previousPkg,
                            ),
                        )
                    }
                }
            }

            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val pkg = event.packageName?.toString()?.trim().orEmpty()
                if (pkg.isNotEmpty()) {
                    deterministicEventListener?.invoke(
                        TRIGGER_NOTIFICATION_POSTED,
                        mapOf("packageName" to pkg),
                    )
                }
            }
        }
    }

    override fun onInterrupt() {
        // Deterministic rule actions are stateless; nothing to tear down on interrupt.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        clearActiveState()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clearActiveState()
        super.onDestroy()
    }

    private fun clearActiveState() {
        if (activeInstance === this) {
            activeInstance = null
        }
        _isRunning.value = false
        _activeForegroundPackage.value = ""
    }

    companion object {
        private const val TRIGGER_APP_LAUNCHED = "trg_app_launched"
        private const val TRIGGER_NOTIFICATION_POSTED = "trg_notification_posted"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _activeForegroundPackage = MutableStateFlow("")
        val activeForegroundPackage: StateFlow<String> = _activeForegroundPackage.asStateFlow()

        @Volatile
        private var activeInstance: OptInAccessibilityService? = null

        @Volatile
        private var deterministicEventListener: ((triggerBlockKey: String, payload: Map<String, String>) -> Unit)? =
            null

        fun setDeterministicEventListener(
            listener: ((triggerBlockKey: String, payload: Map<String, String>) -> Unit)?,
        ) {
            deterministicEventListener = listener
        }

        fun performGlobalUiAction(actionConstant: Int): Boolean {
            val service = activeInstance ?: return false
            return try {
                service.performGlobalAction(actionConstant)
            } catch (_: Throwable) {
                false
            }
        }

        fun clickNodeByText(text: String): Boolean {
            val service = activeInstance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val target = text.trim()
            if (target.isEmpty()) return false
            val matches = runCatching { root.findAccessibilityNodeInfosByText(target) }.getOrNull().orEmpty()
            for (node in matches) {
                if (clickNodeOrAncestor(node)) return true
            }
            return false
        }

        fun clickNodeByViewId(viewId: String): Boolean {
            val service = activeInstance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val target = viewId.trim()
            if (target.isEmpty()) return false
            val matches = runCatching { root.findAccessibilityNodeInfosByViewId(target) }.getOrNull().orEmpty()
            for (node in matches) {
                if (clickNodeOrAncestor(node)) return true
            }
            return false
        }

        fun inputText(text: String, viewId: String? = null, targetText: String? = null): Boolean {
            val service = activeInstance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val candidate: AccessibilityNodeInfo? = when {
                !viewId.isNullOrBlank() ->
                    runCatching { root.findAccessibilityNodeInfosByViewId(viewId.trim()) }.getOrNull()?.firstOrNull()
                !targetText.isNullOrBlank() ->
                    runCatching { root.findAccessibilityNodeInfosByText(targetText.trim()) }.getOrNull()?.firstOrNull()
                else -> findFirstMatchingNode(root) { it.isEditable || it.isFocused }
            }
            val editable = candidate?.let { if (it.isEditable) it else findFirstMatchingNode(it) { child -> child.isEditable } }
                ?: candidate
                ?: return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return runCatching {
                editable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }.getOrDefault(false)
        }

        fun scrollContainer(direction: String = "down"): Boolean {
            val service = activeInstance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val scrollable = findFirstMatchingNode(root) { it.isScrollable } ?: return false
            val action = when (direction.trim().lowercase()) {
                "up", "backward", "prev", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            return runCatching { scrollable.performAction(action) }.getOrDefault(false)
        }

        fun performSwipeGesture(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            durationMs: Long = 320L,
        ): Boolean {
            val service = activeInstance ?: return false
            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(40L, 2500L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }

        fun inspectLayoutSummary(maxNodes: Int = 30): String {
            val service = activeInstance ?: return "accessibility_inactive"
            val root = service.rootInActiveWindow ?: return "no_active_window"
            val lines = ArrayList<String>(maxNodes)
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty() && lines.size < maxNodes) {
                val node = queue.removeFirst()
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val viewId = node.viewIdResourceName?.trim().orEmpty()
                if (text.isNotEmpty() || desc.isNotEmpty() || viewId.isNotEmpty()) {
                    val flags = buildList {
                        if (node.isClickable) add("click")
                        if (node.isEditable) add("edit")
                        if (node.isScrollable) add("scroll")
                    }.joinToString(",")
                    lines += "${viewId.ifEmpty { "-" }} | ${text.ifEmpty { desc }} [$flags]"
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let(queue::addLast)
                }
            }
            return if (lines.isEmpty()) "empty_tree" else lines.joinToString("\n")
        }

        fun extractVisibleScreenText(maxNodes: Int = 100): String {
            val service = activeInstance ?: return ""
            val root = service.rootInActiveWindow ?: return ""
            val seen = LinkedHashSet<String>()
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < maxNodes) {
                val node = queue.removeFirst()
                visited++
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(seen::add)
                node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(seen::add)
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let(queue::addLast)
                }
            }
            return seen.joinToString("\n")
        }

        private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
            var current: AccessibilityNodeInfo? = node
            var depth = 0
            while (current != null && depth < 6) {
                if (current.isClickable) {
                    return runCatching { current.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                }
                current = current.parent
                depth++
            }
            return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        }

        private fun findFirstMatchingNode(
            root: AccessibilityNodeInfo,
            predicate: (AccessibilityNodeInfo) -> Boolean,
        ): AccessibilityNodeInfo? {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 250) {
                val node = queue.removeFirst()
                visited++
                if (predicate(node)) return node
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let(queue::addLast)
                }
            }
            return null
        }
    }
}
