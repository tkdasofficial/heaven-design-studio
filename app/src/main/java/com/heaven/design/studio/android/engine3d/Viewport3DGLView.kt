package com.heaven.design.studio.android.engine3d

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.heaven.design.studio.android.domain.model.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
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
    val renderTick: Long = 0L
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
    modifier: Modifier = Modifier
) {
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    val latestState by rememberUpdatedState(renderState)
    val latestOnOrbit by rememberUpdatedState(onOrbitDelta)
    val latestOnPan by rememberUpdatedState(onPanDelta)
    val latestOnZoom by rememberUpdatedState(onZoomFactor)
    val latestOnTap by rememberUpdatedState(onTapViewport)
    val latestOnDoubleTap by rememberUpdatedState(onDoubleTapViewport)
    val latestOnInteraction by rememberUpdatedState(onInteractionStateChanged)
    val latestOnTelemetry by rememberUpdatedState(onTelemetryUpdate)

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
                    awaitFirstDown(requireUnconsumed = false)
                    var signaledActive = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2) {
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
                                if (panChange != Offset.Zero) {
                                    if (!signaledActive) {
                                        signaledActive = true
                                        latestOnInteraction(true)
                                    }
                                    latestOnOrbit(panChange.x, panChange.y)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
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
            val hostRef = remember { mutableStateOf<FilamentViewportHost?>(null) }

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
                    val host = FilamentViewportHost(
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
    val effectiveScene = remember(renderState.scene, liveCam) {
        if (renderState.scene.camera == liveCam) renderState.scene else renderState.scene.copy(camera = liveCam)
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
        val bg = Color(effectiveScene.environment.backgroundArgb)
        drawRect(color = bg)

        val aspect = (w / h.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val plan = engine.planFrame(
            scene = effectiveScene,
            selectedIds = renderState.selectedObjectIds,
            aspect = aspect,
            adaptive = renderState.adaptiveConfig
        )
        onTelemetryUpdate(plan.telemetry)

        val vp = plan.vpMatrix
        val origin = plan.originState.origin
        val cam = effectiveScene.camera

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
        for (batch in plan.batches) {
            val mesh = PrimitiveMeshGenerator.generateForObject(batch.prototypeObj, renderState.maxSegmentsCap, batch.lodTier)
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
