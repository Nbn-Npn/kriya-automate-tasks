package com.automatetasks.app.core.projection

import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.TriggerSpec
import java.util.ArrayDeque
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FlowchartWire(
    val fromId: String,
    val toId: String,
    val label: String,
)

data class FlowchartProjection(
    val ruleId: String,
    val triggers: List<TriggerSpec>,
    val constraints: List<ConstraintSpec>,
    val dagNodes: List<DagNode>,
    val wires: List<FlowchartWire>,
)

sealed interface LinearThenItem {
    data class SimpleAction(val node: DagNode) : LinearThenItem

    data class CollapsibleBranchBlock(
        val rootNode: DagNode,
        val nestedNodes: List<DagNode>,
        val nestedEdges: List<DagEdge>,
        val summaryType: String,
    ) : LinearThenItem
}

data class LinearCardProjection(
    val ruleId: String,
    val whenTriggers: List<TriggerSpec>,
    val onlyIfConstraints: List<ConstraintSpec>,
    val thenItems: List<LinearThenItem>,
)

class RuleSyncController(initialRule: AutomationRuleAST? = null) {

    private val initial: AutomationRuleAST = initialRule ?: createEmptyRule()

    private val undoStack = ArrayDeque<AutomationRuleAST>()
    private val redoStack = ArrayDeque<AutomationRuleAST>()

    private val _currentRule = MutableStateFlow(initial)
    val currentRule: StateFlow<AutomationRuleAST> = _currentRule.asStateFlow()

    private val _flowchartProjection = MutableStateFlow(projectFlowchart(initial))
    val flowchartProjection: StateFlow<FlowchartProjection> = _flowchartProjection.asStateFlow()

    private val _linearCardProjection = MutableStateFlow(projectLinearCard(initial))
    val linearCardProjection: StateFlow<LinearCardProjection> = _linearCardProjection.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    fun loadRule(rule: AutomationRuleAST) {
        undoStack.clear()
        redoStack.clear()
        applyRuleState(rule)
    }

    fun updateMetadata(transform: (RuleMetadata) -> RuleMetadata) {
        val current = _currentRule.value
        val updatedMetadata = transform(current.metadata)
        if (updatedMetadata == current.metadata) return
        commitMutation(current.copy(metadata = updatedMetadata))
    }

    fun addTrigger(trigger: TriggerSpec) {
        val current = _currentRule.value
        val updatedTriggers = if (current.triggers.any { it.id == trigger.id }) {
            current.triggers.map { if (it.id == trigger.id) trigger else it }
        } else {
            current.triggers + trigger
        }
        if (updatedTriggers == current.triggers) return
        commitMutation(current.copy(triggers = updatedTriggers))
    }

    fun updateTrigger(trigger: TriggerSpec) {
        val current = _currentRule.value
        var changed = false
        val updatedTriggers = current.triggers.map { existing ->
            if (existing.id == trigger.id) {
                if (existing != trigger) changed = true
                trigger
            } else {
                existing
            }
        }
        if (!changed) return
        commitMutation(current.copy(triggers = updatedTriggers))
    }

    fun removeTrigger(triggerId: String) {
        val current = _currentRule.value
        val updatedTriggers = current.triggers.filterNot { it.id == triggerId }
        if (updatedTriggers.size == current.triggers.size) return
        commitMutation(current.copy(triggers = updatedTriggers))
    }

    fun addConstraint(constraint: ConstraintSpec) {
        val current = _currentRule.value
        val updatedConstraints = if (current.constraints.any { it.id == constraint.id }) {
            current.constraints.map { if (it.id == constraint.id) constraint else it }
        } else {
            current.constraints + constraint
        }
        if (updatedConstraints == current.constraints) return
        commitMutation(current.copy(constraints = updatedConstraints))
    }

    fun updateConstraint(constraint: ConstraintSpec) {
        val current = _currentRule.value
        var changed = false
        val updatedConstraints = current.constraints.map { existing ->
            if (existing.id == constraint.id) {
                if (existing != constraint) changed = true
                constraint
            } else {
                existing
            }
        }
        if (!changed) return
        commitMutation(current.copy(constraints = updatedConstraints))
    }

    fun removeConstraint(constraintId: String) {
        val current = _currentRule.value
        val updatedConstraints = current.constraints.filterNot { it.id == constraintId }
        if (updatedConstraints.size == current.constraints.size) return
        commitMutation(current.copy(constraints = updatedConstraints))
    }

    fun addDagNode(
        node: DagNode,
        connectFromNodeId: String? = null,
        branchLabel: String = "next",
    ) {
        val current = _currentRule.value
        val graph = current.executionGraph
        val updatedNodes = if (graph.nodes.any { it.id == node.id }) {
            graph.nodes.map { if (it.id == node.id) node else it }
        } else {
            graph.nodes + node
        }
        val validNodeIds = updatedNodes.mapTo(HashSet()) { it.id }

        val updatedEdges = if (connectFromNodeId != null && connectFromNodeId in validNodeIds) {
            val newEdge = DagEdge(
                fromNodeId = connectFromNodeId,
                toNodeId = node.id,
                branchLabel = branchLabel,
            )
            if (newEdge in graph.edges) graph.edges else graph.edges + newEdge
        } else {
            graph.edges
        }

        val updatedEntries = if (connectFromNodeId == null || connectFromNodeId !in validNodeIds) {
            if (node.id in graph.entryNodeIds) graph.entryNodeIds else graph.entryNodeIds + node.id
        } else {
            graph.entryNodeIds
        }

        val updatedGraph = graph.copy(
            entryNodeIds = updatedEntries,
            nodes = updatedNodes,
            edges = updatedEdges,
        )
        if (updatedGraph == graph) return
        commitMutation(current.copy(executionGraph = updatedGraph))
    }

    fun updateDagNode(node: DagNode) {
        val current = _currentRule.value
        val graph = current.executionGraph
        var changed = false
        val updatedNodes = graph.nodes.map { existing ->
            if (existing.id == node.id) {
                if (existing != node) changed = true
                node
            } else {
                existing
            }
        }
        if (!changed) return
        commitMutation(current.copy(executionGraph = graph.copy(nodes = updatedNodes)))
    }

    fun toggleRestoreOnDeactivate(nodeId: String) {
        val current = _currentRule.value
        val graph = current.executionGraph
        var changed = false
        val updatedNodes = graph.nodes.map { existing ->
            if (existing.id == nodeId) {
                changed = true
                existing.copy(restoreOnDeactivate = !existing.restoreOnDeactivate)
            } else {
                existing
            }
        }
        if (!changed) return
        commitMutation(current.copy(executionGraph = graph.copy(nodes = updatedNodes)))
    }

    fun moveElementPosition(
        elementId: String,
        newPos: CanvasPosition,
        recordUndo: Boolean = false,
    ) {
        val current = _currentRule.value
        var changed = false

        val updatedTriggers = current.triggers.map { trigger ->
            if (trigger.id == elementId && trigger.position != newPos) {
                changed = true
                trigger.copy(position = newPos)
            } else {
                trigger
            }
        }

        val updatedConstraints = if (!changed) {
            current.constraints.map { constraint ->
                if (constraint.id == elementId && constraint.position != newPos) {
                    changed = true
                    constraint.copy(position = newPos)
                } else {
                    constraint
                }
            }
        } else {
            current.constraints
        }

        val updatedNodes = if (!changed) {
            current.executionGraph.nodes.map { node ->
                if (node.id == elementId && node.position != newPos) {
                    changed = true
                    node.copy(position = newPos)
                } else {
                    node
                }
            }
        } else {
            current.executionGraph.nodes
        }

        if (!changed) return

        val updatedRule = current.copy(
            triggers = updatedTriggers,
            constraints = updatedConstraints,
            executionGraph = current.executionGraph.copy(nodes = updatedNodes),
        )
        if (recordUndo) {
            commitMutation(updatedRule)
        } else {
            applyRuleState(updatedRule)
        }
    }

    fun connectNodes(
        fromNodeId: String,
        toNodeId: String,
        branchLabel: String = "next",
    ) {
        val current = _currentRule.value
        val graph = current.executionGraph
        val nodeIds = graph.nodes.mapTo(HashSet()) { it.id }
        if (toNodeId !in nodeIds) return

        val isTriggerOrConstraintSource =
            current.triggers.any { it.id == fromNodeId } || current.constraints.any { it.id == fromNodeId }
        if (isTriggerOrConstraintSource) {
            if (toNodeId in graph.entryNodeIds) return
            val updatedGraph = graph.copy(entryNodeIds = graph.entryNodeIds + toNodeId)
            commitMutation(current.copy(executionGraph = updatedGraph))
            return
        }

        if (fromNodeId !in nodeIds || fromNodeId == toNodeId) return

        val newEdge = DagEdge(
            fromNodeId = fromNodeId,
            toNodeId = toNodeId,
            branchLabel = branchLabel,
        )
        if (newEdge in graph.edges) return

        val updatedEntries = if (graph.entryNodeIds.size > 1) {
            graph.entryNodeIds.filterNot { it == toNodeId }
        } else {
            graph.entryNodeIds
        }

        val updatedGraph = graph.copy(
            entryNodeIds = updatedEntries,
            edges = graph.edges + newEdge,
        )
        commitMutation(current.copy(executionGraph = updatedGraph))
    }

    fun updateEdgeLabel(
        fromNodeId: String,
        toNodeId: String,
        newLabel: String,
    ) {
        val current = _currentRule.value
        val graph = current.executionGraph
        var changed = false
        val updatedEdges = graph.edges.map { edge ->
            if (edge.fromNodeId == fromNodeId && edge.toNodeId == toNodeId && edge.branchLabel != newLabel) {
                changed = true
                edge.copy(branchLabel = newLabel)
            } else {
                edge
            }
        }
        if (!changed) return
        commitMutation(current.copy(executionGraph = graph.copy(edges = updatedEdges)))
    }

    fun disconnectEdge(
        fromNodeId: String,
        toNodeId: String,
        branchLabel: String? = null,
    ) {
        val current = _currentRule.value
        val graph = current.executionGraph
        val isDagSource = graph.nodes.any { it.id == fromNodeId }
        if (!isDagSource) {
            if (toNodeId !in graph.entryNodeIds) return
            val updatedEntries = graph.entryNodeIds.filterNot { it == toNodeId }
            commitMutation(current.copy(executionGraph = graph.copy(entryNodeIds = updatedEntries)))
            return
        }
        val updatedEdges = graph.edges.filterNot { edge ->
            edge.fromNodeId == fromNodeId &&
                edge.toNodeId == toNodeId &&
                (branchLabel == null || edge.branchLabel == branchLabel)
        }
        if (updatedEdges.size == graph.edges.size) return
        commitMutation(current.copy(executionGraph = graph.copy(edges = updatedEdges)))
    }

    fun removeDagNode(nodeId: String) {
        val current = _currentRule.value
        val graph = current.executionGraph
        val updatedNodes = graph.nodes.filterNot { it.id == nodeId }
        if (updatedNodes.size == graph.nodes.size) return

        val updatedEntries = graph.entryNodeIds.filterNot { it == nodeId }
        val updatedEdges = graph.edges.filterNot {
            it.fromNodeId == nodeId || it.toNodeId == nodeId
        }
        val updatedGraph = graph.copy(
            entryNodeIds = updatedEntries,
            nodes = updatedNodes,
            edges = updatedEdges,
        )
        commitMutation(current.copy(executionGraph = updatedGraph))
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val previous = undoStack.removeLast()
        redoStack.addLast(_currentRule.value)
        applyRuleState(previous)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(_currentRule.value)
        applyRuleState(next)
    }

    private fun commitMutation(nextRule: AutomationRuleAST) {
        undoStack.addLast(_currentRule.value)
        while (undoStack.size > MAX_UNDO_HISTORY) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        applyRuleState(nextRule)
    }

    private fun applyRuleState(rule: AutomationRuleAST) {
        _currentRule.value = rule
        _flowchartProjection.value = projectFlowchart(rule)
        _linearCardProjection.value = projectLinearCard(rule)
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun projectFlowchart(rule: AutomationRuleAST): FlowchartProjection {
        val dag = rule.executionGraph
        val validNodeIds = dag.nodes.mapTo(HashSet()) { it.id }
        val validEntryIds = dag.entryNodeIds.filter { it in validNodeIds }
        val wires = ArrayList<FlowchartWire>()

        if (rule.triggers.isNotEmpty() && rule.constraints.isNotEmpty()) {
            for (trigger in rule.triggers) {
                for (constraint in rule.constraints) {
                    wires.add(FlowchartWire(fromId = trigger.id, toId = constraint.id, label = "trigger"))
                }
            }
            for (constraint in rule.constraints) {
                for (entryId in validEntryIds) {
                    wires.add(FlowchartWire(fromId = constraint.id, toId = entryId, label = "pass"))
                }
            }
        } else if (rule.triggers.isNotEmpty()) {
            for (trigger in rule.triggers) {
                for (entryId in validEntryIds) {
                    wires.add(FlowchartWire(fromId = trigger.id, toId = entryId, label = "trigger"))
                }
            }
        } else if (rule.constraints.isNotEmpty()) {
            for (constraint in rule.constraints) {
                for (entryId in validEntryIds) {
                    wires.add(FlowchartWire(fromId = constraint.id, toId = entryId, label = "pass"))
                }
            }
        }

        for (edge in dag.edges) {
            if (edge.fromNodeId in validNodeIds && edge.toNodeId in validNodeIds) {
                wires.add(
                    FlowchartWire(
                        fromId = edge.fromNodeId,
                        toId = edge.toNodeId,
                        label = edge.branchLabel,
                    ),
                )
            }
        }

        return FlowchartProjection(
            ruleId = rule.ruleId,
            triggers = rule.triggers,
            constraints = rule.constraints,
            dagNodes = dag.nodes,
            wires = wires,
        )
    }

    private fun projectLinearCard(rule: AutomationRuleAST): LinearCardProjection {
        val dag = rule.executionGraph
        val nodeById = dag.nodes.associateBy { it.id }
        val validEdges = dag.edges.filter { it.fromNodeId in nodeById && it.toNodeId in nodeById }
        val outgoingByFrom = validEdges.groupBy { it.fromNodeId }
        val incomingCount = HashMap<String, Int>(dag.nodes.size)
        for (edge in validEdges) {
            incomingCount[edge.toNodeId] = (incomingCount[edge.toNodeId] ?: 0) + 1
        }

        val visited = LinkedHashSet<String>()
        val thenItems = ArrayList<LinearThenItem>()

        for (entryId in dag.entryNodeIds) {
            if (entryId in nodeById && entryId !in visited) {
                walkLinearChain(
                    startId = entryId,
                    nodeById = nodeById,
                    validEdges = validEdges,
                    outgoingByFrom = outgoingByFrom,
                    visited = visited,
                    out = thenItems,
                )
            }
        }

        // Losslessly project any disconnected root nodes first, then any remaining orphan cycles
        for (node in dag.nodes) {
            if (node.id !in visited && (incomingCount[node.id] ?: 0) == 0) {
                walkLinearChain(
                    startId = node.id,
                    nodeById = nodeById,
                    validEdges = validEdges,
                    outgoingByFrom = outgoingByFrom,
                    visited = visited,
                    out = thenItems,
                )
            }
        }

        for (node in dag.nodes) {
            if (node.id !in visited) {
                walkLinearChain(
                    startId = node.id,
                    nodeById = nodeById,
                    validEdges = validEdges,
                    outgoingByFrom = outgoingByFrom,
                    visited = visited,
                    out = thenItems,
                )
            }
        }

        return LinearCardProjection(
            ruleId = rule.ruleId,
            whenTriggers = rule.triggers,
            onlyIfConstraints = rule.constraints,
            thenItems = thenItems,
        )
    }

    private fun walkLinearChain(
        startId: String,
        nodeById: Map<String, DagNode>,
        validEdges: List<DagEdge>,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: MutableSet<String>,
        out: MutableList<LinearThenItem>,
    ) {
        var currentId: String? = startId
        while (currentId != null) {
            if (currentId in visited) break
            val node = nodeById[currentId] ?: break
            val outgoing = outgoingByFrom[node.id].orEmpty()
            val isLoopHead = isLoopHead(node.id, outgoing, outgoingByFrom, visited)
            val isBranchOrLoop = node.kind == NodeKind.FORK ||
                node.kind == NodeKind.LOOP ||
                node.kind == NodeKind.CONDITION ||
                outgoing.size > 1 ||
                isLoopHead

            if (!isBranchOrLoop) {
                visited.add(node.id)
                out.add(LinearThenItem.SimpleAction(node))
                currentId = outgoing.firstOrNull()?.toNodeId
                continue
            }

            visited.add(node.id)
            val summaryType = when {
                node.kind == NodeKind.FORK -> "FORK"
                node.kind == NodeKind.LOOP || isLoopHead -> "LOOP"
                node.kind == NodeKind.CONDITION -> "CONDITION"
                else -> "BRANCH"
            }

            if (summaryType == "LOOP") {
                currentId = emitLoopBlock(
                    rootNode = node,
                    outgoing = outgoing,
                    nodeById = nodeById,
                    validEdges = validEdges,
                    outgoingByFrom = outgoingByFrom,
                    visited = visited,
                    out = out,
                )
            } else {
                currentId = emitBranchBlock(
                    rootNode = node,
                    summaryType = summaryType,
                    outgoing = outgoing,
                    nodeById = nodeById,
                    validEdges = validEdges,
                    outgoingByFrom = outgoingByFrom,
                    visited = visited,
                    out = out,
                )
            }
        }
    }

    private fun emitLoopBlock(
        rootNode: DagNode,
        outgoing: List<DagEdge>,
        nodeById: Map<String, DagNode>,
        validEdges: List<DagEdge>,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: MutableSet<String>,
        out: MutableList<LinearThenItem>,
    ): String? {
        val bodyEdges = outgoing.filter { edge ->
            edge.toNodeId == rootNode.id ||
                (edge.toNodeId !in visited && canReach(edge.toNodeId, rootNode.id, outgoingByFrom, visited))
        }.ifEmpty {
            if (outgoing.size == 1 && !isExitLabel(outgoing.first().branchLabel)) {
                outgoing
            } else {
                outgoing.filterNot { isExitLabel(it.branchLabel) }
            }
        }

        val exitEdges = outgoing.filter { it !in bodyEdges }
        val exitTargetIds = exitEdges.mapTo(HashSet()) { it.toNodeId }

        val nestedIds = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        for (edge in bodyEdges) {
            val targetId = edge.toNodeId
            if (targetId != rootNode.id && targetId !in visited && targetId !in exitTargetIds && nestedIds.add(targetId)) {
                queue.addLast(targetId)
            }
        }
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            for (edge in outgoingByFrom[id].orEmpty()) {
                val nextId = edge.toNodeId
                if (nextId != rootNode.id && nextId !in visited && nextId !in exitTargetIds && nestedIds.add(nextId)) {
                    queue.addLast(nextId)
                }
            }
        }

        visited.addAll(nestedIds)
        val nestedNodes = nestedIds.mapNotNull { nodeById[it] }
        val nestedEdges = validEdges.filter { edge ->
            val fromRootIntoLoop = edge.fromNodeId == rootNode.id && edge in bodyEdges
            val insideLoop = edge.fromNodeId in nestedIds && (edge.toNodeId in nestedIds || edge.toNodeId == rootNode.id)
            fromRootIntoLoop || insideLoop
        }.distinct()

        out.add(
            LinearThenItem.CollapsibleBranchBlock(
                rootNode = rootNode,
                nestedNodes = nestedNodes,
                nestedEdges = nestedEdges,
                summaryType = "LOOP",
            ),
        )

        val continuationId = exitEdges.firstOrNull()?.toNodeId
        return continuationId?.takeIf { it !in visited }
    }

    private fun emitBranchBlock(
        rootNode: DagNode,
        summaryType: String,
        outgoing: List<DagEdge>,
        nodeById: Map<String, DagNode>,
        validEdges: List<DagEdge>,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: MutableSet<String>,
        out: MutableList<LinearThenItem>,
    ): String? {
        val mergeId = findCommonMergeNode(outgoing, nodeById, outgoingByFrom, visited)
        val mergeNode = mergeId?.let { nodeById[it] }
        val includeMergeInBlock = mergeNode?.kind == NodeKind.JOIN &&
            outgoingByFrom[mergeNode.id].orEmpty().size <= 1

        val continuationId: String? = when {
            mergeId == null -> null
            includeMergeInBlock -> outgoingByFrom[mergeId]?.firstOrNull()?.toNodeId
            else -> mergeId
        }

        val stopAtId = if (includeMergeInBlock) null else mergeId
        val nestedIds = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()

        for (edge in outgoing) {
            val targetId = edge.toNodeId
            if (targetId != stopAtId && targetId !in visited && nestedIds.add(targetId)) {
                queue.addLast(targetId)
            }
        }
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (includeMergeInBlock && id == mergeId) continue
            for (edge in outgoingByFrom[id].orEmpty()) {
                val nextId = edge.toNodeId
                if (nextId != stopAtId && nextId !in visited && nestedIds.add(nextId)) {
                    queue.addLast(nextId)
                }
            }
        }

        visited.addAll(nestedIds)
        val nestedNodes = nestedIds.mapNotNull { nodeById[it] }
        val nestedEdges = validEdges.filter { edge ->
            val fromRoot = edge.fromNodeId == rootNode.id &&
                (edge.toNodeId in nestedIds || edge.toNodeId == stopAtId)
            val fromNested = edge.fromNodeId in nestedIds &&
                (edge.toNodeId in nestedIds || edge.toNodeId == stopAtId || edge.toNodeId == rootNode.id)
            fromRoot || fromNested
        }.distinct()

        out.add(
            LinearThenItem.CollapsibleBranchBlock(
                rootNode = rootNode,
                nestedNodes = nestedNodes,
                nestedEdges = nestedEdges,
                summaryType = summaryType,
            ),
        )

        return continuationId?.takeIf { it !in visited }
    }

    private fun findCommonMergeNode(
        outgoing: List<DagEdge>,
        nodeById: Map<String, DagNode>,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: Set<String>,
    ): String? {
        if (outgoing.size < 2) return null

        val branchDistances = outgoing.map { edge ->
            bfsDistances(edge.toNodeId, outgoingByFrom, visited)
        }
        var commonIds = branchDistances.first().keys.toSet()
        for (i in 1 until branchDistances.size) {
            commonIds = commonIds.intersect(branchDistances[i].keys)
            if (commonIds.isEmpty()) return null
        }

        return commonIds.minWithOrNull(
            compareBy<String>(
                { if (nodeById[it]?.kind == NodeKind.JOIN) 0 else 1 },
                { id -> branchDistances.sumOf { it[id] ?: Int.MAX_VALUE } },
            ),
        )
    }

    private fun bfsDistances(
        startId: String,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: Set<String>,
    ): Map<String, Int> {
        if (startId in visited) return emptyMap()
        val distances = LinkedHashMap<String, Int>()
        val queue = ArrayDeque<String>()
        distances[startId] = 0
        queue.addLast(startId)

        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            val nextDist = (distances[id] ?: 0) + 1
            for (edge in outgoingByFrom[id].orEmpty()) {
                val targetId = edge.toNodeId
                if (targetId !in visited && targetId !in distances) {
                    distances[targetId] = nextDist
                    queue.addLast(targetId)
                }
            }
        }
        return distances
    }

    private fun isLoopHead(
        nodeId: String,
        outgoing: List<DagEdge>,
        outgoingByFrom: Map<String, List<DagEdge>>,
        visited: Set<String>,
    ): Boolean {
        for (edge in outgoing) {
            if (edge.toNodeId == nodeId) return true
            if (edge.toNodeId !in visited && canReach(edge.toNodeId, nodeId, outgoingByFrom, visited)) {
                return true
            }
        }
        return false
    }

    private fun canReach(
        startId: String,
        targetId: String,
        outgoingByFrom: Map<String, List<DagEdge>>,
        blocked: Set<String>,
    ): Boolean {
        if (startId == targetId) return true
        val seen = HashSet<String>()
        val queue = ArrayDeque<String>()
        seen.add(startId)
        queue.addLast(startId)

        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            for (edge in outgoingByFrom[id].orEmpty()) {
                val nextId = edge.toNodeId
                if (nextId == targetId) return true
                if (nextId !in blocked && seen.add(nextId)) {
                    queue.addLast(nextId)
                }
            }
        }
        return false
    }

    private fun isExitLabel(label: String): Boolean {
        val normalized = label.trim().lowercase()
        return normalized == "done" ||
            normalized == "exit" ||
            normalized == "after" ||
            normalized == "break" ||
            normalized == "complete"
    }

    private companion object {
        private const val MAX_UNDO_HISTORY = 100

        private fun createEmptyRule(): AutomationRuleAST = AutomationRuleAST(
            ruleId = UUID.randomUUID().toString(),
            metadata = RuleMetadata(title = "Untitled Rule"),
            triggers = emptyList(),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = emptyList(),
                nodes = emptyList(),
                edges = emptyList(),
            ),
        )
    }
}
