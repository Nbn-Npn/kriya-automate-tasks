package com.automatetasks.app.core.plugins

import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.registry.BlockDefinition

data class AppConnectorPlugin(
    val id: String,
    val name: String,
    val packageName: String,
    val accentColorHex: Long,
    val category: String,
    val descriptionEn: String,
    val sizeLabel: String,
    val providedBlocks: List<BlockDefinition>,
)

object AppConnectorRegistry {

    private fun connectorTrigger(
        key: String,
        title: String,
        description: String,
        packageName: String,
        tier: PowerTier = PowerTier.TIER_1_ZERO,
        privilege: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
        extraParams: Map<String, String> = emptyMap(),
    ) = BlockDefinition(
        key = key,
        category = BlockCategory.PLUGINS,
        defaultKind = NodeKind.TRIGGER,
        titleEn = title,
        descriptionEn = description,
        isTrigger = true,
        powerTier = tier,
        requiredPrivilege = privilege,
        defaultParameters = buildMap {
            put(AstParameterKeys.PACKAGE_NAME, packageName)
            putAll(extraParams)
        },
    )

    private fun connectorAction(
        key: String,
        title: String,
        description: String,
        packageName: String,
        supportsRestore: Boolean = false,
        tier: PowerTier = PowerTier.TIER_1_ZERO,
        privilege: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX,
        extraParams: Map<String, String> = emptyMap(),
    ) = BlockDefinition(
        key = key,
        category = BlockCategory.PLUGINS,
        defaultKind = NodeKind.ACTION,
        titleEn = title,
        descriptionEn = description,
        isAction = true,
        supportsRestore = supportsRestore,
        powerTier = tier,
        requiredPrivilege = privilege,
        defaultParameters = buildMap {
            put(AstParameterKeys.PACKAGE_NAME, packageName)
            putAll(extraParams)
        },
    )

    private val connectors: List<AppConnectorPlugin> = listOf(
        AppConnectorPlugin(
            id = "conn_instagram",
            name = "Instagram",
            packageName = "com.instagram.android",
            accentColorHex = 0xFFE1306C,
            category = "Social",
            descriptionEn = "React to Instagram DMs, archive stories/media, launch Reels or profiles, and mute notifications during Focus.",
            sizeLabel = "142 KB",
            providedBlocks = listOf(
                connectorTrigger(
                    key = "trg_instagram_dm",
                    title = "On DM Notification",
                    description = "Triggers when an Instagram direct message notification arrives",
                    packageName = "com.instagram.android",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
                connectorAction(
                    key = "act_instagram_archive_media",
                    title = "Auto-Archive Story/Media",
                    description = "Archives recent Instagram story or media exports locally",
                    packageName = "com.instagram.android",
                ),
                connectorAction(
                    key = "act_instagram_open_target",
                    title = "Open Reels/Profile",
                    description = "Launches Instagram directly to Reels or a specified profile handle",
                    packageName = "com.instagram.android",
                    extraParams = mapOf("target" to "reels"),
                ),
                connectorAction(
                    key = "act_instagram_mute_focus",
                    title = "Mute During Focus",
                    description = "Silences Instagram notifications while Focus mode is active",
                    packageName = "com.instagram.android",
                    supportsRestore = true,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_slack",
            name = "Slack",
            packageName = "com.Slack",
            accentColorHex = 0xFF4A154B,
            category = "Team Chat",
            descriptionEn = "Post Slack channel webhooks, update away or focus status, and trigger flows from workspace mentions.",
            sizeLabel = "168 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_slack_post_webhook",
                    title = "Post Channel Webhook",
                    description = "Sends a formatted message to a Slack incoming webhook URL",
                    packageName = "com.Slack",
                    extraParams = mapOf(AstParameterKeys.URL to "", "text" to ""),
                ),
                connectorAction(
                    key = "act_slack_set_status",
                    title = "Set Away/Focus Status",
                    description = "Updates your Slack presence and custom status text",
                    packageName = "com.Slack",
                    supportsRestore = true,
                    extraParams = mapOf("status" to "away", "statusText" to "In Focus"),
                ),
                connectorTrigger(
                    key = "trg_slack_mention",
                    title = "On Mention Notification",
                    description = "Triggers when a Slack mention or direct ping notification appears",
                    packageName = "com.Slack",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_discord",
            name = "Discord",
            packageName = "com.discord",
            accentColorHex = 0xFF5865F2,
            category = "Community",
            descriptionEn = "Dispatch Discord webhook embeds, watch for server pings, and toggle voice mute quickly.",
            sizeLabel = "156 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_discord_webhook_embed",
                    title = "Send Discord Webhook Embed",
                    description = "Posts a rich embed payload to a Discord channel webhook",
                    packageName = "com.discord",
                    extraParams = mapOf(AstParameterKeys.URL to "", "title" to "", "content" to ""),
                ),
                connectorTrigger(
                    key = "trg_discord_server_ping",
                    title = "On Server Ping",
                    description = "Triggers when a Discord server mention or role ping arrives",
                    packageName = "com.discord",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
                connectorAction(
                    key = "act_discord_toggle_mute",
                    title = "Toggle Voice Mute",
                    description = "Toggles voice microphone mute state inside Discord",
                    packageName = "com.discord",
                    supportsRestore = true,
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_telegram",
            name = "Telegram",
            packageName = "org.telegram.messenger",
            accentColorHex = 0xFF0088CC,
            category = "Messaging",
            descriptionEn = "Send automated Telegram bot messages and react when monitored channels post updates.",
            sizeLabel = "134 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_telegram_send_bot",
                    title = "Send Bot Message",
                    description = "Sends a message via Telegram Bot API to a chat or channel ID",
                    packageName = "org.telegram.messenger",
                    extraParams = mapOf("chatId" to "", "text" to ""),
                ),
                connectorTrigger(
                    key = "trg_telegram_channel_update",
                    title = "On Channel Update",
                    description = "Triggers when a Telegram channel update notification is received",
                    packageName = "org.telegram.messenger",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_whatsapp",
            name = "WhatsApp",
            packageName = "com.whatsapp",
            accentColorHex = 0xFF25D366,
            category = "Messaging",
            descriptionEn = "Trigger on incoming WhatsApp messages, send quick replies, and automate media backups.",
            sizeLabel = "148 KB",
            providedBlocks = listOf(
                connectorTrigger(
                    key = "trg_whatsapp_message",
                    title = "On Message Notification",
                    description = "Triggers when a new WhatsApp message notification arrives",
                    packageName = "com.whatsapp",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
                connectorAction(
                    key = "act_whatsapp_quick_reply",
                    title = "Quick Reply Action",
                    description = "Dispatches an inline quick reply to the active WhatsApp notification",
                    packageName = "com.whatsapp",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                    extraParams = mapOf("replyText" to ""),
                ),
                connectorTrigger(
                    key = "trg_whatsapp_backup_media",
                    title = "Backup Media Trigger",
                    description = "Triggers when new WhatsApp media files are ready to back up",
                    packageName = "com.whatsapp",
                    tier = PowerTier.TIER_2_LOW,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_notion",
            name = "Notion",
            packageName = "notion.id",
            accentColorHex = 0xFF2F3437,
            category = "Productivity",
            descriptionEn = "Append structured blocks to Notion pages and capture quick notes into your databases.",
            sizeLabel = "128 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_notion_append_block",
                    title = "Append Page Block",
                    description = "Appends a text or to-do block to a target Notion page",
                    packageName = "notion.id",
                    extraParams = mapOf("pageId" to "", "content" to ""),
                ),
                connectorAction(
                    key = "act_notion_quick_note",
                    title = "Create Quick Note Entry",
                    description = "Creates a new database note entry in Notion",
                    packageName = "notion.id",
                    extraParams = mapOf("databaseId" to "", "title" to "", "body" to ""),
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_github",
            name = "GitHub",
            packageName = "com.github.android",
            accentColorHex = 0xFF24292E,
            category = "Developer",
            descriptionEn = "Listen to GitHub release or pull request webhooks and file issues directly from automations.",
            sizeLabel = "152 KB",
            providedBlocks = listOf(
                connectorTrigger(
                    key = "trg_github_release_pr",
                    title = "On Release/PR Webhook",
                    description = "Triggers when a GitHub release or pull request webhook payload arrives",
                    packageName = "com.github.android",
                    extraParams = mapOf("repository" to "", "eventType" to "release"),
                ),
                connectorAction(
                    key = "act_github_create_issue",
                    title = "Create Issue Action",
                    description = "Opens a new issue on a GitHub repository via API",
                    packageName = "com.github.android",
                    extraParams = mapOf("repository" to "", "title" to "", "body" to ""),
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_spotify",
            name = "Spotify",
            packageName = "com.spotify.music",
            accentColorHex = 0xFF1DB954,
            category = "Media",
            descriptionEn = "Launch your Liked Songs playlist or pause Spotify playback with automatic volume restoration.",
            sizeLabel = "120 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_spotify_play_liked",
                    title = "Play Liked Playlist",
                    description = "Starts playback of your Spotify Liked Songs collection",
                    packageName = "com.spotify.music",
                ),
                connectorAction(
                    key = "act_spotify_pause_restore_volume",
                    title = "Pause & Restore Volume",
                    description = "Pauses Spotify playback and restores previous media volume level",
                    packageName = "com.spotify.music",
                    supportsRestore = true,
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_home_assistant",
            name = "Home Assistant",
            packageName = "io.homeassistant.companion.android",
            accentColorHex = 0xFF03A9F4,
            category = "Smart Home",
            descriptionEn = "Invoke Home Assistant services via webhook and trigger phone automations from smart home sensors.",
            sizeLabel = "174 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_ha_call_service",
                    title = "Call HA Service Webhook",
                    description = "Calls a Home Assistant domain/service endpoint over HTTP",
                    packageName = "io.homeassistant.companion.android",
                    extraParams = mapOf(AstParameterKeys.URL to "", "domain" to "light", "service" to "toggle"),
                ),
                connectorTrigger(
                    key = "trg_ha_sensor_event",
                    title = "On Sensor Event",
                    description = "Triggers when a Home Assistant sensor state webhook event is received",
                    packageName = "io.homeassistant.companion.android",
                    extraParams = mapOf("entityId" to ""),
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_gcal",
            name = "Google Calendar",
            packageName = "com.google.android.calendar",
            accentColorHex = 0xFF4285F4,
            category = "Calendar",
            descriptionEn = "Prepare your device before upcoming calendar events and create instant Focus time blocks.",
            sizeLabel = "118 KB",
            providedBlocks = listOf(
                connectorTrigger(
                    key = "trg_gcal_event_soon",
                    title = "On Event Starting Soon",
                    description = "Triggers a configured number of minutes before a Google Calendar event starts",
                    packageName = "com.google.android.calendar",
                    extraParams = mapOf("leadMinutes" to "10"),
                ),
                connectorAction(
                    key = "act_gcal_create_focus_block",
                    title = "Create Focus Block",
                    description = "Inserts a timed Focus block event into your Google Calendar",
                    packageName = "com.google.android.calendar",
                    extraParams = mapOf("durationMinutes" to "45", "title" to "Focus Session"),
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_gmail",
            name = "Gmail",
            packageName = "com.google.android.gm",
            accentColorHex = 0xFFEA4335,
            category = "Email",
            descriptionEn = "Trigger on incoming Gmail notifications, open your inbox, or compose pre-filled emails.",
            sizeLabel = "124 KB",
            providedBlocks = listOf(
                connectorTrigger(
                    key = "trg_gmail_received",
                    title = "On Email Received",
                    description = "Triggers when a new Gmail message notification arrives",
                    packageName = "com.google.android.gm",
                    privilege = PrivilegeLevel.ACCESSIBILITY_SERVICE,
                ),
                connectorAction(
                    key = "act_gmail_compose",
                    title = "Compose Email",
                    description = "Opens Gmail compose with recipient, subject, and body pre-filled",
                    packageName = "com.google.android.gm",
                    extraParams = mapOf("to" to "", "subject" to "", "body" to ""),
                ),
                connectorAction(
                    key = "act_gmail_open_inbox",
                    title = "Open Gmail Inbox",
                    description = "Launches Gmail directly to your inbox",
                    packageName = "com.google.android.gm",
                ),
            ),
        ),
        AppConnectorPlugin(
            id = "conn_gdrive",
            name = "Google Drive",
            packageName = "com.google.android.apps.docs",
            accentColorHex = 0xFF0F9D58,
            category = "Cloud Storage",
            descriptionEn = "Search Google Drive files and share or upload notes and captures directly to Drive.",
            sizeLabel = "132 KB",
            providedBlocks = listOf(
                connectorAction(
                    key = "act_gdrive_open_search",
                    title = "Search Drive Files",
                    description = "Opens Google Drive search for a filename or query",
                    packageName = "com.google.android.apps.docs",
                    extraParams = mapOf("query" to ""),
                ),
                connectorAction(
                    key = "act_gdrive_upload_note",
                    title = "Upload Note to Drive",
                    description = "Shares text or captured content directly to Google Drive",
                    packageName = "com.google.android.apps.docs",
                    extraParams = mapOf("title" to "Kriya Note", "text" to ""),
                ),
            ),
        ),
    )

    private val connectorsById: Map<String, AppConnectorPlugin> = connectors.associateBy { it.id }

    fun allConnectors(): List<AppConnectorPlugin> = connectors

    fun getById(id: String): AppConnectorPlugin? = connectorsById[id]

    fun blocksForInstalled(installedIds: Set<String>): List<BlockDefinition> {
        if (installedIds.isEmpty()) return emptyList()
        return connectors
            .filter { it.id in installedIds }
            .flatMap { it.providedBlocks }
    }
}
