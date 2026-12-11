package com.automatetasks.app.templates

import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstParameterKeys as K
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.PrivilegeLevel
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.TriggerSpec

enum class TemplateCategory {
    BATTERY_CHARGING,
    DRIVING_COMMUTE,
    WORK_FOCUS,
    SLEEP_NIGHT,
    SMART_HOME_WEBHOOKS,
    FILE_HYGIENE,
    NOTIFICATION_AI,
}

data class StarterTemplate(
    val templateId: String,
    val category: TemplateCategory,
    val titles: Map<String, String>,
    val summaries: Map<String, String>,
    val requiredPrivilege: PrivilegeLevel,
    val placeholders: List<String>,
    val buildAst: (Map<String, String>) -> AutomationRuleAST,
) {
    private fun pick(map: Map<String, String>, langTag: String): String {
        val code = langTag.trim().lowercase().substringBefore('-').substringBefore('_')
        return map[if (code == "iw") "he" else code] ?: map["en"] ?: map.values.firstOrNull().orEmpty()
    }

    fun localizedTitle(langTag: String): String = pick(titles, langTag)
    fun localizedSummary(langTag: String): String = pick(summaries, langTag)
}

object StarterTemplatesCatalog {
    private fun l(en: String, de: String, ar: String, he: String) = mapOf("en" to en, "de" to de, "ar" to ar, "he" to he)
    private fun p(args: Map<String, String>, key: String, fallback: String) = args[key]?.takeIf { it.isNotBlank() } ?: fallback
    private fun trg(id: String, key: String, vararg ps: Pair<String, String>) = TriggerSpec(id, key, ps.toMap(), CanvasPosition(64f, 80f))
    private fun cnd(id: String, key: String, vararg ps: Pair<String, String>, neg: Boolean = false, tier: PowerTier = PowerTier.TIER_1_ZERO, y: Float = 220f) =
        ConstraintSpec(id, key, LogicOperator.AND, neg, tier, ps.toMap(), CanvasPosition(64f, y))
    private fun n(id: String, key: String, vararg ps: Pair<String, String>, restore: Boolean = false, kind: NodeKind = NodeKind.ACTION, group: ActionGroup = ActionGroup.NORMAL) =
        DagNode(id, kind, key, ps.toMap(), restoreOnDeactivate = restore, actionGroup = group)
    private fun set(id: String, key: String, sk: String, sv: String) = n(id, key, K.SETTING_KEY to sk, K.SETTING_VALUE to sv, restore = true)
    private fun ai(id: String, key: String, prompt: String, vararg extra: Pair<String, String>, group: ActionGroup = ActionGroup.NORMAL) =
        DagNode(id, NodeKind.AI_STEP, key, extra.toMap() + (K.PROMPT to prompt), actionGroup = group)

    private fun seqDag(vararg steps: DagNode): RootDAGNode {
        val nodes = steps.mapIndexed { idx, node -> node.copy(position = CanvasPosition(340f + idx * 240f, 140f)) }
        return RootDAGNode(listOf(nodes.first().id), nodes, nodes.zipWithNext { a, b -> DagEdge(a.id, b.id) })
    }

    private fun branchDag(cond: DagNode, onTrue: DagNode, onFalse: DagNode): RootDAGNode {
        val c = cond.copy(kind = NodeKind.CONDITION, position = CanvasPosition(340f, 140f))
        val t = onTrue.copy(position = CanvasPosition(600f, 60f))
        val f = onFalse.copy(position = CanvasPosition(600f, 240f))
        return RootDAGNode(listOf(c.id), listOf(c, t, f), listOf(DagEdge(c.id, t.id, "true"), DagEdge(c.id, f.id, "false")))
    }

    private fun aiBranchDag(aiStep: DagNode, cond: DagNode, onTrue: DagNode, onFalse: DagNode): RootDAGNode {
        val a = aiStep.copy(position = CanvasPosition(340f, 140f))
        val c = cond.copy(kind = NodeKind.CONDITION, position = CanvasPosition(580f, 140f))
        val t = onTrue.copy(position = CanvasPosition(840f, 60f))
        val f = onFalse.copy(position = CanvasPosition(840f, 240f))
        return RootDAGNode(listOf(a.id), listOf(a, c, t, f), listOf(DagEdge(a.id, c.id), DagEdge(c.id, t.id, "true"), DagEdge(c.id, f.id, "false")))
    }

    private fun forkDag(branches: List<DagNode>, tail: DagNode? = null): RootDAGNode {
        val fork = DagNode("fork", NodeKind.FORK, "flw_fork_parallel", position = CanvasPosition(340f, 140f))
        val mid = branches.mapIndexed { idx, node -> node.copy(position = CanvasPosition(580f, 50f + idx * 130f)) }
        val join = DagNode("join", NodeKind.JOIN, "flw_join_sync", position = CanvasPosition(820f, 140f))
        val end = tail?.copy(position = CanvasPosition(1060f, 140f))
        val nodes = buildList { add(fork); addAll(mid); add(join); if (end != null) add(end) }
        val edges = buildList {
            mid.forEachIndexed { i, m -> add(DagEdge(fork.id, m.id, "branch_${i + 1}")); add(DagEdge(m.id, join.id, "join")) }
            if (end != null) add(DagEdge(join.id, end.id))
        }
        return RootDAGNode(listOf(fork.id), nodes, edges)
    }

    private fun tpl(
        cat: TemplateCategory, id: String, ti: Map<String, String>, su: Map<String, String>,
        priv: PrivilegeLevel = PrivilegeLevel.STANDARD_SANDBOX, ph: List<String> = emptyList(),
        tr: (Map<String, String>) -> TriggerSpec, cs: (Map<String, String>) -> List<ConstraintSpec> = { emptyList() },
        graph: (Map<String, String>) -> RootDAGNode,
    ) = StarterTemplate(id, cat, ti, su, priv, ph) { args ->
        AutomationRuleAST(id, RuleMetadata(ti.getValue("en"), su.getValue("en"), cat.name), listOf(tr(args)), cs(args), graph(args))
    }

    private val templates: List<StarterTemplate> = listOf(
        // BATTERY_CHARGING (8)
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_charge_80_alert",
            l("80% Charge Limit Alert", "80-%-Ladelimit-Hinweis", "تنبيه حد الشحن 80%", "התראת גבול טעינה 80%"),
            l("Alerts when charging reaches 80% to preserve battery health.", "Warnt bei 80 % Akkustand zum Schutz der Batterie.", "ينبهك عند وصول الشحن إلى 80% للحفاظ على البطارية.", "מתריע בהגעה ל-80% סוללה לשמירה על חיי הסוללה."),
            tr = { trg("t1", "trg_battery_level", "threshold" to "80") }, cs = { listOf(cnd("c1", "cnd_charging")) },
            graph = { branchDag(n("c_hi", "flw_if_condition", K.BRANCH_EXPRESSION to "battery >= 80"), n("a1", "act_notification_show", "title" to "Unplug Charger (80%)"), n("a2", "act_toast_flash", "message" to "Charging progressing")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_low_20_saver",
            l("20% Low Battery Saver", "20-%-Energiesparmodus", "موفر البطارية عند 20%", "חיסכון בסוללה ב-20%"),
            l("Enables Battery Saver, Dark Mode, and dims screen below 20%.", "Aktiviert Energiesparer, Dunkelmodus und dimmt unter 20 %.", "يفعّل موفر الطاقة والوضع الداكن ويخفض السطوع تحت 20%.", "מפעיל חיסכון בסוללה, מצב כהה ומעמעם מסך מתחת ל-20%."),
            tr = { trg("t1", "trg_battery_low", "threshold" to "20") },
            graph = { seqDag(set("a1", "act_battery_saver", "low_power", "1"), set("a2", "act_dark_mode", "ui_night_mode", "2"), set("a3", "act_brightness", "screen_brightness", "64")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_overheat_guard",
            l("Overheat Charging Guard", "Überhitzungsschutz beim Laden", "حماية الحرارة أثناء الشحن", "הגנת התחממות בטעינה"),
            l("Dims display and stops YouTube if battery overheats while charging.", "Dimmt Display und stoppt YouTube bei Überhitzung.", "يخفض السطوع ويوقف يوتيوب عند ارتفاع حرارة البطارية.", "מעמעם מסך וסוגר את YouTube בעת התחממות."),
            PrivilegeLevel.SHIZUKU_ADB_SHELL, tr = { trg("t1", "trg_battery_temp_high") }, cs = { listOf(cnd("c1", "cnd_charging")) },
            graph = { forkDag(listOf(set("a1", "act_brightness", "screen_brightness", "45"), n("a2", "act_kill_app", K.PACKAGE_NAME to "com.google.android.youtube")), n("a3", "act_heads_up_banner", "title" to "Battery overheating: cooling active")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_full_chime",
            l("Full Charge Voice Chime", "Sprachansage bei vollem Akku", "تنبيه صوتي عند اكتمال الشحن", "הכרזה קולית בסוללה מלאה"),
            l("Speaks a reminder when battery reaches 100% during daytime.", "Sagt tagsüber Bescheid, wenn der Akku 100 % erreicht.", "ينطق تذكيراً نهاراً عندما تصل البطارية إلى 100%.", "משמיע תזכורת קולית כשהסוללה מגיעה ל-100% ביום."),
            tr = { trg("t1", "trg_battery_full") }, cs = { listOf(cnd("c1", "cnd_time_window", "start" to "08:00", "end" to "22:00")) },
            graph = { seqDag(n("a1", "act_tts_say", "text" to "Battery is fully charged", group = ActionGroup.SPEECH), n("a2", "act_notification_show", "title" to "Battery 100%")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_wireless_night_charge",
            l("Night Desk Wireless Charge", "Nacht-Lademodus am Schreibtisch", "شحن ليلي صامت", "טעינת לילה שקטה"),
            l("Activates DND and low brightness when plugged in at night.", "Aktiviert Bitte nicht stören und dimmt nachts beim Laden.", "يفعّل عدم الإزعاج ويخفض الإضاءة عند الشحن ليلاً.", "מפעיל נא לא להפריע ומנמיך בהירות בטעינת לילה."),
            tr = { trg("t1", "trg_charging_state", "state" to "plugged") }, cs = { listOf(cnd("c1", "cnd_time_window", "start" to "22:30", "end" to "06:30")) },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "priority"), set("a2", "act_brightness", "screen_brightness", "20")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_critical_5_sos",
            l("5% Critical SOS Location SMS", "5-%-Notfall-SMS mit Standort", "رسالة موقع طارئة عند 5%", "הודעת מיקום חירום ב-5%"),
            l("Sends last GPS coordinates via SMS before battery dies at 5%.", "Sendet bei 5 % Akku per SMS die letzte GPS-Position.", "يرسل إحداثيات GPS برسالة نصية قبل نفاد البطارية.", "שולח מיקום GPS בהודעה לפני שהסוללה נגמרת ב-5%."),
            ph = listOf("emergencyPhone"), tr = { trg("t1", "trg_battery_level", "threshold" to "5") }, cs = { listOf(cnd("c1", "cnd_battery_below", "threshold" to "6")) },
            graph = { a -> seqDag(n("a1", "act_get_gps_location"), n("a2", "act_send_sms", "to" to p(a, "emergencyPhone", "+15550100"), "body" to "Battery at 5%, last location attached")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_usb_stay_awake",
            l("USB Dev Stay Awake", "Display beim USB-Laden wach halten", "إبقاء الشاشة نشطة عند شحن USB", "השארת מסך ער בטעינת USB"),
            l("Keeps screen awake while plugged in on trusted home Wi-Fi.", "Hält das Display beim Laden im Heim-WLAN wach.", "يبقي الشاشة مضاءة أثناء الشحن على شبكة المنزل.", "משאיר מסך דולק בזמן טעינה ברשת הביתית."),
            tr = { trg("t1", "trg_charging_state", "source" to "usb") }, cs = { listOf(cnd("c1", "cnd_wifi_connected", tier = PowerTier.TIER_2_LOW)) },
            graph = { seqDag(set("a1", "act_stay_awake_charging", "stay_on_while_plugged_in", "1"), n("a2", "act_toast_flash", "message" to "Stay awake active")) }),
        tpl(TemplateCategory.BATTERY_CHARGING, "bat_unplug_restore",
            l("Unplug Radio & Sync Restore", "Funkmodule beim Abstecken prüfen", "ضبط الشبكات عند فصل الشاحن", "רענון קישוריות בניתוק מטען"),
            l("Ensures Wi-Fi and Bluetooth are cleanly restored on unplug.", "Stellt WLAN und Bluetooth beim Abziehen sauber wieder her.", "يضبط الواي فاي والبلوتوث تلقائياً عند فصل الشاحن.", "משחזר Wi-Fi ו-Bluetooth בצורה מסודרת בניתוק המטען."),
            tr = { trg("t1", "trg_charging_state", "state" to "unplugged") },
            graph = { seqDag(set("a1", "act_wifi_toggle", "wifi_enabled", "true"), set("a2", "act_bt_toggle", "bluetooth_enabled", "true"), n("a3", "act_toast_flash", "message" to "Unplugged profile active")) }),

        // DRIVING_COMMUTE (8)
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_car_bt_launch",
            l("Car Bluetooth Maps & Spotify", "Auto-Bluetooth: Maps & Spotify", "بلوتوث السيارة: الخرائط وسبوتيفاي", "בלוטות' רכב: מפות וספוטיפיי"),
            l("Sets media volume and launches Google Maps + Spotify in parallel.", "Stellt Medienlautstärke ein und startet Maps & Spotify.", "يضبط صوت الوسائط ويفتح خرائط جوجل وسبوتيفاي معاً.", "מכוון עוצמת מדיה ופותח מפות Google וספוטיפיי במקביל."),
            ph = listOf("carBtName"), tr = { a -> trg("t1", "trg_bt_connected", "device" to p(a, "carBtName", "Car Audio")) },
            graph = { forkDag(listOf(set("a1", "act_volume_media", "volume_music", "85"), n("a2", "act_launch_app", K.PACKAGE_NAME to "com.google.android.apps.maps"), n("a3", "act_launch_app", K.PACKAGE_NAME to "com.spotify.music"))) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_android_auto_dnd",
            l("Android Auto Driving DND", "Android Auto: Bitte nicht stören", "عدم الإزعاج مع Android Auto", "נא לא להפריע ב-Android Auto"),
            l("Silences distracting alerts and raises ring volume on Android Auto.", "Aktiviert DND und erhöht Klingelton bei Android Auto.", "يفعّل عدم الإزعاج ويرفع الرنين أثناء القيادة.", "מפעיל נא לא להפריע ומגביר צלצול בחיבור Android Auto."),
            tr = { trg("t1", "trg_android_auto") },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "alarms"), set("a2", "act_volume_ring", "volume_ring", "80")) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_whatsapp_tts",
            l("Driving WhatsApp Read-Aloud", "WhatsApp beim Fahren vorlesen", "قراءة رسائل واتساب أثناء القيادة", "הקראת הודעות WhatsApp בנהיגה"),
            l("Summarizes incoming WhatsApp notifications with AI and speaks them.", "Fasst WhatsApp-Nachrichten per KI zusammen und liest vor.", "يلخص إشعارات واتساب بالذكاء الاصطناعي ويقرؤها صوتياً.", "מסכם התראות WhatsApp עם בינה מלאכותית ומקריא בקול."),
            tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.whatsapp") }, cs = { listOf(cnd("c1", "cnd_activity_driving", tier = PowerTier.TIER_2_LOW)) },
            graph = { seqDag(ai("a1", "act_ai_summarize", "Summarize sender and message in one short spoken sentence."), n("a2", "act_tts_say", "text" to "{summary}", group = ActionGroup.SPEECH)) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_incoming_call_sms",
            l("Driving Call Auto-Reply SMS", "Anruf beim Fahren per SMS ablehnen", "رفض المكالمة برسالة أثناء القيادة", "דחיית שיחה בהודעה בנהיגה"),
            l("Declines incoming calls while driving and texts a busy reply.", "Lehnt Anrufe beim Fahren ab und sendet eine SMS-Antwort.", "يرفض المكالمات الواردة أثناء القيادة ويرسل رداً نصياً.", "דוחה שיחות נכנסות בנהיגה ושולח הודעת SMS אוטומטית."),
            ph = listOf("replyText"), tr = { trg("t1", "trg_call_incoming") }, cs = { listOf(cnd("c1", "cnd_activity_driving", tier = PowerTier.TIER_2_LOW)) },
            graph = { a -> seqDag(n("a1", "act_reject_call_sms", "message" to p(a, "replyText", "Driving right now, I will call you back soon.")), n("a2", "act_toast_flash", "message" to "Auto-replied while driving")) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_commute_eta_home",
            l("Leave Work Commute SMS", "Feierabend-SMS beim Verlassen", "رسالة مغادرة العمل للمنزل", "הודעת יציאה מהעבודה הביתה"),
            l("Texts your partner when exiting the Work geofence in evening hours.", "Sendet beim Verlassen der Arbeit abends eine Info-SMS.", "يرسل رسالة نصية عند مغادرة نطاق العمل مساءً.", "שולח הודעה ביציאה מאזור העבודה בשעות הערב."),
            ph = listOf("partnerPhone"), tr = { trg("t1", "trg_geofence_exit", "zone" to "work") }, cs = { listOf(cnd("c1", "cnd_time_window", "start" to "16:30", "end" to "20:00")) },
            graph = { a -> seqDag(n("a1", "act_get_gps_location"), n("a2", "act_send_sms", "to" to p(a, "partnerPhone", "+15550199"), "body" to "Heading home now!")) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_parking_spot_pin",
            l("Save Parking Spot on Disconnect", "Parkplatz beim Aussteigen merken", "حفظ موقع الركن عند فصل السيارة", "שמירת מיקום חניה בניתוק"),
            l("Captures GPS & street address when Car Bluetooth disconnects.", "Speichert GPS und Adresse beim Trennen des Auto-Bluetooth.", "يحفظ إحداثيات وعنوان السيارة عند فصل البلوتوث.", "שומר GPS וכתובת רחוב כשבלוטות' הרכב מתנתק."),
            tr = { trg("t1", "trg_bt_disconnected") },
            graph = { seqDag(n("a1", "act_get_gps_location"), n("a2", "act_reverse_geocode"), n("a3", "act_notification_show", "title" to "Parked Spot Saved", "body" to "{address}")) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_wired_aux_music",
            l("Wired AUX Audio Auto-Play", "Kabel-AUX: Musik automatisch starten", "تشغيل الموسيقى عند توصيل السلك", "ניגון אוטומטי בחיבור כבל שמע"),
            l("Sets media volume and starts Spotify when wired audio is plugged.", "Setzt Medienlautstärke und startet Spotify bei Klinke/USB-C.", "يرفع صوت الوسائط ويشغل سبوتيفاي عند توصيل السماعة.", "מכוון עוצמת מדיה ומפעיל ספוטיפיי בחיבור אוזניות."),
            tr = { trg("t1", "trg_headset_wired") },
            graph = { seqDag(set("a1", "act_volume_media", "volume_music", "75"), n("a2", "act_launch_app", K.PACKAGE_NAME to "com.spotify.music"), n("a3", "act_media_play_pause")) }),
        tpl(TemplateCategory.DRIVING_COMMUTE, "drv_speed_camera_voice",
            l("Highway Speed Hands-Free", "Autobahn-Freisprechmodus", "وضع التحدث الحر على السرعة", "מצב דיבורית במהירות גבוהה"),
            l("Enables speakerphone on high GPS speed or flashes a reminder.", "Aktiviert Freisprechen bei hohem Tempo oder zeigt Hinweis.", "يفعّل مكبر الصوت عند السرعة العالية أو يعرض تنبيهاً.", "מפעיל רמקול במהירות גבוהה או מציג תזכורת."),
            tr = { trg("t1", "trg_gps_speed_high") },
            graph = { branchDag(n("c_spd", "flw_if_condition", K.BRANCH_EXPRESSION to "speedKmh >= 60"), set("a1", "act_speakerphone_toggle", "speakerphone", "true"), n("a2", "act_toast_flash", "message" to "City speed detected")) }),

        // WORK_FOCUS (8)
        tpl(TemplateCategory.WORK_FOCUS, "wrk_office_wifi_silent",
            l("Office Wi-Fi Focus Mute", "Büro-WLAN: Fokus & Stummschaltung", "كتم التركيز في واي فاي المكتب", "השתקת מיקוד ב-Wi-Fi משרדי"),
            l("Lowers ring volume and sets DND when connected to Office Wi-Fi.", "Senkt Klingelton und aktiviert DND im Büro-WLAN.", "يخفض الرنين ويفعّل عدم الإزعاج عند اتصال شبكة المكتب.", "מנמיך צלצול ומפעיל נא לא להפריע ברשת המשרד."),
            ph = listOf("officeSsid"), tr = { a -> trg("t1", "trg_wifi_connected", "ssid" to p(a, "officeSsid", "Corp-WiFi")) },
            graph = { seqDag(set("a1", "act_volume_ring", "volume_ring", "15"), set("a2", "act_dnd_mode", "dnd_mode", "priority")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_pomodoro_focus",
            l("One-Tap 25m Pomodoro Tile", "25-Min-Pomodoro per Kachel", "مؤقت بومودورو 25 دقيقة", "פומודורו 25 דקות בלחיצה"),
            l("Taps Quick Tile to enable DND and start a 25-minute timer.", "Aktiviert DND per Schnelleinstellung und startet 25-Min-Timer.", "يفعّل عدم الإزعاج ويبدأ مؤقت 25 دقيقة من الزر السريع.", "מפעיל נא לא להפריע וטיימר 25 דקות מאריח מהיר."),
            tr = { trg("t1", "trg_quick_tile") },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "alarms"), n("a2", "act_start_timer", "minutes" to "25", "label" to "Pomodoro Focus"), n("a3", "act_toast_flash", "message" to "25m focus started")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_meeting_calendar_mute",
            l("Calendar Meeting Auto-Mute", "Kalender-Meeting automatisch stumm", "كتم الصوت أثناء اجتماعات التقويم", "השתקה אוטומטית בפגישת יומן"),
            l("Enables DND and mutes media & ring volumes during meetings.", "Aktiviert DND und mutet Medien & Klingelton bei Terminen.", "يفعّل عدم الإزعاج ويكتم الوسائط والرنين أثناء الاجتماعات.", "מפעיל נא לא להפריע ומשתיק מדיה וצלצול בפגישות."),
            tr = { trg("t1", "trg_calendar_event") },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "none"), set("a2", "act_volume_media", "volume_music", "0"), set("a3", "act_volume_ring", "volume_ring", "0")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_deep_work_app_guard",
            l("Work Hours YouTube Blocker", "YouTube-Blocker in Arbeitszeit", "حظر يوتيوب أثناء ساعات العمل", "חסימת YouTube בשעות העבודה"),
            l("Force-stops YouTube if opened during configured work hours.", "Stoppt YouTube während der Arbeitszeit automatisch.", "يوقف تطبيق يوتيوب إذا فُتح خلال ساعات العمل.", "סוגר את YouTube אם נפתח במהלך שעות העבודה."),
            PrivilegeLevel.SHIZUKU_ADB_SHELL, tr = { trg("t1", "trg_app_launched", K.PACKAGE_NAME to "com.google.android.youtube") }, cs = { listOf(cnd("c1", "cnd_work_hours")) },
            graph = { seqDag(n("a1", "act_kill_app", K.PACKAGE_NAME to "com.google.android.youtube"), n("a2", "act_toast_flash", "message" to "Stay focused during work hours!")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_slack_vip_ping",
            l("Slack Urgent Triage", "Slack-Dringlichkeits-Triage", "فرز رسائل سلاك العاجلة", "מיון הודעות דחופות ב-Slack"),
            l("Classifies Slack alerts with AI to surface urgent pings or snooze.", "Klassifiziert Slack-Hinweise per KI in dringend/später.", "يصنّف إشعارات سلاك بالذكاء الاصطناعي للتنبيه أو التأجيل.", "מסווג התראות Slack עם בינה מלאכותית לדחוף או נודניק."),
            tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.Slack") }, cs = { listOf(cnd("c1", "cnd_work_hours")) },
            graph = { aiBranchDag(ai("a1", "act_ai_classify", "Classify Slack message as URGENT or NORMAL."), n("c_urg", "flw_if_condition", K.BRANCH_EXPRESSION to "class == 'URGENT'"), n("a2", "act_heads_up_banner", "title" to "Urgent Slack Message"), n("a3", "act_notif_snooze", "minutes" to "30")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_desk_nfc_checkin",
            l("Desk NFC Check-In & Chrome", "Schreibtisch-NFC: Check-in & Chrome", "تسجيل الحضور بـ NFC وكروم", "צ'ק-אין NFC במשרד ו-Chrome"),
            l("Scans desk NFC tag to open Chrome and post check-in webhook.", "Scannt NFC-Tag für Chrome-Start und Check-in-Webhook.", "يمسح بطاقة NFC لفتح كروم وإرسال ويب هوك الحضور.", "סורק תג NFC לפתיחת Chrome ושליחת Webhook נוכחות."),
            ph = listOf("checkinUrl"), tr = { trg("t1", "trg_nfc_scanned") },
            graph = { a -> forkDag(listOf(n("a1", "act_launch_app", K.PACKAGE_NAME to "com.android.chrome"), n("a2", "act_http_post", K.URL to p(a, "checkinUrl", "https://example.com/checkin")))) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_face_down_silence",
            l("Face-Down Instant DND", "Display nach unten = Stumm", "قلب الهاتف لكتم الإشعارات", "הפיכת מכשיר להשתקה מיידית"),
            l("Silences phone when placed face down on desk during work hours.", "Schaltet stumm, wenn das Handy im Büro umgedreht liegt.", "يفعّل عدم الإزعاج عند وضع الهاتف مقلوباً وقت العمل.", "מפעיל נא לא להפריע כשהמכשיר מונח הפוך בעבודה."),
            tr = { trg("t1", "trg_face_down") }, cs = { listOf(cnd("c1", "cnd_work_hours")) },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "priority"), n("a2", "act_vibrate_pattern", "pattern" to "0,60")) }),
        tpl(TemplateCategory.WORK_FOCUS, "wrk_standup_notes_sync",
            l("End-of-Day Obsidian Log", "Tagesabschluss in Obsidian", "ملخص نهاية اليوم في أوبسيديان", "סיכום סוף יום ל-Obsidian"),
            l("Queries today's calendar events at 18:00 and appends to Obsidian.", "Fragt Termine um 18:00 ab und schreibt nach Obsidian.", "يجلب مواعيد اليوم الساعة 18:00 ويحفظها في أوبسيديان.", "שולף פגישות ב-18:00 ומוסיף ליומן ב-Obsidian."),
            ph = listOf("vaultPath"), tr = { trg("t1", "trg_time_exact", "time" to "18:00") }, cs = { listOf(cnd("c1", "cnd_day_of_week", "days" to "MON-FRI")) },
            graph = { a -> seqDag(n("a1", "act_query_calendar"), n("a2", "plg_obsidian_note", "vault" to p(a, "vaultPath", "WorkVault"), kind = NodeKind.PLUGIN)) }),

        // SLEEP_NIGHT (8)
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_bedtime_winddown",
            l("Bedtime Total Wind-Down", "Schlafenszeit-Komplettmodus", "وضع الاستعداد الكامل للنوم", "מצב הרגעה מלא לשינה"),
            l("Enables DND, Dark Mode, dims screen, and lowers media volume.", "Aktiviert DND, Dunkelmodus, dimmt Display & Medien.", "يفعّل عدم الإزعاج والوضع الداكن ويخفض الإضاءة والصوت.", "מפעיל נא לא להפריע, מצב כהה, מעמעם מסך ומנמיך מדיה."),
            tr = { trg("t1", "trg_time_window", "start" to "23:00", "end" to "07:00") },
            graph = { seqDag(set("a1", "act_dnd_mode", "dnd_mode", "alarms"), set("a2", "act_dark_mode", "ui_night_mode", "2"), set("a3", "act_brightness", "screen_brightness", "18"), set("a4", "act_volume_media", "volume_music", "10")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_night_wifi_off",
            l("Midnight Radio Power Save", "Mitternachts-Funksparen", "توفير الشبكات منتصف الليل", "חיסכון קישוריות בחצות"),
            l("Turns off Wi-Fi and Bluetooth overnight when not charging.", "Schaltet nachts ohne Ladegerät WLAN & Bluetooth ab.", "يوقف الواي فاي والبلوتوث ليلاً عند عدم الشحن.", "מכבה Wi-Fi ובלוטות' בלילה כשאין טעינה."),
            tr = { trg("t1", "trg_time_exact", "time" to "00:30") }, cs = { listOf(cnd("c1", "cnd_charging", neg = true)) },
            graph = { seqDag(set("a1", "act_wifi_toggle", "wifi_enabled", "false"), set("a2", "act_bt_toggle", "bluetooth_enabled", "false")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_dawn_gentle_wake",
            l("Sunrise Gentle Wake", "Sanftes Erwachen bei Sonnenaufgang", "استيقاظ هادئ عند الشروق", "השכמה עדינה בזריחה"),
            l("Raises alarm volume, brightens screen, and plays chime at sunrise.", "Hebt Weckerlautstärke & Helligkeit bei Sonnenaufgang an.", "يرفع صوت المنبه والإضاءة تدريجياً مع الشروق.", "מעלה עוצמת שעון מעורר ובהירות בזריחה."),
            tr = { trg("t1", "trg_sunrise") }, cs = { listOf(cnd("c1", "cnd_sleep_schedule")) },
            graph = { seqDag(set("a1", "act_volume_alarm", "volume_alarm", "75"), set("a2", "act_brightness", "screen_brightness", "110"), n("a3", "act_play_sound", "clip" to "dawn_chime")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_alarm_morning_brief",
            l("Morning AI Calendar Briefing", "Morgen-KI-Briefing nach Wecker", "ملخص الصباح الذكي بعد المنبه", "תדריך בוקר חכם לאחר השכמה"),
            l("Reads upcoming calendar events via AI TTS when alarm is dismissed.", "Liest Tagestermine per KI vor, wenn der Wecker endet.", "يقرأ مواعيد اليوم بالذكاء الاصطناعي فور إيقاف المنبه.", "מקריא סיכום יומן בבינה מלאכותית בכיבוי השעון המעורר."),
            tr = { trg("t1", "trg_alarm_dismissed") },
            graph = { seqDag(n("a1", "act_query_calendar"), ai("a2", "act_ai_summarize", "Create a friendly 2-sentence morning schedule summary."), n("a3", "act_tts_say", "text" to "{summary}", group = ActionGroup.SPEECH)) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_dark_room_dim",
            l("Dark Room Auto-Dimmer", "Dunkelraum-Auto-Dimmer", "تعتيم تلقائي في الغرفة المظلمة", "עמעום אוטומטי בחדר חשוך"),
            l("Sets ultra-low brightness when ambient light drops at night.", "Regelt Helligkeit bei Dunkelheit nachts ganz herunter.", "يخفض السطوع لأدنى مستوى في الظلام ليلاً.", "מנמיך בהירות למינימום בחדר חשוך בלילה."),
            tr = { trg("t1", "trg_ambient_lux_low") }, cs = { listOf(cnd("c1", "cnd_time_window", "start" to "21:00", "end" to "06:00")) },
            graph = { seqDag(set("a1", "act_adaptive_brightness", "screen_brightness_mode", "0"), set("a2", "act_brightness", "screen_brightness", "12")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_night_youtube_stop",
            l("Bedtime YouTube Sleep Timer", "YouTube-Schlaf-Timer zur Nachtruhe", "مؤقت إيقاف يوتيوب عند النوم", "טיימר שינה לעצירת YouTube"),
            l("Waits 20 minutes after bedtime starts, then stops YouTube.", "Wartet 20 Min. nach Schlafenszeit und stoppt YouTube.", "ينتظر 20 دقيقة بعد وقت النوم ثم يغلق يوتيوب.", "ממתין 20 דקות מתחילת זמן שינה וסוגר את YouTube."),
            PrivilegeLevel.SHIZUKU_ADB_SHELL, tr = { trg("t1", "trg_sleep_schedule") }, cs = { listOf(cnd("c1", "cnd_music_playing")) },
            graph = { seqDag(n("a1", "flw_wait_delay", "seconds" to "1200"), n("a2", "act_kill_app", K.PACKAGE_NAME to "com.google.android.youtube")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_emergency_caller_ring",
            l("VIP Night Emergency Ring", "VIP-Notruf-Klingelton nachts", "رنين الطوارئ لجهات VIP ليلاً", "צלצול חירום לילי לאנשי VIP"),
            l("Restores loud ringtone if a VIP calls during sleep schedule.", "Hebt Stummschaltung für VIP-Anrufe in der Nacht auf.", "يرفع صوت الرنين عند اتصال رقم مهم وقت النوم.", "מגביר צלצול אם איש קשר חשוב מתקשר בזמן שינה."),
            ph = listOf("vipNumber"), tr = { trg("t1", "trg_call_incoming") }, cs = { listOf(cnd("c1", "cnd_sleep_schedule")) },
            graph = { a -> branchDag(n("c_vip", "flw_if_condition", K.BRANCH_EXPRESSION to "caller == '${p(a, "vipNumber", "+15550111")}'"), set("a1", "act_volume_ring", "volume_ring", "90"), set("a2", "act_dnd_mode", "dnd_mode", "alarms")) }),
        tpl(TemplateCategory.SLEEP_NIGHT, "slp_screen_off_timeout",
            l("Night 15s Screen Timeout", "Nachts 15s Bildschirm-Timeout", "مهلة شاشة 15 ثانية ليلاً", "כיבוי מסך מהיר בלילה (15 שנ')"),
            l("Shortens screen timeout to 15 seconds during night hours.", "Verkürzt Display-Timeout nachts auf 15 Sekunden.", "يقصّر مهلة إطفاء الشاشة إلى 15 ثانية ليلاً.", "מקצר את זמן כיבוי המסך ל-15 שניות בלילה."),
            tr = { trg("t1", "trg_screen_off") }, cs = { listOf(cnd("c1", "cnd_time_window", "start" to "22:00", "end" to "06:30")) },
            graph = { seqDag(set("a1", "act_screen_timeout", "screen_off_timeout", "15000")) }),

        // SMART_HOME_WEBHOOKS (8)
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_inbound_webhook_alert",
            l("Inbound Webhook Alert", "Eingehender Webhook-Alarm", "تنبيه عبر Webhook وارد", "התראה מ-Webhook נכנס"),
            l("Validates HMAC webhook, extracts JSON message, and notifies.", "Prüft Webhook-Signatur, liest JSON und zeigt Hinweis.", "يتحقق من توقيع Webhook ويستخرج الرسالة ويعرض تنبيهاً.", "מאמת חתימת Webhook, מחלץ JSON ומציג התראה."),
            ph = listOf("webhookPath"), tr = { a -> trg("t1", "trg_webhook_inbound", K.URL to p(a, "webhookPath", "/hooks/alert")) }, cs = { listOf(cnd("c1", "cnd_webhook_secret_ok")) },
            graph = { seqDag(n("a1", "act_json_extract", K.TARGET_VARIABLE to "alertMsg", "path" to "$.message"), n("a2", "act_notification_show", "title" to "Webhook Alert", "body" to "{alertMsg}")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_webhook_ha_lights",
            l("Webhook Home Assistant Lights", "Webhook zu Home-Assistant-Licht", "تحكم بإضاءة Home Assistant عبر Webhook", "שליטה בתאורת Home Assistant"),
            l("Routes inbound webhook payload to Home Assistant or returns status.", "Leitet Webhook an Home Assistant weiter oder antwortet.", "يوجه طلب Webhook إلى Home Assistant أو يرد بالحالة.", "מנתב Webhook ל-Home Assistant או מחזיר תשובה."),
            ph = listOf("haEntity"), tr = { trg("t1", "trg_webhook_inbound", K.URL to "/hooks/lights") },
            graph = { a -> branchDag(n("c_on", "flw_if_condition", K.BRANCH_EXPRESSION to "payload.state == 'on'"), n("a1", "plg_ha_service", "service" to "light.turn_on", "entity" to p(a, "haEntity", "light.living_room"), kind = NodeKind.PLUGIN), n("a2", "act_webhook_respond", "status" to "200", "body" to "{\"ok\":true}")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_arrive_home_scene",
            l("Arrive Home Wi-Fi & Lights", "Heimkehr: WLAN, Licht & Klingelton", "مشهد الوصول للمنزل", "תרחיש הגעה הביתה"),
            l("Enables Wi-Fi, restores ring volume, and triggers Home Assistant.", "Aktiviert WLAN, Klingelton und Home-Assistant-Szene.", "يفعّل الواي فاي والرنين ويشغل مشهد Home Assistant.", "מפעיל Wi-Fi, משחזר צלצול ומדליק תאורה ב-Home Assistant."),
            tr = { trg("t1", "trg_geofence_enter", "zone" to "home") },
            graph = { forkDag(listOf(set("a1", "act_wifi_toggle", "wifi_enabled", "true"), set("a2", "act_volume_ring", "volume_ring", "65"), n("a3", "plg_ha_service", "service" to "scene.turn_on", "entity" to "scene.welcome_home", kind = NodeKind.PLUGIN))) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_leave_home_arm",
            l("Leave Home MQTT Alarm Arm", "Haus verlassen: MQTT scharfschalten", "تفعيل الأمان عبر MQTT عند المغادرة", "דריכת אזעקה ב-MQTT ביציאה"),
            l("Publishes away state over MQTT and disables Wi-Fi on exit.", "Sendet Abwesenheits-MQTT und deaktiviert WLAN beim Gehen.", "ينشر حالة الخروج عبر MQTT ويوقف الواي فاي.", "מפרסם מצב יציאה ב-MQTT ומכבה Wi-Fi ביציאה מהבית."),
            ph = listOf("mqttTopic"), tr = { trg("t1", "trg_geofence_exit", "zone" to "home") },
            graph = { a -> seqDag(set("a1", "act_wifi_toggle", "wifi_enabled", "false"), n("a2", "act_mqtt_publish", "topic" to p(a, "mqttTopic", "home/presence/away"), "payload" to "true"), n("a3", "act_notification_show", "title" to "Away Mode Armed")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_nfc_bedside_scene",
            l("Bedside NFC Goodnight Webhook", "Nachttisch-NFC: Gute-Nacht-Webhook", "بطاقة NFC لوضع النوم المنزلي", "תג NFC לילה טוב לבית חכם"),
            l("Posts goodnight webhook and enables DND when scanning bedside NFC.", "Sendet Gute-Nacht-Webhook und aktiviert DND per NFC.", "يرسل Webhook للمنزل ويفعّل عدم الإزعاج عند مسح NFC.", "שולח Webhook לילה טוב ומפעיל נא לא להפריע בסריקת NFC."),
            ph = listOf("sceneUrl"), tr = { trg("t1", "trg_nfc_scanned") },
            graph = { a -> seqDag(n("a1", "act_http_post", K.URL to p(a, "sceneUrl", "https://home.local/api/goodnight")), set("a2", "act_dnd_mode", "dnd_mode", "alarms"), n("a3", "act_toast_flash", "message" to "Goodnight scene triggered")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_ha_doorbell_tts",
            l("HA Doorbell Voice Alert", "Türklingel-Ansage über Home Assistant", "تنبيه صوتي لجرس الباب الذكي", "התראה קולית לפעמון דלת חכם"),
            l("Speaks doorbell alert and shows banner on Home Assistant event.", "Spricht Türklingel-Hinweis bei Home-Assistant-Ereignis.", "ينطق تنبيه جرس الباب ويعرض إشعاراً فورياً.", "מקריא התראת פעמון דלת ומציג באנר מאירוע Home Assistant."),
            ph = listOf("doorbellEntity"), tr = { a -> trg("t1", "plg_ha_event", "entity" to p(a, "doorbellEntity", "binary_sensor.front_door")) },
            graph = { seqDag(n("a1", "act_tts_say", "text" to "Someone is at the front door", group = ActionGroup.SPEECH), n("a2", "act_heads_up_banner", "title" to "Front Doorbell Pressed")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_n8n_button_trigger",
            l("Quick Tile n8n Workflow", "Schnellkachel für n8n-Workflow", "تشغيل سير عمل n8n من الزر السريع", "הפעלת תהליך n8n מאריח מהיר"),
            l("Invokes an n8n webhook from Quick Settings and shows status.", "Startet einen n8n-Webhook per Kachel und zeigt Status.", "يشغّل تدفق n8n من الإعدادات السريعة ويعرض النتيجة.", "מפעיל Webhook של n8n מההגדרות המהירות ומציג סטטוס."),
            ph = listOf("n8nWebhookUrl"), tr = { trg("t1", "trg_quick_tile") },
            graph = { a -> seqDag(n("a1", "act_http_post", K.URL to p(a, "n8nWebhookUrl", "https://n8n.local/webhook/run")), n("a2", "act_json_extract", K.TARGET_VARIABLE to "status"), n("a3", "act_snackbar_show", "message" to "n8n workflow: {status}")) }),
        tpl(TemplateCategory.SMART_HOME_WEBHOOKS, "sh_ping_server_watchdog",
            l("Home Server Ping Watchdog", "Heimserver-Ping-Überwachung", "مراقبة خادم المنزل بالرنين", "ניטור שרת ביתי ב-Ping"),
            l("Periodically pings your home host and alerts if unreachable.", "Pingt Server regelmäßig an und warnt bei Ausfall.", "يفحص اتصال الخادم دورياً وينبه عند الانقطاع.", "בודק זמינות שרת מעת לעת ומתריע אם אינו זמין."),
            ph = listOf("serverHost"), tr = { trg("t1", "trg_cron_interval", "minutes" to "30") },
            graph = { a -> val host = p(a, "serverHost", "nas.local"); branchDag(n("c_ping", "flw_if_condition", K.BRANCH_EXPRESSION to "pingOk == true"), n("a1", "act_toast_flash", "message" to "$host online"), n("a2", "act_heads_up_banner", "title" to "Server unreachable: $host")) }),

        // FILE_HYGIENE (8)
        tpl(TemplateCategory.FILE_HYGIENE, "fil_downloads_archive",
            l("Daily Downloads ZIP Archive", "Tägliches Downloads-ZIP-Archiv", "أرشفة التنزيلات يومياً بصيغة ZIP", "ארכוב הורדות יומי ל-ZIP"),
            l("Compresses non-empty Downloads folder into a daily archive.", "Packt den Downloads-Ordner täglich in ein ZIP-Archiv.", "يضغط مجلد التنزيلات يومياً في ملف ZIP.", "דוחס מדי יום את תיקיית ההורדות לארכיון ZIP."),
            tr = { trg("t1", "trg_time_exact", "time" to "23:15") }, cs = { listOf(cnd("c1", "cnd_dir_non_empty", "path" to "/sdcard/Download")) },
            graph = { seqDag(n("a1", "act_dir_list", "path" to "/sdcard/Download"), n("a2", "act_file_zip", "source" to "/sdcard/Download", "dest" to "/sdcard/Archives/downloads.zip"), n("a3", "act_toast_flash", "message" to "Downloads archived")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_screenshot_cloud_sync",
            l("Screenshot Cloud Backup", "Screenshot-Cloud-Sicherung", "نسخ لقطات الشاشة للسحابة", "גיבוי צילומי מסך לענן"),
            l("Uploads new screenshots to cloud storage on Wi-Fi and rescans.", "Lädt neue Screenshots im WLAN in die Cloud hoch.", "يرفع لقطات الشاشة الجديدة للسحابة عبر الواي فاي.", "מעלה צילומי מסך חדשים לענן ב-Wi-Fi ומרענן גלריה."),
            tr = { trg("t1", "trg_file_created", "path" to "/sdcard/Pictures/Screenshots") }, cs = { listOf(cnd("c1", "cnd_wifi_connected", tier = PowerTier.TIER_2_LOW)) },
            graph = { seqDag(n("a1", "act_cloud_upload", "path" to "{createdFilePath}"), n("a2", "act_media_rescan", "path" to "{createdFilePath}")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_low_storage_cleanup",
            l("Low Storage Browser & YT Cache", "Speicherplatz-Cache-Bereinigung", "تنظيف ذاكرة التطبيقات عند امتلاء المساحة", "ניקוי מטמון דפדפן ויוטיוב"),
            l("Clears Chrome and YouTube caches via Shizuku when storage is low.", "Leert Chrome- und YouTube-Cache bei wenig Speicher.", "ينظف ذاكرة كروم ويوتيوب عند انخفاض المساحة.", "מנקה מטמון של Chrome ו-YouTube כשהאחסון נמוך."),
            PrivilegeLevel.SHIZUKU_ADB_SHELL, tr = { trg("t1", "trg_storage_low") },
            graph = { seqDag(n("a1", "act_clear_app_cache", K.PACKAGE_NAME to "com.android.chrome"), n("a2", "act_clear_app_cache", K.PACKAGE_NAME to "com.google.android.youtube"), n("a3", "act_notification_show", "title" to "App caches cleared")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_whatsapp_media_backup",
            l("Nightly WhatsApp SFTP Backup", "Nächtliches WhatsApp-SFTP-Backup", "نسخ وسائط واتساب عبر SFTP ليلاً", "גיבוי לילי למדיה ב-WhatsApp"),
            l("Syncs WhatsApp media folder over SFTP while charging on Wi-Fi.", "Synchronisiert WhatsApp-Medien nachts per SFTP.", "يزامن وسائط واتساب عبر SFTP ليلاً أثناء الشحن.", "מסנכרן מדיית WhatsApp ב-SFTP בלילה בזמן טעינה."),
            ph = listOf("sftpHost"), tr = { trg("t1", "trg_time_exact", "time" to "02:00") }, cs = { listOf(cnd("c1", "cnd_wifi_connected", tier = PowerTier.TIER_2_LOW), cnd("c2", "cnd_charging", y = 330f)) },
            graph = { a -> seqDag(n("a1", "act_sftp_sync", "host" to p(a, "sftpHost", "nas.local"), "dir" to "/sdcard/Android/media/com.whatsapp/WhatsApp/Media")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_receipt_ocr_csv",
            l("Receipt OCR to Expense CSV", "Beleg-OCR in Ausgaben-CSV", "تحويل الإيصالات إلى جدول CSV", "סריקת קבלות ל-CSV הוצאות"),
            l("Runs AI Vision OCR on new receipts and appends expense CSV rows.", "Erkennt Belege per KI-OCR und ergänzt eine CSV-Datei.", "يقرأ الإيصالات بالذكاء الاصطناعي ويضيفها لملف CSV.", "מפענח קבלות בבינה מלאכותית ומוסיף שורה ל-CSV."),
            tr = { trg("t1", "trg_file_created", "path" to "/sdcard/Documents/Receipts") },
            graph = { seqDag(ai("a1", "act_ai_ocr_vision", "Extract all text from this receipt image."), ai("a2", "act_ai_extract_json", "Extract date, merchant, and total into JSON.", K.TARGET_VARIABLE to "receipt"), n("a3", "act_csv_append", "path" to "/sdcard/Documents/expenses.csv", "row" to "{receipt}")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_sd_mount_mirror",
            l("USB/SD Card Verified Copy", "USB/SD-Karten-Backup mit SHA-256", "نسخ موثق لبطاقة الذاكرة", "גיבוי מאומת מ-USB או כרטיס SD"),
            l("Copies new camera files on USB/SD mount and verifies SHA-256.", "Kopiert Kameradateien beim SD-Mount mit SHA-256-Prüfung.", "ينسخ ملفات الكاميرا عند تركيب الذاكرة مع فحص SHA-256.", "מעתיק קבצים בחיבור USB/SD ומאמת חתימת SHA-256."),
            tr = { trg("t1", "trg_sd_mounted") },
            graph = { seqDag(n("a1", "act_file_copy", "source" to "/sdcard/DCIM/Camera", "dest" to "/storage/usb/Backup"), n("a2", "act_file_sha256", "path" to "/storage/usb/Backup"), n("a3", "act_notification_show", "title" to "External backup verified")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_temp_log_rotate",
            l("Auto Log Rotation Guard", "Automatische Log-Rotation", "تدوير ملفات السجل تلقائياً", "סבב קבצי יומן אוטומטי"),
            l("Moves oversized log files to archive or appends timestamp marker.", "Verschiebt große Logs ins Archiv oder hängt Zeitstempel an.", "ينقل السجلات الكبيرة للأرشيف أو يضيف علامة وقت.", "מעביר קבצי לוג גדולים לארכיון או מוסיף חותמת זמן."),
            tr = { trg("t1", "trg_file_modified", "path" to "/sdcard/Logs/app.log") },
            graph = { branchDag(n("c_sz", "flw_if_condition", K.BRANCH_EXPRESSION to "fileSizeKb > 2048"), n("a1", "act_file_move", "source" to "/sdcard/Logs/app.log", "dest" to "/sdcard/Logs/app.log.bak"), n("a2", "act_file_append", "path" to "/sdcard/Logs/app.log", "text" to "--- rotated check ---")) }),
        tpl(TemplateCategory.FILE_HYGIENE, "fil_drive_notes_sync",
            l("Hourly Notes Drive Sync", "Stündlicher Notizen-Drive-Sync", "مزامنة الملاحظات مع Google Drive", "סנכרון הערות שעתי ל-Drive"),
            l("Uploads local markdown notes folder to Google Drive on Wi-Fi.", "Lädt lokale Markdown-Notizen im WLAN zu Google Drive hoch.", "يرفع مجلد الملاحظات إلى Google Drive كل ساعة عبر الواي فاي.", "מעלה תיקיית הערות ל-Google Drive מדי שעה ב-Wi-Fi."),
            ph = listOf("notesDir"), tr = { trg("t1", "trg_cron_interval", "minutes" to "60") }, cs = { listOf(cnd("c1", "cnd_wifi_connected", tier = PowerTier.TIER_2_LOW)) },
            graph = { a -> seqDag(n("a1", "act_drive_upload", "path" to p(a, "notesDir", "/sdcard/Documents/Notes")), n("a2", "act_toast_flash", "message" to "Notes synced to Drive")) }),

        // NOTIFICATION_AI (8)
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_whatsapp_digest",
            l("WhatsApp AI Batch Digest", "WhatsApp-KI-Zusammenfassung", "ملخص إشعارات واتساب الذكي", "סיכום התראות WhatsApp חכם"),
            l("Reads recent WhatsApp notifications and creates an AI digest.", "Fasst aktuelle WhatsApp-Mitteilungen per KI zusammen.", "يقرأ إشعارات واتساب الأخيرة ويلخصها بالذكاء الاصطناعي.", "קורא התראות WhatsApp אחרונות ומייצר תקציר חכם."),
            tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.whatsapp") },
            graph = { seqDag(n("a1", "act_read_notif_log", K.PACKAGE_NAME to "com.whatsapp"), ai("a2", "act_ai_digest_notifs", "Group unread messages by sender with key points."), n("a3", "act_notification_show", "title" to "WhatsApp Digest", "body" to "{digest}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_slack_reply_draft",
            l("Slack AI Smart Reply Draft", "Slack-KI-Antwortentwurf", "مسودة رد ذكية لسلاك", "טיוטת תשובה חכמה ל-Slack"),
            l("Drafts a concise Slack reply with AI and confirms before sending.", "Erstellt einen KI-Antwortentwurf für Slack mit Bestätigung.", "يقترح رداً ذكياً لرسالة سلاك ويؤكد معك قبل الإرسال.", "מנסח תשובה קצרה ל-Slack ומבקש אישור לפני שליחה."),
            tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.Slack") },
            graph = { seqDag(ai("a1", "act_ai_reply_draft", "Draft a polite concise reply under 20 words."), n("a2", "act_dialog_confirm", "title" to "Send AI Slack Reply?", "body" to "{replyDraft}"), n("a3", "act_notif_reply", "text" to "{replyDraft}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_sms_otp_copy",
            l("SMS OTP AI Auto-Copy", "SMS-Einmalcode per KI kopieren", "نسخ رمز التحقق من الرسائل تلقائياً", "העתקת קוד אימות מ-SMS"),
            l("Extracts verification codes from inbound SMS to the clipboard.", "Extrahiert OTP-Codes aus SMS direkt in die Zwischenablage.", "يستخرج رمز التحقق من الرسائل النصية وينسخه للحافظة.", "מחלץ קוד חד-פעמי מ-SMS ומעתיק אוטומטית ללוח."),
            tr = { trg("t1", "trg_sms_received") },
            graph = { seqDag(ai("a1", "act_ai_extract_json", "Extract numeric OTP code into {\"otp\": \"...\"}.", K.TARGET_VARIABLE to "otp"), n("a2", "act_set_clipboard", "text" to "{otp}"), n("a3", "act_toast_flash", "message" to "OTP copied: {otp}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_calendar_from_notif",
            l("Invite Notification to Calendar", "Einladungen per KI in den Kalender", "إضافة الدعوات للتقويم بالذكاء الاصطناعي", "הוספת הזמנה ליומן מהתראה"),
            l("Parses meeting times from keyword alerts and creates events.", "Erkennt Termindaten in Hinweisen und erstellt Kalendereinträge.", "يستخرج وقت الاجتماع من الإشعارات وينشئ حدث تقويم.", "מפענח מועדי פגישות מהתראות ויוצר אירוע ביומן."),
            tr = { trg("t1", "trg_notif_keyword", "regex" to "(meeting|appointment|flight)") },
            graph = { seqDag(ai("a1", "act_ai_extract_event", "Extract event title, start ISO timestamp, and duration."), n("a2", "act_create_calendar_event", "title" to "{eventTitle}", "start" to "{eventStart}"), n("a3", "act_notification_show", "title" to "Event added: {eventTitle}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_sentiment_triage",
            l("Urgency Sentiment Router", "KI-Stimmungs- & Dringlichkeits-Router", "موجّه الأولويات حسب المشاعر", "ניתוב דחיפות התראות חכם"),
            l("Scores WhatsApp urgency with AI to alert immediately or snooze.", "Bewertet WhatsApp-Dringlichkeit und alarmiert oder schlummert.", "يقيّم إلحاح رسائل واتساب لإبراز العاجل أو تأجيل العادي.", "מדרג דחיפות הודעות WhatsApp להתראה מיידית או דחייה."),
            tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.whatsapp") },
            graph = { aiBranchDag(ai("a1", "act_ai_sentiment", "Score urgency from 0 to 10 based on message tone."), n("c_sen", "flw_if_condition", K.BRANCH_EXPRESSION to "urgencyScore >= 8"), n("a2", "act_heads_up_banner", "title" to "High-Urgency WhatsApp"), n("a3", "act_notif_snooze", "minutes" to "15")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_foreign_sms_translate",
            l("Foreign SMS Auto-Translator", "Fremdsprachen-SMS-Übersetzer", "مترجم الرسائل النصية التلقائي", "תרגום אוטומטי ל-SMS זר"),
            l("Translates incoming SMS into your preferred language notification.", "Übersetzt eingehende SMS per KI in deine Zielsprache.", "يترجم الرسائل النصية الواردة ويعرضها بلغتك المفضلة.", "מתרגם הודעות SMS נכנסות לשפה המועדפת ומציג התראה."),
            ph = listOf("targetLang"), tr = { trg("t1", "trg_sms_received") },
            graph = { a -> seqDag(ai("a1", "act_ai_translate", "Translate SMS text into ${p(a, "targetLang", "English")}."), n("a2", "act_notification_show", "title" to "Translated SMS", "body" to "{translatedText}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_pii_redact_webhook",
            l("PII-Redacted Slack Webhook", "Datenschutz-bereinigter Slack-Webhook", "حجب البيانات الحساسة قبل الإرسال", "הסתרת מידע רגיש לפני Webhook"),
            l("Masks emails and phone numbers with AI before posting Slack logs.", "Maskiert E-Mails/Telefonnummern per KI vor Webhook-Versand.", "يخفي البريد والأرقام بالذكاء الاصطناعي قبل إرسال السجل.", "מסווה מיילים וטלפונים בבינה מלאכותית לפני שליחת Webhook."),
            ph = listOf("logWebhookUrl"), tr = { trg("t1", "trg_notification_posted", K.PACKAGE_NAME to "com.Slack") },
            graph = { a -> seqDag(ai("a1", "act_ai_redact_pii", "Replace all phone numbers, emails, and tokens with [REDACTED]."), n("a2", "act_http_post", K.URL to p(a, "logWebhookUrl", "https://logs.example.com/ingest"), "body" to "{redactedText}")) }),
        tpl(TemplateCategory.NOTIFICATION_AI, "nai_voice_note_checklist",
            l("Voice Note to Obsidian Tasks", "Sprachnotiz in Obsidian-Checkliste", "تحويل الملاحظة الصوتية لقائمة مهام", "תמלול הערה קולית לרשימת משימות"),
            l("Transcribes new voice recordings and appends AI tasks to Obsidian.", "Transkribiert Sprachnotizen und erstellt KI-Aufgaben in Obsidian.", "يفرغ التسجيلات الصوتية ويحولها لمهام في أوبسيديان.", "מתמלל הקלטות חדשות והופך אותן למשימות ב-Obsidian."),
            tr = { trg("t1", "trg_file_created", "path" to "/sdcard/Recordings") },
            graph = { seqDag(ai("a1", "act_transcribe_audio", "Transcribe the recorded audio accurately.", group = ActionGroup.VOICE), ai("a2", "act_ai_checklist", "Convert transcript into concise markdown checkboxes."), n("a3", "plg_obsidian_note", "content" to "{checklist}", kind = NodeKind.PLUGIN)) }),
    )

    private val byId: Map<String, StarterTemplate> = templates.associateBy { it.templateId }

    fun allTemplates(): List<StarterTemplate> = templates

    fun getById(id: String): StarterTemplate? = byId[id]

    fun search(query: String = "", category: TemplateCategory? = null, langTag: String = "en"): List<StarterTemplate> {
        val q = query.trim().lowercase()
        return templates.filter { tpl ->
            (category == null || tpl.category == category) && (
                q.isEmpty() ||
                    tpl.templateId.lowercase().contains(q) ||
                    tpl.localizedTitle(langTag).lowercase().contains(q) ||
                    tpl.localizedSummary(langTag).lowercase().contains(q) ||
                    tpl.titles.values.any { it.lowercase().contains(q) }
                )
        }
    }
}
