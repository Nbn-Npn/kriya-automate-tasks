package com.automatetasks.app.runtime.engine

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.CalendarContract
import android.provider.Settings
import android.telephony.SmsManager
import android.util.Base64
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.runtime.privilege.PrivilegeManager
import com.automatetasks.app.runtime.service.OptInAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class AndroidActionExecutor(
    private val context: Context,
    private val privilegeManager: PrivilegeManager,
    private val pluginCredentialsProvider: () -> Map<String, Map<String, String>> = { emptyMap() },
) {
    private val simulatedFallback = HashMap<String, String>()

    fun readSystemSetting(key: String): String {
        val audio = context.getSystemService(AudioManager::class.java)
        return when (key) {
            "volume_music" -> readVolumePercent(audio, AudioManager.STREAM_MUSIC)
            "volume_ring" -> readVolumePercent(audio, AudioManager.STREAM_RING)
            "volume_voice" -> readVolumePercent(audio, AudioManager.STREAM_VOICE_CALL)
            "volume_alarm" -> readVolumePercent(audio, AudioManager.STREAM_ALARM)
            "volume_notification" -> readVolumePercent(audio, AudioManager.STREAM_NOTIFICATION)
            "screen_brightness" -> runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS).toString()
            }.getOrDefault("128")
            "dnd_mode" -> {
                val nm = context.getSystemService(NotificationManager::class.java)
                when (nm?.currentInterruptionFilter) {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority"
                    NotificationManager.INTERRUPTION_FILTER_NONE -> "none"
                    NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms"
                    else -> "all"
                }
            }
            else -> simulatedFallback[key].orEmpty()
        }
    }

    fun writeSystemSetting(key: String, value: String): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        return when (key) {
            "volume_music" -> writeVolumePercent(audio, AudioManager.STREAM_MUSIC, value)
            "volume_ring" -> writeVolumePercent(audio, AudioManager.STREAM_RING, value)
            "volume_voice" -> writeVolumePercent(audio, AudioManager.STREAM_VOICE_CALL, value)
            "volume_alarm" -> writeVolumePercent(audio, AudioManager.STREAM_ALARM, value)
            "volume_notification" -> writeVolumePercent(audio, AudioManager.STREAM_NOTIFICATION, value)
            "screen_brightness" -> {
                if (!Settings.System.canWrite(context)) {
                    simulatedFallback[key] = value
                    return true
                }
                val level = value.toIntOrNull()?.coerceIn(10, 255) ?: 128
                runCatching {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    )
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
                }.isSuccess
            }
            "dnd_mode" -> {
                val nm = context.getSystemService(NotificationManager::class.java)
                if (nm == null || !nm.isNotificationPolicyAccessGranted) {
                    simulatedFallback[key] = value
                    return true
                }
                val filter = when (value.lowercase()) {
                    "priority", "true", "on" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    "none", "total" -> NotificationManager.INTERRUPTION_FILTER_NONE
                    "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
                    else -> NotificationManager.INTERRUPTION_FILTER_ALL
                }
                runCatching { nm.setInterruptionFilter(filter) }.isSuccess
            }
            "wifi_enabled" -> {
                val enable = value.equals("true", ignoreCase = true) || value == "1"
                val cmd = if (enable) "svc wifi enable" else "svc wifi disable"
                val shell = runCatching { privilegeManager.executeCommand(cmd) }.getOrNull()
                if (shell?.success != true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startActivitySafely(Intent(Settings.Panel.ACTION_WIFI))
                }
                simulatedFallback[key] = value
                true
            }
            "bluetooth_enabled" -> {
                val enable = value.equals("true", ignoreCase = true) || value == "1"
                val cmd = if (enable) "svc bluetooth enable" else "svc bluetooth disable"
                runCatching { privilegeManager.executeCommand(cmd) }
                simulatedFallback[key] = value
                true
            }
            else -> {
                simulatedFallback[key] = value
                true
            }
        }
    }

    suspend fun executeNodeAction(
        node: DagNode,
        rawParams: Map<String, String>,
    ): String? {
        val key = node.blockTypeKey
        val pluginId = connectorIdForBlockKey(key)
        val savedCreds = pluginId?.let { pluginCredentialsProvider()[it] }.orEmpty()
        val params = buildMap {
            savedCreds.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
            rawParams.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
        }
        return when {
            key == "act_notification_show" -> {
                showNotification(
                    title = params["title"]?.ifBlank { null } ?: "Kriya Automation",
                    message = params["text"] ?: params["message"] ?: params["body"] ?: "Flow action executed",
                )
                "notified"
            }

            key == "act_dialog_confirm" -> {
                val title = params["title"]?.ifBlank { null } ?: "Confirm Automation"
                val body = params["body"] ?: params["text"] ?: params["message"] ?: "Proceed with this flow step?"
                val confirmed = InFlowDialogBus.requestConfirm(title = title, body = body)
                if (confirmed) {
                    "confirmed"
                } else {
                    throw IllegalStateException("Confirmation cancelled")
                }
            }

            key == "act_toast_flash" -> {
                val msg = params["text"] ?: params["message"] ?: params["title"] ?: "Kriya action triggered"
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                msg
            }

            key == "act_vibrate" || key == "act_haptic" -> {
                triggerVibration(params["durationMs"]?.toLongOrNull() ?: 220L)
                "vibrated"
            }

            key == "act_clipboard_set" -> {
                val text = params["text"] ?: params["value"] ?: ""
                withContext(Dispatchers.Main) {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Kriya", text))
                }
                text
            }

            key == "act_torch_toggle" || key == "act_flashlight" -> {
                val enabled = params["enabled"]?.equals("true", ignoreCase = true)
                    ?: params["value"]?.equals("true", ignoreCase = true)
                    ?: true
                setTorch(enabled)
                enabled.toString()
            }

            key == "act_launch_app" -> {
                val pkg = params[AstParameterKeys.PACKAGE_NAME].orEmpty()
                if (pkg.isNotBlank()) {
                    val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (intent != null) {
                        startActivitySafely(intent)
                        "launched:$pkg"
                    } else {
                        "missing:$pkg"
                    }
                } else {
                    null
                }
            }

            key == "act_send_intent" -> {
                val action = params["action"]?.ifBlank { null } ?: Intent.ACTION_VIEW
                val dataUri = params["uri"] ?: params[AstParameterKeys.URL]
                val pkg = params[AstParameterKeys.PACKAGE_NAME]
                val intent = Intent(action).apply {
                    if (!dataUri.isNullOrBlank()) data = Uri.parse(dataUri)
                    if (!pkg.isNullOrBlank()) setPackage(pkg)
                    params["text"]?.takeIf { it.isNotBlank() }?.let { putExtra(Intent.EXTRA_TEXT, it) }
                }
                startActivitySafely(intent)
                "intent:$action"
            }

            key == "act_http_request" -> {
                val url = params[AstParameterKeys.URL].orEmpty()
                val method = params["method"]?.ifBlank { null } ?: "GET"
                val body = params["body"] ?: params["payload"]
                if (url.isNotBlank()) {
                    performHttpRequest(url, method, body)
                } else {
                    null
                }
            }

            key == "act_file_write" -> {
                val fileName = (params["path"] ?: params["fileName"] ?: "kriya_output.txt")
                    .substringAfterLast('/')
                    .ifBlank { "kriya_output.txt" }
                val content = params["content"] ?: params["text"] ?: ""
                withContext(Dispatchers.IO) {
                    val out = File(context.filesDir, fileName)
                    out.writeText(content)
                    out.absolutePath
                }
            }

            key == "act_media_control" || key == "act_audio_play" || key == "act_media_play_pause" -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                "media_toggled"
            }

            key == "act_media_next" -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                "media_next"
            }

            key == "act_media_prev" -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "media_prev"
            }

            key == "act_ui_click_text" -> {
                val text = params["text"].orEmpty()
                if (OptInAccessibilityService.clickNodeByText(text)) "clicked_text:$text" else "not_found:$text"
            }

            key == "act_ui_click_id" -> {
                val viewId = params["viewId"].orEmpty()
                if (OptInAccessibilityService.clickNodeByViewId(viewId)) "clicked_id:$viewId" else "not_found:$viewId"
            }

            key == "act_ui_input_text" -> {
                val text = params["text"].orEmpty()
                val viewId = params["viewId"]
                val targetText = params["targetText"]
                if (OptInAccessibilityService.inputText(text, viewId, targetText)) "input_set" else "input_failed"
            }

            key == "act_ui_scroll" -> {
                val direction = params["direction"] ?: params["text"] ?: "down"
                if (OptInAccessibilityService.scrollContainer(direction)) "scrolled:$direction" else "scroll_failed"
            }

            key == "act_ui_swipe" -> {
                val startX = params["startX"]?.toFloatOrNull() ?: 540f
                val startY = params["startY"]?.toFloatOrNull() ?: 1500f
                val endX = params["endX"]?.toFloatOrNull() ?: 540f
                val endY = params["endY"]?.toFloatOrNull() ?: 500f
                val durationMs = params["durationMs"]?.toLongOrNull() ?: 320L
                if (OptInAccessibilityService.performSwipeGesture(startX, startY, endX, endY, durationMs)) {
                    "swiped"
                } else {
                    "swipe_failed"
                }
            }

            key == "act_ui_interact" -> {
                val viewId = params["viewId"].orEmpty()
                val text = params["text"].orEmpty()
                val action = params["action"].orEmpty().lowercase()
                val ok = when {
                    action == "scroll" -> OptInAccessibilityService.scrollContainer(params["direction"] ?: "down")
                    action == "swipe" -> OptInAccessibilityService.performSwipeGesture(
                        params["startX"]?.toFloatOrNull() ?: 540f,
                        params["startY"]?.toFloatOrNull() ?: 1500f,
                        params["endX"]?.toFloatOrNull() ?: 540f,
                        params["endY"]?.toFloatOrNull() ?: 500f,
                    )
                    viewId.isNotBlank() -> OptInAccessibilityService.clickNodeByViewId(viewId)
                    text.isNotBlank() -> OptInAccessibilityService.clickNodeByText(text)
                    else -> false
                }
                if (ok) "ui_interacted" else "ui_interact_failed"
            }

            key == "act_inspect_layout" -> {
                OptInAccessibilityService.inspectLayoutSummary()
            }

            key == "act_expand_notifications" -> {
                if (OptInAccessibilityService.performGlobalUiAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                    "notifications_expanded"
                } else {
                    "accessibility_inactive"
                }
            }

            key == "act_lock_screen" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    OptInAccessibilityService.performGlobalUiAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                ) {
                    "screen_locked"
                } else {
                    "lock_unavailable"
                }
            }

            key == "act_screenshot_take" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    OptInAccessibilityService.performGlobalUiAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                ) {
                    "screenshot_taken"
                } else {
                    "screenshot_unavailable"
                }
            }

            key == "act_shell_command" -> {
                val command = params["command"] ?: params["cmd"] ?: ""
                if (command.isBlank()) {
                    null
                } else {
                    val result = withContext(Dispatchers.IO) { privilegeManager.executeCommand(command) }
                    if (result.success) {
                        result.stdout.ifBlank { "ok" }
                    } else {
                        throw IllegalStateException("Shell exit ${result.exitCode}: ${result.stderr.take(200)}")
                    }
                }
            }

            key == "act_kill_app" -> {
                val pkg = params[AstParameterKeys.PACKAGE_NAME].orEmpty()
                if (pkg.isBlank()) {
                    null
                } else {
                    val result = withContext(Dispatchers.IO) { privilegeManager.executeCommand("am force-stop $pkg") }
                    if (result.success) "killed:$pkg" else "kill_failed:$pkg"
                }
            }

            key == "act_json_extract" -> {
                val rawJson = params["json"] ?: params["input"] ?: params["source"] ?: "{}"
                val path = params["path"] ?: params["jsonPath"] ?: params["key"] ?: ""
                extractJsonPath(rawJson, path)
            }

            key == "act_ocr_screen" -> {
                val rawText = OptInAccessibilityService.extractVisibleScreenText()
                if (rawText.isBlank()) {
                    ""
                } else {
                    val pattern = params["pattern"] ?: params["query"]
                    if (pattern.isNullOrBlank()) {
                        rawText
                    } else {
                        val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                        rawText.lineSequence()
                            .filter { line -> regex?.containsMatchIn(line) ?: line.contains(pattern, ignoreCase = true) }
                            .joinToString("\n")
                    }
                }
            }

            key == "act_sms_send" -> {
                val recipient = params["recipient"] ?: params["phone"] ?: params["to"] ?: ""
                val message = params["message"] ?: params["text"] ?: params["body"] ?: ""
                if (recipient.isBlank() || message.isBlank()) {
                    null
                } else {
                    sendSmsOrFallback(recipient, message)
                }
            }

            key == "act_file_copy" -> {
                val srcPath = params["source"] ?: params["src"] ?: ""
                val dstPath = params["dest"] ?: params["destination"] ?: ""
                if (srcPath.isBlank() || dstPath.isBlank()) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        val src = resolveLocalFile(srcPath)
                        val dst = resolveLocalFile(dstPath)
                        if (!src.exists()) {
                            "missing:$srcPath"
                        } else {
                            if (src.isDirectory) {
                                src.copyRecursively(dst, overwrite = true)
                            } else {
                                dst.parentFile?.mkdirs()
                                src.copyTo(dst, overwrite = true)
                            }
                            "copied:${dst.absolutePath}"
                        }
                    }
                }
            }

            key == "act_file_sha256" -> {
                val path = params["path"] ?: params["source"] ?: ""
                if (path.isBlank()) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        computeSha256(resolveLocalFile(path))
                    }
                }
            }

            key == "act_csv_read" -> {
                val path = params["path"] ?: "kriya_data.csv"
                withContext(Dispatchers.IO) {
                    val file = resolveLocalFile(path)
                    if (!file.exists()) {
                        "[]"
                    } else {
                        val rows = JSONArray()
                        file.forEachLine { line ->
                            if (line.isNotBlank()) {
                                val cols = JSONArray()
                                line.split(',').forEach { cols.put(it.trim()) }
                                rows.put(cols)
                            }
                        }
                        rows.toString()
                    }
                }
            }

            key == "act_csv_append" -> {
                val path = params["path"] ?: "kriya_data.csv"
                val row = params["row"] ?: params["values"] ?: params["text"] ?: ""
                withContext(Dispatchers.IO) {
                    val file = resolveLocalFile(path)
                    file.parentFile?.mkdirs()
                    file.appendText(row.trimEnd('\r', '\n') + "\n")
                    "csv_appended:${file.absolutePath}"
                }
            }

            key == "act_media_rescan" -> {
                val path = params["path"].orEmpty()
                if (path.isBlank()) {
                    null
                } else {
                    val file = resolveLocalFile(path)
                    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
                    "rescanned:${file.absolutePath}"
                }
            }

            key == "act_cloud_upload" -> {
                val path = params["path"] ?: params["source"] ?: ""
                val url = params[AstParameterKeys.URL] ?: params["endpoint"] ?: ""
                val token = params["accessToken"] ?: params["token"]
                    ?: pluginCredentialsProvider()["conn_gdrive"]?.get("token")
                    ?: pluginCredentialsProvider()["conn_gdrive"]?.get("accessToken")
                    ?: ""
                val file = if (path.isNotBlank()) resolveLocalFile(path) else null
                val content = withContext(Dispatchers.IO) {
                    if (file != null && file.exists() && file.isFile) {
                        file.readText()
                    } else {
                        params["text"] ?: params["content"] ?: ""
                    }
                }
                when {
                    url.isNotBlank() -> {
                        val headers = if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
                        performHttpRequest(url, "POST", content, headers)
                    }
                    token.isNotBlank() -> {
                        uploadTextToGoogleDrive(
                            token = token,
                            title = file?.name ?: params["title"] ?: "kriya_upload.txt",
                            content = content,
                        )
                    }
                    file != null && file.exists() -> {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, file.name)
                            putExtra(Intent.EXTRA_TEXT, content)
                        }
                        startActivitySafely(Intent.createChooser(shareIntent, "Upload ${file.name}"))
                        "cloud_share:${file.name}"
                    }
                    else -> null
                }
            }

            // --- Outer App Plugins ---
            key == "act_instagram_open_target" -> {
                val target = params["target"]?.trim().orEmpty()
                val uri = when {
                    target.equals("reels", ignoreCase = true) || target.isBlank() -> "https://www.instagram.com/reels/"
                    target.startsWith("http") || target.startsWith("instagram:") -> target
                    else -> "https://www.instagram.com/${target.removePrefix("@")}/"
                }
                openAppOrUrl("com.instagram.android", uri)
                "instagram:$target"
            }

            key == "act_instagram_archive_media" -> {
                openAppOrUrl("com.instagram.android", "instagram://camera")
                "instagram_archive"
            }

            key == "act_instagram_mute_focus" -> {
                writeSystemSetting("dnd_mode", "priority")
                "instagram_muted"
            }

            key == "act_spotify_play_liked" -> {
                val token = params["accessToken"] ?: params["token"]
                if (!token.isNullOrBlank()) {
                    performHttpRequest(
                        rawUrl = "https://api.spotify.com/v1/me/player/play",
                        method = "PUT",
                        body = "{}",
                        headers = mapOf("Authorization" to "Bearer $token"),
                    )
                    "spotify_api_play"
                } else {
                    openAppOrUrl("com.spotify.music", "spotify:collection:tracks")
                    dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                    "spotify_play_liked"
                }
            }

            key == "act_spotify_pause_restore_volume" -> {
                val token = params["accessToken"] ?: params["token"]
                if (!token.isNullOrBlank()) {
                    runCatching {
                        performHttpRequest(
                            rawUrl = "https://api.spotify.com/v1/me/player/pause",
                            method = "PUT",
                            body = "{}",
                            headers = mapOf("Authorization" to "Bearer $token"),
                        )
                    }
                }
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                "spotify_paused"
            }

            key == "act_gmail_compose" -> {
                val to = params["to"].orEmpty()
                val subject = params["subject"].orEmpty()
                val body = params["body"] ?: params["text"] ?: ""
                val token = params["accessToken"] ?: params["token"]
                if (!token.isNullOrBlank() && to.isNotBlank()) {
                    val mime = "To: $to\r\nSubject: $subject\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n$body"
                    val raw = Base64.encodeToString(
                        mime.toByteArray(Charsets.UTF_8),
                        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
                    )
                    performHttpRequest(
                        rawUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send",
                        method = "POST",
                        body = JSONObject().put("raw", raw).toString(),
                        headers = mapOf("Authorization" to "Bearer $token"),
                    )
                } else {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to")).apply {
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                        setPackage("com.google.android.gm")
                    }
                    if (!startActivitySafely(intent)) {
                        intent.setPackage(null)
                        startActivitySafely(intent)
                    }
                    "gmail_compose"
                }
            }

            key == "act_gmail_open_inbox" -> {
                launchPackage("com.google.android.gm")
                "gmail_inbox"
            }

            key == "act_gcal_create_focus_block" -> {
                val title = params["title"]?.ifBlank { null } ?: "Focus Session"
                val durationMin = params["durationMinutes"]?.toLongOrNull()?.coerceIn(5L, 480L) ?: 45L
                val startMs = System.currentTimeMillis()
                val endMs = startMs + durationMin * 60_000L
                val token = params["accessToken"] ?: params["token"]
                val hasWrite = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_CALENDAR,
                ) == PackageManager.PERMISSION_GRANTED
                when {
                    !token.isNullOrBlank() -> {
                        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        val eventJson = JSONObject()
                            .put("summary", title)
                            .put("start", JSONObject().put("dateTime", fmt.format(Date(startMs))))
                            .put("end", JSONObject().put("dateTime", fmt.format(Date(endMs))))
                            .toString()
                        performHttpRequest(
                            rawUrl = "https://www.googleapis.com/calendar/v3/calendars/primary/events",
                            method = "POST",
                            body = eventJson,
                            headers = mapOf("Authorization" to "Bearer $token"),
                        )
                    }
                    hasWrite && insertCalendarEventDirectly(title, startMs, endMs) -> {
                        "calendar_inserted:$title"
                    }
                    else -> {
                        val intent = Intent(Intent.ACTION_INSERT).apply {
                            data = CalendarContract.Events.CONTENT_URI
                            putExtra(CalendarContract.Events.TITLE, title)
                            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                        }
                        startActivitySafely(intent)
                        "calendar_prompt:$title"
                    }
                }
            }

            key == "act_gdrive_open_search" -> {
                val query = params["query"].orEmpty()
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = if (query.isBlank()) {
                    "https://drive.google.com/drive/my-drive"
                } else {
                    "https://drive.google.com/drive/search?q=$encoded"
                }
                openAppOrUrl("com.google.android.apps.docs", url)
                "gdrive_search:$query"
            }

            key == "act_gdrive_upload_note" -> {
                val title = params["title"]?.ifBlank { null } ?: "Kriya Note"
                val text = params["text"] ?: params["content"] ?: title
                val token = params["accessToken"] ?: params["token"]
                if (!token.isNullOrBlank()) {
                    uploadTextToGoogleDrive(token = token, title = title, content = text)
                } else {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, title)
                        putExtra(Intent.EXTRA_TEXT, text)
                        setPackage("com.google.android.apps.docs")
                    }
                    if (!startActivitySafely(intent)) {
                        intent.setPackage(null)
                        startActivitySafely(Intent.createChooser(intent, title))
                    }
                    "gdrive_upload:$title"
                }
            }

            key == "act_slack_post_webhook" -> {
                val url = params[AstParameterKeys.URL].orEmpty()
                val text = params["text"]?.ifBlank { null } ?: "Triggered from Kriya"
                if (url.isNotBlank()) {
                    performHttpRequest(url, "POST", JSONObject().put("text", text).toString())
                } else {
                    openAppOrUrl("com.Slack", "slack://open")
                    "slack_opened"
                }
            }

            key == "act_slack_set_status" -> {
                openAppOrUrl("com.Slack", "slack://open")
                "slack_status"
            }

            key == "act_discord_webhook_embed" -> {
                val url = params[AstParameterKeys.URL].orEmpty()
                val title = params["title"]?.ifBlank { null } ?: "Kriya Event"
                val content = params["content"] ?: params["text"] ?: title
                if (url.isNotBlank()) {
                    val payload = JSONObject().apply {
                        put("content", content)
                        put("embeds", JSONArray().put(JSONObject().put("title", title).put("description", content)))
                    }.toString()
                    performHttpRequest(url, "POST", payload)
                } else {
                    launchPackage("com.discord")
                    "discord_opened"
                }
            }

            key == "act_discord_toggle_mute" -> {
                val audio = context.getSystemService(AudioManager::class.java)
                if (audio != null) {
                    audio.isMicrophoneMute = !audio.isMicrophoneMute
                    "mic_mute:${audio.isMicrophoneMute}"
                } else {
                    null
                }
            }

            key == "act_telegram_send_bot" -> {
                val token = params["botToken"] ?: params["token"] ?: ""
                val chatId = params["chatId"].orEmpty()
                val text = params["text"]?.ifBlank { null } ?: "Hello from Kriya"
                if (token.isNotBlank() && chatId.isNotBlank()) {
                    val payload = JSONObject().put("chat_id", chatId).put("text", text).toString()
                    performHttpRequest("https://api.telegram.org/bot$token/sendMessage", "POST", payload)
                } else {
                    val encoded = URLEncoder.encode(text, "UTF-8")
                    openAppOrUrl("org.telegram.messenger", "tg://msg?text=$encoded")
                    "telegram_share"
                }
            }

            key == "act_whatsapp_quick_reply" -> {
                val text = params["replyText"] ?: params["text"] ?: "Busy right now"
                val encoded = URLEncoder.encode(text, "UTF-8")
                openAppOrUrl("com.whatsapp", "https://wa.me/?text=$encoded")
                "whatsapp_reply"
            }

            key == "act_github_create_issue" -> {
                val repo = params["repository"].orEmpty()
                val title = params["title"]?.ifBlank { null } ?: "Kriya Issue"
                val body = params["body"].orEmpty()
                val token = params["token"].orEmpty()
                if (repo.contains("/") && token.isNotBlank()) {
                    val payload = JSONObject().put("title", title).put("body", body).toString()
                    performHttpRequest(
                        "https://api.github.com/repos/$repo/issues",
                        "POST",
                        payload,
                        mapOf("Authorization" to "Bearer $token"),
                    )
                } else {
                    val t = URLEncoder.encode(title, "UTF-8")
                    val b = URLEncoder.encode(body, "UTF-8")
                    openAppOrUrl("com.github.android", "https://github.com/$repo/issues/new?title=$t&body=$b")
                    "github_issue"
                }
            }

            key == "act_notion_append_block" || key == "act_notion_quick_note" -> {
                val token = params["token"].orEmpty()
                val pageOrDbId = params["pageId"]?.ifBlank { null } ?: params["databaseId"].orEmpty()
                val title = params["title"]?.ifBlank { null } ?: "Kriya Note"
                val content = params["content"] ?: params["body"] ?: title
                if (token.isNotBlank() && pageOrDbId.isNotBlank()) {
                    val isAppend = key == "act_notion_append_block" || !params["pageId"].isNullOrBlank()
                    val endpoint = if (isAppend) {
                        "https://api.notion.com/v1/blocks/$pageOrDbId/children"
                    } else {
                        "https://api.notion.com/v1/pages"
                    }
                    val payload = if (isAppend) {
                        JSONObject().put(
                            "children",
                            JSONArray().put(
                                JSONObject()
                                    .put("object", "block")
                                    .put("type", "paragraph")
                                    .put(
                                        "paragraph",
                                        JSONObject().put(
                                            "rich_text",
                                            JSONArray().put(
                                                JSONObject().put(
                                                    "text",
                                                    JSONObject().put("content", content),
                                                ),
                                            ),
                                        ),
                                    ),
                            ),
                        ).toString()
                    } else {
                        JSONObject()
                            .put("parent", JSONObject().put("database_id", pageOrDbId))
                            .put(
                                "properties",
                                JSONObject().put(
                                    "Name",
                                    JSONObject().put(
                                        "title",
                                        JSONArray().put(
                                            JSONObject().put("text", JSONObject().put("content", title)),
                                        ),
                                    ),
                                ),
                            )
                            .toString()
                    }
                    performHttpRequest(
                        rawUrl = endpoint,
                        method = if (isAppend) "PATCH" else "POST",
                        body = payload,
                        headers = mapOf(
                            "Authorization" to "Bearer $token",
                            "Notion-Version" to "2022-06-28",
                        ),
                    )
                } else {
                    launchPackage("notion.id")
                    "notion_opened"
                }
            }

            key == "act_ha_call_service" -> {
                val url = params[AstParameterKeys.URL].orEmpty()
                val domain = params["domain"] ?: "light"
                val service = params["service"] ?: "toggle"
                if (url.isNotBlank()) {
                    val endpoint = if (url.contains("/api/services")) url else "${url.trimEnd('/')}/api/services/$domain/$service"
                    val headers = params["token"]?.takeIf { it.isNotBlank() }?.let {
                        mapOf("Authorization" to "Bearer $it")
                    }.orEmpty()
                    performHttpRequest(endpoint, "POST", "{}", headers)
                } else {
                    launchPackage("io.homeassistant.companion.android")
                    "ha_opened"
                }
            }

            else -> {
                // Fallback for any package-based outer plugin action
                val pkg = params[AstParameterKeys.PACKAGE_NAME].orEmpty()
                if (pkg.isNotBlank()) {
                    launchPackage(pkg)
                    "launched:$pkg"
                } else {
                    null
                }
            }
        }
    }

    private fun readVolumePercent(audio: AudioManager?, stream: Int): String {
        if (audio == null) return "50"
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val cur = audio.getStreamVolume(stream)
        return ((cur * 100) / max).toString()
    }

    private fun writeVolumePercent(audio: AudioManager?, stream: Int, rawValue: String): Boolean {
        if (audio == null) return false
        val pct = rawValue.toIntOrNull()?.coerceIn(0, 100) ?: 50
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val target = ((pct * max) / 100f).toInt().coerceIn(0, max)
        return runCatching {
            audio.setStreamVolume(stream, target, 0)
        }.isSuccess
    }

    private fun showNotification(title: String, message: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ACTION_CHANNEL_ID,
                "Flow Action Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, ACTION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        runCatching {
            nm.notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), notification)
        }
    }

    private fun triggerVibration(durationMs: Long) {
        val clamped = durationMs.coerceIn(40L, 2000L)
        val effect = VibrationEffect.createOneShot(clamped, VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(VibratorManager::class.java)
            runCatching { vm?.defaultVibrator?.vibrate(effect) }
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Vibrator::class.java)
            runCatching { v?.vibrate(effect) }
        }
    }

    private fun setTorch(enabled: Boolean) {
        val cam = context.getSystemService(CameraManager::class.java) ?: return
        val backId = cam.cameraIdList.firstOrNull { id ->
            cam.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return
        runCatching { cam.setTorchMode(backId, enabled) }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun insertCalendarEventDirectly(title: String, startMs: Long, endMs: Long): Boolean {
        return runCatching {
            val calId = context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 1L
            } ?: 1L

            val values = ContentValues().apply {
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, endMs)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null
        }.getOrDefault(false)
    }

    private suspend fun performHttpRequest(
        rawUrl: String,
        method: String,
        body: String?,
        headers: Map<String, String> = emptyMap(),
    ): String = withContext(Dispatchers.IO) {
        val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method.uppercase()
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (!body.isNullOrBlank() && method.uppercase() in setOf("POST", "PUT", "PATCH")) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("HTTP $code: ${responseBody.take(200)}")
        }
        responseBody
    }

    private fun openAppOrUrl(packageName: String, uri: String) {
        val targeted = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage(packageName)
        }
        if (!startActivitySafely(targeted)) {
            val generic = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            if (!startActivitySafely(generic)) {
                launchPackage(packageName)
            }
        }
    }

    private fun launchPackage(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        startActivitySafely(intent)
    }

    private fun startActivitySafely(intent: Intent): Boolean = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private fun sendSmsOrFallback(recipient: String, message: String): String {
        val hasSendSms = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasSendSms) {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            if (smsManager != null) {
                val parts = smsManager.divideMessage(message)
                if (parts.size > 1) {
                    smsManager.sendMultipartTextMessage(recipient, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(recipient, null, message, null, null)
                }
                return "sms_sent:$recipient"
            }
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(recipient)}")).apply {
            putExtra("sms_body", message)
        }
        startActivitySafely(intent)
        return "sms_compose:$recipient"
    }

    private fun resolveLocalFile(rawPath: String): File {
        val trimmed = rawPath.trim()
        val file = File(trimmed)
        return if (file.isAbsolute) file else File(context.filesDir, trimmed)
    }

    private fun computeSha256(target: File): String {
        if (!target.exists()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        if (target.isFile) {
            target.inputStream().use { input ->
                val buf = ByteArray(8192)
                var read = input.read(buf)
                while (read != -1) {
                    digest.update(buf, 0, read)
                    read = input.read(buf)
                }
            }
        } else {
            target.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.absolutePath }
                .forEach { file ->
                    digest.update(file.name.toByteArray(Charsets.UTF_8))
                    digest.update(file.length().toString().toByteArray(Charsets.UTF_8))
                }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun uploadTextToGoogleDrive(
        token: String,
        title: String,
        content: String,
    ): String = withContext(Dispatchers.IO) {
        val boundary = "kriya_drive_boundary_${System.currentTimeMillis()}"
        val metadataJson = JSONObject()
            .put("name", title)
            .put("mimeType", "text/plain")
            .toString()
        val multipartBody = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadataJson).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
            append(content).append("\r\n")
            append("--").append(boundary).append("--")
        }
        val conn = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            outputStream.use { it.write(multipartBody.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("Drive HTTP $code: ${responseBody.take(200)}")
        }
        responseBody
    }

    private fun extractJsonPath(rawJson: String, rawPath: String): String {
        val cleanPath = rawPath.trim().removePrefix("$").removePrefix(".")
        var current: Any? = runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
        }.getOrNull() ?: return ""
        if (cleanPath.isEmpty()) return current.toString()

        val tokens = cleanPath.replace("[", ".").replace("]", "").split('.').filter { it.isNotEmpty() }
        for (token in tokens) {
            current = when (current) {
                is JSONObject -> if (current.has(token)) current.opt(token) else null
                is JSONArray -> token.toIntOrNull()?.let { idx -> current.opt(idx) }
                else -> null
            } ?: return ""
        }
        return current.toString()
    }

    private fun connectorIdForBlockKey(key: String): String? = when {
        key.contains("_slack_") -> "conn_slack"
        key.contains("_discord_") -> "conn_discord"
        key.contains("_telegram_") -> "conn_telegram"
        key.contains("_github_") -> "conn_github"
        key.contains("_notion_") -> "conn_notion"
        key.contains("_ha_") -> "conn_home_assistant"
        key.contains("_gmail_") -> "conn_gmail"
        key.contains("_gdrive_") -> "conn_gdrive"
        key.contains("_gcal_") -> "conn_gcal"
        key.contains("_instagram_") -> "conn_instagram"
        key.contains("_spotify_") -> "conn_spotify"
        key.contains("_whatsapp_") -> "conn_whatsapp"
        else -> null
    }

    private companion object {
        const val ACTION_CHANNEL_ID = "kriya_action_alerts"
    }
}
