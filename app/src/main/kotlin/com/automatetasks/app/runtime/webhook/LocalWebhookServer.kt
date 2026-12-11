package com.automatetasks.app.runtime.webhook

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class LocalWebhookServer(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val lifecycleLock = Any()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _activePort = MutableStateFlow(0)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    fun start(
        port: Int = 8765,
        bearerToken: String = "",
        onWebhookTriggered: (ruleId: String, payloadJson: JSONObject) -> Boolean,
    ) {
        synchronized(lifecycleLock) {
            stopLocked()

            val loopback = InetAddress.getByName(LOOPBACK_HOST)
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(loopback, port), BACKLOG)
            }
            val boundPort = socket.localPort
            serverSocket = socket
            _activePort.value = boundPort
            _isRunning.value = true

            acceptJob = scope.launch(Dispatchers.IO) {
                try {
                    while (isActive && !socket.isClosed) {
                        val client = try {
                            socket.accept()
                        } catch (_: IOException) {
                            break
                        }
                        launch(Dispatchers.IO) {
                            handleClient(client, boundPort, bearerToken, onWebhookTriggered)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    synchronized(lifecycleLock) {
                        if (serverSocket === socket) {
                            _isRunning.value = false
                            _activePort.value = 0
                            serverSocket = null
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            stopLocked()
        }
    }

    fun endpointUrlForRule(ruleId: String, port: Int = activePort.value): String =
        "http://$LOOPBACK_HOST:$port/webhook/$ruleId"

    private fun stopLocked() {
        _isRunning.value = false
        _activePort.value = 0
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: IOException) {
            // Ignore close errors during shutdown.
        }
        serverSocket = null
    }

    private fun handleClient(
        client: Socket,
        boundPort: Int,
        bearerToken: String,
        onWebhookTriggered: (ruleId: String, payloadJson: JSONObject) -> Boolean,
    ) {
        try {
            client.soTimeout = CLIENT_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val request = readHttpRequest(input) ?: run {
                writeJsonResponse(output, 400, "Bad Request", JSONObject().put("error", "Malformed HTTP request"))
                return
            }

            val path = request.target.substringBefore('?')
            if (path == HEALTH_PATH) {
                if (!request.method.equals("GET", ignoreCase = true)) {
                    writeJsonResponse(
                        output,
                        405,
                        "Method Not Allowed",
                        JSONObject().put("error", "Method Not Allowed"),
                    )
                    return
                }
                val body = JSONObject().apply {
                    put("status", "ok")
                    put("port", boundPort)
                }
                writeJsonResponse(output, 200, "OK", body)
                return
            }

            if (!path.startsWith(WEBHOOK_PREFIX)) {
                writeJsonResponse(output, 404, "Not Found", JSONObject().put("error", "Not Found"))
                return
            }

            if (!request.method.equals("POST", ignoreCase = true)) {
                writeJsonResponse(
                    output,
                    405,
                    "Method Not Allowed",
                    JSONObject().put("error", "Method Not Allowed"),
                )
                return
            }

            val rawRuleId = path.removePrefix(WEBHOOK_PREFIX).trimEnd('/')
            if (rawRuleId.isBlank() || rawRuleId.contains('/')) {
                writeJsonResponse(output, 404, "Not Found", JSONObject().put("error", "Rule ID missing"))
                return
            }
            val ruleId = URLDecoder.decode(rawRuleId, StandardCharsets.UTF_8.name())

            if (bearerToken.isNotBlank() && !isAuthorized(request.headers["authorization"], bearerToken)) {
                writeJsonResponse(
                    output = output,
                    statusCode = 401,
                    statusText = "Unauthorized",
                    body = JSONObject().put("error", "Unauthorized"),
                    extraHeaders = mapOf("WWW-Authenticate" to "Bearer"),
                )
                return
            }

            val trimmedBody = request.body.trim()
            val payloadJson = if (trimmedBody.isEmpty()) {
                JSONObject()
            } else {
                try {
                    JSONObject(trimmedBody)
                } catch (_: JSONException) {
                    writeJsonResponse(
                        output,
                        400,
                        "Bad Request",
                        JSONObject().put("error", "Invalid JSON payload"),
                    )
                    return
                }
            }

            val triggered = try {
                onWebhookTriggered(ruleId, payloadJson)
            } catch (_: Throwable) {
                false
            }

            if (triggered) {
                val responseJson = JSONObject().apply {
                    put("status", "triggered")
                    put("ruleId", ruleId)
                }
                writeJsonResponse(output, 200, "OK", responseJson)
            } else {
                val responseJson = JSONObject().apply {
                    put("status", "rejected")
                    put("ruleId", ruleId)
                }
                writeJsonResponse(output, 404, "Not Found", responseJson)
            }
        } catch (_: IOException) {
            // Client disconnected or timed out.
        } finally {
            try {
                client.close()
            } catch (_: IOException) {
                // Ignore socket close error.
            }
        }
    }

    private fun readHttpRequest(input: InputStream): ParsedHttpRequest? {
        val requestLine = readLineCrlf(input) ?: return null
        if (requestLine.isBlank()) return null

        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) return null
        val method = parts[0]
        val target = parts[1]

        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readLineCrlf(input) ?: break
            if (line.isEmpty()) break
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val name = line.substring(0, colonIdx).trim().lowercase()
                val value = line.substring(colonIdx + 1).trim()
                headers[name] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (contentLength > MAX_BODY_BYTES) return null

        val bodyText = if (contentLength > 0) {
            val buffer = ByteArray(contentLength)
            var totalRead = 0
            while (totalRead < contentLength) {
                val read = input.read(buffer, totalRead, contentLength - totalRead)
                if (read < 0) break
                totalRead += read
            }
            String(buffer, 0, totalRead, StandardCharsets.UTF_8)
        } else {
            ""
        }

        return ParsedHttpRequest(
            method = method,
            target = target,
            headers = headers,
            body = bodyText,
        )
    }

    private fun readLineCrlf(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (sawAny) baos.toString(StandardCharsets.UTF_8.name()) else null
            }
            sawAny = true
            if (b == '\n'.code) {
                break
            }
            if (b != '\r'.code) {
                baos.write(b)
            }
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun isAuthorized(authHeader: String?, expectedToken: String): Boolean {
        if (authHeader.isNullOrBlank()) return false
        if (!authHeader.startsWith(BEARER_PREFIX, ignoreCase = true)) return false
        val providedToken = authHeader.substring(BEARER_PREFIX.length).trim()
        return MessageDigest.isEqual(
            providedToken.toByteArray(StandardCharsets.UTF_8),
            expectedToken.toByteArray(StandardCharsets.UTF_8),
        )
    }

    private fun writeJsonResponse(
        output: java.io.OutputStream,
        statusCode: Int,
        statusText: String,
        body: JSONObject,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bodyBytes = body.toString().toByteArray(StandardCharsets.UTF_8)
        val headerBuilder = StringBuilder()
            .append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            .append("Connection: close\r\n")
        for ((key, value) in extraHeaders) {
            headerBuilder.append(key).append(": ").append(value).append("\r\n")
        }
        headerBuilder.append("\r\n")

        output.write(headerBuilder.toString().toByteArray(StandardCharsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val target: String,
        val headers: Map<String, String>,
        val body: String,
    )

    companion object {
        private const val LOOPBACK_HOST = "127.0.0.1"
        private const val BACKLOG = 50
        private const val CLIENT_TIMEOUT_MS = 5000
        private const val MAX_BODY_BYTES = 1024 * 1024
        private const val HEALTH_PATH = "/health"
        private const val WEBHOOK_PREFIX = "/webhook/"
        private const val BEARER_PREFIX = "Bearer "
    }
}
