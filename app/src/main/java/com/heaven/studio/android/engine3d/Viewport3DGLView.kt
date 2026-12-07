package com.heaven.studio.android.engine3d

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.heaven.studio.android.domain.model.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class Viewport3DRenderState(
    val scene: Workspace3DDocument,
    val selectedObjectIds: Set<String>,
    val activeMode: Mode3D,
    val editSelectionMode: EditSelectionMode,
    val selectedEditIndex: Int,
    val maxSegmentsCap: Int,
    val resolutionScale: Float,
    val fpsCap: Int = 60,
    val isInteracting: Boolean = false,
    val adaptiveConfig: AdaptiveScalabilityConfig = AdaptiveScalabilityConfig.fromDevice(null, ViewportQuality.BALANCED, null),
    val manualOriginRebaseNonce: Long = 0L,
    val renderTick: Long = 0L,
    val objectMoveMode: Boolean = false,
    val transformTool: TransformTool3D = TransformTool3D.SELECT,
    val boxSelectMode: Boolean = false,
    val selectedVertices: Set<Int> = emptySet(),
    val selectedEdges: Set<Long> = emptySet(),
    val selectedFaces: Set<Int> = emptySet(),
    val activeSculptBrush: SculptBrushType = SculptBrushType.DRAW,
    val sculptBrushRadius: Float = 0.65f,
    val isolatedObjectIds: Set<String> = emptySet(),
    val selectedCurvePointIndex: Int = -1
)

@Composable
fun Viewport3DView(
    renderState: Viewport3DRenderState,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>? = null,
    onOrbitDelta: (dx: Float, dy: Float) -> Unit,
    onPanDelta: (dx: Float, dy: Float) -> Unit,
    onZoomFactor: (zoom: Float) -> Unit,
    onTapViewport: (nx: Float, ny: Float, viewW: Float, viewH: Float) -> Unit,
    onDoubleTapViewport: () -> Unit,
    onInteractionStateChanged: (Boolean) -> Unit = {},
    onTelemetryUpdate: (WorldRenderTelemetry) -> Unit = {},
    onViewportDragAction: (dx: Float, dy: Float, pointerX: Float, pointerY: Float, viewW: Float, viewH: Float, phase: Int) -> Unit = { _, _, _, _, _, _, _ -> },
    onBoxSelectComplete: (minX: Float, minY: Float, maxX: Float, maxY: Float, viewW: Float, viewH: Float) -> Unit = { _, _, _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    var boxDragStart by remember { mutableStateOf<Offset?>(null) }
    var boxDragEnd by remember { mutableStateOf<Offset?>(null) }
    var sculptCursorPos by remember { mutableStateOf<Offset?>(null) }

    val latestState by rememberUpdatedState(renderState)
    val latestOnOrbit by rememberUpdatedState(onOrbitDelta)
    val latestOnPan by rememberUpdatedState(onPanDelta)
    val latestOnZoom by rememberUpdatedState(onZoomFactor)
    val latestOnTap by rememberUpdatedState(onTapViewport)
    val latestOnDoubleTap by rememberUpdatedState(onDoubleTapViewport)
    val latestOnInteraction by rememberUpdatedState(onInteractionStateChanged)
    val latestOnTelemetry by rememberUpdatedState(onTelemetryUpdate)
    val latestOnDragAction by rememberUpdatedState(onViewportDragAction)
    val latestOnBoxSelect by rememberUpdatedState(onBoxSelectComplete)

    val lifecycleOwner = LocalLifecycleOwner.current

    Box(
        modifier = modifier
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        latestOnTap(pos.x, pos.y, viewportSize.width.toFloat(), viewportSize.height.toFloat())
                    },
                    onDoubleTap = {
                        latestOnDoubleTap()
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    var signaledActive = false
                    var dragMode = 0 // 0=orbit, 1=boxSelect, 2=directDragAction (MoveMode / Sculpt / EditTransform)
                    val curSt = latestState
                    val hasSelection = curSt.selectedObjectIds.isNotEmpty()
                    val hasEditSelection = curSt.selectedVertices.isNotEmpty() || curSt.selectedEdges.isNotEmpty() || curSt.selectedFaces.isNotEmpty()
                    if (curSt.activeMode == Mode3D.EDIT && curSt.boxSelectMode) {
                        dragMode = 1
                        boxDragStart = firstDown.position
                        boxDragEnd = firstDown.position
                    } else if (
                        (curSt.activeMode == Mode3D.SCULPT && hasSelection) ||
                        (curSt.activeMode == Mode3D.OBJECT && (curSt.objectMoveMode || curSt.transformTool != TransformTool3D.SELECT) && hasSelection) ||
                        (curSt.activeMode == Mode3D.EDIT && curSt.transformTool != TransformTool3D.SELECT && hasEditSelection)
                    ) {
                        dragMode = 2
                    }

                    var startedAction = false
                    var lastPos = firstDown.position
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2) {
                                // Two-finger zoom/pan always controls camera safely without mutating geometry
                                boxDragStart = null
                                boxDragEnd = null
                                sculptCursorPos = null
                                if (!signaledActive) {
                                    signaledActive = true
                                    latestOnInteraction(true)
                                }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroidSize = event.calculateCentroidSize(useCurrent = true)
                                if (centroidSize > 0f && abs(zoomChange - 1f) > 0.002f) {
                                    latestOnZoom(zoomChange)
                                }
                                if (panChange != Offset.Zero) {
                                    latestOnPan(panChange.x, panChange.y)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers == 1) {
                                val panChange = event.calculatePan()
                                val pointerPos = event.changes.firstOrNull { it.pressed }?.position ?: lastPos
                                lastPos = pointerPos
                                if (panChange != Offset.Zero) {
                                    if (!signaledActive) {
                                        signaledActive = true
                                        latestOnInteraction(true)
                                    }
                                    when (dragMode) {
                                        1 -> {
                                            boxDragEnd = pointerPos
                                        }
                                        2 -> {
                                            val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                                            val h = viewportSize.height.toFloat().coerceAtLeast(1f)
                                            if (latestState.activeMode == Mode3D.SCULPT) {
                                                sculptCursorPos = pointerPos
                                            }
                                            if (!startedAction) {
                                                startedAction = true
                                                latestOnDragAction(0f, 0f, firstDown.position.x, firstDown.position.y, w, h, 0)
                                            }
                                            latestOnDragAction(panChange.x, panChange.y, pointerPos.x, pointerPos.y, w, h, 1)
                                        }
                                        else -> {
                                            latestOnOrbit(panChange.x, panChange.y)
                                        }
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (dragMode == 1 && boxDragStart != null && boxDragEnd != null) {
                            val s = boxDragStart!!
                            val e = boxDragEnd!!
                            if (abs(e.x - s.x) > 8f || abs(e.y - s.y) > 8f) {
                                latestOnBoxSelect(
                                    min(s.x, e.x), min(s.y, e.y),
                                    max(s.x, e.x), max(s.y, e.y),
                                    viewportSize.width.toFloat().coerceAtLeast(1f),
                                    viewportSize.height.toFloat().coerceAtLeast(1f)
                                )
                            }
                        }
                        if (dragMode == 2 && startedAction) {
                            latestOnDragAction(
                                0f, 0f, lastPos.x, lastPos.y,
                                viewportSize.width.toFloat().coerceAtLeast(1f),
                                viewportSize.height.toFloat().coerceAtLeast(1f),
                                2
                            )
                        }
                        boxDragStart = null
                        boxDragEnd = null
                        sculptCursorPos = null
                        if (signaledActive) {
                            latestOnInteraction(false)
                        }
                    }
                }
            }
    ) {
        if (isRobolectric) {
            Fallback3DViewportCanvas(
                renderState = latestState,
                liveCameraFlow = liveCameraFlow,
                onTelemetryUpdate = latestOnTelemetry,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val hostRef = remember { mutableStateOf<NativeViewportHost?>(null) }

            LaunchedEffect(liveCameraFlow, hostRef.value) {
                val flow = liveCameraFlow ?: return@LaunchedEffect
                val host = hostRef.value ?: return@LaunchedEffect
                flow.collect { cam ->
                    host.updateCamera(cam)
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> hostRef.value?.onPause()
                        Lifecycle.Event.ON_RESUME -> hostRef.value?.onResume()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    hostRef.value?.dispose()
                    hostRef.value = null
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx: Context ->
                    val host = NativeViewportHost(
                        context = ctx,
                        initialState = latestState,
                        onTelemetry = { telemetry -> latestOnTelemetry(telemetry) }
                    )
                    liveCameraFlow?.value?.let { host.updateCamera(it) }
                    hostRef.value = host
                    host.textureView
                },
                update = {
                    hostRef.value?.updateStateIfChanged(renderState)
                }
            )
        }

        // Compose HUD Overlay for Edit Selections, Box-Select Marquee, Curves, Sculpt Brush Ring & Move Mode border
        ViewportEditAndOverlayCanvas(
            renderState = renderState,
            liveCameraFlow = liveCameraFlow,
            boxDragStart = boxDragStart,
            boxDragEnd = boxDragEnd,
            sculptCursorPos = sculptCursorPos,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ViewportEditAndOverlayCanvas(
    renderState: Viewport3DRenderState,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>?,
    boxDragStart: Offset?,
    boxDragEnd: Offset?,
    sculptCursorPos: Offset?,
    modifier: Modifier = Modifier
) {
    val liveCam = liveCameraFlow?.collectAsState()?.value ?: renderState.scene.camera
    val showEditOverlay = renderState.activeMode == Mode3D.EDIT &&
        (renderState.selectedVertices.isNotEmpty() || renderState.selectedEdges.isNotEmpty() || renderState.selectedFaces.isNotEmpty() ||
            renderState.scene.objects.any { it.id in renderState.selectedObjectIds && it.kind == ObjectKind3D.CURVE })
    val needsOverlay = showEditOverlay || boxDragStart != null || sculptCursorPos != null || renderState.objectMoveMode

    if (!needsOverlay) return

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val aspect = (w / h.coerceAtLeast(1f)).coerceAtLeast(0.1f)

        if (renderState.objectMoveMode && renderState.activeMode == Mode3D.OBJECT) {
            drawRect(
                color = Color(0xFFF59E0B).copy(alpha = 0.55f),
                style = Stroke(width = 4f)
            )
        }

        if (boxDragStart != null && boxDragEnd != null) {
            val lx = min(boxDragStart.x, boxDragEnd.x)
            val ly = min(boxDragStart.y, boxDragEnd.y)
            val bw = abs(boxDragEnd.x - boxDragStart.x)
            val bh = abs(boxDragEnd.y - boxDragStart.y)
            drawRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.18f),
                topLeft = Offset(lx, ly),
                size = Size(bw, bh)
            )
            drawRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.9f),
                topLeft = Offset(lx, ly),
                size = Size(bw, bh),
                style = Stroke(width = 2.2f)
            )
        }

        if (sculptCursorPos != null) {
            val pxR = (renderState.sculptBrushRadius * 64f).coerceIn(24f, 180f)
            drawCircle(
                color = Color(0xFFF97316).copy(alpha = 0.85f),
                radius = pxR,
                center = sculptCursorPos,
                style = Stroke(width = 2.4f)
            )
        }

        if (showEditOverlay) {
            val activeObj = renderState.scene.objects.firstOrNull { it.id in renderState.selectedObjectIds }
            if (activeObj != null) {
                val (nearP, farP) = Math3D.computeDynamicNearFar(liveCam.distance, 50_000.0)
                val eye = Math3D.cameraEyeD(liveCam.targetX, liveCam.targetY, liveCam.targetZ, liveCam.yawDeg, liveCam.pitchDeg, liveCam.distance)
                val viewM = Math3D.lookAt(
                    Vec3(eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat()),
                    Vec3(liveCam.targetX.toFloat(), liveCam.targetY.toFloat(), liveCam.targetZ.toFloat()),
                    Vec3(0f, 1f, 0f)
                )
                val projM = if (liveCam.projection == ProjectionMode.PERSPECTIVE) {
                    Math3D.perspective(liveCam.fovDeg, aspect, nearP, farP)
                } else {
                    val hs = liveCam.orthoScale.toFloat()
                    Math3D.ortho(hs * aspect, hs, nearP, farP)
                }
                val worldMap = HierarchyTransformResolver.resolveAll(renderState.scene.objects)
                val wt = worldMap[activeObj.id]
                val modelM = FloatArray(16)
                if (wt != null) {
                    wt.writeRelativeMatrix(modelM, Vec3d(0.0, 0.0, 0.0))
                } else {
                    Math3D.trsMatrixInto(
                        modelM,
                        activeObj.transform.locX.toFloat(), activeObj.transform.locY.toFloat(), activeObj.transform.locZ.toFloat(),
                        activeObj.transform.rotX, activeObj.transform.rotY, activeObj.transform.rotZ,
                        activeObj.transform.scaleX.toFloat(), activeObj.transform.scaleY.toFloat(), activeObj.transform.scaleZ.toFloat()
                    )
                }
                val mvp = Math3D.multiply(Math3D.multiply(projM, viewM), modelM)

                val editable = EditableMesh.fromSceneObject(activeObj)
                for (ek in renderState.selectedEdges) {
                    val a = EditableMesh.edgeA(ek); val b = EditableMesh.edgeB(ek)
                    if (a in editable.vertices.indices && b in editable.vertices.indices) {
                        val pa = Math3D.projectPoint(editable.vertices[a], mvp, w, h)
                        val pb = Math3D.projectPoint(editable.vertices[b], mvp, w, h)
                        if (pa != null && pb != null) {
                            drawLine(Color(0xFFF59E0B), Offset(pa.first, pa.second), Offset(pb.first, pb.second), 4.0f)
                        }
                    }
                }
                for (fi in renderState.selectedFaces) {
                    if (fi in editable.faces.indices) {
                        val pc = Math3D.projectPoint(editable.faceCentroid(fi), mvp, w, h)
                        if (pc != null) {
                            drawCircle(Color(0xFFFBBF24), radius = 6.5f, center = Offset(pc.first, pc.second))
                        }
                    }
                }
                for (vi in renderState.selectedVertices) {
                    if (vi in editable.vertices.indices) {
                        val pv = Math3D.projectPoint(editable.vertices[vi], mvp, w, h)
                        if (pv != null) {
                            drawCircle(Color(0xFFFF6D00), radius = 6.5f, center = Offset(pv.first, pv.second))
                            drawCircle(Color.White, radius = 3.0f, center = Offset(pv.first, pv.second))
                        }
                    }
                }
                val cData = activeObj.curveData
                if (activeObj.kind == ObjectKind3D.CURVE && cData != null) {
                    cData.points.forEachIndexed { idx, cp ->
                        val pScreen = Math3D.projectPoint(Vec3(cp.x, cp.y, cp.z), mvp, w, h)
                        if (pScreen != null) {
                            val isActivePt = idx == renderState.selectedCurvePointIndex
                            drawCircle(
                                color = if (isActivePt) Color(0xFFEC4899) else Color(0xFF38BDF8),
                                radius = if (isActivePt) 9f else 6.5f,
                                center = Offset(pScreen.first, pScreen.second)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun computeDynamicGridStep(cameraDistance: Double): Double {
    val raw = (cameraDistance / 8.0).coerceAtLeast(1.0)
    val pow10 = 10.0.pow(floor(log10(raw)))
    return when {
        raw / pow10 >= 5.0 -> pow10 * 5.0
        raw / pow10 >= 2.0 -> pow10 * 2.0
        else -> pow10
    }
}

@Composable
private fun Fallback3DViewportCanvas(
    renderState: Viewport3DRenderState,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>? = null,
    onTelemetryUpdate: (WorldRenderTelemetry) -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = remember { LargeWorldEngine() }
    val liveCam = liveCameraFlow?.collectAsState()?.value ?: renderState.scene.camera
    val baseScene = remember(renderState.scene, liveCam, renderState.isolatedObjectIds) {
        val camPatched = if (renderState.scene.camera == liveCam) renderState.scene else renderState.scene.copy(camera = liveCam)
        if (renderState.isolatedObjectIds.isNotEmpty()) {
            camPatched.copy(objects = camPatched.objects.filter { it.id in renderState.isolatedObjectIds })
        } else camPatched
    }
    var lastNonce by remember { mutableStateOf(0L) }
    LaunchedEffect(renderState.manualOriginRebaseNonce) {
        if (renderState.manualOriginRebaseNonce != lastNonce) {
            lastNonce = renderState.manualOriginRebaseNonce
            engine.manualRebase(Vec3d(liveCam.targetX, liveCam.targetY, liveCam.targetZ))
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bg = Color(baseScene.environment.backgroundArgb)
        drawRect(color = bg)

        val aspect = (w / h.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val plan = engine.planFrame(
            scene = baseScene,
            selectedIds = renderState.selectedObjectIds,
            aspect = aspect,
            adaptive = renderState.adaptiveConfig
        )
        onTelemetryUpdate(plan.telemetry)

        val vp = plan.vpMatrix
        val origin = plan.originState.origin
        val cam = baseScene.camera

        if (renderState.scene.showGrid) {
            val step = computeDynamicGridStep(cam.distance)
            val snapX = floor(cam.targetX / step) * step - origin.x
            val snapZ = floor(cam.targetZ / step) * step - origin.z
            val yPlane = (-origin.y).toFloat()
            val halfSpan = (step * 8.0).toFloat()
            for (i in -8..8) {
                val off = (i * step).toFloat()
                val gx = snapX.toFloat() + off
                val gz = snapZ.toFloat() + off
                val isMajor = i % 5 == 0
                val fade = (1f - abs(i) / 9f).coerceIn(0.15f, 1f)
                val gridColor = if (isMajor) Color(0xFF525252).copy(alpha = 0.7f * fade) else Color(0xFF424242).copy(alpha = 0.4f * fade)
                val p1 = Math3D.projectPoint(Vec3(gx, yPlane, snapZ.toFloat() - halfSpan), vp, w, h)
                val p2 = Math3D.projectPoint(Vec3(gx, yPlane, snapZ.toFloat() + halfSpan), vp, w, h)
                if (p1 != null && p2 != null) {
                    drawLine(gridColor, Offset(p1.first, p1.second), Offset(p2.first, p2.second), if (isMajor) 1.4f else 1f)
                }
                val p3 = Math3D.projectPoint(Vec3(snapX.toFloat() - halfSpan, yPlane, gz), vp, w, h)
                val p4 = Math3D.projectPoint(Vec3(snapX.toFloat() + halfSpan, yPlane, gz), vp, w, h)
                if (p3 != null && p4 != null) {
                    drawLine(gridColor, Offset(p3.first, p3.second), Offset(p4.first, p4.second), if (isMajor) 1.4f else 1f)
                }
            }
        }

        if (renderState.scene.showAxes) {
            val axOrigin = (Vec3d(cam.targetX, 0.0, cam.targetZ) - origin).toVec3()
            val len = (cam.distance * 0.45).coerceIn(3.5, 2000.0).toFloat()
            val px1 = Math3D.projectPoint(axOrigin - Vec3(len, 0f, 0f), vp, w, h)
            val px2 = Math3D.projectPoint(axOrigin + Vec3(len, 0f, 0f), vp, w, h)
            val pz1 = Math3D.projectPoint(axOrigin - Vec3(0f, 0f, len), vp, w, h)
            val pz2 = Math3D.projectPoint(axOrigin + Vec3(0f, 0f, len), vp, w, h)
            if (px1 != null && px2 != null) drawLine(Color(0xFFEF4444).copy(alpha = 0.7f), Offset(px1.first, px1.second), Offset(px2.first, px2.second), 2f)
            if (pz1 != null && pz2 != null) drawLine(Color(0xFF3B82F6).copy(alpha = 0.7f), Offset(pz1.first, pz1.second), Offset(pz2.first, pz2.second), 2f)
        }

        val mvpScratch = FloatArray(16)
        val lookup: (String) -> SceneObject3D? = { tid -> renderState.scene.objects.firstOrNull { it.id == tid } }
        for (batch in plan.batches) {
            val mesh = PrimitiveMeshGenerator.generateForObject(batch.prototypeObj, renderState.maxSegmentsCap, batch.lodTier, sceneLookup = lookup)
            for (inst in batch.instances) {
                Math3D.multiplyInto(mvpScratch, vp, inst.modelMatrix)
                val strokeColor = if (inst.isSelected) Color.White else Color(0xFFB4B4B4)
                val strokeWidth = if (inst.isSelected) 2.5f else 1.2f
                var i = 0
                while (i + 1 < mesh.wireIndices.size) {
                    val ia = mesh.wireIndices[i].toInt() * 3
                    val ib = mesh.wireIndices[i + 1].toInt() * 3
                    if (ia + 2 < mesh.vertices.size && ib + 2 < mesh.vertices.size) {
                        val pa = Math3D.projectPoint(Vec3(mesh.vertices[ia], mesh.vertices[ia + 1], mesh.vertices[ia + 2]), mvpScratch, w, h)
                        val pb = Math3D.projectPoint(Vec3(mesh.vertices[ib], mesh.vertices[ib + 1], mesh.vertices[ib + 2]), mvpScratch, w, h)
                        if (pa != null && pb != null) {
                            drawLine(strokeColor, Offset(pa.first, pa.second), Offset(pb.first, pb.second), strokeWidth)
                        }
                    }
                    i += 2
                }
            }
        }
    }
}
