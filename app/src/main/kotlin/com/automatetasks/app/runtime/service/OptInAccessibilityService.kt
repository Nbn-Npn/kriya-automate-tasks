package com.automatetasks.app.runtime.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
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
    }
}
