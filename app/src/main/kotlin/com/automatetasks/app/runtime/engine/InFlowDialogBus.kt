package com.automatetasks.app.runtime.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class ConfirmDialogRequest(
    val id: String,
    val title: String,
    val body: String,
    internal val deferred: CompletableDeferred<Boolean>,
)

/**
 * Coordinates interactive in-flow confirmation dialogs so a running fiber suspends
 * cleanly until the user confirms or cancels in the UI.
 */
object InFlowDialogBus {
    private val mutex = Mutex()
    private val _pendingRequest = MutableStateFlow<ConfirmDialogRequest?>(null)
    val pendingRequest: StateFlow<ConfirmDialogRequest?> = _pendingRequest.asStateFlow()

    suspend fun requestConfirm(
        title: String,
        body: String,
        timeoutMs: Long = 45_000L,
    ): Boolean = mutex.withLock {
        val deferred = CompletableDeferred<Boolean>()
        val req = ConfirmDialogRequest(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { "Confirm Automation" },
            body = body.ifBlank { "Proceed with the next step?" },
            deferred = deferred,
        )
        _pendingRequest.value = req
        try {
            withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
        } finally {
            if (_pendingRequest.value?.id == req.id) {
                _pendingRequest.value = null
            }
        }
    }

    fun resolve(requestId: String, confirmed: Boolean) {
        val current = _pendingRequest.value
        if (current != null && current.id == requestId) {
            current.deferred.complete(confirmed)
            _pendingRequest.value = null
        }
    }
}
