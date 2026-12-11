package com.automatetasks.app.ui.editor

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.automatetasks.app.R
import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.CanvasPosition
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.DagNode
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.NodeKind
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.model.TriggerSpec
import com.automatetasks.app.core.projection.FlowchartProjection
import com.automatetasks.app.core.registry.BlockDefinition
import com.automatetasks.app.core.registry.BlockRegistry
import com.automatetasks.app.core.state.StateDifferentialEntry
import com.automatetasks.app.i18n.BidiTextIsolator
import com.automatetasks.app.ui.design.emilCriticallyDampedSpring
import com.automatetasks.app.ui.design.emilMomentumSpring
import com.automatetasks.app.ui.design.emilPressable
import com.automatetasks.app.ui.design.rememberReducedMotion
import com.automatetasks.app.ui.design.rubberband
import com.automatetasks.app.ui.icons.AppIcons
import com.automatetasks.app.ui.theme.HairlineAlpha
import com.automatetasks.app.ui.theme.ScopeGlobalPurple
import com.automatetasks.app.ui.theme.WireErrorCoral
import com.automatetasks.app.ui.theme.WireFalseAmber
import com.automatetasks.app.ui.theme.WireForkCyan
import com.automatetasks.app.ui.theme.WireLoopViolet
import com.automatetasks.app.ui.theme.WireNextSlate
import com.automatetasks.app.ui.theme.WireTrueEmerald
import com.automatetasks.app.ui.theme.withTabularNums
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val CANVAS_MIN_BOUND = -800f
private const val CANVAS_MAX_BOUND = 2400f
private const val MIN_ZOOM = 0.45f
private const val MAX_ZOOM = 2.0f
private val NODE_CARD_WIDTH = 248.dp

private data class CubicWireGeometry(
    val start: Offset,
    val control1: Offset,
    val control2: Offset,
    val end: Offset,
    val midpoint: Offset,
)

@Composable
fun FlowchartCanvas(
    projection: FlowchartProjection,
    activeNodeIds: Set<String>,
    traversedWires: Set<Pair<String, String>>,
    nodeDurationsMs: Map<String, Long>,
    activeDifferentials: List<StateDifferentialEntry>,
    focusedNodeId: String?,
    connectingFromId: String?,
    onStartConnect: (String?) -> Unit,
    onConnectTo: (String, String) -> Unit,
    onMoveElement: (String, CanvasPosition) -> Unit,
    onToggleRestore: (String) -> Unit,
    onTestNode: (String) -> Unit,
    onDeleteNode: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSelectBlockForConfig: (String) -> Unit = {},
    onDisconnectWire: (fromId: String, toId: String) -> Unit = { _, _ -> },
    onCycleWireLabel: (fromId: String, toId: String, currentLabel: String) -> Unit = { _, _, _ -> },
    extraBlockDefinitions: List<BlockDefinition> = emptyList(),
) {
    val userLayoutDirection = LocalLayoutDirection.current
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()

    val cameraX = remember { Animatable(340f) }
    val cameraY = remember { Animatable(180f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val cardSizes = remember { mutableStateMapOf<String, IntSize>() }

    // Live direct 1:1 port drag-to-connect state (graph world px coordinates)
    var draggingSourceId by remember { mutableStateOf<String?>(null) }
    var draggingWireStart by remember { mutableStateOf<Offset?>(null) }
    var draggingWireEnd by remember { mutableStateOf<Offset?>(null) }
    var hoveredDropTargetId by remember { mutableStateOf<String?>(null) }

    val extraBlocksByKey = remember(extraBlockDefinitions) {
        extraBlockDefinitions.associateBy { it.key }
    }

    val elementPositions = remember(projection) {
        buildMap {
            projection.triggers.forEach { put(it.id, it.position) }
            projection.constraints.forEach { put(it.id, it.position) }
            projection.dagNodes.forEach { put(it.id, it.position) }
        }
    }
    val dagNodeIds = remember(projection.dagNodes) {
        projection.dagNodes.mapTo(HashSet()) { it.id }
    }

    val latestProjection by rememberUpdatedState(projection)
    val latestPositions by rememberUpdatedState(elementPositions)
    val latestOnConnectTo by rememberUpdatedState(onConnectTo)

    LaunchedEffect(focusedNodeId, viewportSize) {
        if (focusedNodeId == null || viewportSize == IntSize.Zero) return@LaunchedEffect
        val targetPos = elementPositions[focusedNodeId] ?: return@LaunchedEffect
        val targetSize = cardSizes[focusedNodeId]
        val cardWidthDp = (targetSize?.width?.toFloat()?.div(density)) ?: 248f
        val cardHeightDp = (targetSize?.height?.toFloat()?.div(density)) ?: 112f
        val targetX = (targetPos.x + cardWidthDp / 2f).coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
        val targetY = (targetPos.y + cardHeightDp / 2f).coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
        if (reducedMotion) {
            cameraX.snapTo(targetX)
            cameraY.snapTo(targetY)
        } else {
            launch { cameraX.animateTo(targetX, emilCriticallyDampedSpring()) }
            launch { cameraY.animateTo(targetY, emilCriticallyDampedSpring()) }
        }
    }

    val viewportWidthDp = if (viewportSize.width > 0) viewportSize.width / density else 400f
    val viewportHeightDp = if (viewportSize.height > 0) viewportSize.height / density else 600f

    val effectiveCameraX = remember(cameraX.value, viewportWidthDp) {
        when {
            cameraX.value < CANVAS_MIN_BOUND ->
                CANVAS_MIN_BOUND + rubberband(cameraX.value - CANVAS_MIN_BOUND, viewportWidthDp, 0.55f)
            cameraX.value > CANVAS_MAX_BOUND ->
                CANVAS_MAX_BOUND + rubberband(cameraX.value - CANVAS_MAX_BOUND, viewportWidthDp, 0.55f)
            else -> cameraX.value
        }
    }
    val effectiveCameraY = remember(cameraY.value, viewportHeightDp) {
        when {
            cameraY.value < CANVAS_MIN_BOUND ->
                CANVAS_MIN_BOUND + rubberband(cameraY.value - CANVAS_MIN_BOUND, viewportHeightDp, 0.55f)
            cameraY.value > CANVAS_MAX_BOUND ->
                CANVAS_MAX_BOUND + rubberband(cameraY.value - CANVAS_MAX_BOUND, viewportHeightDp, 0.55f)
            else -> cameraY.value
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "active_node_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "active_node_pulse_alpha",
    )
    val effectivePulseAlpha = if (reducedMotion) 0.9f else pulseAlpha

    val primaryColor = MaterialTheme.colorScheme.primary
    val gridDotColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onSizeChanged { viewportSize = it },
    ) {
        // Selective RTL Exception: keep canvas geometry, coordinates, ports, and Bezier wires LTR
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(viewportSize) {
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            val oldZoom = zoom
                            val newZoom = (oldZoom * gestureZoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            val halfW = viewportSize.width / 2f
                            val halfH = viewportSize.height / 2f
                            val worldX = cameraX.value + (centroid.x - halfW) / (density * oldZoom)
                            val worldY = cameraY.value + (centroid.y - halfH) / (density * oldZoom)
                            val nextX = worldX - (centroid.x - halfW + pan.x) / (density * newZoom)
                            val nextY = worldY - (centroid.y - halfH + pan.y) / (density * newZoom)
                            zoom = newZoom
                            scope.launch {
                                cameraX.snapTo(nextX)
                                cameraY.snapTo(nextY)
                            }
                        }
                    }
                    .pointerInput(reducedMotion) {
                        awaitPointerEventScope {
                            var wasPressed = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val anyPressed = event.changes.any { it.pressed }
                                if (wasPressed && !anyPressed) {
                                    val clampedX = cameraX.value.coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
                                    val clampedY = cameraY.value.coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
                                    if (clampedX != cameraX.value || clampedY != cameraY.value) {
                                        scope.launch {
                                            if (reducedMotion) {
                                                cameraX.snapTo(clampedX)
                                                cameraY.snapTo(clampedY)
                                            } else {
                                                launch { cameraX.animateTo(clampedX, emilMomentumSpring()) }
                                                launch { cameraY.animateTo(clampedY, emilMomentumSpring()) }
                                            }
                                        }
                                    }
                                }
                                wasPressed = anyPressed
                            }
                        }
                    },
            ) {
                // Subtle spatial dot grid in screen space aligned to canvas pan/zoom (single batched drawPoints call)
                val gridPoints = remember { ArrayList<Offset>(512) }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stepPx = 32.dp.toPx() * zoom
                    if (stepPx >= 10f) {
                        val originX = viewportSize.width / 2f - effectiveCameraX * density * zoom
                        val originY = viewportSize.height / 2f - effectiveCameraY * density * zoom
                        val startX = ((originX % stepPx) + stepPx) % stepPx
                        val startY = ((originY % stepPx) + stepPx) % stepPx
                        gridPoints.clear()
                        var x = startX
                        while (x < size.width) {
                            var y = startY
                            while (y < size.height) {
                                gridPoints.add(Offset(x, y))
                                y += stepPx
                            }
                            x += stepPx
                        }
                        if (gridPoints.isNotEmpty()) {
                            drawPoints(
                                points = gridPoints,
                                pointMode = PointMode.Points,
                                color = gridDotColor,
                                strokeWidth = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                // Transformed graph layer (LTR coordinates)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            clip = false
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = viewportSize.width / 2f - effectiveCameraX * density * zoom
                            translationY = viewportSize.height / 2f - effectiveCameraY * density * zoom
                            scaleX = zoom
                            scaleY = zoom
                        },
                ) {
                    val defaultWidthPx = NODE_CARD_WIDTH.value * density
                    val defaultHeightPx = 112f * density

                    fun startPortDrag(sourceId: String, localTouch: Offset) {
                        val pos = latestPositions[sourceId] ?: return
                        val size = cardSizes[sourceId]
                        val w = size?.width?.toFloat() ?: defaultWidthPx
                        val h = size?.height?.toFloat() ?: defaultHeightPx
                        val portCenter = Offset(
                            x = pos.x * density + w / 2f,
                            y = pos.y * density + h - 14f * density,
                        )
                        val portHalf = 24f * density
                        val initialEnd = portCenter + (localTouch - Offset(portHalf, portHalf))
                        draggingSourceId = sourceId
                        draggingWireStart = portCenter
                        draggingWireEnd = initialEnd
                        hoveredDropTargetId = findDropTargetNodeId(
                            pointWorldPx = initialEnd,
                            sourceId = sourceId,
                            dagNodes = latestProjection.dagNodes,
                            elementPositions = latestPositions,
                            cardSizes = cardSizes,
                            density = density,
                            defaultWidthPx = defaultWidthPx,
                            defaultHeightPx = defaultHeightPx,
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    fun movePortDrag(dragAmount: Offset) {
                        val src = draggingSourceId ?: return
                        val nextEnd = (draggingWireEnd ?: draggingWireStart ?: Offset.Zero) + dragAmount
                        draggingWireEnd = nextEnd
                        val nextHover = findDropTargetNodeId(
                            pointWorldPx = nextEnd,
                            sourceId = src,
                            dagNodes = latestProjection.dagNodes,
                            elementPositions = latestPositions,
                            cardSizes = cardSizes,
                            density = density,
                            defaultWidthPx = defaultWidthPx,
                            defaultHeightPx = defaultHeightPx,
                        )
                        if (nextHover != null && nextHover != hoveredDropTargetId) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        hoveredDropTargetId = nextHover
                    }

                    fun endPortDrag() {
                        val src = draggingSourceId
                        val target = hoveredDropTargetId
                        if (src != null && target != null && src != target) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnConnectTo(src, target)
                        }
                        draggingSourceId = null
                        draggingWireStart = null
                        draggingWireEnd = null
                        hoveredDropTargetId = null
                    }

                    fun cancelPortDrag() {
                        draggingSourceId = null
                        draggingWireStart = null
                        draggingWireEnd = null
                        hoveredDropTargetId = null
                    }

                    // Routing Bezier Wires Layer + Live Drag Preview Wire (reusable Path avoids per-frame allocations)
                    val wirePath = remember { Path() }
                    val previewPath = remember { Path() }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (wire in projection.wires) {
                            val fromPos = elementPositions[wire.fromId] ?: continue
                            val toPos = elementPositions[wire.toId] ?: continue
                            val geometry = computeCubicWireGeometry(
                                fromId = wire.fromId,
                                toId = wire.toId,
                                fromPos = fromPos,
                                toPos = toPos,
                                fromSize = cardSizes[wire.fromId],
                                toSize = cardSizes[wire.toId],
                                isFromDagNode = wire.fromId in dagNodeIds,
                                isToDagNode = wire.toId in dagNodeIds,
                                density = density,
                                defaultWidthPx = defaultWidthPx,
                                defaultHeightPx = defaultHeightPx,
                            )

                            val wireColor = resolveWireColor(wire.label, primaryColor)
                            val isTraversed = (wire.fromId to wire.toId) in traversedWires

                            wirePath.reset()
                            wirePath.moveTo(geometry.start.x, geometry.start.y)
                            wirePath.cubicTo(
                                geometry.control1.x,
                                geometry.control1.y,
                                geometry.control2.x,
                                geometry.control2.y,
                                geometry.end.x,
                                geometry.end.y,
                            )

                            if (isTraversed) {
                                drawPath(
                                    path = wirePath,
                                    color = wireColor.copy(alpha = 0.28f),
                                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                            drawPath(
                                path = wirePath,
                                color = wireColor.copy(alpha = if (isTraversed) 1f else 0.76f),
                                style = Stroke(
                                    width = if (isTraversed) 3.5.dp.toPx() else 2.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                ),
                            )
                            drawCircle(
                                color = wireColor,
                                radius = if (isTraversed) 4.dp.toPx() else 3.dp.toPx(),
                                center = geometry.end,
                            )
                        }

                        // Glowing dashed/solid preview line during direct port drag
                        val previewStart = draggingWireStart
                        val previewEndRaw = draggingWireEnd
                        if (previewStart != null && previewEndRaw != null) {
                            val snappedTargetPos = hoveredDropTargetId?.let { elementPositions[it] }
                            val previewEnd = if (snappedTargetPos != null && hoveredDropTargetId != null) {
                                val targetW = cardSizes[hoveredDropTargetId]?.width?.toFloat() ?: defaultWidthPx
                                Offset(
                                    x = snappedTargetPos.x * density + targetW / 2f,
                                    y = snappedTargetPos.y * density + 14f * density,
                                )
                            } else {
                                previewEndRaw
                            }
                            val dy = max(abs(previewEnd.y - previewStart.y) * 0.5f, 56.dp.toPx())
                            previewPath.reset()
                            previewPath.moveTo(previewStart.x, previewStart.y)
                            previewPath.cubicTo(
                                previewStart.x,
                                previewStart.y + dy,
                                previewEnd.x,
                                previewEnd.y - dy,
                                previewEnd.x,
                                previewEnd.y,
                            )
                            drawPath(
                                path = previewPath,
                                color = WireTrueEmerald.copy(alpha = 0.26f),
                                style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round),
                            )
                            drawPath(
                                path = previewPath,
                                color = WireTrueEmerald,
                                style = Stroke(
                                    width = 2.8.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = if (hoveredDropTargetId != null) {
                                        null
                                    } else {
                                        PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()), 0f)
                                    },
                                ),
                            )
                            drawCircle(
                                color = WireTrueEmerald,
                                radius = if (hoveredDropTargetId != null) 6.dp.toPx() else 4.5.dp.toPx(),
                                center = previewEnd,
                            )
                        }
                    }

                    // Trigger Cards
                    for (trigger in projection.triggers) {
                        DraggableCanvasNodeShell(
                            id = trigger.id,
                            position = trigger.position,
                            density = density,
                            onMoveElement = onMoveElement,
                            onSizeMeasured = { cardSizes[trigger.id] = it },
                        ) {
                            TriggerCanvasCard(
                                trigger = trigger,
                                blockDef = extraBlocksByKey[trigger.blockTypeKey]
                                    ?: BlockRegistry.getByKey(trigger.blockTypeKey),
                                context = context,
                                isFocused = trigger.id == focusedNodeId,
                                isConnectingFromSelf = connectingFromId == trigger.id || draggingSourceId == trigger.id,
                                userLayoutDirection = userLayoutDirection,
                                onConfigure = { onSelectBlockForConfig(trigger.id) },
                                onStartConnect = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartConnect(if (connectingFromId == trigger.id) null else trigger.id)
                                },
                                onDragPortStart = { localTouch -> startPortDrag(trigger.id, localTouch = localTouch) },
                                onDragPortMove = ::movePortDrag,
                                onDragPortEnd = ::endPortDrag,
                                onDragPortCancel = ::cancelPortDrag,
                                onDelete = { onDeleteNode(trigger.id) },
                            )
                        }
                    }

                    // Constraint Cards
                    for (constraint in projection.constraints) {
                        DraggableCanvasNodeShell(
                            id = constraint.id,
                            position = constraint.position,
                            density = density,
                            onMoveElement = onMoveElement,
                            onSizeMeasured = { cardSizes[constraint.id] = it },
                        ) {
                            ConstraintCanvasCard(
                                constraint = constraint,
                                blockDef = extraBlocksByKey[constraint.blockTypeKey]
                                    ?: BlockRegistry.getByKey(constraint.blockTypeKey),
                                context = context,
                                isFocused = constraint.id == focusedNodeId,
                                isConnectingFromSelf = connectingFromId == constraint.id || draggingSourceId == constraint.id,
                                userLayoutDirection = userLayoutDirection,
                                onConfigure = { onSelectBlockForConfig(constraint.id) },
                                onStartConnect = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartConnect(if (connectingFromId == constraint.id) null else constraint.id)
                                },
                                onDragPortStart = { localTouch -> startPortDrag(constraint.id, localTouch = localTouch) },
                                onDragPortMove = ::movePortDrag,
                                onDragPortEnd = ::endPortDrag,
                                onDragPortCancel = ::cancelPortDrag,
                                onDelete = { onDeleteNode(constraint.id) },
                            )
                        }
                    }

                    // DAG Node Cards
                    for (node in projection.dagNodes) {
                        val matchingDiff = findMatchingDifferential(
                            ruleId = projection.ruleId,
                            node = node,
                            activeDifferentials = activeDifferentials,
                        )
                        val isDropTargetHovered = hoveredDropTargetId == node.id
                        val outgoingWire = projection.wires.firstOrNull { it.fromId == node.id }
                        DraggableCanvasNodeShell(
                            id = node.id,
                            position = node.position,
                            density = density,
                            onMoveElement = onMoveElement,
                            onSizeMeasured = { cardSizes[node.id] = it },
                        ) {
                            DagNodeCanvasCard(
                                node = node,
                                blockDef = extraBlocksByKey[node.blockTypeKey]
                                    ?: BlockRegistry.getByKey(node.blockTypeKey),
                                context = context,
                                isActive = node.id in activeNodeIds,
                                pulseAlpha = effectivePulseAlpha,
                                durationMs = nodeDurationsMs[node.id],
                                activeDifferential = matchingDiff,
                                isFocused = node.id == focusedNodeId,
                                connectingFromId = connectingFromId,
                                isDraggingWireFromSelf = draggingSourceId == node.id,
                                isDropTargetHovered = isDropTargetHovered,
                                outgoingWireLabel = outgoingWire?.label,
                                primaryColor = primaryColor,
                                userLayoutDirection = userLayoutDirection,
                                onConfigure = { onSelectBlockForConfig(node.id) },
                                onStartConnect = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartConnect(if (connectingFromId == node.id) null else node.id)
                                },
                                onAcceptConnect = { fromId ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onConnectTo(fromId, node.id)
                                },
                                onCycleOutgoingLabel = {
                                    if (outgoingWire != null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCycleWireLabel(outgoingWire.fromId, outgoingWire.toId, outgoingWire.label)
                                    }
                                },
                                onDragPortStart = { localTouch -> startPortDrag(node.id, localTouch = localTouch) },
                                onDragPortMove = ::movePortDrag,
                                onDragPortEnd = ::endPortDrag,
                                onDragPortCancel = ::cancelPortDrag,
                                onToggleRestore = { onToggleRestore(node.id) },
                                onTestNode = { onTestNode(node.id) },
                                onDeleteNode = { onDeleteNode(node.id) },
                            )
                        }
                    }

                    // Interactive Midpoint Pills (Z-ordered on top of cards so always clickable)
                    if (dagNodeIds.isNotEmpty()) {
                        for (wire in projection.wires) {
                            if (wire.toId !in dagNodeIds) continue
                            val fromPos = elementPositions[wire.fromId] ?: continue
                            val toPos = elementPositions[wire.toId] ?: continue
                            val isDagEdge = wire.fromId in dagNodeIds
                            val geometry = computeCubicWireGeometry(
                                fromId = wire.fromId,
                                toId = wire.toId,
                                fromPos = fromPos,
                                toPos = toPos,
                                fromSize = cardSizes[wire.fromId],
                                toSize = cardSizes[wire.toId],
                                isFromDagNode = isDagEdge,
                                isToDagNode = true,
                                density = density,
                                defaultWidthPx = defaultWidthPx,
                                defaultHeightPx = defaultHeightPx,
                            )
                            val wireColor = resolveWireColor(wire.label, primaryColor)
                            WireMidpointDeletePill(
                                label = wire.label,
                                wireColor = wireColor,
                                midpointPx = geometry.midpoint,
                                userLayoutDirection = userLayoutDirection,
                                canCycleLabel = isDagEdge,
                                onCycleLabel = {
                                    if (isDagEdge) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCycleWireLabel(wire.fromId, wire.toId, wire.label)
                                    }
                                },
                                onDeleteWire = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDisconnectWire(wire.fromId, wire.toId)
                                },
                            )
                        }
                    }
                }
            }
        }

        // HUD Overlay in user's LayoutDirection (Port Drag Hint + Cancel Connect + Zoom Controls)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (connectingFromId != null || draggingSourceId != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = HairlineAlpha),
                        shape = RoundedCornerShape(999.dp),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.LinkWire,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.drag_port_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (connectingFromId != null) {
                val cancelInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .emilPressable(cancelInteraction)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = cancelInteraction,
                            indication = null,
                            onClick = { onStartConnect(null) },
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.cancel_connect),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                modifier = Modifier.border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha),
                    shape = RoundedCornerShape(16.dp),
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    val zoomOutInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = { zoom = (zoom - 0.15f).coerceIn(MIN_ZOOM, MAX_ZOOM) },
                        interactionSource = zoomOutInteraction,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .emilPressable(zoomOutInteraction),
                    ) {
                        Text(
                            text = "−",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    val resetInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .emilPressable(resetInteraction)
                            .clickable(
                                interactionSource = resetInteraction,
                                indication = null,
                                onClick = {
                                    zoom = 1f
                                    scope.launch {
                                        if (reducedMotion) {
                                            cameraX.snapTo(340f)
                                            cameraY.snapTo(180f)
                                        } else {
                                            launch { cameraX.animateTo(340f, emilCriticallyDampedSpring()) }
                                            launch { cameraY.animateTo(180f, emilCriticallyDampedSpring()) }
                                        }
                                    }
                                },
                            )
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.CenterFocus,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "${(zoom * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium.withTabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }

                    val zoomInInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = { zoom = (zoom + 0.15f).coerceIn(MIN_ZOOM, MAX_ZOOM) },
                        interactionSource = zoomInInteraction,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .emilPressable(zoomInInteraction),
                    ) {
                        Icon(
                            imageVector = AppIcons.Plus,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WireMidpointDeletePill(
    label: String,
    wireColor: Color,
    midpointPx: Offset,
    userLayoutDirection: LayoutDirection,
    canCycleLabel: Boolean = true,
    onCycleLabel: () -> Unit,
    onDeleteWire: () -> Unit,
) {
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val deleteWireDesc = stringResource(R.string.delete_wire)
    val labelInteraction = remember { MutableInteractionSource() }
    val deleteInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (midpointPx.x - pillSize.width / 2f).roundToInt(),
                    y = (midpointPx.y - pillSize.height / 2f).roundToInt(),
                )
            }
            .onSizeChanged { pillSize = it },
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides userLayoutDirection) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f))
                    .border(
                        width = 1.2.dp,
                        color = wireColor.copy(alpha = 0.7f),
                        shape = CircleShape,
                    )
                    .emilPressable(deleteInteraction)
                    .semantics {
                        role = Role.Button
                        contentDescription = deleteWireDesc
                    }
                    .clickable(
                        interactionSource = deleteInteraction,
                        indication = null,
                        onClick = onDeleteWire,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(WireErrorCoral.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = null,
                        tint = WireErrorCoral,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DraggableCanvasNodeShell(
    id: String,
    position: CanvasPosition,
    density: Float,
    onMoveElement: (String, CanvasPosition) -> Unit,
    onSizeMeasured: (IntSize) -> Unit,
    content: @Composable () -> Unit,
) {
    var frozenAnchor by remember(id) { mutableStateOf<CanvasPosition?>(null) }
    var accumulatedDp by remember(id) { mutableStateOf(Offset.Zero) }
    val latestPos by rememberUpdatedState(position)
    val latestOnMove by rememberUpdatedState(onMoveElement)

    val anchor = frozenAnchor ?: position
    val liveTranslationX = if (frozenAnchor != null) (position.x - anchor.x) * density else 0f
    val liveTranslationY = if (frozenAnchor != null) (position.y - anchor.y) * density else 0f

    Box(
        modifier = Modifier
            .offset(x = anchor.x.dp, y = anchor.y.dp)
            .onSizeChanged(onSizeMeasured)
            .pointerInput(id, density) {
                detectDragGestures(
                    onDragStart = {
                        frozenAnchor = latestPos
                        accumulatedDp = Offset.Zero
                    },
                    onDragEnd = { frozenAnchor = null },
                    onDragCancel = { frozenAnchor = null },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedDp += Offset(dragAmount.x / density, dragAmount.y / density)
                        val base = frozenAnchor ?: latestPos
                        val nextX = (base.x + accumulatedDp.x).coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
                        val nextY = (base.y + accumulatedDp.y).coerceIn(CANVAS_MIN_BOUND, CANVAS_MAX_BOUND)
                        latestOnMove(id, CanvasPosition(nextX, nextY))
                    },
                )
            }
            .graphicsLayer {
                translationX = liveTranslationX
                translationY = liveTranslationY
            },
    ) {
        content()
    }
}

@Composable
private fun TriggerCanvasCard(
    trigger: TriggerSpec,
    blockDef: BlockDefinition?,
    context: Context,
    isFocused: Boolean,
    isConnectingFromSelf: Boolean,
    userLayoutDirection: LayoutDirection,
    onConfigure: () -> Unit,
    onStartConnect: () -> Unit,
    onDragPortStart: (Offset) -> Unit,
    onDragPortMove: (Offset) -> Unit,
    onDragPortEnd: () -> Unit,
    onDragPortCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = if (isConnectingFromSelf) WireTrueEmerald else MaterialTheme.colorScheme.primary
    val paramSummary = formatCanvasParameters(context, trigger.parameters)
    val borderColor = if (isFocused || isConnectingFromSelf) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val shape = RoundedCornerShape(20.dp)
    val cardInteraction = remember { MutableInteractionSource() }

    Box(modifier = Modifier.width(NODE_CARD_WIDTH)) {
        CompositionLocalProvider(LocalLayoutDirection provides userLayoutDirection) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .emilPressable(cardInteraction)
                    .border(if (isFocused) 2.dp else 1.dp, borderColor, shape)
                    .clip(shape)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = onConfigure,
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accent.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = "Trigger",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = blockDef?.titleEn ?: trigger.blockTypeKey,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        CardHelpIconButton(onClick = onConfigure)
                        val deleteInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = onDelete,
                            interactionSource = deleteInteraction,
                            modifier = Modifier
                                .size(38.dp)
                                .emilPressable(deleteInteraction),
                        ) {
                            Icon(
                                imageVector = AppIcons.Trash,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (paramSummary.isNotEmpty()) {
                        Text(
                            text = paramSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }
            }
        }
        // Output port socket (Bottom Center, 48dp touch target — claims touch immediately for drag-to-wire)
        OutputPortSocket(
            nodeId = trigger.id,
            accent = accent,
            highlighted = isConnectingFromSelf,
            connectDesc = stringResource(R.string.connect_port),
            offsetY = 10.dp,
            onStartConnect = onStartConnect,
            onDragPortStart = onDragPortStart,
            onDragPortMove = onDragPortMove,
            onDragPortEnd = onDragPortEnd,
            onDragPortCancel = onDragPortCancel,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun ConstraintCanvasCard(
    constraint: ConstraintSpec,
    blockDef: BlockDefinition?,
    context: Context,
    isFocused: Boolean,
    isConnectingFromSelf: Boolean,
    userLayoutDirection: LayoutDirection,
    onConfigure: () -> Unit,
    onStartConnect: () -> Unit,
    onDragPortStart: (Offset) -> Unit,
    onDragPortMove: (Offset) -> Unit,
    onDragPortEnd: () -> Unit,
    onDragPortCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = if (isConnectingFromSelf) WireTrueEmerald else WireFalseAmber
    val paramSummary = formatCanvasParameters(context, constraint.parameters)
    val borderColor = if (isFocused || isConnectingFromSelf) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    val shape = RoundedCornerShape(20.dp)
    val cardInteraction = remember { MutableInteractionSource() }

    Box(modifier = Modifier.width(NODE_CARD_WIDTH)) {
        CompositionLocalProvider(LocalLayoutDirection provides userLayoutDirection) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .emilPressable(cardInteraction)
                    .border(if (isFocused) 2.dp else 1.dp, borderColor, shape)
                    .clip(shape)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = onConfigure,
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val opLabel = if (constraint.negated && constraint.operator != LogicOperator.NOT) {
                            "NOT ${constraint.operator.name}"
                        } else {
                            constraint.operator.name
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = opLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = blockDef?.titleEn ?: constraint.blockTypeKey,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        CardHelpIconButton(onClick = onConfigure)
                        val deleteInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = onDelete,
                            interactionSource = deleteInteraction,
                            modifier = Modifier
                                .size(38.dp)
                                .emilPressable(deleteInteraction),
                        ) {
                            Icon(
                                imageVector = AppIcons.Trash,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text(
                            text = powerTierLabel(constraint.powerTier),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (paramSummary.isNotEmpty()) {
                            Text(
                                text = paramSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        PortDot(
            color = accent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 9.dp),
        )
        OutputPortSocket(
            nodeId = constraint.id,
            accent = accent,
            highlighted = isConnectingFromSelf,
            connectDesc = stringResource(R.string.connect_port),
            offsetY = 10.dp,
            onStartConnect = onStartConnect,
            onDragPortStart = onDragPortStart,
            onDragPortMove = onDragPortMove,
            onDragPortEnd = onDragPortEnd,
            onDragPortCancel = onDragPortCancel,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun DagNodeCanvasCard(
    node: DagNode,
    blockDef: BlockDefinition?,
    context: Context,
    isActive: Boolean,
    pulseAlpha: Float,
    durationMs: Long?,
    activeDifferential: StateDifferentialEntry?,
    isFocused: Boolean,
    connectingFromId: String?,
    isDraggingWireFromSelf: Boolean,
    isDropTargetHovered: Boolean,
    outgoingWireLabel: String?,
    primaryColor: Color,
    userLayoutDirection: LayoutDirection,
    onConfigure: () -> Unit,
    onStartConnect: () -> Unit,
    onAcceptConnect: (String) -> Unit,
    onCycleOutgoingLabel: () -> Unit,
    onDragPortStart: (Offset) -> Unit,
    onDragPortMove: (Offset) -> Unit,
    onDragPortEnd: () -> Unit,
    onDragPortCancel: () -> Unit,
    onToggleRestore: () -> Unit,
    onTestNode: () -> Unit,
    onDeleteNode: () -> Unit,
) {
    val accent = when (node.kind) {
        NodeKind.CONDITION -> WireFalseAmber
        NodeKind.FORK, NodeKind.JOIN -> WireForkCyan
        NodeKind.LOOP -> WireLoopViolet
        NodeKind.AI_STEP -> MaterialTheme.colorScheme.tertiary
        NodeKind.PLUGIN -> ScopeGlobalPurple
        else -> MaterialTheme.colorScheme.primary
    }
    val shape = RoundedCornerShape(22.dp)
    val borderColor = when {
        isDropTargetHovered -> WireTrueEmerald
        isActive -> WireTrueEmerald.copy(alpha = pulseAlpha)
        isFocused -> accent
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = HairlineAlpha)
    }
    val borderWidth = when {
        isDropTargetHovered -> 2.5.dp
        isActive -> 2.5.dp
        isFocused -> 2.dp
        else -> 1.dp
    }
    val paramSummary = formatCanvasParameters(context, node.parameters)
    val showRestore = blockDef?.supportsRestore == true || node.restoreOnDeactivate
    val isConnectingSource = connectingFromId == node.id || isDraggingWireFromSelf
    val canAcceptConnection = (connectingFromId != null && connectingFromId != node.id) || isDropTargetHovered
    val effectiveBorderColor = if (canAcceptConnection) WireTrueEmerald else borderColor
    val effectiveBorderWidth = if (canAcceptConnection) 2.5.dp else borderWidth
    val cardInteraction = remember { MutableInteractionSource() }

    val latestOnDragPortStart by rememberUpdatedState(onDragPortStart)
    val latestOnDragPortMove by rememberUpdatedState(onDragPortMove)
    val latestOnDragPortEnd by rememberUpdatedState(onDragPortEnd)
    val latestOnDragPortCancel by rememberUpdatedState(onDragPortCancel)

    Box(modifier = Modifier.width(NODE_CARD_WIDTH)) {
        CompositionLocalProvider(LocalLayoutDirection provides userLayoutDirection) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = if (isActive || isDropTargetHovered || canAcceptConnection) 4.dp else 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .emilPressable(cardInteraction)
                    .border(effectiveBorderWidth, effectiveBorderColor, shape)
                    .clip(shape)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {
                            val src = connectingFromId
                            if (src != null && src != node.id) {
                                onAcceptConnect(src)
                            } else {
                                onConfigure()
                            }
                        },
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (canAcceptConnection) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = WireTrueEmerald.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = "Tap card to join wire",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = WireTrueEmerald,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    // Header: Title + Duration timing badge + Help `?` button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isActive) WireTrueEmerald else accent),
                        )
                        Text(
                            text = blockDef?.titleEn ?: node.blockTypeKey,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (durationMs != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = WireTrueEmerald.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = "$durationMs ms",
                                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                                    color = WireTrueEmerald,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        CardHelpIconButton(onClick = onConfigure)
                    }

                    if (paramSummary.isNotEmpty()) {
                        Text(
                            text = paramSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }

                    if (showRestore) {
                        val restoreInteraction = remember { MutableInteractionSource() }
                        val restoreTint = if (node.restoreOnDeactivate) {
                            WireTrueEmerald
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (node.restoreOnDeactivate) {
                                WireTrueEmerald.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .emilPressable(restoreInteraction)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = restoreInteraction,
                                    indication = null,
                                    onClick = onToggleRestore,
                                ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Restore,
                                    contentDescription = null,
                                    tint = restoreTint,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = stringResource(R.string.restore_on_deactivate),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = restoreTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (activeDifferential != null) {
                            Text(
                                text = stringResource(
                                    R.string.restore_baseline_target,
                                    activeDifferential.baselineValue,
                                    activeDifferential.targetValue,
                                ),
                                style = MaterialTheme.typography.labelSmall.withTabularNums(),
                                color = WireTrueEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Bottom Action Row: Test | Link | Delete
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val testInteraction = remember { MutableInteractionSource() }
                        val testLabel = stringResource(R.string.test_step)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
                                .emilPressable(testInteraction)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics {
                                    role = Role.Button
                                    contentDescription = testLabel
                                }
                                .clickable(
                                    interactionSource = testInteraction,
                                    indication = null,
                                    onClick = onTestNode,
                                ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Play,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = testLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        val linkInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isConnectingSource) {
                                WireTrueEmerald.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
                                .emilPressable(linkInteraction)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Link wire"
                                }
                                .clickable(
                                    interactionSource = linkInteraction,
                                    indication = null,
                                    onClick = onStartConnect,
                                ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.LinkWire,
                                    contentDescription = null,
                                    tint = if (isConnectingSource) WireTrueEmerald else MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (isConnectingSource) "Cancel" else "Link",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isConnectingSource) WireTrueEmerald else MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        if (outgoingWireLabel != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            val roleColor = resolveWireColor(outgoingWireLabel, primaryColor)
                            val roleInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = roleColor.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .emilPressable(roleInteraction)
                                    .clickable(
                                        interactionSource = roleInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClick = onCycleOutgoingLabel,
                                    ),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Text(
                                        text = outgoingWireLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = roleColor,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        val deleteInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = onDeleteNode,
                            interactionSource = deleteInteraction,
                            modifier = Modifier
                                .size(40.dp)
                                .emilPressable(deleteInteraction),
                        ) {
                            Icon(
                                imageVector = AppIcons.Trash,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Top Input Socket (Top Center, 48dp touch target)
        val inputInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(48.dp)
                .emilPressable(inputInteraction, enabled = canAcceptConnection)
                .clickable(
                    enabled = connectingFromId != null && connectingFromId != node.id,
                    interactionSource = inputInteraction,
                    indication = null,
                    onClick = {
                        if (connectingFromId != null && connectingFromId != node.id) {
                            onAcceptConnect(connectingFromId)
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            PortDot(
                color = if (canAcceptConnection) WireTrueEmerald else accent,
                highlighted = canAcceptConnection,
                modifier = Modifier.offset(y = (-10).dp),
            )
        }

        // Bottom Output Socket (Bottom Center, 48dp touch target — claims touch immediately for drag-to-wire)
        OutputPortSocket(
            nodeId = node.id,
            accent = accent,
            highlighted = isConnectingSource,
            connectDesc = stringResource(R.string.connect_port),
            offsetY = 10.dp,
            onStartConnect = onStartConnect,
            onDragPortStart = latestOnDragPortStart,
            onDragPortMove = latestOnDragPortMove,
            onDragPortEnd = latestOnDragPortEnd,
            onDragPortCancel = latestOnDragPortCancel,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun OutputPortSocket(
    nodeId: String,
    accent: Color,
    highlighted: Boolean,
    connectDesc: String,
    offsetY: Dp,
    onStartConnect: () -> Unit,
    onDragPortStart: (Offset) -> Unit,
    onDragPortMove: (Offset) -> Unit,
    onDragPortEnd: () -> Unit,
    onDragPortCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnStartConnect by rememberUpdatedState(onStartConnect)
    val latestOnDragPortStart by rememberUpdatedState(onDragPortStart)
    val latestOnDragPortMove by rememberUpdatedState(onDragPortMove)
    val latestOnDragPortEnd by rememberUpdatedState(onDragPortEnd)
    val latestOnDragPortCancel by rememberUpdatedState(onDragPortCancel)

    Box(
        modifier = modifier
            .size(48.dp)
            .semantics {
                role = Role.Button
                contentDescription = connectDesc
            }
            .pointerInput(nodeId) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var started = false
                    val dragId = down.id
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == dragId }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                if (started) {
                                    latestOnDragPortEnd()
                                } else {
                                    latestOnStartConnect()
                                }
                                break
                            }
                            val delta = change.positionChange()
                            if (!started && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                started = true
                                latestOnDragPortStart(down.position)
                            }
                            if (started && delta != Offset.Zero) {
                                change.consume()
                                latestOnDragPortMove(delta)
                            }
                        }
                    } catch (t: Throwable) {
                        if (started) latestOnDragPortCancel()
                        throw t
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        PortDot(
            color = if (highlighted) WireTrueEmerald else accent,
            highlighted = highlighted,
            modifier = Modifier.offset(y = offsetY),
        )
    }
}

@Composable
private fun CardHelpIconButton(onClick: () -> Unit) {
    val helpInteraction = remember { MutableInteractionSource() }
    val helpDesc = stringResource(R.string.block_help_title)
    IconButton(
        onClick = onClick,
        interactionSource = helpInteraction,
        modifier = Modifier
            .size(34.dp)
            .emilPressable(helpInteraction)
            .semantics {
                role = Role.Button
                contentDescription = helpDesc
            },
    ) {
        Icon(
            imageVector = AppIcons.Help,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun PortDot(
    color: Color,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Box(
        modifier = modifier
            .size(if (highlighted) 14.dp else 10.dp)
            .clip(CircleShape)
            .background(if (highlighted) color else MaterialTheme.colorScheme.surface)
            .border(
                width = 2.dp,
                color = color,
                shape = CircleShape,
            ),
    )
}

private fun computeCubicWireGeometry(
    fromId: String,
    toId: String,
    fromPos: CanvasPosition,
    toPos: CanvasPosition,
    fromSize: IntSize?,
    toSize: IntSize?,
    isFromDagNode: Boolean,
    isToDagNode: Boolean,
    density: Float,
    defaultWidthPx: Float,
    defaultHeightPx: Float,
): CubicWireGeometry {
    val fromW = fromSize?.width?.toFloat() ?: defaultWidthPx
    val fromH = fromSize?.height?.toFloat() ?: defaultHeightPx
    val toW = toSize?.width?.toFloat() ?: defaultWidthPx

    val start = Offset(
        x = fromPos.x * density + fromW / 2f,
        y = fromPos.y * density + fromH - 14f * density,
    )
    val end = Offset(
        x = toPos.x * density + toW / 2f,
        y = toPos.y * density + 14f * density,
    )

    val (c1, c2) = if (fromId == toId) {
        val loopOffset = 84f * density
        Offset(start.x + loopOffset, start.y + loopOffset) to
            Offset(end.x + loopOffset, end.y - loopOffset)
    } else {
        val dy = max(abs(end.y - start.y) * 0.5f, 56f * density)
        Offset(start.x, start.y + dy) to Offset(end.x, end.y - dy)
    }

    // Cubic Bezier evaluated at t = 0.5: (P0 + 3*P1 + 3*P2 + P3) / 8
    val midpoint = Offset(
        x = (start.x + 3f * c1.x + 3f * c2.x + end.x) / 8f,
        y = (start.y + 3f * c1.y + 3f * c2.y + end.y) / 8f,
    )

    return CubicWireGeometry(
        start = start,
        control1 = c1,
        control2 = c2,
        end = end,
        midpoint = midpoint,
    )
}

private fun findDropTargetNodeId(
    pointWorldPx: Offset,
    sourceId: String,
    dagNodes: List<DagNode>,
    elementPositions: Map<String, CanvasPosition>,
    cardSizes: Map<String, IntSize>,
    density: Float,
    defaultWidthPx: Float,
    defaultHeightPx: Float,
): String? {
    val portSnapPadX = 24f * density
    val portSnapPadY = 36f * density
    for (node in dagNodes) {
        if (node.id == sourceId) continue
        val pos = elementPositions[node.id] ?: continue
        val size = cardSizes[node.id]
        val w = size?.width?.toFloat() ?: defaultWidthPx
        val h = size?.height?.toFloat() ?: defaultHeightPx
        val left = pos.x * density - portSnapPadX
        val top = pos.y * density - portSnapPadY
        val right = pos.x * density + w + portSnapPadX
        val bottom = pos.y * density + h + portSnapPadY
        if (pointWorldPx.x in left..right && pointWorldPx.y in top..bottom) {
            return node.id
        }
    }
    return null
}

private fun resolveWireColor(label: String, primaryColor: Color): Color = when (label.trim().lowercase()) {
    "next" -> WireNextSlate
    "true", "pass" -> WireTrueEmerald
    "false" -> WireFalseAmber
    "fork" -> WireForkCyan
    "loop" -> WireLoopViolet
    "error" -> WireErrorCoral
    "trigger" -> primaryColor
    else -> WireNextSlate
}

private fun findMatchingDifferential(
    ruleId: String,
    node: DagNode,
    activeDifferentials: List<StateDifferentialEntry>,
): StateDifferentialEntry? {
    val settingKey = node.parameters[AstParameterKeys.SETTING_KEY]
    if (settingKey.isNullOrBlank()) return null
    return activeDifferentials.lastOrNull { it.ruleId == ruleId && it.settingKey == settingKey }
}

private fun formatCanvasParameters(
    context: Context,
    parameters: Map<String, String>,
): String {
    if (parameters.isEmpty()) return ""
    val parts = ArrayList<String>(parameters.size)
    for ((key, value) in parameters) {
        if (value.isBlank()) continue
        val display = if (key == AstParameterKeys.PACKAGE_NAME) {
            val label = BlockRegistry.resolveAppLabel(context, value)
            if (label != value) {
                "$label (${BidiTextIsolator.isolateLtr(value)})"
            } else {
                BidiTextIsolator.isolateLtr(value)
            }
        } else {
            BidiTextIsolator.isolateTechnicalTokens(value)
        }
        parts.add(display)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun powerTierLabel(tier: PowerTier): String = when (tier) {
    PowerTier.TIER_1_ZERO -> stringResource(R.string.power_tier_1)
    PowerTier.TIER_2_LOW -> stringResource(R.string.power_tier_2)
    PowerTier.TIER_3_HIGH -> stringResource(R.string.power_tier_3)
}
