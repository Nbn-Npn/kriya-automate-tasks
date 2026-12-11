package com.automatetasks.app.core.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

data class OAuth2ProviderConfig(
    val connectorId: String,
    val displayName: String,
    val authEndpoint: String,
    val tokenEndpoint: String,
    val defaultScope: String,
)

data class PendingOAuthSession(
    val state: String,
    val connectorId: String,
    val clientId: String,
    val codeVerifier: String,
)

/**
 * Handles PKCE OAuth2 browser sign-in and `kriya://oauth` redirect token exchange
 * for external app connectors.
 */
object OAuth2ConnectorManager {

    const val REDIRECT_URI = "kriya://oauth"

    private val providers: Map<String, OAuth2ProviderConfig> = listOf(
        OAuth2ProviderConfig(
            connectorId = "conn_spotify",
            displayName = "Spotify",
            authEndpoint = "https://accounts.spotify.com/authorize",
            tokenEndpoint = "https://accounts.spotify.com/api/token",
            defaultScope = "user-modify-playback-state user-read-playback-state",
        ),
        OAuth2ProviderConfig(
            connectorId = "conn_gmail",
            displayName = "Gmail",
            authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
            tokenEndpoint = "https://oauth2.googleapis.com/token",
            defaultScope = "https://www.googleapis.com/auth/gmail.send",
        ),
        OAuth2ProviderConfig(
            connectorId = "conn_gdrive",
            displayName = "Google Drive",
            authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
            tokenEndpoint = "https://oauth2.googleapis.com/token",
            defaultScope = "https://www.googleapis.com/auth/drive.file",
        ),
        OAuth2ProviderConfig(
            connectorId = "conn_gcal",
            displayName = "Google Calendar",
            authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
            tokenEndpoint = "https://oauth2.googleapis.com/token",
            defaultScope = "https://www.googleapis.com/auth/calendar.events",
        ),
        OAuth2ProviderConfig(
            connectorId = "conn_github",
            displayName = "GitHub",
            authEndpoint = "https://github.com/login/oauth/authorize",
            tokenEndpoint = "https://github.com/login/oauth/access_token",
            defaultScope = "repo",
        ),
        OAuth2ProviderConfig(
            connectorId = "conn_notion",
            displayName = "Notion",
            authEndpoint = "https://api.notion.com/v1/oauth/authorize",
            tokenEndpoint = "https://api.notion.com/v1/oauth/token",
            defaultScope = "",
        ),
    ).associateBy { it.connectorId }

    @Volatile
    private var pendingSession: PendingOAuthSession? = null

    fun supportsOAuth(connectorId: String): Boolean = providers.containsKey(connectorId)

    fun buildAuthorizationUrl(
        connectorId: String,
        clientId: String,
    ): String? {
        val cfg = providers[connectorId] ?: return null
        val trimmedClientId = clientId.trim()
        if (trimmedClientId.isEmpty()) return null

        val state = UUID.randomUUID().toString().replace("-", "")
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        pendingSession = PendingOAuthSession(
            state = state,
            connectorId = connectorId,
            clientId = trimmedClientId,
            codeVerifier = verifier,
        )

        val params = buildList {
            add("client_id" to trimmedClientId)
            add("redirect_uri" to REDIRECT_URI)
            add("response_type" to "code")
            add("state" to state)
            add("code_challenge" to challenge)
            add("code_challenge_method" to "S256")
            if (cfg.defaultScope.isNotBlank()) {
                add("scope" to cfg.defaultScope)
            }
            if (cfg.authEndpoint.contains("accounts.google.com")) {
                add("access_type" to "offline")
                add("prompt" to "consent")
            }
        }
        val query = params.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "${cfg.authEndpoint}?$query"
    }

    fun launchBrowserSignIn(
        context: Context,
        connectorId: String,
        clientId: String,
    ): Boolean {
        val url = buildAuthorizationUrl(connectorId, clientId) ?: return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun handleRedirectUri(uri: Uri): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (uri.scheme != "kriya" || uri.host != "oauth") return@withContext null

        val fragmentParams = uri.fragment.orEmpty()
            .split('&')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx) to Uri.decode(part.substring(idx + 1))
            }
            .toMap()

        val directToken = uri.getQueryParameter("access_token") ?: fragmentParams["access_token"]
        val session = pendingSession
        if (!directToken.isNullOrBlank() && session != null) {
            pendingSession = null
            return@withContext session.connectorId to directToken
        }

        val code = uri.getQueryParameter("code") ?: return@withContext null
        val state = uri.getQueryParameter("state")
        if (session == null || (state != null && state != session.state)) {
            return@withContext null
        }
        val cfg = providers[session.connectorId] ?: return@withContext null
        pendingSession = null

        val formBody = listOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT_URI,
            "client_id" to session.clientId,
            "code_verifier" to session.codeVerifier,
        ).joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

        val token = runCatching {
            val conn = (URL(cfg.tokenEndpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
                outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
            }
            val codeResp = conn.responseCode
            val stream = if (codeResp in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (codeResp in 200..299) {
                JSONObject(body).optString("access_token").takeIf { it.isNotBlank() }
            } else {
                null
            }
        }.getOrNull() ?: return@withContext null

        session.connectorId to token
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}
