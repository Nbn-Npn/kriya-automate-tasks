package com.automatetasks.app.core.registry

import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PrivilegeLevel
import java.util.Locale

data class ParameterDoc(
    val key: String,
    val meaning: String,
    val example: String,
)

data class BlockOutputVariableDoc(
    val key: String,
    val label: String,
    val typeHint: String,
)

data class BlockHelpGuide(
    val title: String,
    val summary: String,
    val parameterDocs: List<ParameterDoc>,
    val setupSteps: List<String>,
    val privilegeNote: String,
)

object BlockHelpCatalog {

    fun guideFor(
        blockKey: String,
        currentParams: Map<String, String> = emptyMap(),
        customBlockDef: BlockDefinition? = null,
    ): BlockHelpGuide {
        val block = customBlockDef ?: BlockRegistry.getByKey(blockKey)
        val title = block?.titleEn ?: humanizeBlockKey(blockKey)
        val summary = buildSummary(blockKey, block)
        val recommendedKeys = recommendedParameterKeys(blockKey, block)

        val orderedKeys = LinkedHashSet<String>().apply {
            addAll(recommendedKeys)
            block?.defaultParameters?.keys?.let(::addAll)
            addAll(currentParams.keys.filter { it.isNotBlank() })
        }

        val parameterDocs = orderedKeys.map { key ->
            describeParameter(key, blockKey, block)
        }

        val setupSteps = buildSetupSteps(blockKey, block, parameterDocs)
        val privilegeNote = describePrivilege(block)

        return BlockHelpGuide(
            title = title,
            summary = summary,
            parameterDocs = parameterDocs,
            setupSteps = setupSteps,
            privilegeNote = privilegeNote,
        )
    }

    private fun buildSummary(blockKey: String, block: BlockDefinition?): String {
        val exact = EXACT_SUMMARIES[blockKey]
        if (exact != null) return exact

        if (block == null) {
            return when {
                blockKey.startsWith("plg_legacy_") || blockKey.startsWith("conn_") || blockKey.contains(":") ->
                    "Connects this automation rule to an external app or plugin component ($blockKey) so you can trigger or control it directly."
                blockKey.startsWith("trg_") ->
                    "Listens in the background for this event and starts your rule automatically whenever it occurs."
                blockKey.startsWith("cnd_") ->
                    "Checks this condition right after the rule triggers. Your actions only run if this check passes."
                else ->
                    "Performs this step inside your workflow graph and passes control along any outgoing wires."
            }
        }

        val roleIntro = when {
            block.isTrigger || block.defaultKind == NodeKind.TRIGGER ->
                "Trigger — ${block.descriptionEn}. Whenever this event happens, the rule wakes up and evaluates your conditions."
            block.isCondition || block.defaultKind == NodeKind.CONDITION ->
                "Condition — ${block.descriptionEn}. Acts as a gate so the next steps only run when this check matches."
            block.defaultKind == NodeKind.AI_STEP ->
                "AI Step — ${block.descriptionEn}. Sends your prompt and any {{variable}} values to your configured AI backend."
            block.defaultKind == NodeKind.PLUGIN ->
                "App Connector / Plugin — ${block.descriptionEn}. Bridges your rule to an external app, service, or Tasker/Locale plugin."
            block.defaultKind == NodeKind.FORK ->
                "Parallel Fork — ${block.descriptionEn}. Runs multiple connected branches at the same time."
            block.defaultKind == NodeKind.JOIN ->
                "Parallel Join — ${block.descriptionEn}. Pauses until every incoming branch finishes."
            block.defaultKind == NodeKind.LOOP ->
                "Loop — ${block.descriptionEn}. Repeats the connected steps until the iteration count or condition finishes."
            else ->
                "Action — ${block.descriptionEn}."
        }

        val restoreSuffix = if (block.supportsRestore) {
            " Supports automatic state restore, so the previous system value is restored when the rule deactivates."
        } else {
            ""
        }
        return "$roleIntro$restoreSuffix"
    }

    private fun recommendedParameterKeys(blockKey: String, block: BlockDefinition?): List<String> {
        EXACT_PARAMETER_KEYS[blockKey]?.let { return it }

        val keys = LinkedHashSet<String>()
        block?.defaultParameters?.keys?.let(keys::addAll)

        when {
            blockKey.startsWith("trg_time_window") || blockKey.startsWith("cnd_time_window") -> {
                keys.add("startHour")
                keys.add("endHour")
            }
            blockKey == "trg_time_exact" -> {
                keys.add("hour")
                keys.add("minute")
            }
            blockKey.contains("wifi_ssid") || blockKey.contains("wifi_connected") -> {
                keys.add("ssid")
            }
            blockKey.contains("bt_") || blockKey.contains("bluetooth") -> {
                keys.add("deviceName")
            }
            blockKey.contains("battery") || blockKey.contains("uptime") || blockKey.contains("lux") || blockKey.contains("speed") -> {
                keys.add("threshold")
            }
            blockKey.contains("geofence") -> {
                keys.add("latitude")
                keys.add("longitude")
                keys.add("radiusMeters")
            }
            blockKey.contains("app_") || blockKey.contains("package") || blockKey.contains("foreground") -> {
                keys.add(AstParameterKeys.PACKAGE_NAME)
            }
            blockKey.contains("notif") -> {
                keys.add(AstParameterKeys.PACKAGE_NAME)
                keys.add("title")
                keys.add("message")
                keys.add("channel")
            }
            blockKey.contains("sms") -> {
                keys.add("sender")
                keys.add("message")
            }
            blockKey.contains("http") || blockKey.contains("webhook") || blockKey.contains("ws_") || blockKey.contains("graphql") -> {
                keys.add(AstParameterKeys.URL)
                keys.add("method")
                keys.add("body")
            }
            blockKey.contains("shell") || blockKey.contains("adb") -> {
                keys.add("command")
                keys.add(AstParameterKeys.TARGET_VARIABLE)
            }
            blockKey.contains("file_") || blockKey.contains("dir_") || blockKey.contains("csv_") -> {
                keys.add("path")
            }
            blockKey.startsWith("act_ui_") -> {
                keys.add("text")
                keys.add("viewId")
            }
            blockKey.startsWith("act_ai_") -> {
                keys.add(AstParameterKeys.PROMPT)
                keys.add(AstParameterKeys.TARGET_VARIABLE)
            }
            blockKey.startsWith("plg_legacy_") -> {
                keys.add(AstParameterKeys.PACKAGE_NAME)
                keys.add("activityClassName")
            }
        }

        if (block?.category == BlockCategory.SYSTEM_SETTINGS && keys.isEmpty() && block.isAction) {
            keys.add(AstParameterKeys.SETTING_KEY)
            keys.add(AstParameterKeys.SETTING_VALUE)
        }

        // Ensure every block category gets distinct, LlamaLab Automate-style parameters
        if (keys.isEmpty() && block != null) {
            when (block.category) {
                BlockCategory.CONNECTIVITY -> {
                    if (block.isAction) {
                        keys.add("state")
                    } else {
                        keys.add("proceed")
                        keys.add("targetName")
                    }
                }
                BlockCategory.TIME_CALENDAR -> {
                    if (block.isAction) {
                        keys.add("title")
                        keys.add("durationMin")
                    } else {
                        keys.add("proceed")
                        keys.add("startHour")
                        keys.add("endHour")
                    }
                }
                BlockCategory.LOCATION_PROXIMITY -> {
                    keys.add("provider")
                    if (block.isAction) {
                        keys.add("maxFixAgeSec")
                    } else {
                        keys.add("proceed")
                        keys.add("radiusMeters")
                    }
                }
                BlockCategory.DEVICE_SENSORS -> {
                    if (!block.isAction) keys.add("proceed")
                    keys.add("operator")
                    keys.add("threshold")
                }
                BlockCategory.SYSTEM_SETTINGS -> {
                    if (block.isAction) {
                        keys.add(AstParameterKeys.SETTING_KEY)
                        keys.add(AstParameterKeys.SETTING_VALUE)
                    } else {
                        keys.add("proceed")
                        keys.add(AstParameterKeys.SETTING_KEY)
                        keys.add("expectedValue")
                    }
                }
                BlockCategory.APPS_UI -> {
                    keys.add(AstParameterKeys.PACKAGE_NAME)
                    if (block.isAction) keys.add("activityClass") else keys.add("proceed")
                }
                BlockCategory.CALLS_MESSAGING -> {
                    if (!block.isAction) keys.add("proceed")
                    keys.add("phoneNumber")
                    keys.add("message")
                }
                BlockCategory.NOTIFICATIONS_DIALOGS -> {
                    if (block.isAction) {
                        keys.add("title")
                        keys.add("message")
                        keys.add("channel")
                        keys.add("priority")
                    } else {
                        keys.add("proceed")
                        keys.add(AstParameterKeys.PACKAGE_NAME)
                        keys.add("titleFilter")
                    }
                }
                BlockCategory.FILES_CLOUD -> {
                    keys.add("path")
                    if (block.isAction) {
                        keys.add("content")
                        keys.add("append")
                    } else {
                        keys.add("proceed")
                    }
                }
                BlockCategory.MEDIA_CAMERA -> {
                    if (block.isAction) {
                        keys.add("stream")
                        keys.add("level")
                    } else {
                        keys.add("proceed")
                        keys.add(AstParameterKeys.PACKAGE_NAME)
                    }
                }
                BlockCategory.WEB_JSON_SHELL -> {
                    keys.add(AstParameterKeys.URL)
                    keys.add("method")
                    keys.add(AstParameterKeys.TARGET_VARIABLE)
                }
                BlockCategory.AI_STEPS -> {
                    keys.add(AstParameterKeys.PROMPT)
                    keys.add(AstParameterKeys.TARGET_VARIABLE)
                }
                BlockCategory.FLOW_CONTROL -> {
                    keys.add(AstParameterKeys.BRANCH_EXPRESSION)
                }
                BlockCategory.PLUGINS -> {
                    keys.add(AstParameterKeys.PACKAGE_NAME)
                    keys.add("actionKey")
                    keys.add("payload")
                }
                BlockCategory.WEBHOOKS_MANUAL -> {
                    keys.add(AstParameterKeys.URL)
                    keys.add("method")
                }
            }
        }
        return keys.toList()
    }

    private fun describeParameter(
        key: String,
        blockKey: String,
        block: BlockDefinition?,
    ): ParameterDoc {
        KNOWN_PARAMETERS[key]?.let { return it }

        return when {
            key.equals("channel", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "Notification channel ID or category used to group alerts.",
                example = "automation_alerts",
            )
            key.equals("message", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "Text content to display, speak, or send. Supports {{variable}} pills.",
                example = "Battery is at {{sys.battery}}% on {{sys.wifi_ssid}}",
            )
            key.equals("ssid", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "Exact Wi-Fi network name (SSID) to match. Leave blank for any Wi-Fi.",
                example = "Home_5G",
            )
            key.equals("threshold", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "Numeric limit used to trigger or evaluate this comparison.",
                example = "20",
            )
            key.equals("startHour", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "24-hour start hour (0–23) when the active window begins.",
                example = "22",
            )
            key.equals("endHour", ignoreCase = true) -> ParameterDoc(
                key = key,
                meaning = "24-hour end hour (0–23) when the active window ends.",
                example = "7",
            )
            else -> {
                val defaultHint = block?.defaultParameters?.get(key)?.takeIf { it.isNotBlank() }
                ParameterDoc(
                    key = key,
                    meaning = "Argument '$key' passed to ${block?.titleEn ?: humanizeBlockKey(blockKey)}. Supports {{variable}} tokens.",
                    example = defaultHint ?: "value",
                )
            }
        }
    }

    private fun buildSetupSteps(
        blockKey: String,
        block: BlockDefinition?,
        parameterDocs: List<ParameterDoc>,
    ): List<String> {
        EXACT_SETUP_STEPS[blockKey]?.let { return it }

        val steps = ArrayList<String>(4)
        val firstParam = parameterDocs.firstOrNull()
        if (firstParam != null) {
            steps.add("Fill in '${firstParam.key}' (for example: ${firstParam.example}). Tap any Variable Pill below to insert live values like {{sys.battery}}.")
        } else {
            steps.add("Review the block parameters below or tap '+ Add Argument' if you need to pass custom key/value options.")
        }

        when {
            block?.isTrigger == true || block?.defaultKind == NodeKind.TRIGGER -> {
                steps.add("Add optional 'Only If' conditions if this trigger should only fire during specific hours, battery levels, or Wi-Fi networks.")
                steps.add("Connect or add at least one Action block so something happens when the trigger fires.")
            }
            block?.isCondition == true || block?.defaultKind == NodeKind.CONDITION -> {
                steps.add("Choose the logic operator (AND, OR, XOR, NOT) or toggle Negate to invert the check.")
                steps.add("In Flowchart mode, wire the condition to the actions that should run when it passes.")
            }
            block?.defaultKind == NodeKind.LOOP -> {
                steps.add("Set how many times the loop repeats, then drag a wire from this block's right port to the first step inside the loop.")
                steps.add("Use the 'Test' button to verify one pass behaves as expected.")
            }
            block?.defaultKind == NodeKind.FORK || block?.defaultKind == NodeKind.JOIN -> {
                steps.add("Drag wires from this node's right port to each parallel branch, and optionally merge them into a Join Sync node.")
                steps.add("Use 'Save' when finished, then run 'Test Rule' to watch each branch highlight live.")
            }
            else -> {
                if (block?.supportsRestore == true) {
                    steps.add("Enable 'Restore on deactivate' if you want Automate Tasks to automatically revert this setting when the rule stops matching.")
                } else {
                    steps.add("Drag from this block's right port to connect the next step in your workflow, or toggle 'Continue on error' for resilient flows.")
                }
                steps.add("Tap 'Test' to run this step immediately by itself and confirm it works before saving.")
            }
        }

        val priv = block?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX
        when (priv) {
            PrivilegeLevel.ACCESSIBILITY_SERVICE ->
                steps.add("Make sure Opt-In Accessibility is enabled in System Health (for sideloaded builds on Android 13+, allow Restricted Settings in App Info first).")
            PrivilegeLevel.SHIZUKU_ADB_SHELL ->
                steps.add("Start Shizuku and grant Automate Tasks permission in the Shizuku app before running this block.")
            PrivilegeLevel.WRITE_SECURE_SETTINGS ->
                steps.add("Grant WRITE_SECURE_SETTINGS once via ADB (see the Health tab for the copyable command).")
            PrivilegeLevel.SUPERUSER_ROOT ->
                steps.add("Ensure your device has superuser (su) access and grant permission when prompted.")
            PrivilegeLevel.STANDARD_SANDBOX ->
                steps.add("Tap 'Save' to apply your changes to the rule.")
        }

        return steps.take(4)
    }

    private fun describePrivilege(block: BlockDefinition?): String {
        val priv = block?.requiredPrivilege ?: PrivilegeLevel.STANDARD_SANDBOX
        return when (priv) {
            PrivilegeLevel.STANDARD_SANDBOX ->
                "Stock Android — Works out of the box with standard Android permissions (no Shizuku, Accessibility, or Root needed)."
            PrivilegeLevel.ACCESSIBILITY_SERVICE ->
                "Opt-In Accessibility — Requires enabling Automate Tasks' optional Accessibility Service in Android Settings (never used for AI scraping)."
            PrivilegeLevel.WRITE_SECURE_SETTINGS ->
                "Secure Settings — Works on Stock Android after a one-time ADB grant of WRITE_SECURE_SETTINGS (see Health tab)."
            PrivilegeLevel.SHIZUKU_ADB_SHELL ->
                "Shizuku ADB Shell — Requires the Shizuku service running on your device (no root needed)."
            PrivilegeLevel.SUPERUSER_ROOT ->
                "Superuser (Root) — Requires a rooted device with su access."
        }
    }

    private fun humanizeBlockKey(key: String): String =
        key.substringAfter(':')
            .substringBefore('/')
            .removePrefix("trg_")
            .removePrefix("cnd_")
            .removePrefix("act_")
            .removePrefix("flw_")
            .removePrefix("plg_")
            .split('_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
            }
            .ifBlank { key }

    private val KNOWN_PARAMETERS: Map<String, ParameterDoc> = mapOf(
        AstParameterKeys.PACKAGE_NAME to ParameterDoc(
            key = AstParameterKeys.PACKAGE_NAME,
            meaning = "Android application package ID (cross-language safe, never use localized display names).",
            example = "com.spotify.music",
        ),
        AstParameterKeys.SETTING_KEY to ParameterDoc(
            key = AstParameterKeys.SETTING_KEY,
            meaning = "Canonical Android setting identifier modified and tracked for state restore.",
            example = "volume_music",
        ),
        AstParameterKeys.SETTING_VALUE to ParameterDoc(
            key = AstParameterKeys.SETTING_VALUE,
            meaning = "Target value to apply to the setting (number, boolean, or mode string).",
            example = "70",
        ),
        AstParameterKeys.BRANCH_EXPRESSION to ParameterDoc(
            key = AstParameterKeys.BRANCH_EXPRESSION,
            meaning = "Boolean expression evaluated to choose the true or false branch. Supports {{variables}}.",
            example = "{{sys.battery}} < 25",
        ),
        AstParameterKeys.ITERATIONS to ParameterDoc(
            key = AstParameterKeys.ITERATIONS,
            meaning = "Total number of times the loop body should execute.",
            example = "3",
        ),
        AstParameterKeys.TARGET_VARIABLE to ParameterDoc(
            key = AstParameterKeys.TARGET_VARIABLE,
            meaning = "Variable name where this block stores its output so later blocks can read {{name}}.",
            example = "result",
        ),
        AstParameterKeys.URL to ParameterDoc(
            key = AstParameterKeys.URL,
            meaning = "Target HTTP/HTTPS endpoint or webhook path.",
            example = "https://api.example.com/notify",
        ),
        AstParameterKeys.PROMPT to ParameterDoc(
            key = AstParameterKeys.PROMPT,
            meaning = "Instruction sent to the AI model. Include {{variable}} tokens to pass live context.",
            example = "Summarize in 2 short bullets: {{evt.payload}}",
        ),
        "startHour" to ParameterDoc(
            key = "startHour",
            meaning = "24-hour clock hour (0–23) when the time window starts.",
            example = "22",
        ),
        "endHour" to ParameterDoc(
            key = "endHour",
            meaning = "24-hour clock hour (0–23) when the time window ends.",
            example = "7",
        ),
        "hour" to ParameterDoc(
            key = "hour",
            meaning = "24-hour clock hour (0–23) for exact schedule triggering.",
            example = "8",
        ),
        "minute" to ParameterDoc(
            key = "minute",
            meaning = "Minute of the hour (0–59) for exact schedule triggering.",
            example = "30",
        ),
        "channel" to ParameterDoc(
            key = "channel",
            meaning = "Notification channel ID used by Android to group and prioritize alerts.",
            example = "automation_alerts",
        ),
        "message" to ParameterDoc(
            key = "message",
            meaning = "Body text to display, speak aloud, or send. Supports {{variable}} interpolation.",
            example = "Connected to {{sys.wifi_ssid}} ({{sys.battery}}%)",
        ),
        "title" to ParameterDoc(
            key = "title",
            meaning = "Heading or notification title shown to the user.",
            example = "Night Mode Active",
        ),
        "ssid" to ParameterDoc(
            key = "ssid",
            meaning = "Exact Wi-Fi network name (SSID). Leave blank to match any Wi-Fi network.",
            example = "Home_5G",
        ),
        "threshold" to ParameterDoc(
            key = "threshold",
            meaning = "Numeric threshold value (for example battery percentage, lux, or count).",
            example = "20",
        ),
        "sender" to ParameterDoc(
            key = "sender",
            meaning = "Phone number or contact filter to match incoming messages.",
            example = "+15551234567",
        ),
        "phoneNumber" to ParameterDoc(
            key = "phoneNumber",
            meaning = "Recipient phone number in local or international format.",
            example = "+15551234567",
        ),
        "deviceName" to ParameterDoc(
            key = "deviceName",
            meaning = "Bluetooth device name or MAC address to match.",
            example = "Pixel Buds Pro",
        ),
        "delayMs" to ParameterDoc(
            key = "delayMs",
            meaning = "How long to pause execution in milliseconds (1000 = 1 second).",
            example = "3000",
        ),
        "method" to ParameterDoc(
            key = "method",
            meaning = "HTTP request verb such as GET, POST, PUT, or DELETE.",
            example = "POST",
        ),
        "headers" to ParameterDoc(
            key = "headers",
            meaning = "JSON object or semicolon-separated HTTP headers.",
            example = "{\"Authorization\":\"Bearer {{api_token}}\"}",
        ),
        "body" to ParameterDoc(
            key = "body",
            meaning = "Request payload sent with POST or PUT requests.",
            example = "{\"battery\": {{sys.battery}}}",
        ),
        "command" to ParameterDoc(
            key = "command",
            meaning = "Shell command line executed in the target shell environment.",
            example = "dumpsys battery | grep level",
        ),
        "path" to ParameterDoc(
            key = "path",
            meaning = "File or folder path on device storage.",
            example = "/sdcard/Download/automation.log",
        ),
        "content" to ParameterDoc(
            key = "content",
            meaning = "Text content written or appended to the file.",
            example = "{{sys.locale}} - {{evt.payload}}",
        ),
        "text" to ParameterDoc(
            key = "text",
            meaning = "Visible button/label text to match or type into an input field.",
            example = "Allow",
        ),
        "viewId" to ParameterDoc(
            key = "viewId",
            meaning = "Android Accessibility resource-id of the target UI element.",
            example = "com.android.settings:id/switch_widget",
        ),
        "activityClassName" to ParameterDoc(
            key = "activityClassName",
            meaning = "Fully qualified Android Activity class inside the target app or plugin.",
            example = "com.example.plugin.EditActivity",
        ),
        "latitude" to ParameterDoc(
            key = "latitude",
            meaning = "Decimal GPS latitude of the geofence center.",
            example = "37.4220",
        ),
        "longitude" to ParameterDoc(
            key = "longitude",
            meaning = "Decimal GPS longitude of the geofence center.",
            example = "-122.0841",
        ),
        "radiusMeters" to ParameterDoc(
            key = "radiusMeters",
            meaning = "Geofence radius in meters around the center coordinates.",
            example = "150",
        ),
        "secret" to ParameterDoc(
            key = "secret",
            meaning = "Shared secret token used to verify inbound requests.",
            example = "my_webhook_secret",
        ),
        "action" to ParameterDoc(
            key = "action",
            meaning = "Android Intent action string to broadcast or launch.",
            example = "android.intent.action.VIEW",
        ),
        "language" to ParameterDoc(
            key = "language",
            meaning = "BCP-47 language tag for speech or translation.",
            example = "en-US",
        ),
    )

    private val EXACT_SUMMARIES: Map<String, String> = mapOf(
        "trg_time_exact" to "Fires at the exact wall-clock hour and minute you choose, using Android's exact scheduling so rules start on time.",
        "trg_time_window" to "Fires when the current clock crosses into your configured startHour–endHour window.",
        "trg_wifi_connected" to "Fires the moment your device connects to Wi-Fi (or a specific Wi-Fi SSID if you fill in 'ssid').",
        "trg_app_launched" to "Fires when a chosen app package enters the foreground, making it easy to adjust volume, brightness, or rotation per app.",
        "trg_notification_posted" to "Fires when an app posts a notification. You can filter by packageName and read its payload via {{evt.payload}}.",
        "trg_webhook_inbound" to "Fires when an HTTP request arrives at the local webhook server (127.0.0.1:8765), putting the JSON body in {{evt.payload}}.",
        "cnd_time_window" to "Passes only while the current time sits between startHour and endHour (supports overnight windows like 22 to 7).",
        "cnd_battery_above" to "Passes only while the battery percentage is above your threshold.",
        "cnd_wifi_connected" to "Passes while connected to any Wi-Fi network, or only the specific SSID you enter.",
        "act_volume_media" to "Changes the media audio stream volume (0–100%) and optionally restores the prior volume when the rule deactivates.",
        "act_dnd_mode" to "Switches Android Do Not Disturb mode (off, priority, alarms, or total) with automatic restore support.",
        "act_launch_app" to "Opens any installed app by its Android packageName.",
        "act_notification_show" to "Posts a local notification with your custom title, message, and channel — ideal for status alerts or testing rules.",
        "act_http_request" to "Sends an HTTP/HTTPS request to a URL and saves the response so downstream steps can parse or display it.",
        "act_ai_summarize" to "Sends text or {{evt.payload}} to your selected AI model with your prompt and returns a concise summary.",
        "flw_if_condition" to "Evaluates a boolean expression and routes execution along either the 'true' or 'false' wire.",
        "flw_fork_parallel" to "Splits execution into multiple branches that run simultaneously.",
        "flw_join_sync" to "Waits until every incoming parallel branch finishes before continuing.",
        "flw_loop_repeat" to "Repeats connected downstream blocks for the configured number of iterations.",
        "flw_wait_delay" to "Pauses the current execution branch for delayMs milliseconds without blocking other rules.",
    )

    private val EXACT_PARAMETER_KEYS: Map<String, List<String>> = mapOf(
        "trg_time_exact" to listOf("hour", "minute"),
        "trg_time_window" to listOf("startHour", "endHour"),
        "cnd_time_window" to listOf("startHour", "endHour"),
        "trg_wifi_connected" to listOf("ssid"),
        "cnd_wifi_connected" to listOf("ssid"),
        "cnd_wifi_ssid_exact" to listOf("ssid"),
        "trg_battery_level" to listOf("threshold"),
        "cnd_battery_above" to listOf("threshold"),
        "cnd_battery_below" to listOf("threshold"),
        "trg_app_launched" to listOf(AstParameterKeys.PACKAGE_NAME),
        "trg_notification_posted" to listOf(AstParameterKeys.PACKAGE_NAME, "title", "message"),
        "trg_sms_received" to listOf("sender", "message"),
        "trg_webhook_inbound" to listOf(AstParameterKeys.URL, "secret"),
        "act_notification_show" to listOf("title", "message", "channel"),
        "act_toast_flash" to listOf("message"),
        "act_http_request" to listOf(AstParameterKeys.URL, "method", "headers", "body", AstParameterKeys.TARGET_VARIABLE),
        "act_tts_say" to listOf("message", "language"),
        "act_shell_command" to listOf("command", AstParameterKeys.TARGET_VARIABLE),
        "act_file_write" to listOf("path", "content"),
        "flw_wait_delay" to listOf("delayMs"),
        "flw_if_condition" to listOf(AstParameterKeys.BRANCH_EXPRESSION),
        "flw_loop_repeat" to listOf(AstParameterKeys.ITERATIONS),
        "act_ai_summarize" to listOf(AstParameterKeys.PROMPT, AstParameterKeys.TARGET_VARIABLE),
        "act_ai_extract_json" to listOf(AstParameterKeys.PROMPT, AstParameterKeys.TARGET_VARIABLE),
        "act_ai_classify" to listOf(AstParameterKeys.PROMPT, AstParameterKeys.TARGET_VARIABLE),
    )

    private val EXACT_SETUP_STEPS: Map<String, List<String>> = mapOf(
        "trg_time_window" to listOf(
            "Enter 'startHour' (e.g. 22 for 10 PM) and 'endHour' (e.g. 7 for 7 AM) using 24-hour time.",
            "Add any extra 'Only If' checks (such as charging or Wi-Fi connected) if needed.",
            "Add your actions (like Do Not Disturb or Brightness) and enable 'Restore on deactivate' on them.",
            "Tap 'Save' to activate the schedule.",
        ),
        "act_notification_show" to listOf(
            "Set 'title' and 'message' — tap any Variable Pill below to insert live info like {{sys.battery}}.",
            "Set 'channel' (e.g. automation_alerts) to group notifications cleanly in Android settings.",
            "Tap 'Test' to preview the notification on your device right away.",
            "Tap 'Save' when the alert looks right.",
        ),
        "flw_if_condition" to listOf(
            "Write a condition in 'expression' (e.g. {{sys.battery}} < 25) using Variable Pills for dynamic values.",
            "Drag wires from the right port to the blocks that should run when true or false.",
            "Use 'Test' to verify the node evaluates without syntax errors.",
            "Tap 'Save' to update your flowchart.",
        ),
    )

    fun defaultParametersFor(blockKey: String, block: BlockDefinition?): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val keys = recommendedParameterKeys(blockKey, block)
        for (key in keys) {
            val existingDefault = block?.defaultParameters?.get(key)?.takeIf { it.isNotBlank() }
            result[key] = existingDefault ?: defaultExampleValue(key, blockKey, block)
        }
        block?.defaultParameters?.forEach { (k, v) ->
            if (!result.containsKey(k)) {
                result[k] = v
            }
        }
        return result
    }

    fun parameterOptionsFor(paramKey: String, blockKey: String): List<String> = when {
        paramKey.equals("proceed", ignoreCase = true) -> listOf("When changed", "Immediately")
        paramKey.equals("method", ignoreCase = true) -> listOf("GET", "POST", "PUT", "DELETE", "PATCH")
        paramKey.equals("state", ignoreCase = true) || paramKey.equals("enabled", ignoreCase = true) ->
            listOf("on", "off", "toggle")
        paramKey.equals("provider", ignoreCase = true) -> listOf("balanced", "gps", "network", "passive")
        paramKey.equals("priority", ignoreCase = true) -> listOf("default", "high", "low", "min")
        paramKey.equals("operator", ignoreCase = true) -> listOf(">=", "<=", "==", "!=")
        paramKey.equals("stream", ignoreCase = true) -> listOf("music", "ring", "notification", "alarm", "call")
        paramKey.equals("append", ignoreCase = true) || paramKey.equals("ongoing", ignoreCase = true) ->
            listOf("false", "true")
        paramKey.equals("duration", ignoreCase = true) && blockKey.contains("toast") -> listOf("short", "long")
        paramKey.equals(AstParameterKeys.SETTING_VALUE, ignoreCase = true) && blockKey.contains("dnd") ->
            listOf("priority", "alarms", "none", "all")
        paramKey.equals(AstParameterKeys.SETTING_VALUE, ignoreCase = true) &&
            (blockKey.contains("toggle") || blockKey.contains("wifi") || blockKey.contains("bt")) ->
            listOf("true", "false", "toggle")
        else -> emptyList()
    }

    fun outputVariablesFor(blockKey: String, block: BlockDefinition?): List<BlockOutputVariableDoc> {
        return when {
            blockKey.contains("http") || blockKey.contains("webhook") || blockKey.contains("ws_") || blockKey.contains("graphql") -> listOf(
                BlockOutputVariableDoc("responseStatus", "HTTP Status Code", "Int"),
                BlockOutputVariableDoc("responseHeaders", "Response Headers", "Dict"),
                BlockOutputVariableDoc("responseBody", "Response Body", "Text"),
            )
            blockKey.contains("gps") || blockKey.contains("location") || blockKey.contains("geofence") -> listOf(
                BlockOutputVariableDoc("latitude", "Latitude", "Double"),
                BlockOutputVariableDoc("longitude", "Longitude", "Double"),
                BlockOutputVariableDoc("altitude", "Altitude (m)", "Double"),
                BlockOutputVariableDoc("accuracy", "Accuracy (m)", "Float"),
                BlockOutputVariableDoc("speed", "Speed (m/s)", "Float"),
            )
            blockKey.contains("notif") -> listOf(
                BlockOutputVariableDoc("notifPackage", "App Package", "Text"),
                BlockOutputVariableDoc("notifTitle", "Notification Title", "Text"),
                BlockOutputVariableDoc("notifText", "Notification Body", "Text"),
                BlockOutputVariableDoc("notifKey", "Notification Key", "Text"),
            )
            blockKey.contains("sms") || blockKey.contains("call") -> listOf(
                BlockOutputVariableDoc("smsSender", "Phone Number", "Text"),
                BlockOutputVariableDoc("smsBody", "Message Text", "Text"),
                BlockOutputVariableDoc("smsTimestamp", "Timestamp (ms)", "Long"),
            )
            blockKey.contains("wifi") -> listOf(
                BlockOutputVariableDoc("wifiSsid", "Connected SSID", "Text"),
                BlockOutputVariableDoc("wifiBssid", "Router BSSID", "Text"),
                BlockOutputVariableDoc("wifiIp", "Local IP Address", "Text"),
            )
            blockKey.contains("bt_") || blockKey.contains("bluetooth") -> listOf(
                BlockOutputVariableDoc("btDeviceName", "Bluetooth Device", "Text"),
                BlockOutputVariableDoc("btDeviceAddress", "MAC Address", "Text"),
            )
            blockKey.contains("battery") || blockKey.contains("charging") -> listOf(
                BlockOutputVariableDoc("batteryLevel", "Battery %", "Int"),
                BlockOutputVariableDoc("isCharging", "Is Charging", "Boolean"),
                BlockOutputVariableDoc("powerSource", "Power Source", "Text"),
            )
            blockKey.contains("app_") || blockKey.contains("foreground") || blockKey.contains("launch") -> listOf(
                BlockOutputVariableDoc("foregroundPackage", "App Package", "Text"),
                BlockOutputVariableDoc("foregroundActivity", "Activity Class", "Text"),
            )
            blockKey.contains("shell") || blockKey.contains("adb") -> listOf(
                BlockOutputVariableDoc("stdout", "Standard Output", "Text"),
                BlockOutputVariableDoc("stderr", "Error Output", "Text"),
                BlockOutputVariableDoc("exitCode", "Exit Code", "Int"),
            )
            blockKey.contains("ocr") -> listOf(
                BlockOutputVariableDoc("ocrText", "Recognized Text", "Text"),
                BlockOutputVariableDoc("ocrBlockCount", "Block Count", "Int"),
            )
            blockKey.contains("inspect_layout") -> listOf(
                BlockOutputVariableDoc("layoutJson", "UI Hierarchy JSON", "Text"),
                BlockOutputVariableDoc("focusedText", "Focused Element", "Text"),
            )
            blockKey.contains("dialog") -> listOf(
                BlockOutputVariableDoc("dialogResult", "Selected Button", "Text"),
                BlockOutputVariableDoc("dialogInput", "Entered Text", "Text"),
            )
            blockKey.contains("json") -> listOf(
                BlockOutputVariableDoc("extractedValue", "Extracted Field", "Text"),
            )
            blockKey.contains("file_") || blockKey.contains("dir_") || blockKey.contains("cloud_") -> listOf(
                BlockOutputVariableDoc("filePath", "Resolved Path", "Text"),
                BlockOutputVariableDoc("fileSizeBytes", "File Size (bytes)", "Long"),
            )
            blockKey.startsWith("act_ai_") || block?.defaultKind == NodeKind.AI_STEP -> listOf(
                BlockOutputVariableDoc("aiResponse", "AI Output Text", "Text"),
                BlockOutputVariableDoc("aiTokens", "Tokens Used", "Int"),
            )
            blockKey.contains("nfc") -> listOf(
                BlockOutputVariableDoc("nfcTagId", "Tag UID", "Text"),
                BlockOutputVariableDoc("nfcPayload", "NDEF Payload", "Text"),
            )
            block?.category == BlockCategory.TIME_CALENDAR -> listOf(
                BlockOutputVariableDoc("triggerTimestamp", "Unix Time (ms)", "Long"),
                BlockOutputVariableDoc("triggerIsoTime", "ISO-8601 Time", "Text"),
            )
            block?.category == BlockCategory.SYSTEM_SETTINGS -> listOf(
                BlockOutputVariableDoc("previousValue", "Previous Setting", "Text"),
                BlockOutputVariableDoc("appliedValue", "Applied Setting", "Text"),
            )
            else -> listOf(
                BlockOutputVariableDoc("stepResult", "Step Output", "Text"),
            )
        }
    }

    private fun defaultExampleValue(key: String, blockKey: String, block: BlockDefinition?): String {
        return when {
            key == "proceed" -> "When changed"
            key == "method" -> "GET"
            key == "state" -> "on"
            key == "provider" -> "balanced"
            key == "priority" -> "default"
            key == "operator" -> ">="
            key == "stream" -> if (blockKey.contains("ring")) "ring" else "music"
            key == "append" -> "false"
            key == "hour" -> "8"
            key == "minute" -> "30"
            key == "startHour" -> "22"
            key == "endHour" -> "7"
            key == "durationMin" -> "30"
            key == "delayMs" -> "1000"
            key == "threshold" -> if (blockKey.contains("battery")) "20" else "50"
            key == "radiusMeters" -> "150"
            key == "maxFixAgeSec" -> "30"
            key == "channel" -> "automation_alerts"
            key == "title" -> block?.titleEn ?: "Automate Alert"
            key == "message" -> "Triggered: {{sys.battery}}%"
            key == "language" -> "en-US"
            key == "level" -> "50"
            key == AstParameterKeys.ITERATIONS -> "3"
            key == AstParameterKeys.BRANCH_EXPRESSION -> "{{sys.battery}} < 25"
            key == AstParameterKeys.TARGET_VARIABLE -> outputVariablesFor(blockKey, block).firstOrNull()?.key ?: "result"
            key == AstParameterKeys.SETTING_KEY -> blockKey.removePrefix("act_").removePrefix("cnd_").removePrefix("trg_")
            key == AstParameterKeys.SETTING_VALUE -> "true"
            key == AstParameterKeys.PROMPT -> "Summarize {{evt.payload}} in 2 bullets"
            else -> ""
        }
    }
}
