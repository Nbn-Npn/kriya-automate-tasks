package com.automatetasks.app.runtime.engine

import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.CollisionPolicy
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.state.StateSnapshotManager
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.variable.ScopedVariableEngine
import com.automatetasks.app.core.variable.VariableScope
import com.automatetasks.app.runtime.privilege.PrivilegeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class FiberScheduler(
    private val variableEngine: ScopedVariableEngine,
    private val stateSnapshotManager: StateSnapshotManager,
    private val contextEvaluator: ContextEvaluator,
    private val inspector: ExecutionInspector,
    private val privilegeManager: PrivilegeManager? = null,
    private val aiStepExecutor: (suspend (String, String, String) -> JSONObject)? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    private val fiberRegistryLock = Any()
    private val activeFibersByRule = LinkedHashMap<String, LinkedHashMap<String, Job>>()
    private val knownRuleTitles = ConcurrentHashMap<String, String>()
    private val simulatedSettings = ConcurrentHashMap<String, String>()

    private val _activeFiberCount = MutableStateFlow(0)
    val activeFiberCount: StateFlow<Int> = _activeFiberCount.asStateFlow()

    private val actionGroupMutexes: Map<ActionGroup, Mutex> = mapOf(
        ActionGroup.SPEECH to Mutex(),
        ActionGroup.JAVASCRIPT to Mutex(),
        ActionGroup.FIX to Mutex(),
        ActionGroup.VOICE to Mutex(),
        ActionGroup.PROXY to Mutex(),
        ActionGroup.PROXY_SCENE to Mutex(),
    )

    var settingReader: (String) -> String = { key ->
        simulatedSettings[key].orEmpty()
    }

    var settingWriter: (String, String) -> Boolean = { key, value ->
        simulatedSettings[key] = value
        true
    }

    var actionExecutor: (suspend (ruleId: String, node: DagNode, resolvedParams: Map<String, String>) -> String?)? = null

    fun triggerRule(
        rule: AutomationRuleAST,
        eventPayload: Map<String, String> = emptyMap(),
        skipConstraints: Boolean = false,
    ): String? {
        knownRuleTitles[rule.ruleId] = rule.metadata.title
        val fiberId = UUID.randomUUID().toString()

        if (!prepareCollisionPolicy(rule, fiberId)) {
            return null
        }

        if (!evaluateConstraintsIfNeeded(rule, fiberId, skipConstraints)) {
            return null
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                injectEventPayload(rule.ruleId, eventPayload)
                executeGraph(rule, fiberId)
            } finally {
                unregisterFiber(rule.ruleId, fiberId)
            }
        }

        registerFiber(rule.ruleId, fiberId, job)
        if (!job.start()) {
            unregisterFiber(rule.ruleId, fiberId)
            return null
        }
        return fiberId
    }

    suspend fun executeRuleAwait(
        rule: AutomationRuleAST,
        eventPayload: Map<String, String> = emptyMap(),
        skipConstraints: Boolean = false,
    ): Boolean {
        knownRuleTitles[rule.ruleId] = rule.metadata.title
        val fiberId = UUID.randomUUID().toString()

        val previousJobs = prepareCollisionPolicyForAwait(rule, fiberId) ?: return false
        for (oldJob in previousJobs) {
            oldJob.cancel()
        }

        if (!evaluateConstraintsIfNeeded(rule, fiberId, skipConstraints)) {
            return false
        }

        return coroutineScope {
            val fiberJob = currentCoroutineContext()[Job]
                ?: error("executeRuleAwait requires an active Job in CoroutineContext")
            registerFiber(rule.ruleId, fiberId, fiberJob)
            try {
                injectEventPayload(rule.ruleId, eventPayload)
                executeGraph(rule, fiberId)
            } finally {
                unregisterFiber(rule.ruleId, fiberId)
            }
        }
    }

    fun testSingleNode(rule: AutomationRuleAST, nodeId: String) {
        knownRuleTitles[rule.ruleId] = rule.metadata.title
        val node = rule.executionGraph.nodes.firstOrNull { it.id == nodeId } ?: return
        val fiberId = UUID.randomUUID().toString()

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val graphContext = GraphContext(
                    rule = rule,
                    fiberId = fiberId,
                    nodesById = rule.executionGraph.nodes.associateBy { it.id },
                    outgoingByNode = rule.executionGraph.edges.groupBy { it.fromNodeId },
                    incomingByNode = rule.executionGraph.edges.groupBy { it.toNodeId },
                )
                executeSingleNodeOnly(graphContext, node, emptyMap())
            } finally {
                unregisterFiber(rule.ruleId, fiberId)
            }
        }

        registerFiber(rule.ruleId, fiberId, job)
        if (!job.start()) {
            unregisterFiber(rule.ruleId, fiberId)
        }
    }

    fun deactivateRuleState(ruleId: String) {
        val jobsToCancel = drainRuleFibers(ruleId)
        for (job in jobsToCancel) {
            job.cancel()
        }

        val reverted = stateSnapshotManager.deactivateRule(ruleId, settingWriter)
        val ruleTitle = knownRuleTitles[ruleId] ?: ruleId
        for ((settingKey, baselineValue) in reverted) {
            inspector.recordNodeFinish(
                ruleId = ruleId,
                ruleTitle = ruleTitle,
                fiberId = "deactivate",
                nodeId = "restore_$settingKey",
                blockTypeKey = settingKey,
                status = TraceStatus.RESTORED,
                durationMs = 0L,
                detail = "Restored $settingKey=$baselineValue",
            )
        }

        variableEngine.clearRuleScope(ruleId)
    }

    private fun prepareCollisionPolicy(rule: AutomationRuleAST, fiberId: String): Boolean {
        val jobsToCancel: List<Job>
        synchronized(fiberRegistryLock) {
            val activeForRule = activeFibersByRule[rule.ruleId]
            val hasRunning = activeForRule?.values?.any { it.isActive } == true
            when (rule.metadata.collisionPolicy) {
                CollisionPolicy.ABORT_NEW -> {
                    if (hasRunning) {
                        inspector.recordNodeFinish(
                            ruleId = rule.ruleId,
                            ruleTitle = rule.metadata.title,
                            fiberId = fiberId,
                            nodeId = NODE_ID_COLLISION,
                            blockTypeKey = BLOCK_COLLISION_ABORT,
                            status = TraceStatus.SKIPPED,
                            durationMs = 0L,
                            detail = "Skipped due to ABORT_NEW collision policy",
                        )
                        return false
                    }
                    jobsToCancel = emptyList()
                }
                CollisionPolicy.ABORT_EXISTING -> {
                    jobsToCancel = activeFibersByRule.remove(rule.ruleId)?.values?.toList().orEmpty()
                    updateActiveFiberCountLocked()
                }
                CollisionPolicy.RUN_BOTH_TOGETHER -> {
                    jobsToCancel = emptyList()
                }
            }
        }
        for (job in jobsToCancel) {
            job.cancel()
        }
        return true
    }

    private fun prepareCollisionPolicyForAwait(rule: AutomationRuleAST, fiberId: String): List<Job>? {
        synchronized(fiberRegistryLock) {
            val activeForRule = activeFibersByRule[rule.ruleId]
            val hasRunning = activeForRule?.values?.any { it.isActive } == true
            return when (rule.metadata.collisionPolicy) {
                CollisionPolicy.ABORT_NEW -> {
                    if (hasRunning) {
                        inspector.recordNodeFinish(
                            ruleId = rule.ruleId,
                            ruleTitle = rule.metadata.title,
                            fiberId = fiberId,
                            nodeId = NODE_ID_COLLISION,
                            blockTypeKey = BLOCK_COLLISION_ABORT,
                            status = TraceStatus.SKIPPED,
                            durationMs = 0L,
                            detail = "Skipped due to ABORT_NEW collision policy",
                        )
                        null
                    } else {
                        emptyList()
                    }
                }
                CollisionPolicy.ABORT_EXISTING -> {
                    val existing = activeFibersByRule.remove(rule.ruleId)?.values?.toList().orEmpty()
                    updateActiveFiberCountLocked()
                    existing
                }
                CollisionPolicy.RUN_BOTH_TOGETHER -> emptyList()
            }
        }
    }

    private fun evaluateConstraintsIfNeeded(
        rule: AutomationRuleAST,
        fiberId: String,
        skipConstraints: Boolean,
    ): Boolean {
        if (skipConstraints) return true
        val report = contextEvaluator.evaluate(rule.constraints, rule.ruleId)
        if (!report.passed) {
            inspector.recordNodeFinish(
                ruleId = rule.ruleId,
                ruleTitle = rule.metadata.title,
                fiberId = fiberId,
                nodeId = NODE_ID_CONSTRAINTS,
                blockTypeKey = BLOCK_CONSTRAINTS_FAILED,
                status = TraceStatus.SKIPPED,
                durationMs = 0L,
                detail = "Constraints failed (${report.evaluatedConstraintIds.joinToString(",")})",
            )
            return false
        }
        return true
    }

    private fun injectEventPayload(ruleId: String, eventPayload: Map<String, String>) {
        if (eventPayload.isEmpty()) return

        for ((key, value) in eventPayload) {
            variableEngine.putVariable(
                AutomationVariable.StringVariable(key, VariableScope.RULE_LIFECYCLE, value),
                ruleId = ruleId,
            )
        }

        val rawEvtPayload = eventPayload[ScopedVariableEngine.EVT_PAYLOAD]
        if (rawEvtPayload != null) {
            val parsedJson = try {
                JSONObject(rawEvtPayload)
            } catch (_: JSONException) {
                null
            }
            if (parsedJson != null) {
                variableEngine.putVariable(
                    AutomationVariable.JsonObjectVariable(
                        id = ScopedVariableEngine.EVT_PAYLOAD,
                        scope = VariableScope.RULE_LIFECYCLE,
                        data = parsedJson,
                    ),
                    ruleId = ruleId,
                )
            }
        } else {
            val payloadJson = JSONObject()
            for ((key, value) in eventPayload) {
                payloadJson.put(key, value)
            }
            variableEngine.putVariable(
                AutomationVariable.JsonObjectVariable(
                    id = ScopedVariableEngine.EVT_PAYLOAD,
                    scope = VariableScope.RULE_LIFECYCLE,
                    data = payloadJson,
                ),
                ruleId = ruleId,
            )
        }
    }

    private suspend fun executeGraph(rule: AutomationRuleAST, fiberId: String): Boolean {
        val graph = rule.executionGraph
        if (graph.nodes.isEmpty()) return true

        val nodesById = graph.nodes.associateBy { it.id }
        val outgoingByNode = graph.edges.groupBy { it.fromNodeId }
        val incomingByNode = graph.edges.groupBy { it.toNodeId }

        val entryNodes = resolveEntryNodes(graph, nodesById, incomingByNode)
        if (entryNodes.isEmpty()) return true

        val context = GraphContext(
            rule = rule,
            fiberId = fiberId,
            nodesById = nodesById,
            outgoingByNode = outgoingByNode,
            incomingByNode = incomingByNode,
        )

        var allSucceeded = true
        for (entryNode in entryNodes) {
            currentCoroutineContext().ensureActive()
            val result = traverseFromNode(
                ctx = context,
                node = entryNode,
                stepLocals = emptyMap(),
                forkDepth = 0,
                enclosingLoopIds = emptySet(),
                activePathIds = emptySet(),
            )
            if (!result.succeeded) {
                allSucceeded = false
                break
            }
        }
        return allSucceeded
    }

    private fun resolveEntryNodes(
        graph: RootDAGNode,
        nodesById: Map<String, DagNode>,
        incomingByNode: Map<String, List<DagEdge>>,
    ): List<DagNode> {
        if (graph.entryNodeIds.isNotEmpty()) {
            return graph.entryNodeIds.mapNotNull { nodesById[it] }
        }
        return graph.nodes.filter { incomingByNode[it.id].isNullOrEmpty() }
    }

    private suspend fun traverseFromNode(
        ctx: GraphContext,
        node: DagNode,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        currentCoroutineContext().ensureActive()

        if (node.id in enclosingLoopIds) {
            return TraversalResult(succeeded = true)
        }
        if (node.id in activePathIds) {
            return TraversalResult(succeeded = true)
        }

        if (node.kind == NodeKind.JOIN && forkDepth > 0) {
            return TraversalResult(succeeded = true, reachedJoinIds = listOf(node.id))
        }

        val nextPathIds = activePathIds + node.id
        val outgoing = ctx.outgoingByNode[node.id].orEmpty()
        val hasForkEdges = outgoing.any { it.branchLabel.equals(BRANCH_FORK, ignoreCase = true) }

        return when {
            node.kind == NodeKind.FORK || hasForkEdges -> {
                executeForkNode(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, nextPathIds)
            }
            node.kind == NodeKind.LOOP -> {
                executeLoopNode(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, nextPathIds)
            }
            node.kind == NodeKind.CONDITION -> {
                executeConditionNode(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, nextPathIds)
            }
            node.kind == NodeKind.TRIGGER || node.kind == NodeKind.JOIN -> {
                executePassthroughNode(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, nextPathIds)
            }
            else -> {
                executeActionLikeNode(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, nextPathIds)
            }
        }
    }

    private suspend fun executeForkNode(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, node.id, node.blockTypeKey)

        val branchEdges = if (node.kind == NodeKind.FORK) {
            outgoing.filterNot { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
        } else {
            outgoing.filter { it.branchLabel.equals(BRANCH_FORK, ignoreCase = true) }
        }

        val branchResults = try {
            coroutineScope {
                branchEdges.map { edge ->
                    inspector.recordWireTraversal(node.id, edge.toNodeId)
                    async {
                        val target = ctx.nodesById[edge.toNodeId]
                            ?: return@async TraversalResult(succeeded = true)
                        traverseFromNode(
                            ctx = ctx,
                            node = target,
                            stepLocals = stepLocals,
                            forkDepth = forkDepth + 1,
                            enclosingLoopIds = enclosingLoopIds,
                            activePathIds = activePathIds,
                        )
                    }
                }.awaitAll()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val elapsedMs = elapsedMillis(startNs)
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                t.message ?: t.javaClass.simpleName,
            )
            return handleNodeFailure(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, activePathIds, t)
        }

        val elapsedMs = elapsedMillis(startNs)
        val allBranchesOk = branchResults.all { it.succeeded }
        if (!allBranchesOk) {
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                "One or more parallel fork branches failed",
            )
            if (!node.continueOnError) {
                val errorEdges = outgoing.filter { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
                if (errorEdges.isNotEmpty()) {
                    return traverseEdges(ctx, node.id, errorEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
                }
                return TraversalResult(succeeded = false)
            }
        } else {
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.SUCCEEDED,
                elapsedMs,
            )
        }

        val joinArrivalCounts = LinkedHashMap<String, Int>()
        for (result in branchResults) {
            for (joinId in result.reachedJoinIds) {
                joinArrivalCounts[joinId] = (joinArrivalCounts[joinId] ?: 0) + 1
            }
        }

        val propagatedJoins = ArrayList<String>()
        var combinedResult = true
        for ((joinId, arrivals) in joinArrivalCounts) {
            val joinNode = ctx.nodesById[joinId] ?: continue
            val inDegree = ctx.incomingByNode[joinId]?.size ?: 0
            val shouldExecuteJoinHere = forkDepth == 0 || arrivals >= inDegree
            if (shouldExecuteJoinHere) {
                val joinResult = executeJoinAndContinue(
                    ctx = ctx,
                    joinNode = joinNode,
                    stepLocals = stepLocals,
                    forkDepth = forkDepth,
                    enclosingLoopIds = enclosingLoopIds,
                    activePathIds = activePathIds,
                )
                if (!joinResult.succeeded) {
                    combinedResult = false
                }
                propagatedJoins.addAll(joinResult.reachedJoinIds)
            } else {
                repeat(arrivals) { propagatedJoins.add(joinId) }
            }
        }

        if (node.kind != NodeKind.FORK) {
            val nonForkNext = outgoing.filter {
                !it.branchLabel.equals(BRANCH_FORK, ignoreCase = true) &&
                    !it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true)
            }
            if (nonForkNext.isNotEmpty()) {
                val seqResult = traverseEdges(ctx, node.id, nonForkNext, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
                if (!seqResult.succeeded) combinedResult = false
                propagatedJoins.addAll(seqResult.reachedJoinIds)
            }
        }

        return TraversalResult(succeeded = combinedResult, reachedJoinIds = propagatedJoins)
    }

    private suspend fun executeJoinAndContinue(
        ctx: GraphContext,
        joinNode: DagNode,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, joinNode.id, joinNode.blockTypeKey)
        val elapsedMs = elapsedMillis(startNs)
        inspector.recordNodeFinish(
            ctx.rule.ruleId,
            ctx.rule.metadata.title,
            ctx.fiberId,
            joinNode.id,
            joinNode.blockTypeKey,
            TraceStatus.SUCCEEDED,
            elapsedMs,
        )
        val nextEdges = ctx.outgoingByNode[joinNode.id].orEmpty()
            .filterNot { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
        return traverseEdges(
            ctx = ctx,
            fromNodeId = joinNode.id,
            edges = nextEdges,
            stepLocals = stepLocals,
            forkDepth = forkDepth,
            enclosingLoopIds = enclosingLoopIds,
            activePathIds = activePathIds + joinNode.id,
        )
    }

    private suspend fun executeLoopNode(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, node.id, node.blockTypeKey)

        val resolvedParams = interpolateParams(node.parameters, ctx.rule.ruleId, stepLocals)
        val requestedIterations = resolvedParams[AstParameterKeys.ITERATIONS]?.toIntOrNull()
            ?: resolvedParams["count"]?.toIntOrNull()
            ?: 1
        val iterations = requestedIterations.coerceIn(0, MAX_LOOP_ITERATIONS)

        val loopBodyEdges = outgoing.filter { it.branchLabel.equals(BRANCH_LOOP, ignoreCase = true) }
        val exitEdges = outgoing.filter { it.branchLabel.equals(BRANCH_NEXT, ignoreCase = true) }

        val nestedLoopIds = enclosingLoopIds + node.id
        var loopFailed = false
        var propagatedJoins = emptyList<String>()

        try {
            for (index in 0 until iterations) {
                currentCoroutineContext().ensureActive()
                val loopLocals = LinkedHashMap(stepLocals).apply {
                    put("loop.index", AutomationVariable.IntegerVariable("loop.index", VariableScope.STEP_LOCAL, index))
                    put("loop.iteration", AutomationVariable.IntegerVariable("loop.iteration", VariableScope.STEP_LOCAL, index + 1))
                }
                val iterResult = traverseEdges(
                    ctx = ctx,
                    fromNodeId = node.id,
                    edges = loopBodyEdges,
                    stepLocals = loopLocals,
                    forkDepth = forkDepth,
                    enclosingLoopIds = nestedLoopIds,
                    activePathIds = activePathIds,
                )
                if (!iterResult.succeeded) {
                    loopFailed = true
                    break
                }
                if (iterResult.reachedJoinIds.isNotEmpty()) {
                    propagatedJoins = iterResult.reachedJoinIds
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val elapsedMs = elapsedMillis(startNs)
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                t.message ?: t.javaClass.simpleName,
            )
            return handleNodeFailure(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, activePathIds, t)
        }

        val elapsedMs = elapsedMillis(startNs)
        if (loopFailed) {
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                "Loop body failed",
            )
            if (!node.continueOnError) {
                val errorEdges = outgoing.filter { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
                if (errorEdges.isNotEmpty()) {
                    return traverseEdges(ctx, node.id, errorEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
                }
                return TraversalResult(succeeded = false)
            }
        } else {
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.SUCCEEDED,
                elapsedMs,
            )
        }

        val exitResult = traverseEdges(ctx, node.id, exitEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
        return TraversalResult(
            succeeded = exitResult.succeeded,
            reachedJoinIds = propagatedJoins + exitResult.reachedJoinIds,
        )
    }

    private suspend fun executeConditionNode(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, node.id, node.blockTypeKey)

        val resolvedParams = interpolateParams(node.parameters, ctx.rule.ruleId, stepLocals)
        val passed = try {
            val constraint = ConstraintSpec(
                id = node.id,
                blockTypeKey = node.blockTypeKey,
                parameters = resolvedParams,
            )
            contextEvaluator.evaluate(listOf(constraint), ctx.rule.ruleId).passed
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val elapsedMs = elapsedMillis(startNs)
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                t.message ?: t.javaClass.simpleName,
            )
            return handleNodeFailure(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, activePathIds, t)
        }

        val elapsedMs = elapsedMillis(startNs)
        inspector.recordNodeFinish(
            ctx.rule.ruleId,
            ctx.rule.metadata.title,
            ctx.fiberId,
            node.id,
            node.blockTypeKey,
            TraceStatus.SUCCEEDED,
            elapsedMs,
            detail = "evaluated=$passed",
        )

        val targetBranch = if (passed) BRANCH_TRUE else BRANCH_FALSE
        val matchedEdges = outgoing.filter { it.branchLabel.equals(targetBranch, ignoreCase = true) }
        val selectedEdges = if (matchedEdges.isNotEmpty()) {
            matchedEdges
        } else if (passed && outgoing.none {
                it.branchLabel.equals(BRANCH_TRUE, ignoreCase = true) ||
                    it.branchLabel.equals(BRANCH_FALSE, ignoreCase = true)
            }
        ) {
            outgoing.filter { it.branchLabel.equals(BRANCH_NEXT, ignoreCase = true) }
        } else {
            emptyList()
        }

        return traverseEdges(ctx, node.id, selectedEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
    }

    private suspend fun executePassthroughNode(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, node.id, node.blockTypeKey)
        val elapsedMs = elapsedMillis(startNs)
        inspector.recordNodeFinish(
            ctx.rule.ruleId,
            ctx.rule.metadata.title,
            ctx.fiberId,
            node.id,
            node.blockTypeKey,
            TraceStatus.SUCCEEDED,
            elapsedMs,
        )
        val nextEdges = outgoing.filterNot { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
        return traverseEdges(ctx, node.id, nextEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
    }

    private suspend fun executeActionLikeNode(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        val stoppedBranch = try {
            executeSingleNodeOnly(ctx, node, stepLocals)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            return handleNodeFailure(ctx, node, outgoing, stepLocals, forkDepth, enclosingLoopIds, activePathIds, t)
        }

        if (stoppedBranch) {
            return TraversalResult(succeeded = true)
        }

        val nextEdges = outgoing.filterNot { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
        return traverseEdges(ctx, node.id, nextEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
    }

    /**
     * Executes a single ACTION / AI_STEP / PLUGIN / flow-leaf node with tracing.
     * Returns `true` if execution hit `flw_stop` and should stop this branch cleanly.
     */
    private suspend fun executeSingleNodeOnly(
        ctx: GraphContext,
        node: DagNode,
        stepLocals: Map<String, AutomationVariable<*>>,
    ): Boolean {
        val startNs = System.nanoTime()
        inspector.recordNodeStart(ctx.rule.ruleId, ctx.rule.metadata.title, ctx.fiberId, node.id, node.blockTypeKey)

        val resolvedParams = interpolateParams(node.parameters, ctx.rule.ruleId, stepLocals)
        val mutex = if (node.actionGroup != ActionGroup.NORMAL) {
            actionGroupMutexes[node.actionGroup]
        } else {
            null
        }

        var stopBranch = false
        try {
            val body: suspend () -> Unit = {
                stopBranch = performNodeOperation(ctx.rule.ruleId, node, resolvedParams)
            }
            if (mutex != null) {
                mutex.withLock { body() }
            } else {
                body()
            }
        } catch (ce: CancellationException) {
            val elapsedMs = elapsedMillis(startNs)
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                "Cancelled",
            )
            throw ce
        } catch (t: Throwable) {
            val elapsedMs = elapsedMillis(startNs)
            inspector.recordNodeFinish(
                ctx.rule.ruleId,
                ctx.rule.metadata.title,
                ctx.fiberId,
                node.id,
                node.blockTypeKey,
                TraceStatus.FAILED,
                elapsedMs,
                t.message ?: t.javaClass.simpleName,
            )
            throw t
        }

        val elapsedMs = elapsedMillis(startNs)
        inspector.recordNodeFinish(
            ctx.rule.ruleId,
            ctx.rule.metadata.title,
            ctx.fiberId,
            node.id,
            node.blockTypeKey,
            TraceStatus.SUCCEEDED,
            elapsedMs,
        )
        return stopBranch
    }

    private suspend fun performNodeOperation(
        ruleId: String,
        node: DagNode,
        resolvedParams: Map<String, String>,
    ): Boolean {
        if (resolvedParams["simulateError"]?.equals("true", ignoreCase = true) == true) {
            throw IllegalStateException(resolvedParams["errorMessage"] ?: "Simulated node failure")
        }

        if (node.blockTypeKey == BLOCK_WAIT_DELAY) {
            val delayMs = parseDelayMillis(resolvedParams)
            if (delayMs > 0L) {
                delay(delayMs)
            }
            return false
        }

        if (node.blockTypeKey == BLOCK_STOP) {
            return true
        }

        if (node.kind == NodeKind.AI_STEP) {
            val prompt = resolvedParams[AstParameterKeys.PROMPT]
                ?: resolvedParams["instruction"]
                ?: resolvedParams["text"]
                ?: ""
            val input = resolvedParams["input"]
                ?: resolvedParams["content"]
                ?: resolvedParams["text"]
                ?: JSONObject(resolvedParams).toString()
            val resultJson = if (aiStepExecutor != null) {
                aiStepExecutor.invoke(node.blockTypeKey, prompt, input)
            } else {
                JSONObject().apply {
                    put("blockTypeKey", node.blockTypeKey)
                    put("prompt", prompt)
                    put("simulated", true)
                }
            }
            val targetVariable = resolvedParams[AstParameterKeys.TARGET_VARIABLE]
                ?.takeIf { it.isNotBlank() }
                ?: node.id
            variableEngine.putVariable(
                AutomationVariable.JsonObjectVariable(
                    id = targetVariable,
                    scope = VariableScope.RULE_LIFECYCLE,
                    data = resultJson,
                ),
                ruleId = ruleId,
            )
            return false
        }

        val hasSettingKey = !resolvedParams[AstParameterKeys.SETTING_KEY].isNullOrBlank()
        if (hasSettingKey || isSettingBlockKey(node.blockTypeKey)) {
            val settingKey = resolvedParams[AstParameterKeys.SETTING_KEY]
                ?.takeIf { it.isNotBlank() }
                ?: defaultSettingKeyForBlock(node.blockTypeKey)
            val targetValue = resolvedParams[AstParameterKeys.SETTING_VALUE]
                ?: resolvedParams["value"]
                ?: resolvedParams["level"]
                ?: resolvedParams["mode"]
                ?: resolvedParams["enabled"]
                ?: "true"
            val applied = stateSnapshotManager.applySetting(
                ruleId = ruleId,
                settingKey = settingKey,
                targetValue = targetValue,
                restoreOnDeactivate = node.restoreOnDeactivate,
                readCurrent = settingReader,
                writeTarget = settingWriter,
            )
            if (!applied) {
                throw IllegalStateException("Failed to apply setting '$settingKey' = '$targetValue'")
            }
            return false
        }

        if (node.blockTypeKey == BLOCK_SET_VAR) {
            val targetVar = resolvedParams[AstParameterKeys.TARGET_VARIABLE]
                ?: resolvedParams["name"]
                ?: resolvedParams["key"]
            if (!targetVar.isNullOrBlank()) {
                val value = resolvedParams["value"] ?: resolvedParams["text"] ?: ""
                val scope = if (resolvedParams["scope"]?.equals("GLOBAL_PERSISTENT", ignoreCase = true) == true) {
                    VariableScope.GLOBAL_PERSISTENT
                } else {
                    VariableScope.RULE_LIFECYCLE
                }
                variableEngine.putVariable(
                    AutomationVariable.StringVariable(targetVar, scope, value),
                    ruleId = ruleId,
                )
            }
            return false
        }

        if (privilegeManager != null && node.blockTypeKey in SHELL_BLOCK_KEYS) {
            val command = resolvedParams["command"] ?: resolvedParams["cmd"]
            if (!command.isNullOrBlank()) {
                val cmdResult = privilegeManager.executeCommand(command)
                if (!cmdResult.success) {
                    throw IllegalStateException(
                        cmdResult.stderr.ifBlank { "Shell command failed with exit code ${cmdResult.exitCode}" },
                    )
                }
                val targetVar = resolvedParams[AstParameterKeys.TARGET_VARIABLE]?.takeIf { it.isNotBlank() }
                if (targetVar != null) {
                    variableEngine.putVariable(
                        AutomationVariable.StringVariable(targetVar, VariableScope.RULE_LIFECYCLE, cmdResult.stdout),
                        ruleId = ruleId,
                    )
                }
            }
            return false
        }

        val executor = actionExecutor
        if (executor != null && (node.kind == NodeKind.ACTION || node.kind == NodeKind.PLUGIN)) {
            val output = executor.invoke(ruleId, node, resolvedParams)
            if (output != null) {
                val targetVar = resolvedParams[AstParameterKeys.TARGET_VARIABLE]
                    ?.takeIf { it.isNotBlank() }
                    ?: node.id
                variableEngine.putVariable(
                    AutomationVariable.StringVariable(targetVar, VariableScope.RULE_LIFECYCLE, output),
                    ruleId = ruleId,
                )
            }
        }

        return false
    }

    private suspend fun handleNodeFailure(
        ctx: GraphContext,
        node: DagNode,
        outgoing: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
        error: Throwable,
    ): TraversalResult {
        val errorEdges = outgoing.filter { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
        val errorLocals = LinkedHashMap(stepLocals).apply {
            put(
                "error.message",
                AutomationVariable.StringVariable(
                    "error.message",
                    VariableScope.STEP_LOCAL,
                    error.message ?: error.javaClass.simpleName,
                ),
            )
            put(
                "error.nodeId",
                AutomationVariable.StringVariable("error.nodeId", VariableScope.STEP_LOCAL, node.id),
            )
        }

        if (errorEdges.isNotEmpty()) {
            return traverseEdges(ctx, node.id, errorEdges, errorLocals, forkDepth, enclosingLoopIds, activePathIds)
        }
        if (node.continueOnError) {
            val nextEdges = outgoing.filterNot { it.branchLabel.equals(BRANCH_ERROR, ignoreCase = true) }
            return traverseEdges(ctx, node.id, nextEdges, stepLocals, forkDepth, enclosingLoopIds, activePathIds)
        }
        return TraversalResult(succeeded = false)
    }

    private suspend fun traverseEdges(
        ctx: GraphContext,
        fromNodeId: String,
        edges: List<DagEdge>,
        stepLocals: Map<String, AutomationVariable<*>>,
        forkDepth: Int,
        enclosingLoopIds: Set<String>,
        activePathIds: Set<String>,
    ): TraversalResult {
        if (edges.isEmpty()) return TraversalResult(succeeded = true)

        var allSucceeded = true
        val reachedJoins = ArrayList<String>()
        for (edge in edges) {
            currentCoroutineContext().ensureActive()
            inspector.recordWireTraversal(fromNodeId, edge.toNodeId)
            val targetNode = ctx.nodesById[edge.toNodeId] ?: continue
            val result = traverseFromNode(
                ctx = ctx,
                node = targetNode,
                stepLocals = stepLocals,
                forkDepth = forkDepth,
                enclosingLoopIds = enclosingLoopIds,
                activePathIds = activePathIds,
            )
            if (!result.succeeded) {
                allSucceeded = false
                break
            }
            reachedJoins.addAll(result.reachedJoinIds)
        }
        return TraversalResult(succeeded = allSucceeded, reachedJoinIds = reachedJoins)
    }

    private fun interpolateParams(
        parameters: Map<String, String>,
        ruleId: String,
        stepLocals: Map<String, AutomationVariable<*>>,
    ): Map<String, String> {
        if (parameters.isEmpty()) return emptyMap()
        return parameters.mapValues { (_, value) ->
            variableEngine.interpolate(value, ruleId, stepLocals)
        }
    }

    private fun parseDelayMillis(params: Map<String, String>): Long {
        val directMs = params["delayMs"]?.toLongOrNull()
            ?: params["durationMs"]?.toLongOrNull()
            ?: params["ms"]?.toLongOrNull()
        if (directMs != null) return directMs.coerceAtLeast(0L)

        val seconds = params["seconds"]?.toDoubleOrNull() ?: params["sec"]?.toDoubleOrNull()
        if (seconds != null) return (seconds * 1000.0).toLong().coerceAtLeast(0L)

        return (params["delay"]?.toLongOrNull()
            ?: params["duration"]?.toLongOrNull()
            ?: params["value"]?.toLongOrNull()
            ?: 0L).coerceAtLeast(0L)
    }

    private fun isSettingBlockKey(blockTypeKey: String): Boolean =
        SETTING_BLOCK_PREFIXES.any { blockTypeKey.startsWith(it) }

    private fun defaultSettingKeyForBlock(blockTypeKey: String): String = when (blockTypeKey) {
        "act_volume_media" -> "volume_music"
        "act_volume_ring" -> "volume_ring"
        "act_volume_voice_call" -> "volume_voice"
        "act_dnd_mode" -> "dnd_mode"
        "act_brightness" -> "screen_brightness"
        "act_wifi_toggle" -> "wifi_enabled"
        "act_bt_toggle" -> "bluetooth_enabled"
        else -> blockTypeKey.removePrefix("act_")
    }

    private fun registerFiber(ruleId: String, fiberId: String, job: Job) {
        synchronized(fiberRegistryLock) {
            val perRule = activeFibersByRule.getOrPut(ruleId) { LinkedHashMap() }
            perRule[fiberId] = job
            updateActiveFiberCountLocked()
        }
    }

    private fun unregisterFiber(ruleId: String, fiberId: String) {
        synchronized(fiberRegistryLock) {
            val perRule = activeFibersByRule[ruleId] ?: return
            if (perRule.remove(fiberId) != null) {
                if (perRule.isEmpty()) {
                    activeFibersByRule.remove(ruleId)
                }
                updateActiveFiberCountLocked()
            }
        }
    }

    private fun drainRuleFibers(ruleId: String): List<Job> {
        synchronized(fiberRegistryLock) {
            val drained = activeFibersByRule.remove(ruleId)?.values?.toList().orEmpty()
            updateActiveFiberCountLocked()
            return drained
        }
    }

    private fun updateActiveFiberCountLocked() {
        _activeFiberCount.value = activeFibersByRule.values.sumOf { it.size }
    }

    private fun elapsedMillis(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private data class GraphContext(
        val rule: AutomationRuleAST,
        val fiberId: String,
        val nodesById: Map<String, DagNode>,
        val outgoingByNode: Map<String, List<DagEdge>>,
        val incomingByNode: Map<String, List<DagEdge>>,
    )

    private data class TraversalResult(
        val succeeded: Boolean,
        val reachedJoinIds: List<String> = emptyList(),
    )

    companion object {
        const val MAX_LOOP_ITERATIONS = 100

        private const val BRANCH_NEXT = "next"
        private const val BRANCH_TRUE = "true"
        private const val BRANCH_FALSE = "false"
        private const val BRANCH_FORK = "fork"
        private const val BRANCH_LOOP = "loop"
        private const val BRANCH_ERROR = "error"

        private const val BLOCK_WAIT_DELAY = "flw_wait_delay"
        private const val BLOCK_STOP = "flw_stop"
        private const val BLOCK_SET_VAR = "flw_set_var"

        private const val NODE_ID_COLLISION = "__collision__"
        private const val BLOCK_COLLISION_ABORT = "collision_abort_new"
        private const val NODE_ID_CONSTRAINTS = "__constraints__"
        private const val BLOCK_CONSTRAINTS_FAILED = "constraints_failed"

        private val SETTING_BLOCK_PREFIXES = listOf(
            "act_volume",
            "act_dnd",
            "act_brightness",
            "act_wifi",
            "act_bt",
        )

        private val SHELL_BLOCK_KEYS = setOf(
            "act_shell_command",
            "act_adb_shell_tcp",
            "act_root_shell",
        )
    }
}
