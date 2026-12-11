package com.automatetasks.app.runtime.plugin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import com.automatetasks.app.plugin.IReactivePluginService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Layer 2 modern reactive plugin client that binds to an [IReactivePluginService]
 * endpoint over AIDL and exposes stream snapshots as a cold [Flow].
 */
object ReactivePluginBridge {

    fun observePluginStream(
        context: Context,
        component: ComponentName,
        streamKey: String,
        pollIntervalMs: Long = 500L,
    ): Flow<String> = callbackFlow {
        require(pollIntervalMs > 0L) { "pollIntervalMs must be positive" }

        var pollJob: Job? = null

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val pluginService = IReactivePluginService.Stub.asInterface(service)
                if (pluginService == null) {
                    close(IllegalStateException("Null IReactivePluginService interface for $component"))
                    return
                }

                pollJob?.cancel()
                pollJob = launch(Dispatchers.IO) {
                    var lastSnapshot: String? = null
                    while (isActive) {
                        try {
                            val snapshot = pluginService.pollStreamSnapshotJson(streamKey)
                            if (snapshot != null && snapshot != lastSnapshot) {
                                lastSnapshot = snapshot
                                trySend(snapshot)
                            }
                        } catch (e: RemoteException) {
                            close(e)
                            break
                        }
                        delay(pollIntervalMs)
                    }
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                pollJob?.cancel()
                pollJob = null
            }

            override fun onBindingDied(name: ComponentName?) {
                pollJob?.cancel()
                pollJob = null
                close(IllegalStateException("Plugin binding died for $component"))
            }

            override fun onNullBinding(name: ComponentName?) {
                pollJob?.cancel()
                pollJob = null
                close(IllegalStateException("Plugin returned null binding for $component"))
            }
        }

        val bindIntent = Intent().apply {
            this.component = component
        }

        val bound = try {
            context.bindService(bindIntent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            close(e)
            false
        }

        if (!bound) {
            close(IllegalStateException("Failed to bind IReactivePluginService at $component"))
        }

        awaitClose {
            pollJob?.cancel()
            pollJob = null
            try {
                context.unbindService(connection)
            } catch (_: IllegalArgumentException) {
                // Service was not registered or already unbound.
            }
        }
    }

    suspend fun fetchPluginId(
        context: Context,
        component: ComponentName,
    ): Result<String> = withBoundService(context, component) { service ->
        service.pluginId
    }

    suspend fun executePluginAction(
        context: Context,
        component: ComponentName,
        actionKey: String,
        payloadJson: String,
    ): Result<String> = withBoundService(context, component) { service ->
        service.executeActionJson(actionKey, payloadJson)
    }

    private suspend fun <T> withBoundService(
        context: Context,
        component: ComponentName,
        block: (IReactivePluginService) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val completed = AtomicBoolean(false)

            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (!completed.compareAndSet(false, true)) return
                    val pluginService = IReactivePluginService.Stub.asInterface(service)
                    val result = try {
                        if (pluginService == null) {
                            Result.failure(
                                IllegalStateException("Null IReactivePluginService interface for $component"),
                            )
                        } else {
                            Result.success(block(pluginService))
                        }
                    } catch (e: Throwable) {
                        Result.failure(e)
                    } finally {
                        safeUnbind(context, this)
                    }
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    // Handled via completion guard or binding callbacks.
                }

                override fun onBindingDied(name: ComponentName?) {
                    if (!completed.compareAndSet(false, true)) return
                    safeUnbind(context, this)
                    if (continuation.isActive) {
                        continuation.resume(
                            Result.failure(IllegalStateException("Plugin binding died for $component")),
                        )
                    }
                }

                override fun onNullBinding(name: ComponentName?) {
                    if (!completed.compareAndSet(false, true)) return
                    safeUnbind(context, this)
                    if (continuation.isActive) {
                        continuation.resume(
                            Result.failure(IllegalStateException("Plugin returned null binding for $component")),
                        )
                    }
                }
            }

            continuation.invokeOnCancellation {
                if (completed.compareAndSet(false, true)) {
                    safeUnbind(context, connection)
                }
            }

            val bindIntent = Intent().apply {
                this.component = component
            }
            val bound = try {
                context.bindService(bindIntent, connection, Context.BIND_AUTO_CREATE)
            } catch (e: SecurityException) {
                if (completed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(Result.failure(e))
                }
                false
            }

            if (!bound && completed.compareAndSet(false, true)) {
                safeUnbind(context, connection)
                if (continuation.isActive) {
                    continuation.resume(
                        Result.failure(
                            IllegalStateException("Failed to bind IReactivePluginService at $component"),
                        ),
                    )
                }
            }
        }
    }

    private fun safeUnbind(context: Context, connection: ServiceConnection) {
        try {
            context.unbindService(connection)
        } catch (_: IllegalArgumentException) {
            // Service was not registered or already unbound.
        }
    }
}
