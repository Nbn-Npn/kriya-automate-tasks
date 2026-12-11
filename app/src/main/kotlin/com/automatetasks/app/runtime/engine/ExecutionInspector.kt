package com.automatetasks.app.runtime.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class TraceStatus {
    STARTED,
    SUCCEEDED,
    SKIPPED,
    FAILED,
    RESTORED,
}

data class TraceEvent(
    val id: String,
    val timestampMs: Long,
    val ruleId: String,
    val ruleTitle: String,
    val fiberId: String,
    val nodeId: String,
    val blockTypeKey: String,
    val status: TraceStatus,
    val durationMs: Long,
    val detail: String,
)

class ExecutionInspector(
    private val maxEvents: Int = 250,
) {

    private val lock = Any()
    private val eventBuffer = ArrayDeque<TraceEvent>()
    private val activeNodeRefCounts = LinkedHashMap<String, Int>()
    private val traversedWireSet = LinkedHashSet<Pair<String, String>>()
    private val nodeDurationMap = LinkedHashMap<String, Long>()

    private val _events = MutableStateFlow<List<TraceEvent>>(emptyList())
    val events: StateFlow<List<TraceEvent>> = _events.asStateFlow()

    private val _activeNodeIds = MutableStateFlow<Set<String>>(emptySet())
    val activeNodeIds: StateFlow<Set<String>> = _activeNodeIds.asStateFlow()

    private val _traversedWires = MutableStateFlow<Set<Pair<String, String>>>(emptySet())
    val traversedWires: StateFlow<Set<Pair<String, String>>> = _traversedWires.asStateFlow()

    private val _latestNodeDurationsMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val latestNodeDurationsMs: StateFlow<Map<String, Long>> = _latestNodeDurationsMs.asStateFlow()

    fun recordNodeStart(
        ruleId: String,
        ruleTitle: String,
        fiberId: String,
        nodeId: String,
        blockTypeKey: String,
    ) {
        val event = TraceEvent(
            id = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            ruleId = ruleId,
            ruleTitle = ruleTitle,
            fiberId = fiberId,
            nodeId = nodeId,
            blockTypeKey = blockTypeKey,
            status = TraceStatus.STARTED,
            durationMs = 0L,
            detail = "",
        )
        synchronized(lock) {
            appendEventLocked(event)
            activeNodeRefCounts[nodeId] = (activeNodeRefCounts[nodeId] ?: 0) + 1
            _activeNodeIds.value = activeNodeRefCounts.keys.toSet()
        }
    }

    fun recordNodeFinish(
        ruleId: String,
        ruleTitle: String,
        fiberId: String,
        nodeId: String,
        blockTypeKey: String,
        status: TraceStatus,
        durationMs: Long,
        detail: String = "",
    ) {
        val event = TraceEvent(
            id = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            ruleId = ruleId,
            ruleTitle = ruleTitle,
            fiberId = fiberId,
            nodeId = nodeId,
            blockTypeKey = blockTypeKey,
            status = status,
            durationMs = durationMs,
            detail = detail,
        )
        synchronized(lock) {
            appendEventLocked(event)
            val currentCount = activeNodeRefCounts[nodeId]
            if (currentCount != null) {
                if (currentCount <= 1) {
                    activeNodeRefCounts.remove(nodeId)
                } else {
                    activeNodeRefCounts[nodeId] = currentCount - 1
                }
                _activeNodeIds.value = activeNodeRefCounts.keys.toSet()
            }
            nodeDurationMap[nodeId] = durationMs
            _latestNodeDurationsMs.value = nodeDurationMap.toMap()
        }
    }

    fun recordWireTraversal(fromId: String, toId: String) {
        synchronized(lock) {
            if (traversedWireSet.add(fromId to toId)) {
                _traversedWires.value = traversedWireSet.toSet()
            }
        }
    }

    fun clearRuleHighlights(nodeIds: Collection<String>) {
        if (nodeIds.isEmpty()) return
        val idSet = nodeIds.toSet()
        synchronized(lock) {
            var activeChanged = false
            for (id in idSet) {
                if (activeNodeRefCounts.remove(id) != null) {
                    activeChanged = true
                }
            }
            if (activeChanged) {
                _activeNodeIds.value = activeNodeRefCounts.keys.toSet()
            }

            if (traversedWireSet.removeAll { it.first in idSet || it.second in idSet }) {
                _traversedWires.value = traversedWireSet.toSet()
            }

            var durationsChanged = false
            for (id in idSet) {
                if (nodeDurationMap.remove(id) != null) {
                    durationsChanged = true
                }
            }
            if (durationsChanged) {
                _latestNodeDurationsMs.value = nodeDurationMap.toMap()
            }
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            eventBuffer.clear()
            activeNodeRefCounts.clear()
            traversedWireSet.clear()
            nodeDurationMap.clear()

            _events.value = emptyList()
            _activeNodeIds.value = emptySet()
            _traversedWires.value = emptySet()
            _latestNodeDurationsMs.value = emptyMap()
        }
    }

    private fun appendEventLocked(event: TraceEvent) {
        if (maxEvents <= 0) return
        while (eventBuffer.size >= maxEvents) {
            eventBuffer.removeFirst()
        }
        eventBuffer.addLast(event)
        _events.value = eventBuffer.toList()
    }
}
