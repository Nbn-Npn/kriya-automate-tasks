package com.automatetasks.app.core.registry

import android.content.Context
import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel

data class BlockDefinition(
    val key: String,
    val category: BlockCategory,
    val defaultKind: NodeKind,
    val titleEn: String,
    val descriptionEn: String,
    val isTrigger: Boolean = false,
    val isCondition: Boolean = false,
    val isAction: Boolean = false,
    val supportsRestore: Boolean = false,
    val powerTier: PowerTier = PowerTier.TIER_1_ZERO,
    val requiredPrivilege: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
    val actionGroup: ActionGroup = ActionGroup.NORMAL,
    val defaultParameters: Map<String, String> = emptyMap(),
)

object BlockRegistry {
    private fun trg(
        key: String, cat: BlockCategory, title: String, desc: String,
        tier: PowerTier = PowerTier.TIER_1_ZERO, priv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
        params: Map<String, String> = emptyMap(),
    ) = BlockDefinition(key, cat, NodeKind.TRIGGER, title, desc, isTrigger = true, powerTier = tier, requiredPrivilege = priv, defaultParameters = params)

    private fun cnd(
        key: String, cat: BlockCategory, title: String, desc: String,
        tier: PowerTier = PowerTier.TIER_1_ZERO, priv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
        params: Map<String, String> = emptyMap(),
    ) = BlockDefinition(key, cat, NodeKind.CONDITION, title, desc, isCondition = true, powerTier = tier, requiredPrivilege = priv, defaultParameters = params)

    private fun act(
        key: String, cat: BlockCategory, title: String, desc: String,
        restore: Boolean = false, tier: PowerTier = PowerTier.TIER_1_ZERO,
        priv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX, group: ActionGroup = ActionGroup.NORMAL,
        kind: NodeKind = NodeKind.ACTION, params: Map<String, String> = emptyMap(),
    ) = BlockDefinition(key, cat, kind, title, desc, isAction = true, supportsRestore = restore, powerTier = tier, requiredPrivilege = priv, actionGroup = group, defaultParameters = params)

    private fun buildTriads(
        cat: BlockCategory, rawSpecs: String, defaultTier: PowerTier = PowerTier.TIER_1_ZERO,
        defaultPriv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
    ): List<BlockDefinition> = buildList {
        rawSpecs.trimIndent().lineSequence().flatMap { it.split(";").asSequence() }.map { it.trim() }.filter { it.isNotEmpty() }.forEach { row ->
            val p = row.split("|")
            val slug = p[0].trim(); val title = p[1].trim(); val desc = p[2].trim()
            val tier = p.getOrNull(3)?.trim()?.takeIf { it.isNotEmpty() }?.let(PowerTier::valueOf) ?: defaultTier
            val priv = p.getOrNull(4)?.trim()?.takeIf { it.isNotEmpty() }?.let(PrivilegeLevel::valueOf) ?: defaultPriv
            val withAction = p.getOrNull(5)?.trim() == "act" || p.getOrNull(5)?.trim() == "restore"
            val restore = p.getOrNull(5)?.trim() == "restore"
            add(trg("trg_$slug", cat, "$title Event", "Triggers when $desc", tier, priv))
            add(cnd("cnd_$slug", cat, "$title Active", "Checks whether $desc", tier, priv))
            if (withAction) add(act("act_$slug", cat, "Set $title", "Controls $desc", restore = restore, tier = tier, priv = priv))
        }
    }

    private fun buildCatalog(
        cat: BlockCategory, kind: NodeKind, rawBlock: String,
        restore: Boolean = false, tier: PowerTier = PowerTier.TIER_1_ZERO,
        priv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX, group: ActionGroup = ActionGroup.NORMAL,
    ): List<BlockDefinition> = rawBlock.trimIndent().lineSequence()
        .flatMap { it.split(";").asSequence() }.map { it.trim() }.filter { it.isNotEmpty() }
        .map { entry ->
            val p = entry.split("|", limit = 3)
            BlockDefinition(
                key = p[0].trim(), category = cat, defaultKind = kind, titleEn = p[1].trim(),
                descriptionEn = p.getOrElse(2) { p[1] }.trim(),
                isTrigger = kind == NodeKind.TRIGGER, isCondition = kind == NodeKind.CONDITION,
                isAction = kind == NodeKind.ACTION || kind == NodeKind.AI_STEP,
                supportsRestore = restore, powerTier = tier, requiredPrivilege = priv, actionGroup = group,
            )
        }.toList()

    private fun coreBlocks(): List<BlockDefinition> = listOf(
        trg("trg_time_exact", BlockCategory.TIME_CALENDAR, "Exact Time", "Fires at an exact wall-clock time or schedule"),
        trg("trg_time_window", BlockCategory.TIME_CALENDAR, "Time Window Entered", "Fires when entering a configured time window"),
        trg("trg_wifi_connected", BlockCategory.CONNECTIVITY, "Wi-Fi Connected", "Fires when a matching Wi-Fi SSID connects", PowerTier.TIER_2_LOW),
        trg("trg_bt_connected", BlockCategory.CONNECTIVITY, "Bluetooth Connected", "Fires when a Bluetooth device connects", PowerTier.TIER_2_LOW),
        trg("trg_battery_level", BlockCategory.DEVICE_SENSORS, "Battery Level Crossed", "Fires when battery percentage crosses a threshold"),
        trg("trg_charging_state", BlockCategory.DEVICE_SENSORS, "Charging State Changed", "Fires when charger is plugged or unplugged"),
        trg("trg_app_launched", BlockCategory.APPS_UI, "App Launched", "Fires when a target package enters foreground", PowerTier.TIER_2_LOW, params = mapOf(AstParameterKeys.PACKAGE_NAME to "")),
        trg("trg_notification_posted", BlockCategory.NOTIFICATIONS_DIALOGS, "Notification Posted", "Fires when an app posts a matching notification", params = mapOf(AstParameterKeys.PACKAGE_NAME to "")),
        trg("trg_sms_received", BlockCategory.CALLS_MESSAGING, "SMS Received", "Fires when an inbound SMS matches sender or body"),
        trg("trg_data_sms_received", BlockCategory.CALLS_MESSAGING, "Data SMS Received", "Fires when a binary data SMS arrives on a port"),
        trg("trg_webhook_inbound", BlockCategory.WEBHOOKS_MANUAL, "Inbound Webhook", "Fires when an HTTP request hits this rule webhook", params = mapOf(AstParameterKeys.URL to "")),
        trg("trg_nfc_scanned", BlockCategory.CONNECTIVITY, "NFC Tag Scanned", "Fires when an NFC tag ID or NDEF payload is read", PowerTier.TIER_2_LOW),
        trg("trg_quick_tile", BlockCategory.WEBHOOKS_MANUAL, "Quick Settings Tile", "Fires when the custom Quick Settings tile is tapped"),
        cnd("cnd_time_window", BlockCategory.TIME_CALENDAR, "In Time Window", "True while current time is inside the window"),
        cnd("cnd_battery_above", BlockCategory.DEVICE_SENSORS, "Battery Above", "True when battery level exceeds a percentage"),
        cnd("cnd_wifi_connected", BlockCategory.CONNECTIVITY, "Wi-Fi Connected", "True when connected to Wi-Fi or specific SSID", PowerTier.TIER_2_LOW),
        cnd("cnd_charging", BlockCategory.DEVICE_SENSORS, "Device Charging", "True while AC, USB, or wireless power is connected"),
        cnd("cnd_geofence_inside", BlockCategory.LOCATION_PROXIMITY, "Inside Geofence", "True when device is inside a GPS geofence radius", PowerTier.TIER_3_HIGH),
        cnd("cnd_screen_on", BlockCategory.DEVICE_SENSORS, "Screen On", "True while the display is currently awake"),
        act("act_volume_media", BlockCategory.SYSTEM_SETTINGS, "Set Media Volume", "Adjusts media audio stream volume", restore = true, params = mapOf(AstParameterKeys.SETTING_KEY to "volume_music", AstParameterKeys.SETTING_VALUE to "50")),
        act("act_volume_ring", BlockCategory.SYSTEM_SETTINGS, "Set Ring Volume", "Adjusts ringer audio stream volume", restore = true, params = mapOf(AstParameterKeys.SETTING_KEY to "volume_ring", AstParameterKeys.SETTING_VALUE to "50")),
        act("act_dnd_mode", BlockCategory.SYSTEM_SETTINGS, "Set Do Not Disturb", "Changes Do Not Disturb interruption filter", restore = true, params = mapOf(AstParameterKeys.SETTING_KEY to "dnd_mode", AstParameterKeys.SETTING_VALUE to "priority")),
        act("act_brightness", BlockCategory.SYSTEM_SETTINGS, "Set Screen Brightness", "Sets display brightness level or auto mode", restore = true, params = mapOf(AstParameterKeys.SETTING_KEY to "screen_brightness", AstParameterKeys.SETTING_VALUE to "128")),
        act("act_wifi_toggle", BlockCategory.CONNECTIVITY, "Toggle Wi-Fi", "Enables or disables the Wi-Fi adapter", restore = true, tier = PowerTier.TIER_2_LOW, params = mapOf(AstParameterKeys.SETTING_KEY to "wifi_enabled", AstParameterKeys.SETTING_VALUE to "true")),
        act("act_bt_toggle", BlockCategory.CONNECTIVITY, "Toggle Bluetooth", "Enables or disables the Bluetooth adapter", restore = true, tier = PowerTier.TIER_2_LOW, params = mapOf(AstParameterKeys.SETTING_KEY to "bluetooth_enabled", AstParameterKeys.SETTING_VALUE to "true")),
        act("act_launch_app", BlockCategory.APPS_UI, "Launch App", "Launches an installed application by package name", params = mapOf(AstParameterKeys.PACKAGE_NAME to "")),
        act("act_kill_app", BlockCategory.APPS_UI, "Kill App", "Force-stops a background app via Shizuku ADB shell", priv = PrivilegeLevel.SHIZUKU_ADB_SHELL, params = mapOf(AstParameterKeys.PACKAGE_NAME to "")),
        act("act_ui_interact", BlockCategory.APPS_UI, "UI Interact", "Clicks, scrolls, or inputs text via Accessibility tree", tier = PowerTier.TIER_3_HIGH, priv = PrivilegeLevel.ACCESSIBILITY_SERVICE),
        act("act_inspect_layout", BlockCategory.APPS_UI, "Inspect Layout", "Captures current screen Accessibility node hierarchy", tier = PowerTier.TIER_3_HIGH, priv = PrivilegeLevel.ACCESSIBILITY_SERVICE),
        act("act_ocr_screen", BlockCategory.APPS_UI, "OCR Screen", "Extracts visible screen text via on-device OCR", tier = PowerTier.TIER_3_HIGH, priv = PrivilegeLevel.ACCESSIBILITY_SERVICE),
        act("act_notification_show", BlockCategory.NOTIFICATIONS_DIALOGS, "Show Notification", "Posts a customizable local notification"),
        act("act_toast_flash", BlockCategory.NOTIFICATIONS_DIALOGS, "Show Toast", "Displays a brief floating toast message"),
        act("act_dialog_confirm", BlockCategory.NOTIFICATIONS_DIALOGS, "Confirm Dialog", "Prompts the user with an OK/Cancel confirmation dialog"),
        act("act_http_request", BlockCategory.WEB_JSON_SHELL, "HTTP Request", "Executes an HTTP/HTTPS request with headers and body", tier = PowerTier.TIER_2_LOW, params = mapOf(AstParameterKeys.URL to "")),
        act("act_json_extract", BlockCategory.WEB_JSON_SHELL, "Extract JSON", "Extracts a field from JSON using JSONPath", params = mapOf(AstParameterKeys.TARGET_VARIABLE to "result")),
        act("act_send_intent", BlockCategory.APPS_UI, "Send Android Intent", "Dispatches a custom broadcast, activity, or service Intent"),
        act("act_shell_command", BlockCategory.WEB_JSON_SHELL, "Run Shell Command", "Executes a shell command via Shizuku ADB or local shell", tier = PowerTier.TIER_2_LOW, priv = PrivilegeLevel.SHIZUKU_ADB_SHELL),
        act("act_file_write", BlockCategory.FILES_CLOUD, "Write File", "Creates or overwrites a local file with content"),
        act("act_cloud_upload", BlockCategory.FILES_CLOUD, "Upload to Cloud", "Uploads a local file to configured cloud storage", tier = PowerTier.TIER_2_LOW),
        act("act_tts_say", BlockCategory.MEDIA_CAMERA, "Speak Text (TTS)", "Speaks text aloud using Text-to-Speech", group = ActionGroup.SPEECH),
        act("act_transcribe_audio", BlockCategory.AI_STEPS, "Transcribe Audio", "Transcribes recorded or live audio to text", tier = PowerTier.TIER_2_LOW, group = ActionGroup.VOICE, kind = NodeKind.AI_STEP),
        act("act_ai_summarize", BlockCategory.AI_STEPS, "AI Summarize", "Summarizes input text or notifications with an LLM", tier = PowerTier.TIER_2_LOW, kind = NodeKind.AI_STEP, params = mapOf(AstParameterKeys.PROMPT to "")),
        act("act_ai_extract_json", BlockCategory.AI_STEPS, "AI Extract JSON", "Extracts structured JSON fields from unstructured text", tier = PowerTier.TIER_2_LOW, kind = NodeKind.AI_STEP, params = mapOf(AstParameterKeys.PROMPT to "", AstParameterKeys.TARGET_VARIABLE to "extracted")),
        act("act_ai_classify", BlockCategory.AI_STEPS, "AI Classify", "Classifies input text into predefined categories", tier = PowerTier.TIER_2_LOW, kind = NodeKind.AI_STEP, params = mapOf(AstParameterKeys.PROMPT to "")),
        cnd("flw_if_condition", BlockCategory.FLOW_CONTROL, "If Condition", "Branches DAG execution based on an expression", params = mapOf(AstParameterKeys.BRANCH_EXPRESSION to "")),
        BlockDefinition("flw_fork_parallel", BlockCategory.FLOW_CONTROL, NodeKind.FORK, "Fork Parallel", "Splits execution into concurrent DAG branches"),
        BlockDefinition("flw_join_sync", BlockCategory.FLOW_CONTROL, NodeKind.JOIN, "Join Sync", "Waits for all incoming parallel branches to finish"),
        BlockDefinition("flw_loop_repeat", BlockCategory.FLOW_CONTROL, NodeKind.LOOP, "Repeat Loop", "Repeats downstream nodes for N iterations", defaultParameters = mapOf(AstParameterKeys.ITERATIONS to "3")),
        act("flw_wait_delay", BlockCategory.FLOW_CONTROL, "Wait Delay", "Pauses current branch execution for a duration"),
        act("flw_stop", BlockCategory.FLOW_CONTROL, "Stop Execution", "Terminates the current rule execution branch"),
        BlockDefinition("plg_locale_action", BlockCategory.PLUGINS, NodeKind.PLUGIN, "Locale Action Plugin", "Invokes a Locale/Tasker compatible action plugin", isAction = true),
        BlockDefinition("plg_locale_condition", BlockCategory.PLUGINS, NodeKind.PLUGIN, "Locale Condition Plugin", "Queries a Locale/Tasker compatible condition plugin", isCondition = true),
        BlockDefinition("plg_tasker_event", BlockCategory.PLUGINS, NodeKind.PLUGIN, "Tasker Event Plugin", "Listens for events emitted by Tasker-compatible plugins", isTrigger = true),
        BlockDefinition("plg_reactive_stream", BlockCategory.PLUGINS, NodeKind.PLUGIN, "Reactive Plugin Stream", "Subscribes to an external reactive plugin event stream", isTrigger = true),
    )

    private fun buildSystemSettingBlocks(): List<BlockDefinition> {
        val settings = listOf(
            "volume_alarm" to ("Alarm Volume" to ("volume_alarm" to "70")), "volume_notification" to ("Notification Volume" to ("volume_notification" to "50")),
            "volume_voice_call" to ("Voice Call Volume" to ("volume_voice" to "60")), "volume_system" to ("System Volume" to ("volume_system" to "40")),
            "volume_accessibility" to ("Accessibility Volume" to ("volume_accessibility" to "60")), "volume_dtmf" to ("Dialpad Tone Volume" to ("volume_dtmf" to "30")),
            "screen_timeout" to ("Screen Timeout" to ("screen_off_timeout" to "60000")), "auto_rotate" to ("Auto-Rotate Screen" to ("accelerometer_rotation" to "1")),
            "dark_mode" to ("Dark Theme Mode" to ("ui_night_mode" to "2")), "battery_saver" to ("Battery Saver Mode" to ("low_power" to "1")),
            "adaptive_brightness" to ("Adaptive Brightness" to ("screen_brightness_mode" to "1")), "font_scale" to ("Display Font Scale" to ("font_scale" to "1.0")),
            "vibrate_on_ring" to ("Vibrate When Ringing" to ("vibrate_when_ringing" to "1")), "touch_sounds" to ("Touch Sounds" to ("sound_effects_enabled" to "0")),
            "mono_audio" to ("Mono Audio Accessibility" to ("master_mono" to "1")), "stay_awake_charging" to ("Stay Awake Charging" to ("stay_on_while_plugged_in" to "1")),
            "animation_scale" to ("Animator Scale" to ("animator_duration_scale" to "0.5")), "haptic_feedback" to ("Haptic Feedback" to ("haptic_feedback_enabled" to "1")),
        )
        return buildList {
            for ((slug, meta) in settings) {
                val params = mapOf(AstParameterKeys.SETTING_KEY to meta.second.first, AstParameterKeys.SETTING_VALUE to meta.second.second)
                add(cnd("cnd_setting_$slug", BlockCategory.SYSTEM_SETTINGS, "${meta.first} Matches", "Checks if ${meta.first} matches target value", params = params))
                add(act("act_$slug", BlockCategory.SYSTEM_SETTINGS, "Set ${meta.first}", "Modifies ${meta.first} with automatic restore support", restore = true, params = params))
            }
            addAll(buildCatalog(BlockCategory.SYSTEM_SETTINGS, NodeKind.TRIGGER, """
                trg_setting_dnd_changed|DND Mode Changed|Fires when DND filter changes; trg_setting_rotation_changed|Rotation Changed|Fires when screen orientation changes; trg_setting_dark_mode_changed|Dark Mode Changed|Fires when night theme toggles
                trg_setting_volume_button|Volume Key Pressed|Fires on hardware volume key; trg_setting_ringer_mode|Ringer Mode Changed|Fires when ringer switches Normal/Vibrate/Silent; trg_setting_battery_saver|Battery Saver Changed|Fires when Battery Saver toggles
            """))
        }
    }

    private fun buildDomainBlocks(): List<BlockDefinition> = buildList {
        addAll(buildTriads(BlockCategory.CONNECTIVITY, """
            hotspot|Wi-Fi Hotspot|portable Wi-Fi hotspot is active|TIER_2_LOW|WRITE_SECURE_SETTINGS|restore; mobile_data|Mobile Data|cellular data radio is enabled|TIER_2_LOW|WRITE_SECURE_SETTINGS|restore
            airplane_mode|Airplane Mode|device Airplane Mode is enabled|TIER_1_ZERO|WRITE_SECURE_SETTINGS|restore; nfc_radio|NFC Radio|NFC adapter is turned on|TIER_2_LOW|WRITE_SECURE_SETTINGS|restore
            uwb_radio|Ultra-Wideband|UWB ranging radio is enabled|TIER_2_LOW|STANDARD_SANDBOX|restore; vpn_tunnel|VPN Tunnel|an active VPN tunnel is connected|TIER_2_LOW|STANDARD_SANDBOX|act
            private_dns|Private DNS|Private DNS over TLS is active|TIER_1_ZERO|WRITE_SECURE_SETTINGS|restore; wifi_scanning|Wi-Fi Scanning|background Wi-Fi scanning is permitted|TIER_2_LOW|WRITE_SECURE_SETTINGS|restore
            bt_scanning|Bluetooth Scanning|background BLE scanning is permitted|TIER_2_LOW|WRITE_SECURE_SETTINGS|restore; usb_tethering|USB Tethering|USB network tethering is active|TIER_2_LOW|SHIZUKU_ADB_SHELL|restore
            eth_tethering|Ethernet Tethering|USB-C Ethernet tethering is active|TIER_2_LOW|SHIZUKU_ADB_SHELL|restore; cast_mirroring|Screen Cast|wireless display mirroring is active|TIER_2_LOW|STANDARD_SANDBOX|act
            android_auto|Android Auto|Android Auto session is connected|TIER_2_LOW|STANDARD_SANDBOX; nearby_share|Quick Share|Quick Share visibility is active|TIER_2_LOW|STANDARD_SANDBOX|restore
            data_roaming|Cellular Roaming|device is roaming on a partner carrier|TIER_2_LOW|STANDARD_SANDBOX
        """))
        addAll(buildCatalog(BlockCategory.CONNECTIVITY, NodeKind.TRIGGER, "trg_wifi_disconnected|Wi-Fi Disconnected|Fires when Wi-Fi disconnects; trg_wifi_ssid_match|Wi-Fi SSID Switched|Fires when active Wi-Fi SSID changes; trg_bt_disconnected|Bluetooth Disconnected|Fires when Bluetooth disconnects; trg_bt_a2dp_connected|Bluetooth Audio Connected|Fires when A2DP headset connects", tier = PowerTier.TIER_2_LOW))
        addAll(buildCatalog(BlockCategory.CONNECTIVITY, NodeKind.CONDITION, "cnd_wifi_ssid_exact|Wi-Fi SSID Equals|True when SSID matches; cnd_bt_device_connected|Bluetooth Device Connected|True when device is connected; cnd_metered_network|Metered Network|True when network is metered; cnd_captive_portal|Captive Portal Detected|True when Wi-Fi needs portal sign-in", tier = PowerTier.TIER_2_LOW))
        add(act("act_wifi_reconnect", BlockCategory.CONNECTIVITY, "Reconnect Wi-Fi", "Forces Wi-Fi reassociation to preferred SSID", tier = PowerTier.TIER_2_LOW))

        addAll(buildTriads(BlockCategory.TIME_CALENDAR, """
            sunrise|Sunrise|local astronomical sunrise occurs; sunset|Sunset|local astronomical sunset occurs; solar_noon|Solar Noon|local solar noon passes
            dawn|Civil Dawn|civil twilight dawn begins; dusk|Civil Dusk|civil twilight dusk ends; alarm_ringing|Alarm Ringing|clock alarm is actively ringing
            calendar_event|Calendar Event|a matching calendar event is active; work_hours|Work Hours|current time is inside work hours; sleep_schedule|Sleep Schedule|device Bedtime window is active; weekend_day|Weekend Day|current day is Saturday or Sunday
        """))
        addAll(buildCatalog(BlockCategory.TIME_CALENDAR, NodeKind.TRIGGER, "trg_cron_interval|Periodic Interval|Fires on fixed interval; trg_boot_completed|Device Booted|Fires after boot; trg_timezone_changed|Timezone Changed|Fires on timezone change; trg_countdown_done|Timer Finished|Fires when timer expires; trg_alarm_dismissed|Alarm Dismissed|Fires when alarm dismissed"))
        addAll(buildCatalog(BlockCategory.TIME_CALENDAR, NodeKind.CONDITION, "cnd_day_of_week|Day of Week|True on selected weekdays; cnd_month_range|Month Range|True during selected months; cnd_uptime_above|System Uptime Above|True when uptime exceeds threshold"))
        addAll(buildCatalog(BlockCategory.TIME_CALENDAR, NodeKind.ACTION, "act_create_calendar_event|Create Calendar Event|Inserts event into calendar; act_set_alarm|Set Clock Alarm|Creates or enables alarm; act_start_timer|Start Countdown Timer|Starts labeled timer; act_query_calendar|Query Upcoming Events|Reads upcoming calendar events"))

        addAll(buildTriads(BlockCategory.LOCATION_PROXIMITY, """
            geofence_home|Home Geofence|device is inside Home geofence|TIER_3_HIGH; geofence_work|Work Geofence|device is inside Work geofence|TIER_3_HIGH; gps_speed_high|High GPS Speed|GPS speed exceeds threshold|TIER_3_HIGH
            gps_altitude_high|High Altitude|GPS altitude exceeds threshold|TIER_3_HIGH; cell_tower_area|Cell Tower Area|device camps on registered cell towers|TIER_3_HIGH; cell_5g_attached|5G NR Attached|modem attaches to 5G NR|TIER_3_HIGH
            activity_walking|Walking Activity|motion detects walking|TIER_2_LOW; activity_running|Running Activity|motion detects running|TIER_2_LOW; activity_driving|Driving Activity|motion detects vehicle travel|TIER_2_LOW
            activity_cycling|Cycling Activity|motion detects cycling|TIER_2_LOW; activity_still|Device Stationary|motion detects device is still|TIER_2_LOW; ble_beacon_zone|BLE Beacon Nearby|registered BLE beacon is in range|TIER_2_LOW
        """))
        addAll(buildCatalog(BlockCategory.LOCATION_PROXIMITY, NodeKind.TRIGGER, "trg_geofence_enter|Geofence Entered|Fires entering geofence; trg_geofence_exit|Geofence Exited|Fires leaving geofence; trg_gps_fix_acquired|GPS Fix Acquired|Fires on GNSS fix", tier = PowerTier.TIER_3_HIGH))
        add(cnd("cnd_gps_enabled", BlockCategory.LOCATION_PROXIMITY, "Location Services On", "True when system location provider is enabled"))
        addAll(buildCatalog(BlockCategory.LOCATION_PROXIMITY, NodeKind.ACTION, "act_get_gps_location|Get GPS Coordinates|Fetches lat, lon, accuracy; act_reverse_geocode|Reverse Geocode|Converts coordinates to address", tier = PowerTier.TIER_3_HIGH))
        addAll(buildCatalog(BlockCategory.LOCATION_PROXIMITY, NodeKind.ACTION, "act_calc_distance|Calculate Distance|Computes distance between coordinates; act_open_maps_nav|Open Maps Navigation|Launches turn-by-turn navigation"))

        addAll(buildTriads(BlockCategory.DEVICE_SENSORS, """
            device_shake|Shake Gesture|accelerometer detects a sharp shake|TIER_2_LOW; face_down|Screen Face Down|device rests flat face down|TIER_2_LOW; pocket_covered|In Pocket|proximity and light indicate pocket|TIER_2_LOW
            proximity_near|Proximity Near|proximity sensor detects nearby object|TIER_2_LOW; ambient_lux_low|Low Ambient Light|light sensor lux falls below threshold|TIER_2_LOW; tilt_upright|Device Upright|pitch angle is held upright|TIER_2_LOW
            gyro_wrist_twist|Twist Gesture|gyroscope detects double wrist twist|TIER_2_LOW; step_goal_hit|Step Goal Reached|step counter meets daily goal; headset_wired|Wired Headset Plugged|3.5mm or USB-C headset is attached
            usb_otg_host|USB OTG Attached|external USB host peripheral is connected; dock_cradle|Car or Desk Dock|device is seated in a physical dock; thermal_high|Thermal Throttling|thermal status reaches severe
            battery_temp_high|Battery Overheating|battery temperature exceeds safe threshold; screen_unlocked|Device Unlocked|keyguard is unlocked by user; power_save_idle|Deep Doze Idle|Android enters deep Doze maintenance window
        """))
        addAll(buildCatalog(BlockCategory.DEVICE_SENSORS, NodeKind.TRIGGER, "trg_battery_low|Battery Low Warning|Fires on low battery; trg_battery_full|Battery Fully Charged|Fires at 100%; trg_screen_off|Screen Turned Off|Fires when display turns off"))
        addAll(buildCatalog(BlockCategory.DEVICE_SENSORS, NodeKind.CONDITION, "cnd_battery_below|Battery Below|True below percentage; cnd_device_locked|Keyguard Locked|True while keyguard is active; cnd_hinge_folded|Foldable Hinge Folded|True when posture is closed"))
        addAll(buildCatalog(BlockCategory.DEVICE_SENSORS, NodeKind.ACTION, "act_read_sensors|Sample Sensors|Samples barometer, light, steps once; act_acquire_wakelock|Hold Partial WakeLock|Keeps CPU awake briefly"))

        addAll(buildTriads(BlockCategory.APPS_UI, """
            app_foreground|Foreground App Match|target package is in foreground|TIER_2_LOW; app_split_screen|Split Screen Mode|multi-window split screen is active; app_pip_mode|Picture-in-Picture|PiP floating window is active
            ime_keyboard_open|On-Screen Keyboard|soft input keyboard is visible; accessibility_focus|Accessibility Focus|UI focus matches selector|TIER_3_HIGH|ACCESSIBILITY_SERVICE; clipboard_non_empty|Clipboard Has Text|system clipboard contains text
            package_installed|Package Installed|specified package is installed; overlay_permitted|Overlay Permission|draw-over-apps permission is granted
        """))
        addAll(buildCatalog(BlockCategory.APPS_UI, NodeKind.TRIGGER, "trg_app_closed|App Left Foreground|Fires when app moves to background; trg_clipboard_changed|Clipboard Changed|Fires on clipboard change"))
        add(cnd("cnd_app_installed", BlockCategory.APPS_UI, "App Installed Check", "True if packageName is installed"))
        addAll(buildCatalog(BlockCategory.APPS_UI, NodeKind.ACTION, "act_force_stop_app|Force Stop Package|Stops app process; act_clear_app_cache|Clear App Cache|Clears cached data via Shizuku", priv = PrivilegeLevel.SHIZUKU_ADB_SHELL))
        addAll(buildCatalog(BlockCategory.APPS_UI, NodeKind.ACTION, """
            act_ui_click_text|UI Click by Text|Clicks node matching text; act_ui_click_id|UI Click by View ID|Clicks node matching resource-id; act_ui_input_text|UI Type Text|Fills matched input field
            act_ui_scroll|UI Scroll Container|Scrolls scrollable view; act_ui_swipe|UI Swipe Gesture|Performs timed touch swipe; act_ui_wait_node|Wait for UI Element|Waits for matching UI node
        """, tier = PowerTier.TIER_3_HIGH, priv = PrivilegeLevel.ACCESSIBILITY_SERVICE))
        addAll(buildCatalog(BlockCategory.APPS_UI, NodeKind.ACTION, """
            act_press_back|Press System Back|Performs Accessibility Back; act_press_home|Press System Home|Navigates to Home launcher; act_press_recents|Open Recents Overview|Opens recent apps switcher
            act_expand_notifications|Expand Notification Shade|Pulls down notification shade; act_lock_screen|Lock Device Screen|Locks display via Accessibility
        """, priv = PrivilegeLevel.ACCESSIBILITY_SERVICE))
        addAll(buildCatalog(BlockCategory.APPS_UI, NodeKind.ACTION, "act_set_clipboard|Set Clipboard Text|Writes text to clipboard; act_get_clipboard|Read Clipboard Text|Reads clipboard into variable"))

        addAll(buildTriads(BlockCategory.CALLS_MESSAGING, """
            call_incoming|Incoming Call|phone is ringing; call_outgoing|Outgoing Call|outbound call is placed; call_active|Call In Progress|device is off-hook; call_missed|Missed Call|incoming call was missed
            mms_incoming|MMS Received|multimedia MMS arrives; rcs_incoming|RCS Chat Received|RCS message arrives; voicemail_present|Voicemail Waiting|voicemail indicator active; sim_ready|SIM Card Ready|SIM is unlocked and ready
        """))
        addAll(buildCatalog(BlockCategory.CALLS_MESSAGING, NodeKind.ACTION, """
            act_send_sms|Send SMS|Sends text SMS; act_send_mms|Send MMS|Sends multimedia MMS; act_dial_call|Start Phone Call|Places voice call; act_answer_call|Answer Ringing Call|Answers incoming call
            act_end_call|End Active Call|Terminates active call; act_reject_call_sms|Reject Call with SMS|Declines call and texts reply; act_read_last_sms|Read Latest SMS|Reads recent SMS; act_send_email|Send SMTP Email|Sends email via SMTP
        """))
        addAll(buildCatalog(BlockCategory.CALLS_MESSAGING, NodeKind.ACTION, "act_speakerphone_toggle|Toggle Speakerphone|Switches call to speaker; act_mute_mic|Mute Call Microphone|Mutes call microphone", restore = true))

        addAll(buildCatalog(BlockCategory.WEBHOOKS_MANUAL, NodeKind.TRIGGER, """
            trg_shortcut_tap|Launcher Shortcut Tap|Fires on shortcut tap; trg_widget_tap|Home Widget Button|Fires on widget button press; trg_floating_fab|Floating Button Tap|Fires on overlay button tap
            trg_nfc_ndef_read|NFC NDEF Payload|Fires on NFC NDEF read; trg_qr_scanned|QR Code Scanned|Fires when scanned QR matches; trg_edge_gesture|Screen Edge Swipe|Fires on edge swipe gesture
            trg_rule_invoked|Invoked by Rule|Fires when called by another rule; trg_volume_hold|Volume Key Long Press|Fires on volume hold screen-off
        """))
        addAll(buildCatalog(BlockCategory.WEBHOOKS_MANUAL, NodeKind.CONDITION, "cnd_webhook_secret_ok|Webhook Secret Valid|True when HMAC signature validates; cnd_rule_enabled|Target Rule Enabled|True when referenced rule is enabled"))
        addAll(buildCatalog(BlockCategory.WEBHOOKS_MANUAL, NodeKind.ACTION, """
            act_webhook_respond|Respond to Webhook|Sends HTTP status and JSON; act_trigger_rule|Trigger Another Rule|Starts another rule by ID; act_toggle_rule|Enable/Disable Rule|Toggles rule enabled state
            act_update_quick_tile|Update Quick Tile|Updates Quick Settings tile; act_update_widget|Update Home Widget|Refreshes home widget; act_pin_shortcut|Pin Launcher Shortcut|Pins shortcut on launcher
            act_write_nfc_tag|Write NFC Tag|Writes NDEF record to tag; act_emit_broadcast|Emit Rule Event|Broadcasts internal event signal; act_cancel_rule|Cancel Running Rule|Aborts active rule; act_log_manual_audit|Log Audit Marker|Appends audit marker
        """))

        addAll(buildCatalog(BlockCategory.FLOW_CONTROL, NodeKind.LOOP, "flw_for_each|For-Each Item Loop|Iterates over a list variable; flw_while_loop|While Condition Loop|Repeats while condition is true"))
        addAll(buildCatalog(BlockCategory.FLOW_CONTROL, NodeKind.CONDITION, "flw_switch_branch|Switch Multi-Branch|Routes to matching branch; flw_regex_branch|Regex Match Branch|Branches on regex capture; flw_assert|Assert Precondition|Fails branch if false"))
        addAll(buildCatalog(BlockCategory.FLOW_CONTROL, NodeKind.ACTION, """
            flw_try_catch|Try / Catch Error|Routes errors to recovery branch; flw_break_loop|Break Loop|Exits enclosing loop; flw_continue_loop|Continue Loop|Advances loop iteration; flw_subroutine_call|Call Subroutine|Invokes reusable sub-DAG
            flw_subroutine_return|Return Subroutine|Returns result to caller; flw_debounce|Debounce Events|Ignores rapid triggers; flw_throttle|Throttle Cooldown|Limits execution per cooldown; flw_mutex_lock|Acquire Mutex Lock|Serializes concurrent runs
            flw_mutex_unlock|Release Mutex Lock|Releases named mutex lock; flw_set_var|Set Variable|Assigns value to variable; flw_inc_var|Increment Variable|Adds numeric delta to variable; flw_append_list|Append to List|Appends item to list variable
            flw_clear_var|Clear Variable|Deletes variable from scope; flw_eval_math|Evaluate Math|Evaluates arithmetic expression; flw_wait_until|Wait Until True|Suspends until condition is true; flw_wait_event|Wait for Event|Suspends until event arrives
            flw_retry_backoff|Retry with Backoff|Retries with exponential backoff; flw_trace_log|Trace Log Message|Writes debug trace entry; flw_rate_limit|Rate Limit Gate|Blocks if quota exhausted
        """))

        addAll(buildCatalog(BlockCategory.NOTIFICATIONS_DIALOGS, NodeKind.TRIGGER, "trg_notif_dismissed|Notification Dismissed|Fires on swipe dismiss; trg_notif_action_tap|Notification Action Tap|Fires on action click; trg_notif_keyword|Notification Keyword|Fires on title/text regex"))
        addAll(buildCatalog(BlockCategory.NOTIFICATIONS_DIALOGS, NodeKind.CONDITION, "cnd_notif_active|Notification Present|True while matching notification exists; cnd_notif_count|Notification Count Above|True when unread count exceeds limit"))
        addAll(buildCatalog(BlockCategory.NOTIFICATIONS_DIALOGS, NodeKind.ACTION, """
            act_notif_dismiss|Dismiss Notification|Dismisses matching notifications; act_notif_dismiss_all|Clear All Notifications|Dismisses clearable notifications; act_notif_snooze|Snooze Notification|Snoozes notification for N minutes
            act_notif_click_action|Trigger Notification Action|Invokes notification action button; act_notif_reply|Inline Reply|Sends RemoteInput reply; act_notif_progress|Progress Notification|Updates progress notification
            act_notif_cancel|Cancel Notification|Removes rule notification; act_dialog_input|Text Input Dialog|Prompts for text input; act_dialog_picker|List Choice Dialog|Prompts to pick from list
            act_dialog_datetime|Date/Time Picker|Prompts for date or time; act_dialog_slider|Slider Value Dialog|Prompts for slider value; act_snackbar_show|Show Snackbar Banner|Shows bottom banner
            act_heads_up_banner|Heads-Up Alert|Posts high-priority alert; act_vibrate_pattern|Vibrate Pattern|Vibrates custom waveform; act_led_flash|Notification LED Pulse|Pulses LED/edge glow; act_read_notif_log|Read Notification Log|Queries recent notifications
        """))
        add(act("act_overlay_badge", BlockCategory.NOTIFICATIONS_DIALOGS, "Show Floating Overlay", "Displays a non-blocking overlay status pill", priv = PrivilegeLevel.ACCESSIBILITY_SERVICE))

        addAll(buildCatalog(BlockCategory.FILES_CLOUD, NodeKind.TRIGGER, "trg_file_created|File Created|Fires when file appears; trg_file_modified|File Modified|Fires when file updates; trg_file_deleted|File Deleted|Fires when file is removed; trg_storage_low|Storage Low|Fires when free storage is low; trg_sd_mounted|External Storage Mounted|Fires when SD/USB mounts"))
        addAll(buildCatalog(BlockCategory.FILES_CLOUD, NodeKind.CONDITION, "cnd_file_exists|File Exists|True if path exists; cnd_dir_non_empty|Directory Non-Empty|True if folder has files; cnd_free_space_above|Free Storage Above|True when free MB exceeds threshold"))
        addAll(buildCatalog(BlockCategory.FILES_CLOUD, NodeKind.ACTION, """
            act_file_read|Read File Text|Reads text file into variable; act_file_append|Append Line to File|Appends text line; act_file_copy|Copy File|Copies file to destination; act_file_move|Move or Rename File|Moves or renames file
            act_file_delete|Delete File|Deletes file or empty folder; act_file_zip|Compress to ZIP|Archives files into ZIP; act_file_unzip|Extract ZIP Archive|Extracts ZIP archive; act_dir_list|List Directory Files|Lists filenames in folder
            act_csv_read|Parse CSV Rows|Parses CSV rows into list; act_csv_append|Append CSV Row|Appends formatted CSV row; act_file_sha256|Compute SHA-256|Computes SHA-256 digest; act_media_rescan|Rescan MediaStore|Indexes saved media file
        """))
        addAll(buildCatalog(BlockCategory.FILES_CLOUD, NodeKind.ACTION, "act_cloud_download|Download from Cloud|Downloads file from cloud; act_cloud_sync|Sync Folder to Cloud|Mirrors folder to cloud; act_drive_upload|Upload to Google Drive|Uploads file to Drive; act_s3_put|Put Object to S3|Uploads object to S3; act_sftp_sync|SFTP File Transfer|Transfers files over SFTP", tier = PowerTier.TIER_2_LOW))

        addAll(buildCatalog(BlockCategory.MEDIA_CAMERA, NodeKind.TRIGGER, "trg_media_started|Media Playback Started|Fires when playback starts; trg_media_paused|Media Playback Paused|Fires when playback pauses; trg_track_changed|Audio Track Changed|Fires when track metadata changes; trg_camera_opened|Camera Opened|Fires when camera activates; trg_audio_focus_lost|Audio Focus Lost|Fires when audio focus lost"))
        addAll(buildCatalog(BlockCategory.MEDIA_CAMERA, NodeKind.CONDITION, "cnd_music_playing|Music Playing|True while music is playing; cnd_mic_muted|Microphone Muted|True when mic is muted; cnd_speaker_active|Speakerphone Active|True when audio routes to speaker"))
        addAll(buildCatalog(BlockCategory.MEDIA_CAMERA, NodeKind.ACTION, """
            act_media_play_pause|Media Play / Pause|Toggles playback; act_media_next|Next Media Track|Skips to next track; act_media_prev|Previous Media Track|Returns to previous track; act_media_seek|Seek Media Position|Seeks playback offset
            act_play_sound|Play Sound File|Plays local audio clip; act_stop_sound|Stop Playing Sound|Stops rule audio; act_photo_rear|Capture Rear Photo|Takes rear camera photo; act_photo_front|Capture Front Photo|Takes front camera photo
            act_record_video|Record Video Clip|Records timed video clip; act_set_wallpaper|Set Device Wallpaper|Applies wallpaper image
        """))
        addAll(buildCatalog(BlockCategory.MEDIA_CAMERA, NodeKind.ACTION, "act_flashlight_toggle|Toggle Flashlight|Switches camera torch on/off; act_eq_preset|Set Audio Equalizer|Applies equalizer preset", restore = true))
        add(act("act_tts_stop", BlockCategory.MEDIA_CAMERA, "Stop TTS Speech", "Interrupts active Text-to-Speech output", group = ActionGroup.SPEECH))
        add(act("act_record_audio_start", BlockCategory.MEDIA_CAMERA, "Start Audio Recording", "Starts microphone recording to AAC/WAV file", group = ActionGroup.VOICE))
        add(act("act_record_audio_stop", BlockCategory.MEDIA_CAMERA, "Stop Audio Recording", "Stops active recording and saves output path", group = ActionGroup.VOICE))
        add(act("act_ocr_image", BlockCategory.MEDIA_CAMERA, "OCR Image File", "Runs on-device OCR on an image file", tier = PowerTier.TIER_3_HIGH))
        add(act("act_scan_barcode", BlockCategory.MEDIA_CAMERA, "Decode Barcode Image", "Decodes QR/barcodes from an image file", tier = PowerTier.TIER_2_LOW))

        addAll(buildCatalog(BlockCategory.WEB_JSON_SHELL, NodeKind.ACTION, """
            act_http_get|HTTP GET|Performs HTTP GET; act_http_post|HTTP POST JSON|Sends HTTP POST JSON; act_http_put|HTTP PUT JSON|Sends HTTP PUT JSON; act_http_delete|HTTP DELETE|Sends HTTP DELETE
            act_http_download|HTTP Download File|Streams URL to file; act_http_multipart|HTTP Multipart Upload|Uploads multipart/form-data; act_ws_send|WebSocket Send|Sends WebSocket frame; act_graphql_query|GraphQL Query|Executes GraphQL query
            act_dns_lookup|DNS Host Lookup|Resolves DNS records; act_ping_host|ICMP / TCP Ping|Checks host reachability; act_mqtt_publish|Publish MQTT|Publishes to MQTT topic; act_ssh_exec|Remote SSH Command|Executes SSH command
        """, tier = PowerTier.TIER_2_LOW))
        addAll(buildCatalog(BlockCategory.WEB_JSON_SHELL, NodeKind.ACTION, """
            act_json_set|Set JSON Path|Updates nested JSON field; act_json_merge|Merge JSON Objects|Deep-merges two JSON objects; act_json_filter|Filter JSON Array|Filters JSON array; act_xml_xpath|Extract XML XPath|Evaluates XPath on XML
            act_html_select|Select HTML CSS|Extracts HTML via CSS; act_url_codec|URL Encode / Decode|Percent-encodes/decodes URLs; act_base64_codec|Base64 Encode / Decode|Encodes/decodes Base64; act_hmac_sign|HMAC-SHA256 Sign|Computes HMAC signature
            act_jwt_decode|Decode JWT Claims|Parses JWT claims; act_regex_extract|Regex Extract Groups|Extracts regex capture groups
        """))
        add(act("act_adb_shell_tcp", BlockCategory.WEB_JSON_SHELL, "Run Shizuku ADB Command", "Runs privileged shell command over Shizuku binder", tier = PowerTier.TIER_2_LOW, priv = PrivilegeLevel.SHIZUKU_ADB_SHELL))
        add(act("act_root_shell", BlockCategory.WEB_JSON_SHELL, "Run Root Shell Command", "Executes command in superuser su shell", tier = PowerTier.TIER_2_LOW, priv = PrivilegeLevel.SUPERUSER_ROOT))
        add(act("act_eval_js", BlockCategory.WEB_JSON_SHELL, "Run JavaScript Transform", "Runs sandboxed JavaScript data transformation", group = ActionGroup.JAVASCRIPT))

        addAll(buildCatalog(BlockCategory.AI_STEPS, NodeKind.AI_STEP, """
            act_ai_rewrite|AI Rewrite Tone|Rewrites draft into target tone; act_ai_translate|AI Translate Text|Translates text into target language; act_ai_reply_draft|AI Draft Reply|Generates context-aware reply
            act_ai_sentiment|AI Sentiment Score|Scores sentiment and urgency; act_ai_ner|AI Extract Entities|Extracts people, dates, amounts; act_ai_digest_notifs|AI Digest Notifications|Summarizes batched notifications
            act_ai_extract_event|AI Parse Calendar Event|Extracts event title and time; act_ai_checklist|AI Generate Checklist|Converts notes to action items; act_ai_route|AI Semantic Router|Chooses branch by intent
            act_ai_similarity|AI Semantic Similarity|Computes text similarity score; act_ai_redact_pii|AI Redact PII|Masks phone/email secrets; act_ai_nl_to_sql|AI Natural Language Query|Converts prompt to query
            act_ai_code_explain|AI Explain Snippet|Explains code or stack traces; act_ai_meeting_notes|AI Structure Notes|Organizes transcript notes; act_ai_anomaly|AI Detect Anomaly|Flags unusual patterns; act_ai_json_repair|AI Repair Malformed JSON|Fixes broken JSON
        """, tier = PowerTier.TIER_2_LOW))
        add(act("act_ai_ocr_vision", BlockCategory.AI_STEPS, "AI Vision OCR", "Reads complex receipts, signs, or screenshots via VLM", tier = PowerTier.TIER_3_HIGH, kind = NodeKind.AI_STEP))
        add(act("act_ai_describe_image", BlockCategory.AI_STEPS, "AI Describe Image", "Generates structured description of an image or screenshot", tier = PowerTier.TIER_3_HIGH, kind = NodeKind.AI_STEP))
        add(act("act_ai_voice_parse", BlockCategory.AI_STEPS, "AI Parse Voice Intent", "Extracts structured intent and slots from voice transcript", tier = PowerTier.TIER_2_LOW, group = ActionGroup.VOICE, kind = NodeKind.AI_STEP))
        add(act("act_ai_tts_neural", BlockCategory.AI_STEPS, "AI Neural Voice Reply", "Synthesizes natural neural speech response", tier = PowerTier.TIER_2_LOW, group = ActionGroup.SPEECH, kind = NodeKind.AI_STEP))

        addAll(buildCatalog(BlockCategory.PLUGINS, NodeKind.PLUGIN, """
            plg_tasker_action|Tasker Action Bridge|Runs Tasker action plugin; plg_ha_service|Home Assistant Service|Calls Home Assistant service; plg_termux_exec|Termux Run Script|Executes Termux script
            plg_termux_widget|Termux Shortcut|Triggers Termux:Widget task; plg_kustom_var|Kustom Send Variable|Pushes variables to KLWP/KWGT; plg_join_push|Join Push Message|Sends push via Join
            plg_ifttt_maker|IFTTT Maker Webhook|Fires IFTTT Maker event; plg_zapier_hook|Zapier Catch Hook|Posts payload to Zapier hook; plg_n8n_trigger|n8n Workflow Webhook|Invokes n8n webhook
            plg_obsidian_note|Obsidian Append Note|Appends markdown to Obsidian note; plg_notion_row|Notion Add Database Row|Creates Notion database row
        """).map { it.copy(isAction = true) })
        addAll(buildCatalog(BlockCategory.PLUGINS, NodeKind.PLUGIN, "plg_tasker_condition|Tasker Condition Bridge|Evaluates Tasker state plugin; plg_ha_state|Home Assistant Entity State|Checks HA entity state; plg_mqtt_condition|MQTT Retained Value|Checks retained MQTT value").map { it.copy(isCondition = true) })
        addAll(buildCatalog(BlockCategory.PLUGINS, NodeKind.PLUGIN, "plg_locale_event|Locale Plugin Event|Receives Locale event broadcasts; plg_ha_event|Home Assistant Event|Triggers on HA WebSocket events; plg_mqtt_subscribe|MQTT Topic Trigger|Fires on MQTT topic message; plg_autonotif_hook|AutoNotification Intercept|Receives notification plugin events").map { it.copy(isTrigger = true) })
        add(BlockDefinition("plg_autoinput_ui", BlockCategory.PLUGINS, NodeKind.PLUGIN, "AutoInput UI Plugin", "Delegates UI automation to AutoInput-compatible plugin", isAction = true, powerTier = PowerTier.TIER_3_HIGH, requiredPrivilege = PrivilegeLevel.ACCESSIBILITY_SERVICE))
        add(BlockDefinition("plg_autovoice_cmd", BlockCategory.PLUGINS, NodeKind.PLUGIN, "AutoVoice Command Trigger", "Fires when AutoVoice recognizes a voice phrase", isTrigger = true, powerTier = PowerTier.TIER_2_LOW, actionGroup = ActionGroup.VOICE))
    }

    private val blocks: List<BlockDefinition> by lazy {
        (coreBlocks() + buildSystemSettingBlocks() + buildDomainBlocks()).distinctBy { it.key }
    }
    private val byKey: Map<String, BlockDefinition> by lazy { blocks.associateBy { it.key } }

    fun allBlocks(): List<BlockDefinition> = blocks

    fun getByKey(key: String): BlockDefinition? = byKey[key]

    fun search(query: String = "", category: BlockCategory? = null, kindFilter: NodeKind? = null): List<BlockDefinition> {
        val q = query.trim().lowercase()
        return blocks.filter { block ->
            val matchesCat = category == null || block.category == category
            val matchesKind = kindFilter == null || block.defaultKind == kindFilter || when (kindFilter) {
                NodeKind.TRIGGER -> block.isTrigger
                NodeKind.CONDITION -> block.isCondition
                NodeKind.ACTION -> block.isAction
                else -> false
            }
            val matchesQuery = q.isEmpty() || block.key.lowercase().contains(q) ||
                block.titleEn.lowercase().contains(q) || block.descriptionEn.lowercase().contains(q)
            matchesCat && matchesKind && matchesQuery
        }
    }

    fun resolveAppLabel(context: Context?, packageName: String): String {
        if (context == null || packageName.isBlank()) return packageName
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().ifBlank { packageName }
        } catch (_: Exception) {
            packageName
        }
    }
}
