package com.automatetasks.app.runtime.service

import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.TriggerSpec
import java.util.Calendar

/**
 * Computes next occurrence timestamps and keeps AlarmManager alarms synchronized
 * with enabled time-based automation rules.
 */
class TimeTriggerScheduler(
    private val scheduleAlarm: (triggerAtMillis: Long, ruleId: String, exact: Boolean, requestCode: Int) -> Boolean,
    private val cancelAlarm: (ruleId: String, requestCode: Int) -> Unit,
) {
    private val scheduledRequestCodes = HashSet<Pair<String, Int>>()

    @Synchronized
    fun syncRules(
        rules: List<AutomationRuleAST>,
        nowMillis: Long = System.currentTimeMillis(),
    ): Int {
        val desired = LinkedHashMap<Pair<String, Int>, Long>()

        for (rule in rules) {
            if (!rule.metadata.isEnabled) continue
            rule.triggers.forEachIndexed { index, trigger ->
                val parsed = parseTriggerHourMinute(trigger) ?: return@forEachIndexed
                val nextAt = computeNextOccurrenceMillis(
                    hour = parsed.first,
                    minute = parsed.second,
                    nowMillis = nowMillis,
                )
                val reqCode = requestCodeFor(rule.ruleId, index)
                desired[rule.ruleId to reqCode] = nextAt
            }
        }

        val toCancel = scheduledRequestCodes.filter { it !in desired.keys }
        for ((ruleId, reqCode) in toCancel) {
            cancelAlarm(ruleId, reqCode)
            scheduledRequestCodes.remove(ruleId to reqCode)
        }

        var scheduledCount = 0
        for ((key, triggerAtMillis) in desired) {
            val (ruleId, reqCode) = key
            if (scheduleAlarm(triggerAtMillis, ruleId, true, reqCode)) {
                scheduledRequestCodes.add(key)
                scheduledCount++
            }
        }
        return scheduledCount
    }

    companion object {
        fun requestCodeFor(ruleId: String, triggerIndex: Int): Int {
            return (ruleId.hashCode() * 31) + triggerIndex
        }

        fun parseTriggerHourMinute(trigger: TriggerSpec): Pair<Int, Int>? {
            val params = trigger.parameters
            return when (trigger.blockTypeKey) {
                "trg_time_exact" -> {
                    val explicitHour = params["hour"]?.trim()?.toIntOrNull()
                    if (explicitHour != null) {
                        val minute = params["minute"]?.trim()?.toIntOrNull() ?: 0
                        explicitHour.coerceIn(0, 23) to minute.coerceIn(0, 59)
                    } else {
                        parseHhMm(params["time"] ?: params["at"])
                    }
                }
                "trg_time_window" -> {
                    val startHour = (params["startHour"] ?: params["start_hour"])?.trim()?.toIntOrNull()
                    if (startHour != null) {
                        val startMinute = (params["startMinute"] ?: params["start_minute"])?.trim()?.toIntOrNull() ?: 0
                        startHour.coerceIn(0, 23) to startMinute.coerceIn(0, 59)
                    } else {
                        parseHhMm(params["start"] ?: params["startTime"])
                    }
                }
                else -> null
            }
        }

        fun parseHhMm(raw: String?): Pair<Int, Int>? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            val parts = text.split(":")
            if (parts.size != 2) return null
            val hour = parts[0].trim().toIntOrNull() ?: return null
            val minute = parts[1].trim().toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            return hour to minute
        }

        fun computeNextOccurrenceMillis(
            hour: Int,
            minute: Int,
            nowMillis: Long = System.currentTimeMillis(),
        ): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= nowMillis) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return cal.timeInMillis
        }
    }
}
