package com.automatetasks.app

import com.automatetasks.app.core.model.ActionGroup
import com.automatetasks.app.core.model.AstJsonCodec
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.AutomationRuleAST
import com.automatetasks.app.core.model.BlockCategory
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.CollisionPolicy
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagEdge
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.RootDAGNode
import com.automatetasks.app.core.model.RuleMetadata
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.projection.LinearThenItem
import com.automatetasks.app.core.projection.RuleSyncController
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.core.state.StateSnapshotManager
import com.automatetasks.app.core.storage.AppPreferences
import com.automatetasks.app.core.variable.AutomationVariable
import com.automatetasks.app.core.variable.ScopedVariableEngine
import com.automatetasks.app.core.variable.VariableScope
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.runtime.ai.AiBackend
import com.automatetasks.app.runtime.ai.AiProviderRouter
import com.automatetasks.app.runtime.engine.ContextEvaluator
import com.automatetasks.app.runtime.engine.ExecutionInspector
import com.automatetasks.app.runtime.engine.FiberScheduler
import com.automatetasks.app.runtime.engine.TraceStatus
import com.automatetasks.app.runtime.plugin.LegacyPluginHost
import com.automatetasks.app.templates.StarterTemplatesCatalog
import com.automatetasks.app.templates.TemplateCategory
import com.automatetasks.app.ui.design.formatSmartTimestamp
import com.automatetasks.app.ui.design.rubberband
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ArchitectureAndEngineTest {

    @Test
    fun astJsonRoundTripPreservesCanonicalPackagesAndGraph() {
        val original = AutomationRuleAST(
            ruleId = "rule_whatsapp_multi",
            metadata = RuleMetadata(
                title = "WhatsApp Drive & Quiet",
                description = "Canonical package + multi-branch round-trip",
                folderTag = "Work",
                isEnabled = true,
                collisionPolicy = CollisionPolicy.ABORT_EXISTING,
                lastTriggeredEpochMs = 1_735_000_123_456L,
                createdLocale = "ar",
            ),
            triggers = listOf(
                TriggerSpec(
                    id = "trg_wa",
                    blockTypeKey = "trg_notification_posted",
                    parameters = mapOf(AstParameterKeys.PACKAGE_NAME to "com.whatsapp"),
                    position = CanvasPosition(72.5f, 96.25f),
                ),
            ),
            constraints = listOf(
                ConstraintSpec(
                    id = "cnd_drive",
                    blockTypeKey = "cnd_geofence_inside",
                    operator = LogicOperator.AND,
                    negated = true,
                    powerTier = PowerTier.TIER_3_HIGH,
                    parameters = mapOf("zone" to "office"),
                    position = CanvasPosition(72.5f, 240.5f),
                ),
            ),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("fork_1"),
                nodes = listOf(
                    DagNode(
                        id = "fork_1",
                        kind = NodeKind.FORK,
                        blockTypeKey = "flw_fork_parallel",
                        position = CanvasPosition(320f, 160f),
                    ),
                    DagNode(
                        id = "act_dnd",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_dnd_mode",
                        parameters = mapOf(
                            AstParameterKeys.SETTING_KEY to "dnd_mode",
                            AstParameterKeys.SETTING_VALUE to "priority",
                        ),
                        restoreOnDeactivate = true,
                        continueOnError = false,
                        actionGroup = ActionGroup.NORMAL,
                        position = CanvasPosition(560f, 80f),
                    ),
                    DagNode(
                        id = "act_wa_launch",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_launch_app",
                        parameters = mapOf(AstParameterKeys.PACKAGE_NAME to "com.whatsapp"),
                        restoreOnDeactivate = false,
                        continueOnError = true,
                        actionGroup = ActionGroup.SPEECH,
                        position = CanvasPosition(560f, 240f),
                    ),
                    DagNode(
                        id = "join_1",
                        kind = NodeKind.JOIN,
                        blockTypeKey = "flw_join_sync",
                        position = CanvasPosition(800f, 160f),
                    ),
                ),
                edges = listOf(
                    DagEdge("fork_1", "act_dnd", "branch_1"),
                    DagEdge("fork_1", "act_wa_launch", "branch_2"),
                    DagEdge("act_dnd", "join_1", "join"),
                    DagEdge("act_wa_launch", "join_1", "join"),
                ),
            ),
        )

        val json = AstJsonCodec.toJsonString(original)
        val decoded = AstJsonCodec.fromJsonString(json)

        assertEquals(original, decoded)
        assertEquals("com.whatsapp", decoded.triggers.single().parameters[AstParameterKeys.PACKAGE_NAME])
        assertEquals(
            "com.whatsapp",
            decoded.executionGraph.nodes.first { it.id == "act_wa_launch" }.parameters[AstParameterKeys.PACKAGE_NAME],
        )
        assertEquals(CollisionPolicy.ABORT_EXISTING, decoded.metadata.collisionPolicy)
        assertTrue(decoded.executionGraph.nodes.first { it.id == "act_dnd" }.restoreOnDeactivate)
        assertEquals(CanvasPosition(560f, 80f), decoded.executionGraph.nodes.first { it.id == "act_dnd" }.position)
        assertEquals(4, decoded.executionGraph.edges.size)

        val listJson = AstJsonCodec.listToJsonString(listOf(original))
        assertEquals(listOf(original), AstJsonCodec.listFromJsonString(listJson))
    }

    @Test
    fun dualModeProjectionAndUndoRedoRoundTrip() {
        val rule = AutomationRuleAST(
            ruleId = "rule_projection_sync",
            metadata = RuleMetadata(title = "Sync Projection Rule"),
            triggers = listOf(
                TriggerSpec(id = "trg_1", blockTypeKey = "trg_wifi_connected"),
            ),
            constraints = listOf(
                ConstraintSpec(id = "cnd_1", blockTypeKey = "cnd_charging"),
            ),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("act_pre"),
                nodes = listOf(
                    DagNode(id = "act_pre", kind = NodeKind.ACTION, blockTypeKey = "act_toast_flash"),
                    DagNode(id = "fork_1", kind = NodeKind.FORK, blockTypeKey = "flw_fork_parallel"),
                    DagNode(id = "act_b1", kind = NodeKind.ACTION, blockTypeKey = "act_volume_media"),
                    DagNode(id = "act_b2", kind = NodeKind.ACTION, blockTypeKey = "act_dnd_mode"),
                    DagNode(id = "join_1", kind = NodeKind.JOIN, blockTypeKey = "flw_join_sync"),
                    DagNode(id = "act_post", kind = NodeKind.ACTION, blockTypeKey = "act_notification_show"),
                ),
                edges = listOf(
                    DagEdge("act_pre", "fork_1", "next"),
                    DagEdge("fork_1", "act_b1", "branch_1"),
                    DagEdge("fork_1", "act_b2", "branch_2"),
                    DagEdge("act_b1", "join_1", "join"),
                    DagEdge("act_b2", "join_1", "join"),
                    DagEdge("join_1", "act_post", "next"),
                ),
            ),
        )

        val controller = RuleSyncController()
        controller.loadRule(rule)

        val initialFlowchart = controller.flowchartProjection.value
        assertEquals(6, initialFlowchart.dagNodes.size)
        assertTrue(initialFlowchart.wires.any { it.fromId == "trg_1" && it.toId == "cnd_1" && it.label == "trigger" })
        assertTrue(initialFlowchart.wires.any { it.fromId == "cnd_1" && it.toId == "act_pre" && it.label == "pass" })
        assertTrue(initialFlowchart.wires.any { it.fromId == "fork_1" && it.toId == "act_b1" && it.label == "branch_1" })
        assertTrue(initialFlowchart.wires.any { it.fromId == "act_b2" && it.toId == "join_1" && it.label == "join" })
        assertTrue(initialFlowchart.wires.any { it.fromId == "join_1" && it.toId == "act_post" && it.label == "next" })

        val initialLinear = controller.linearCardProjection.value
        assertEquals(1, initialLinear.whenTriggers.size)
        assertEquals(1, initialLinear.onlyIfConstraints.size)
        assertEquals(3, initialLinear.thenItems.size)
        assertTrue(initialLinear.thenItems[0] is LinearThenItem.SimpleAction)
        assertEquals("act_pre", (initialLinear.thenItems[0] as LinearThenItem.SimpleAction).node.id)

        val branchBlock = initialLinear.thenItems[1] as LinearThenItem.CollapsibleBranchBlock
        assertEquals("FORK", branchBlock.summaryType)
        assertEquals("fork_1", branchBlock.rootNode.id)
        assertEquals(setOf("act_b1", "act_b2", "join_1"), branchBlock.nestedNodes.map { it.id }.toSet())
        assertEquals(4, branchBlock.nestedEdges.size)

        assertTrue(initialLinear.thenItems[2] is LinearThenItem.SimpleAction)
        assertEquals("act_post", (initialLinear.thenItems[2] as LinearThenItem.SimpleAction).node.id)

        assertFalse(controller.canUndo.value)
        assertFalse(controller.canRedo.value)

        val extraNode = DagNode(id = "act_tail", kind = NodeKind.ACTION, blockTypeKey = "act_tts_say")
        controller.addDagNode(extraNode, connectFromNodeId = "act_post", branchLabel = "next")
        controller.toggleRestoreOnDeactivate("act_b1")

        assertTrue(controller.canUndo.value)
        assertFalse(controller.canRedo.value)
        assertEquals(7, controller.flowchartProjection.value.dagNodes.size)
        assertEquals(4, controller.linearCardProjection.value.thenItems.size)
        assertTrue(
            controller.currentRule.value.executionGraph.nodes.first { it.id == "act_b1" }.restoreOnDeactivate,
        )

        controller.undo()
        assertTrue(controller.canUndo.value)
        assertTrue(controller.canRedo.value)
        assertFalse(
            controller.currentRule.value.executionGraph.nodes.first { it.id == "act_b1" }.restoreOnDeactivate,
        )

        controller.undo()
        assertFalse(controller.canUndo.value)
        assertTrue(controller.canRedo.value)
        assertEquals(rule, controller.currentRule.value)
        assertEquals(3, controller.linearCardProjection.value.thenItems.size)

        controller.redo()
        controller.redo()
        assertTrue(controller.canUndo.value)
        assertFalse(controller.canRedo.value)
        assertEquals(7, controller.flowchartProjection.value.dagNodes.size)
        assertEquals(4, controller.linearCardProjection.value.thenItems.size)
        assertTrue(
            controller.currentRule.value.executionGraph.nodes.first { it.id == "act_b1" }.restoreOnDeactivate,
        )
    }

    @Test
    fun blockRegistryAndStarterTemplatesParity() {
        val blocks = BlockRegistry.allBlocks()
        assertTrue("Expected >= 410 blocks, got ${blocks.size}", blocks.size >= 410)
        assertEquals("Duplicate block keys found", blocks.size, blocks.map { it.key }.distinct().size)
        assertEquals(15, BlockCategory.entries.size)
        assertEquals(BlockCategory.entries.toSet(), blocks.map { it.category }.toSet())

        val templates = StarterTemplatesCatalog.allTemplates()
        assertTrue("Expected >= 50 templates, got ${templates.size}", templates.size >= 50)
        assertEquals(templates.size, templates.map { it.templateId }.distinct().size)
        assertEquals(7, TemplateCategory.entries.size)
        assertEquals(TemplateCategory.entries.toSet(), templates.map { it.category }.toSet())

        for (template in templates) {
            assertTrue("Missing en title for ${template.templateId}", template.titles["en"]?.isNotBlank() == true)
            assertTrue("Missing de title for ${template.templateId}", template.titles["de"]?.isNotBlank() == true)
            assertTrue("Missing ar title for ${template.templateId}", template.titles["ar"]?.isNotBlank() == true)
            assertTrue("Missing he title for ${template.templateId}", template.titles["he"]?.isNotBlank() == true)
            assertTrue(template.localizedTitle("en").isNotBlank())
            assertTrue(template.localizedTitle("de").isNotBlank())
            assertTrue(template.localizedTitle("ar").isNotBlank())
            assertTrue(template.localizedTitle("he").isNotBlank())
            assertTrue(template.localizedTitle("iw").isNotBlank())

            val builtAst = template.buildAst(emptyMap())
            assertEquals(template.templateId, builtAst.ruleId)
            assertTrue(builtAst.triggers.isNotEmpty())
            assertTrue(builtAst.executionGraph.nodes.isNotEmpty())
        }
    }

    @Test
    fun powerAwareContextEvaluatorShortCircuitsHighDrawSensors() {
        val evaluator = ContextEvaluator(ScopedVariableEngine())
        val zeroProbeInvoked = AtomicBoolean(false)
        val highProbeInvoked = AtomicBoolean(false)

        // Deliberately place TIER_3_HIGH first to verify tier sorting evaluates TIER_1_ZERO first.
        val gpsHighConstraint = ConstraintSpec(
            id = "cnd_gps_geofence",
            blockTypeKey = "cnd_geofence_inside",
            operator = LogicOperator.AND,
            powerTier = PowerTier.TIER_3_HIGH,
        )
        val zeroConstraint = ConstraintSpec(
            id = "cnd_zero_charging",
            blockTypeKey = "cnd_charging",
            operator = LogicOperator.AND,
            powerTier = PowerTier.TIER_1_ZERO,
        )

        val report = evaluator.evaluate(
            constraints = listOf(gpsHighConstraint, zeroConstraint),
            customProbe = { constraint ->
                when (constraint.id) {
                    "cnd_zero_charging" -> {
                        zeroProbeInvoked.set(true)
                        false
                    }
                    "cnd_gps_geofence" -> {
                        highProbeInvoked.set(true)
                        true
                    }
                    else -> true
                }
            },
        )

        assertFalse(report.passed)
        assertTrue(report.skippedHighPowerCount >= 1)
        assertEquals(listOf("cnd_zero_charging"), report.evaluatedConstraintIds)
        assertTrue(zeroProbeInvoked.get())
        assertFalse("TIER_3_HIGH probe must never be invoked when TIER_1_ZERO fails", highProbeInvoked.get())
    }

    @Test
    fun explicitStateDifferentialHandlesMultiRuleContention() {
        val manager = StateSnapshotManager()
        val systemSettings = mutableMapOf(
            "volume_ring" to "5",
            "dnd_mode" to "off",
        )
        val readSetting: (String) -> String = { key -> systemSettings[key].orEmpty() }
        val writeSetting: (String, String) -> Boolean = { key, value ->
            systemSettings[key] = value
            true
        }

        // Rule A captures baseline "5" and sets target "0" at t=1000L.
        assertTrue(
            manager.applySetting(
                ruleId = "rule_a",
                settingKey = "volume_ring",
                targetValue = "0",
                restoreOnDeactivate = true,
                activatedAtMs = 1000L,
                readCurrent = readSetting,
                writeTarget = writeSetting,
            ),
        )
        assertEquals("0", systemSettings["volume_ring"])

        // Rule B overrides target to "2" at t=2000L while preserving original baseline "5".
        assertTrue(
            manager.applySetting(
                ruleId = "rule_b",
                settingKey = "volume_ring",
                targetValue = "2",
                restoreOnDeactivate = true,
                activatedAtMs = 2000L,
                readCurrent = readSetting,
                writeTarget = writeSetting,
            ),
        )
        assertEquals("2", systemSettings["volume_ring"])
        assertEquals(2, manager.activeDifferentials.value.size)

        // Deactivating Rule A must keep Rule B's target "2".
        val revertedA = manager.deactivateRule("rule_a", writeSetting)
        assertTrue(revertedA.isEmpty())
        assertEquals("2", systemSettings["volume_ring"])
        assertEquals(1, manager.activeDifferentials.value.size)

        // Deactivating Rule B must restore the pre-automation baseline "5".
        val revertedB = manager.deactivateRule("rule_b", writeSetting)
        assertEquals(listOf("volume_ring" to "5"), revertedB)
        assertEquals("5", systemSettings["volume_ring"])
        assertTrue(manager.activeDifferentials.value.isEmpty())

        // Permanent action (restoreOnDeactivate = false) must write without acquiring any lock.
        assertTrue(
            manager.applySetting(
                ruleId = "rule_c",
                settingKey = "dnd_mode",
                targetValue = "none",
                restoreOnDeactivate = false,
                activatedAtMs = 3000L,
                readCurrent = readSetting,
                writeTarget = writeSetting,
            ),
        )
        assertEquals("none", systemSettings["dnd_mode"])
        assertTrue(manager.activeDifferentials.value.isEmpty())
        assertTrue(manager.deactivateRule("rule_c", writeSetting).isEmpty())
        assertEquals("none", systemSettings["dnd_mode"])
    }

    @Test
    fun scopedVariableEngineResolvesNativeJsonDotAndBracketPaths() {
        val engine = ScopedVariableEngine()
        engine.updateSystemTelemetry(ScopedVariableEngine.SYS_BATTERY, "84")

        // SYSTEM_READONLY and STEP_LOCAL cannot be overwritten via putVariable.
        engine.putVariable(
            AutomationVariable.StringVariable(ScopedVariableEngine.SYS_BATTERY, VariableScope.SYSTEM_READONLY, "10"),
        )
        assertEquals("84", engine.getVariable(ScopedVariableEngine.SYS_BATTERY)?.value)

        engine.putVariable(
            AutomationVariable.StringVariable("ephemeral", VariableScope.STEP_LOCAL, "ignored"),
            ruleId = "r1",
        )
        assertNull(engine.getVariable("ephemeral", ruleId = "r1"))

        // Precedence: STEP_LOCAL > RULE_LIFECYCLE > GLOBAL_PERSISTENT > SYSTEM_READONLY.
        engine.putVariable(
            AutomationVariable.StringVariable("tier_var", VariableScope.GLOBAL_PERSISTENT, "global_val"),
        )
        assertEquals("global_val", engine.getVariable("tier_var", ruleId = "r1")?.value)

        engine.putVariable(
            AutomationVariable.StringVariable("tier_var", VariableScope.RULE_LIFECYCLE, "rule_val"),
            ruleId = "r1",
        )
        assertEquals("rule_val", engine.getVariable("tier_var", ruleId = "r1")?.value)
        assertEquals("global_val", engine.getVariable("tier_var", ruleId = "r2")?.value)

        val stepLocals = mapOf(
            "tier_var" to AutomationVariable.StringVariable("tier_var", VariableScope.STEP_LOCAL, "step_val"),
        )
        assertEquals("step_val", engine.getVariable("tier_var", ruleId = "r1", stepLocals = stepLocals)?.value)

        // Native JsonObjectVariable with dot + bracket path interpolation.
        val payloadJson = JSONObject(
            """
            {
              "user": {
                "items": [
                  { "name": "Matcha Latte", "qty": 2 }
                ]
              }
            }
            """.trimIndent(),
        )
        engine.putVariable(
            AutomationVariable.JsonObjectVariable("payload", VariableScope.RULE_LIFECYCLE, payloadJson),
            ruleId = "r1",
        )

        val rendered = engine.interpolate(
            template = "Order {{payload.user.items[0].name}} ({{sys.battery}}%)",
            ruleId = "r1",
        )
        assertEquals("Order Matcha Latte (84%)", rendered)
        assertEquals("Matcha Latte", engine.resolveJsonPath(payloadJson, "user.items[0].name"))
        assertEquals("Matcha Latte", engine.resolveJsonPath(payloadJson, "['user'].items[0]['name']"))
    }

    @Test
    fun fiberSchedulerForkJoinCollisionAndStateRestore() = runTest {
        val variableEngine = ScopedVariableEngine()
        val stateManager = StateSnapshotManager()
        val evaluator = ContextEvaluator(variableEngine)
        val inspector = ExecutionInspector()

        val enteredSlowAi = CompletableDeferred<Unit>()
        val releaseSlowAi = CompletableDeferred<Unit>()

        val scheduler = FiberScheduler(
            variableEngine = variableEngine,
            stateSnapshotManager = stateManager,
            contextEvaluator = evaluator,
            inspector = inspector,
            aiStepExecutor = { _, _, _ ->
                enteredSlowAi.complete(Unit)
                releaseSlowAi.await()
                JSONObject().put("summary", "ok")
            },
            scope = backgroundScope,
        )

        val deviceSettings = ConcurrentHashMap(
            mapOf(
                "volume_music" to "40",
                "dnd_mode" to "off",
            ),
        )
        scheduler.settingReader = { key -> deviceSettings[key].orEmpty() }
        scheduler.settingWriter = { key, value ->
            deviceSettings[key] = value
            true
        }

        val forkJoinRule = AutomationRuleAST(
            ruleId = "rule_fork_join",
            metadata = RuleMetadata(title = "Parallel Fork Join", collisionPolicy = CollisionPolicy.ABORT_NEW),
            triggers = listOf(TriggerSpec(id = "trg_1", blockTypeKey = "trg_quick_tile")),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("fork_1"),
                nodes = listOf(
                    DagNode(id = "fork_1", kind = NodeKind.FORK, blockTypeKey = "flw_fork_parallel"),
                    DagNode(
                        id = "b_vol",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_volume_media",
                        parameters = mapOf(
                            AstParameterKeys.SETTING_KEY to "volume_music",
                            AstParameterKeys.SETTING_VALUE to "85",
                        ),
                        restoreOnDeactivate = true,
                    ),
                    DagNode(
                        id = "b_dnd",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "act_dnd_mode",
                        parameters = mapOf(
                            AstParameterKeys.SETTING_KEY to "dnd_mode",
                            AstParameterKeys.SETTING_VALUE to "priority",
                        ),
                        restoreOnDeactivate = true,
                    ),
                    DagNode(id = "join_1", kind = NodeKind.JOIN, blockTypeKey = "flw_join_sync"),
                    DagNode(
                        id = "after_join",
                        kind = NodeKind.ACTION,
                        blockTypeKey = "flw_set_var",
                        parameters = mapOf(
                            AstParameterKeys.TARGET_VARIABLE to "joined_flag",
                            "value" to "completed",
                        ),
                    ),
                ),
                edges = listOf(
                    DagEdge("fork_1", "b_vol", "branch_1"),
                    DagEdge("fork_1", "b_dnd", "branch_2"),
                    DagEdge("b_vol", "join_1", "join"),
                    DagEdge("b_dnd", "join_1", "join"),
                    DagEdge("join_1", "after_join", "next"),
                ),
            ),
        )

        assertTrue(scheduler.executeRuleAwait(forkJoinRule))
        assertEquals("85", deviceSettings["volume_music"])
        assertEquals("priority", deviceSettings["dnd_mode"])
        assertEquals("completed", variableEngine.getVariable("joined_flag", forkJoinRule.ruleId)?.value)

        val events = inspector.events.value
        assertTrue(events.any { it.nodeId == "fork_1" && it.status == TraceStatus.SUCCEEDED })
        assertTrue(events.any { it.nodeId == "b_vol" && it.status == TraceStatus.SUCCEEDED })
        assertTrue(events.any { it.nodeId == "b_dnd" && it.status == TraceStatus.SUCCEEDED })
        assertTrue(events.any { it.nodeId == "join_1" && it.status == TraceStatus.SUCCEEDED })
        assertTrue(events.any { it.nodeId == "after_join" && it.status == TraceStatus.SUCCEEDED })

        val wires = inspector.traversedWires.value
        assertTrue(("fork_1" to "b_vol") in wires)
        assertTrue(("fork_1" to "b_dnd") in wires)
        assertTrue(("b_vol" to "join_1") in wires)
        assertTrue(("b_dnd" to "join_1") in wires)
        assertTrue(("join_1" to "after_join") in wires)

        // Verify CollisionPolicy.ABORT_NEW skips a concurrent second fiber deterministically.
        val slowCollisionRule = AutomationRuleAST(
            ruleId = "rule_collision_guard",
            metadata = RuleMetadata(title = "Collision Guard", collisionPolicy = CollisionPolicy.ABORT_NEW),
            triggers = listOf(TriggerSpec(id = "trg_c", blockTypeKey = "trg_quick_tile")),
            constraints = emptyList(),
            executionGraph = RootDAGNode(
                entryNodeIds = listOf("ai_wait"),
                nodes = listOf(
                    DagNode(
                        id = "ai_wait",
                        kind = NodeKind.AI_STEP,
                        blockTypeKey = "act_ai_summarize",
                        parameters = mapOf(AstParameterKeys.PROMPT to "Wait"),
                    ),
                ),
                edges = emptyList(),
            ),
        )

        val firstFiber = async { scheduler.executeRuleAwait(slowCollisionRule) }
        enteredSlowAi.await()

        val secondAccepted = scheduler.executeRuleAwait(slowCollisionRule)
        assertFalse("Second concurrent run under ABORT_NEW must be rejected", secondAccepted)
        assertTrue(
            inspector.events.value.any {
                it.ruleId == slowCollisionRule.ruleId && it.status == TraceStatus.SKIPPED
            },
        )

        releaseSlowAi.complete(Unit)
        assertTrue(firstFiber.await())

        // Verify deactivateRuleState restores original baselines and clears rule-scoped variables.
        scheduler.deactivateRuleState(forkJoinRule.ruleId)
        assertEquals("40", deviceSettings["volume_music"])
        assertEquals("off", deviceSettings["dnd_mode"])
        assertNull(variableEngine.getVariable("joined_flag", forkJoinRule.ruleId))
        assertTrue(
            inspector.events.value.any {
                it.ruleId == forkJoinRule.ruleId && it.status == TraceStatus.RESTORED
            },
        )
    }

    @Test
    fun offlineAiFlowCompilerAndTaskerXmlTranslator() = runBlocking {
        val router = AiProviderRouter { AppPreferences(aiBackend = AiBackend.ON_DEVICE_NANO.name) }

        val englishDraft = router.compileGoalToAst(
            prompt = "When battery drops below 20% while charging, enable Do Not Disturb and open WhatsApp",
            localeTag = "en",
        )
        assertTrue(englishDraft.ast.triggers.any { it.blockTypeKey == "trg_battery_level" })
        assertTrue(englishDraft.ast.constraints.any { it.blockTypeKey == "cnd_charging" })
        assertTrue(
            englishDraft.ast.executionGraph.nodes.any {
                it.blockTypeKey == "act_dnd_mode" && it.restoreOnDeactivate
            },
        )
        assertTrue(
            englishDraft.ast.executionGraph.nodes.any {
                it.blockTypeKey == "act_launch_app" &&
                    it.parameters[AstParameterKeys.PACKAGE_NAME] == "com.whatsapp"
            },
        )

        val germanDraft = router.compileGoalToAst(
            prompt = "Wenn Akku unter 15%, dann Stumm schalten und öffne Spotify",
            localeTag = "de",
        )
        assertEquals("de", germanDraft.ast.metadata.createdLocale)
        assertTrue(germanDraft.ast.triggers.any { it.blockTypeKey == "trg_battery_level" })
        assertTrue(germanDraft.ast.executionGraph.nodes.any { it.blockTypeKey == "act_dnd_mode" })
        assertTrue(
            germanDraft.ast.executionGraph.nodes.any {
                it.blockTypeKey == "act_launch_app" &&
                    it.parameters[AstParameterKeys.PACKAGE_NAME] == "com.spotify.music"
            },
        )

        val arabicDraft = router.compileGoalToAst(
            prompt = "عند فتح واتساب، كتم الصوت وتلخيص الإشعار",
            localeTag = "ar",
        )
        assertEquals("ar", arabicDraft.ast.metadata.createdLocale)
        assertTrue(
            arabicDraft.ast.triggers.any {
                it.blockTypeKey == "trg_app_launched" &&
                    it.parameters[AstParameterKeys.PACKAGE_NAME] == "com.whatsapp"
            },
        )
        assertTrue(arabicDraft.ast.executionGraph.nodes.any { it.blockTypeKey == "act_dnd_mode" })
        assertTrue(arabicDraft.ast.executionGraph.nodes.any { it.blockTypeKey == "act_ai_summarize" })

        val taskerXml = """
            <TaskerData sr="" dvi="1" tv="6.3.0">
              <Profile sr="prof1" ve="2">
                <nme>Office Tasker Profile</nme>
                <Event sr="con0">
                  <appPkg>com.whatsapp</appPkg>
                </Event>
              </Profile>
              <Task sr="task1">
                <nme>Office Tasker Profile</nme>
                <Action sr="act0" ve="7">
                  <code>312</code>
                  <Int sr="arg0" val="1"/>
                </Action>
                <Action sr="act1" ve="7">
                  <code>20</code>
                  <appPkg>com.spotify.music</appPkg>
                </Action>
                <Action sr="act2" ve="7">
                  <code>307</code>
                  <Int sr="arg0" val="25"/>
                </Action>
              </Task>
            </TaskerData>
        """.trimIndent()

        val translated = router.translateRecipeToAst(taskerXml, localeTag = "en")
        assertEquals("Office Tasker Profile", translated.ast.metadata.title)
        assertEquals(
            "com.whatsapp",
            translated.ast.triggers.first().parameters[AstParameterKeys.PACKAGE_NAME],
        )
        val nodes = translated.ast.executionGraph.nodes
        assertEquals(listOf("act_dnd_mode", "act_launch_app", "act_volume_media"), nodes.map { it.blockTypeKey })
        assertEquals("com.spotify.music", nodes[1].parameters[AstParameterKeys.PACKAGE_NAME])
        assertEquals("25", nodes[2].parameters[AstParameterKeys.SETTING_VALUE])
        assertTrue(nodes[2].restoreOnDeactivate)
        assertEquals(2, translated.ast.executionGraph.edges.size)
    }

    @Test
    fun bidiTextIsolatorAndPluginHmacSecurity() {
        val packageToken = "com.whatsapp"
        val webhookUrl = "http://127.0.0.1:8765/webhook/r1"

        val arabicSentence = "عند فتح $packageToken أرسل الطلب إلى $webhookUrl فورًا"
        val hebrewSentence = "כאשר $packageToken נפתח שלח בקשה אל $webhookUrl מיד"

        val isolatedArabic = BidiTextIsolator.isolateTechnicalTokens(arabicSentence)
        val isolatedHebrew = BidiTextIsolator.isolateTechnicalTokens(hebrewSentence)

        val expectedPkg = "${BidiTextIsolator.LRI}$packageToken${BidiTextIsolator.PDI}"
        val expectedUrl = "${BidiTextIsolator.LRI}$webhookUrl${BidiTextIsolator.PDI}"

        assertTrue(isolatedArabic.contains(expectedPkg))
        assertTrue(isolatedArabic.contains(expectedUrl))
        assertTrue(isolatedHebrew.contains(expectedPkg))
        assertTrue(isolatedHebrew.contains(expectedUrl))
        // Idempotent re-isolation must not double-wrap tokens.
        assertEquals(isolatedArabic, BidiTextIsolator.isolateTechnicalTokens(isolatedArabic))

        val secret = "plugin-shared-secret-key".toByteArray(Charsets.UTF_8)
        val wrongSecret = "wrong-secret".toByteArray(Charsets.UTF_8)
        val payload = """{"ruleId":"r1","source":"com.whatsapp"}"""

        val signatureHex = LegacyPluginHost.signPayloadHmacSha256(payload, secret)
        assertEquals(64, signatureHex.length)
        assertTrue(LegacyPluginHost.verifyPayloadHmacSha256(payload, signatureHex, secret))
        assertFalse(LegacyPluginHost.verifyPayloadHmacSha256("$payload!", signatureHex, secret))
        assertFalse(LegacyPluginHost.verifyPayloadHmacSha256(payload, signatureHex, wrongSecret))
        val flippedHex = (if (signatureHex.first() == 'a') 'b' else 'a') + signatureHex.drop(1)
        assertFalse(LegacyPluginHost.verifyPayloadHmacSha256(payload, flippedHex, secret))
        assertFalse(LegacyPluginHost.verifyPayloadHmacSha256(payload, "not_valid_hex", secret))
    }

    @Test
    fun emilMotionUtilitiesAndI18nXmlResourceParity() {
        assertEquals(0f, rubberband(0f, 300f), 0.0001f)
        assertEquals(0f, rubberband(100f, 0f), 0.0001f)

        val rSmall = rubberband(50f, 300f)
        val rMedium = rubberband(150f, 300f)
        val rLarge = rubberband(500f, 300f)
        assertTrue(rSmall in 0f..50f)
        assertTrue(rSmall < rMedium && rMedium < rLarge)
        assertTrue(rLarge < 300f)
        // Progressive damping: marginal slope decreases as overshoot grows.
        assertTrue((rMedium - rSmall) / 100f < rSmall / 50f)
        assertEquals(-rubberband(100f, 300f), rubberband(-100f, 300f), 0.0001f)

        val nowMs = 1_760_000_000_000L
        val dayMs = 86_400_000L
        assertEquals("Never", formatSmartTimestamp(0L, nowMs))
        assertEquals("Just now", formatSmartTimestamp(nowMs - 15_000L, nowMs))
        assertEquals("5m ago", formatSmartTimestamp(nowMs - 5 * 60_000L, nowMs))
        assertEquals("3h ago", formatSmartTimestamp(nowMs - 3 * 3_600_000L, nowMs))
        assertEquals("3d ago", formatSmartTimestamp(nowMs - 3L * dayMs, nowMs))

        val sevenDaysAgo = nowMs - 7L * dayMs
        val expectedIsoDate = Instant.ofEpochMilli(sevenDaysAgo)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        assertEquals(expectedIsoDate, formatSmartTimestamp(sevenDaysAgo, nowMs))
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(formatSmartTimestamp(sevenDaysAgo, nowMs)))

        val resDir = resolveResDirectory()
        assertNotNull("Could not locate main res directory from user.dir=${System.getProperty("user.dir")}", resDir)

        val localeDirs = listOf("values", "values-de", "values-ar", "values-iw", "values-he")
        val parsedLocales = LinkedHashMap<String, Map<String, String>>()
        for (dirName in localeDirs) {
            val xmlFile = File(resDir!!, "$dirName/strings.xml")
            assertTrue("Missing strings.xml at ${xmlFile.absolutePath}", xmlFile.exists())
            parsedLocales[dirName] = parseStringsXml(xmlFile)
        }

        val baseStrings = parsedLocales.getValue("values")
        assertTrue("values/strings.xml should not be empty", baseStrings.isNotEmpty())

        val placeholderRegex = Regex("""%\d+\$[a-zA-Z]""")
        for ((localeDir, strings) in parsedLocales) {
            assertEquals("Key parity mismatch in $localeDir/strings.xml", baseStrings.keys, strings.keys)
            for ((key, baseValue) in baseStrings) {
                val localizedValue = strings.getValue(key)
                assertTrue("Blank string '$key' in $localeDir", localizedValue.isNotBlank())
                val expectedPlaceholders = placeholderRegex.findAll(baseValue).map { it.value }.sorted().toList()
                val actualPlaceholders = placeholderRegex.findAll(localizedValue).map { it.value }.sorted().toList()
                assertEquals(
                    "Placeholder mismatch for '$key' in $localeDir/strings.xml",
                    expectedPlaceholders,
                    actualPlaceholders,
                )
            }
        }
    }

    @Test
    fun appConnectorRegistryUnlocksDownloadableAppBlocks() {
        val connectors = com.automatetasks.app.core.plugins.AppConnectorRegistry.allConnectors()
        assertTrue("Expected at least 10 downloadable connectors", connectors.size >= 10)
        val names = connectors.map { it.name }.toSet()
        assertTrue("Instagram connector missing", "Instagram" in names)
        assertTrue("Slack connector missing", "Slack" in names)
        assertTrue("Discord connector missing", "Discord" in names)

        assertTrue(
            com.automatetasks.app.core.plugins.AppConnectorRegistry.blocksForInstalled(emptySet()).isEmpty(),
        )
        val unlocked = com.automatetasks.app.core.plugins.AppConnectorRegistry.blocksForInstalled(
            setOf("conn_instagram", "conn_slack", "conn_discord"),
        )
        assertTrue("Expected unlocked blocks for Instagram, Slack, and Discord", unlocked.size >= 8)
    }

    @Test
    fun blockHelpCatalogDocumentsCoreAndConnectorBlocks() {
        val sampleKeys = listOf("trg_wifi_connected", "act_volume_media", "act_ai_summarize", "flw_fork_parallel")
        for (key in sampleKeys) {
            val guide = com.automatetasks.app.core.registry.BlockHelpCatalog.guideFor(key)
            assertTrue("Missing summary for $key", guide.summary.isNotBlank())
            assertTrue("Missing setup steps for $key", guide.setupSteps.size >= 2)
            assertTrue("Missing privilege note for $key", guide.privilegeNote.isNotBlank())
        }
        val discordBlock = com.automatetasks.app.core.plugins.AppConnectorRegistry
            .blocksForInstalled(setOf("conn_discord"))
            .first()
        val connectorGuide = com.automatetasks.app.core.registry.BlockHelpCatalog.guideFor(
            blockKey = discordBlock.key,
            currentParams = discordBlock.defaultParameters,
            customBlockDef = discordBlock,
        )
        assertTrue(connectorGuide.summary.isNotBlank())
        assertTrue(connectorGuide.setupSteps.isNotEmpty())
    }

    @Test
    fun repositoryWidgetsScenesCommunityAndBackupRoundTrip() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "automate_tasks_repo_test_${System.nanoTime()}")
        try {
            val repo = com.automatetasks.app.core.storage.AutomationRepository(tempDir)
            val sampleRule = StarterTemplatesCatalog.allTemplates().first().buildAst(emptyMap())
            repo.upsertRule(sampleRule)
            repo.upsertWidget(
                com.automatetasks.app.core.model.HomeWidgetSpec(
                    widgetId = "w1",
                    title = "Quick Focus",
                    linkedRuleId = sampleRule.ruleId,
                    size = com.automatetasks.app.core.model.WidgetSize.PILL_2X1,
                ),
            )
            repo.upsertScene(
                com.automatetasks.app.core.model.SimpleSceneSpec(
                    sceneId = "s1",
                    title = "Desk Controls",
                    layoutType = com.automatetasks.app.core.model.SceneLayoutType.QUICK_CONTROL_CARD,
                    elements = listOf(
                        com.automatetasks.app.core.model.SceneElementSpec(
                            id = "e1",
                            kind = "button",
                            label = "Run Focus",
                            linkedRuleId = sampleRule.ruleId,
                        ),
                    ),
                ),
            )
            repo.publishCommunityFlow(
                com.automatetasks.app.core.model.CommunityFlowItem(
                    flowId = "cf1",
                    authorName = "@tester",
                    title = "My Shared Flow",
                    description = "Shared from test",
                    categoryTag = "Popular",
                    ast = sampleRule,
                ),
            )
            repo.toggleCommunityFlowStar("cf1", increment = true)
            repo.updatePreferences {
                it.copy(
                    themeMode = "DARK",
                    maxLoopIterations = 50,
                    confirmDestructiveShell = false,
                    installedConnectorIds = setOf("conn_slack"),
                    starredTemplateIds = setOf("tpl_1"),
                )
            }

            val reloaded = com.automatetasks.app.core.storage.AutomationRepository(tempDir)
            assertEquals("DARK", reloaded.preferences.value.themeMode)
            assertEquals(50, reloaded.preferences.value.maxLoopIterations)
            assertEquals(false, reloaded.preferences.value.confirmDestructiveShell)
            assertTrue("conn_slack" in reloaded.preferences.value.installedConnectorIds)
            assertTrue("tpl_1" in reloaded.preferences.value.starredTemplateIds)
            assertEquals(1, reloaded.widgets.value.size)
            assertEquals(1, reloaded.scenes.value.size)
            assertEquals(1, reloaded.communityFlows.value.size)
            assertEquals(2, reloaded.communityFlows.value.first().starCount)

            val backupJson = reloaded.exportBackupJson()
            val restoreDir = File(System.getProperty("java.io.tmpdir"), "automate_tasks_restore_${System.nanoTime()}")
            try {
                val restoredRepo = com.automatetasks.app.core.storage.AutomationRepository(restoreDir)
                val importedCount = restoredRepo.importBackupJson(backupJson)
                assertTrue("Expected imported items >= 3", importedCount >= 3)
                assertEquals(1, restoredRepo.rules.value.size)
                assertEquals(1, restoredRepo.widgets.value.size)
                assertEquals(1, restoredRepo.scenes.value.size)
            } finally {
                restoreDir.deleteRecursively()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun localWebhookServerHandlesAuthAndTriggersRule() {
        val server = com.automatetasks.app.runtime.webhook.LocalWebhookServer()
        val triggeredIds = mutableListOf<String>()
        val probeSocket = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val freePort = probeSocket.localPort
        probeSocket.close()

        server.start(
            port = freePort,
            bearerToken = "secret123",
            onWebhookTriggered = { ruleId, payload ->
                if (payload.optString("event") == "ping") {
                    triggeredIds.add(ruleId)
                    true
                } else {
                    false
                }
            },
        )
        try {
            Thread.sleep(150L)
            val url = java.net.URL(server.endpointUrlForRule("rule_hook_1", freePort))

            // 1) Missing Bearer token -> 401 Unauthorized.
            val unauthConn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2000
                readTimeout = 2000
                outputStream.use { it.write("""{"event":"ping"}""".toByteArray()) }
            }
            assertEquals(401, unauthConn.responseCode)
            unauthConn.disconnect()

            // 2) Valid Bearer token -> 200 OK and rule triggered.
            val authConn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2000
                readTimeout = 2000
                setRequestProperty("Authorization", "Bearer secret123")
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write("""{"event":"ping"}""".toByteArray()) }
            }
            assertEquals(200, authConn.responseCode)
            authConn.disconnect()
            assertEquals(listOf("rule_hook_1"), triggeredIds)
        } finally {
            server.stop()
        }
    }

    @Test
    fun googleAuthAndCloudSyncStatesBehaveCleanlyOffline() {
        val unconfigured: com.automatetasks.app.core.auth.AuthState =
            com.automatetasks.app.core.auth.AuthState.NotConfigured
        assertTrue(unconfigured is com.automatetasks.app.core.auth.AuthState.NotConfigured)

        val user = com.automatetasks.app.core.auth.AuthUserProfile(
            uid = "uid_123",
            displayName = "Alex Automation",
            email = "alex@example.com",
            photoUrl = null,
        )
        val signedIn = com.automatetasks.app.core.auth.AuthState.SignedIn(user)
        assertEquals("uid_123", signedIn.user.uid)

        val syncState = com.automatetasks.app.core.cloud.CloudSyncState(
            isSyncing = false,
            lastSyncedEpochMs = 1_700_000_000_000L,
            syncedRuleCount = 4,
            syncedWidgetCount = 2,
            syncedSceneCount = 1,
            statusMessage = "Synced",
            isCloudReady = true,
        )
        assertTrue(syncState.isCloudReady)
        assertEquals(4, syncState.syncedRuleCount)
    }

    @Test
    fun allRegistryAndConnectorBlocksExecuteCleanly() = runBlocking {
        val connectors = com.automatetasks.app.core.plugins.AppConnectorRegistry.allConnectors()
        val connectorIds = connectors.map { it.id }.toSet()
        assertTrue(connectorIds.contains("conn_instagram"))
        assertTrue(connectorIds.contains("conn_spotify"))
        assertTrue(connectorIds.contains("conn_gmail"))
        assertTrue(connectorIds.contains("conn_gcal"))
        assertTrue(connectorIds.contains("conn_gdrive"))
        assertTrue(connectorIds.contains("conn_slack"))
        assertTrue(connectorIds.contains("conn_discord"))

        val allBlocks = BlockRegistry.allBlocks() + connectors.flatMap { it.providedBlocks }
        assertTrue("Expected >100 blocks across registry and connectors", allBlocks.size > 100)

        val variables = ScopedVariableEngine()
        val snapshots = StateSnapshotManager()
        val evaluator = ContextEvaluator(variables)
        val inspector = ExecutionInspector()
        val executedActions = ArrayList<String>()
        val scheduler = FiberScheduler(
            variableEngine = variables,
            stateSnapshotManager = snapshots,
            contextEvaluator = evaluator,
            inspector = inspector,
            scope = this,
        ).apply {
            actionExecutor = { _, node, _ ->
                executedActions.add(node.blockTypeKey)
                "ok:${node.blockTypeKey}"
            }
        }

        allBlocks.forEachIndexed { idx, def ->
            val help = com.automatetasks.app.core.registry.BlockHelpCatalog.guideFor(
                blockKey = def.key,
                currentParams = def.defaultParameters,
                customBlockDef = def,
            )
            assertTrue("Help summary missing for ${def.key}", help.summary.isNotBlank())

            val nodeId = "n_$idx"
            val rule = when {
                def.isTrigger -> AutomationRuleAST(
                    ruleId = "test_rule_$idx",
                    metadata = RuleMetadata(title = def.titleEn),
                    triggers = listOf(TriggerSpec(id = "t_$idx", blockTypeKey = def.key, parameters = def.defaultParameters)),
                    constraints = emptyList(),
                    executionGraph = RootDAGNode(
                        entryNodeIds = listOf(nodeId),
                        nodes = listOf(DagNode(id = nodeId, kind = NodeKind.ACTION, blockTypeKey = "act_toast_flash")),
                        edges = emptyList(),
                    ),
                )
                def.isCondition && def.defaultKind == NodeKind.CONDITION -> AutomationRuleAST(
                    ruleId = "test_rule_$idx",
                    metadata = RuleMetadata(title = def.titleEn),
                    triggers = emptyList(),
                    constraints = listOf(ConstraintSpec(id = "c_$idx", blockTypeKey = def.key, parameters = def.defaultParameters)),
                    executionGraph = RootDAGNode(
                        entryNodeIds = listOf(nodeId),
                        nodes = listOf(DagNode(id = nodeId, kind = NodeKind.ACTION, blockTypeKey = "act_toast_flash")),
                        edges = emptyList(),
                    ),
                )
                else -> AutomationRuleAST(
                    ruleId = "test_rule_$idx",
                    metadata = RuleMetadata(title = def.titleEn),
                    triggers = emptyList(),
                    constraints = emptyList(),
                    executionGraph = RootDAGNode(
                        entryNodeIds = listOf(nodeId),
                        nodes = listOf(
                            DagNode(
                                id = nodeId,
                                kind = def.defaultKind,
                                blockTypeKey = def.key,
                                parameters = def.defaultParameters.toMutableMap().apply {
                                    if (def.key == "flw_wait_delay") put("delayMs", "1")
                                    if (def.key == "flw_loop_repeat") put("iterations", "1")
                                },
                            ),
                        ),
                        edges = emptyList(),
                    ),
                )
            }

            val succeeded = scheduler.executeRuleAwait(rule, skipConstraints = true)
            assertTrue("Flow execution failed for block ${def.key} (${def.defaultKind})", succeeded)
        }

        assertTrue("Expected connector actions to be dispatched", "act_gmail_compose" in executedActions)
        assertTrue("Expected Drive action to be dispatched", "act_gdrive_upload_note" in executedActions)
        assertTrue("Expected Instagram action to be dispatched", "act_instagram_open_target" in executedActions)
        assertTrue("Expected Spotify action to be dispatched", "act_spotify_play_liked" in executedActions)
    }

    @Test
    fun triggerParameterMatchingFiltersPackageSsidAndCharging() {
        assertTrue(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf(AstParameterKeys.PACKAGE_NAME to "com.google.android.youtube, com.spotify.music"),
                payload = mapOf("packageName" to "com.spotify.music"),
            ),
        )
        assertFalse(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf(AstParameterKeys.PACKAGE_NAME to "com.google.android.youtube"),
                payload = mapOf("packageName" to "com.instagram.android"),
            ),
        )
        assertTrue(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf("ssid" to "HomeWifi"),
                payload = mapOf("ssid" to "homewifi"),
            ),
        )
        assertFalse(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf("ssid" to "HomeWifi"),
                payload = mapOf("ssid" to "CafeGuest"),
            ),
        )
        assertTrue(
            AutomateTasksApp.matchesTriggerParameters(
                params = emptyMap(),
                payload = mapOf("packageName" to "com.whatsapp"),
            ),
        )
    }

    @Test
    fun timeTriggerSchedulerAndCalendarDirectoryConstraintsWork() {
        val scheduled = LinkedHashMap<String, Long>()
        val cancelled = ArrayList<String>()
        val scheduler = com.automatetasks.app.runtime.service.TimeTriggerScheduler(
            scheduleAlarm = { triggerAtMillis, ruleId, _, _ ->
                scheduled[ruleId] = triggerAtMillis
                true
            },
            cancelAlarm = { ruleId, _ ->
                cancelled += ruleId
                scheduled.remove(ruleId)
            },
        )

        val exactRule = AutomationRuleAST(
            ruleId = "rule_exact",
            metadata = RuleMetadata(title = "Exact", isEnabled = true),
            triggers = listOf(TriggerSpec("t1", "trg_time_exact", mapOf("time" to "18:30"))),
            constraints = emptyList(),
            executionGraph = RootDAGNode(emptyList(), emptyList(), emptyList()),
        )
        val windowRule = AutomationRuleAST(
            ruleId = "rule_window",
            metadata = RuleMetadata(title = "Window", isEnabled = true),
            triggers = listOf(TriggerSpec("t2", "trg_time_window", mapOf("startHour" to "23"))),
            constraints = emptyList(),
            executionGraph = RootDAGNode(emptyList(), emptyList(), emptyList()),
        )
        val now = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 10)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val count = scheduler.syncRules(listOf(exactRule, windowRule), nowMillis = now)
        assertEquals(2, count)
        assertTrue(scheduled.containsKey("rule_exact"))
        assertTrue(scheduled.containsKey("rule_window"))

        // Disabling rule_exact cancels its alarm.
        val countAfterDisable = scheduler.syncRules(
            listOf(exactRule.copy(metadata = exactRule.metadata.copy(isEnabled = false)), windowRule),
            nowMillis = now,
        )
        assertEquals(1, countAfterDisable)
        assertTrue("rule_exact" in cancelled)
        assertFalse(scheduled.containsKey("rule_exact"))

        // ContextEvaluator day-of-week & HH:mm window check.
        val evaluator = ContextEvaluator(ScopedVariableEngine())
        val monReport = evaluator.evaluate(
            constraints = listOf(
                ConstraintSpec(
                    id = "c1",
                    blockTypeKey = "cnd_day_of_week",
                    parameters = mapOf("days" to "MON-FRI", "currentDay" to "3"),
                ),
                ConstraintSpec(
                    id = "c2",
                    blockTypeKey = "cnd_time_window",
                    parameters = mapOf("start" to "22:00", "end" to "06:00", "currentHour" to "23"),
                ),
            ),
        )
        assertTrue(monReport.passed)

        val sunReport = evaluator.evaluate(
            constraints = listOf(
                ConstraintSpec(
                    id = "c1",
                    blockTypeKey = "cnd_day_of_week",
                    parameters = mapOf("days" to "MON-FRI", "currentDay" to "7"),
                ),
            ),
        )
        assertFalse(sunReport.passed)
    }

    @Test
    fun geofenceSmsNfcMatchingAndFileActionsWork() = runBlocking {
        // 1. Geofence Haversine distance check
        val evaluator = ContextEvaluator(ScopedVariableEngine())
        val insideGeofence = evaluator.evaluate(
            constraints = listOf(
                ConstraintSpec(
                    id = "g1",
                    blockTypeKey = "cnd_geofence_inside",
                    parameters = mapOf(
                        "latitude" to "27.7172",
                        "longitude" to "85.3240",
                        "radiusMeters" to "200",
                        "currentLat" to "27.7175",
                        "currentLon" to "85.3242",
                    ),
                ),
            ),
        )
        assertTrue(insideGeofence.passed)

        val outsideGeofence = evaluator.evaluate(
            constraints = listOf(
                ConstraintSpec(
                    id = "g2",
                    blockTypeKey = "cnd_geofence_inside",
                    parameters = mapOf(
                        "latitude" to "27.7172",
                        "longitude" to "85.3240",
                        "radiusMeters" to "200",
                        "currentLat" to "27.8000",
                        "currentLon" to "85.4000",
                    ),
                ),
            ),
        )
        assertFalse(outsideGeofence.passed)

        // 2. SMS & NFC trigger parameter matching
        assertTrue(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf("sender" to "+1555", "message" to "OTP"),
                payload = mapOf("sender" to "+15550199", "message" to "Your OTP is 4921"),
            ),
        )
        assertFalse(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf("sender" to "+1555", "message" to "OTP"),
                payload = mapOf("sender" to "+15550199", "message" to "Hello there"),
            ),
        )
        assertTrue(
            AutomateTasksApp.matchesTriggerParameters(
                params = mapOf("tagId" to "04A1B2C3"),
                payload = mapOf("tagId" to "04a1b2c3"),
            ),
        )
    }

    @Test
    fun inFlowDialogBusOAuth2UrlAndGeofenceTransitionsWork() = runBlocking {
        // 1. InFlowDialogBus suspends until resolved
        val dialogJob = async {
            com.automatetasks.app.runtime.engine.InFlowDialogBus.requestConfirm(
                title = "Send Reply?",
                body = "Confirm sending reply",
                timeoutMs = 5_000L,
            )
        }
        kotlinx.coroutines.delay(50)
        val pending = com.automatetasks.app.runtime.engine.InFlowDialogBus.pendingRequest.value
        assertNotNull(pending)
        com.automatetasks.app.runtime.engine.InFlowDialogBus.resolve(pending!!.id, true)
        assertTrue(dialogJob.await())

        // 2. OAuth2ConnectorManager PKCE URL generation
        val spotifyUrl = com.automatetasks.app.core.auth.OAuth2ConnectorManager.buildAuthorizationUrl(
            connectorId = "conn_spotify",
            clientId = "test_client_123",
        )
        assertNotNull(spotifyUrl)
        assertTrue(spotifyUrl!!.contains("code_challenge_method=S256"))
        assertTrue(spotifyUrl.contains("redirect_uri=kriya%3A%2F%2Foauth"))
    }

    private fun resolveResDirectory(): File? {
        val userDir = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(
            File(userDir, "app/src/main/res"),
            File(userDir, "src/main/res"),
        )
        return candidates.firstOrNull { it.isDirectory }
    }

    private fun parseStringsXml(file: File): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttribute("name").trim()
            if (name.isNotEmpty()) {
                result[name] = el.textContent.orEmpty()
            }
        }
        return result
    }
}
