package com.automatetasks.app.core.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StateDifferentialEntry(
    val settingKey: String,
    val ruleId: String,
    val activatedAtMs: Long,
    val baselineValue: String,
    val targetValue: String,
)

class StateSnapshotManager {

    private val lock = Any()
    private val entries = ArrayList<StateDifferentialEntry>()
    private val originalBaselines = LinkedHashMap<String, String>()

    private val _activeDifferentials = MutableStateFlow<List<StateDifferentialEntry>>(emptyList())
    val activeDifferentials: StateFlow<List<StateDifferentialEntry>> = _activeDifferentials.asStateFlow()

    fun applySetting(
        ruleId: String,
        settingKey: String,
        targetValue: String,
        restoreOnDeactivate: Boolean,
        activatedAtMs: Long = System.currentTimeMillis(),
        readCurrent: (String) -> String,
        writeTarget: (String, String) -> Boolean,
    ): Boolean {
        if (!restoreOnDeactivate) {
            return writeTarget(settingKey, targetValue)
        }

        synchronized(lock) {
            val existingBaseline = originalBaselines[settingKey]
                ?: entries.filter { it.settingKey == settingKey }
                    .minByOrNull { it.activatedAtMs }
                    ?.baselineValue
            val baselineValue = existingBaseline ?: readCurrent(settingKey)

            val written = writeTarget(settingKey, targetValue)
            if (!written) {
                return false
            }

            if (existingBaseline == null) {
                originalBaselines[settingKey] = baselineValue
            }

            entries.removeAll { it.ruleId == ruleId && it.settingKey == settingKey }
            entries.add(
                StateDifferentialEntry(
                    settingKey = settingKey,
                    ruleId = ruleId,
                    activatedAtMs = activatedAtMs,
                    baselineValue = baselineValue,
                    targetValue = targetValue,
                ),
            )
            _activeDifferentials.value = entries.toList()
            return true
        }
    }

    fun deactivateRule(
        ruleId: String,
        writeValue: (String, String) -> Boolean,
    ): List<Pair<String, String>> {
        synchronized(lock) {
            val heldByRule = entries.filter { it.ruleId == ruleId }
            if (heldByRule.isEmpty()) {
                return emptyList()
            }

            val affectedKeys = heldByRule.map { it.settingKey }.distinct()
            entries.removeAll { it.ruleId == ruleId }

            val reverted = ArrayList<Pair<String, String>>()
            for (settingKey in affectedKeys) {
                val remainingForKey = entries.filter { it.settingKey == settingKey }
                if (remainingForKey.isNotEmpty()) {
                    val winner = remainingForKey.asReversed().maxByOrNull { it.activatedAtMs }
                    if (winner != null) {
                        writeValue(settingKey, winner.targetValue)
                    }
                } else {
                    val baseline = originalBaselines.remove(settingKey)
                        ?: heldByRule.firstOrNull { it.settingKey == settingKey }?.baselineValue
                    if (baseline != null && writeValue(settingKey, baseline)) {
                        reverted.add(settingKey to baseline)
                    }
                }
            }

            _activeDifferentials.value = entries.toList()
            return reverted
        }
    }

    fun clearAll() {
        synchronized(lock) {
            entries.clear()
            originalBaselines.clear()
            _activeDifferentials.value = emptyList()
        }
    }
}
