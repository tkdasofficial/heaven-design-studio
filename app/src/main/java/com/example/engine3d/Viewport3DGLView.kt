package com.example.engine3d

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.example.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

data class Viewport3DRenderState(
    val scene: Workspace3DDocument,
    val selectedObjectIds: Set<String>,
    val activeMode: Mode3D,
    val editSelectionMode: EditSelectionMode,
    val selectedEditIndex: Int,
    val maxSegmentsCap: Int,
    val resolutionScale: Float,
    val adaptiveConfig: AdaptiveScalabilityConfig = AdaptiveScalabilityConfig.fromDevice(null, ViewportQuality.BALANCED, null),
    val manualOriginRebaseNonce: Long = 0L,
    val renderTick: Long = 0L
)

@Composable
fun Viewport3DView(
    renderState: Viewport3DRenderState,
    onOrbitDelta: (dx: Float, dy: Float) -> Unit,
    onPanDelta: (dx: Float, dy: Float) -> Unit,
    onZoomFactor: (zoom: Float) -> Unit,
    onTapViewport: (nx: Float, ny: Float, viewW: Float, viewH: Float) -> Unit,
    onDoubleTapViewport: () -> Unit,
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
    val latestOnTelemetry by rememberUpdatedState(onTelemetryUpdate)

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
                detectTransformGestures { _, pan, zoom, _ ->
                    if (abs(zoom - 1f) > 0.004f) {
                        latestOnZoom(zoom)
                    }
                    if (pan != Offset.Zero) {
                        if (abs(zoom - 1f) > 0.001f) {
                            latestOnPan(pan.x, pan.y)
                        } else {
                            latestOnOrbit(pan.x, pan.y)
                        }
                    }
                }
            }
    ) {
        if (isRobolectric) {
            Fallback3DViewportCanvas(
                renderState = latestState,
                onTelemetryUpdate = latestOnTelemetry,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val rendererRef = remember { mutableStateOf<HeavenGLRenderer?>(null) }
            val glViewRef = remember { mutableStateOf<GLSurfaceView?>(null) }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx: Context ->
                    val glView = GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(2)
                        preserveEGLContextOnPause = true
                        val renderer = HeavenGLRenderer(latestState) { telemetry ->
                            post { latestOnTelemetry(telemetry) }
                        }
                        rendererRef.value = renderer
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    }
                    glViewRef.value = glView
                    glView
                },
                update = { glView ->
                    rendererRef.value?.updateState(renderState)
                    glView.requestRender()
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
    onTelemetryUpdate: (WorldRenderTelemetry) -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = remember { LargeWorldEngine() }
    var lastNonce by remember { mutableStateOf(0L) }
    LaunchedEffect(renderState.manualOriginRebaseNonce) {
        if (renderState.manualOriginRebaseNonce != lastNonce) {
            lastNonce = renderState.manualOriginRebaseNonce
            val c = renderState.scene.camera
            engine.manualRebase(Vec3d(c.targetX, c.targetY, c.targetZ))
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bg = Color(renderState.scene.environment.backgroundArgb)
        drawRect(color = bg)

        val aspect = (w / h.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val plan = engine.planFrame(
            scene = renderState.scene,
            selectedIds = renderState.selectedObjectIds,
            aspect = aspect,
            adaptive = renderState.adaptiveConfig
        )
        onTelemetryUpdate(plan.telemetry)

        val vp = plan.vpMatrix
        val origin = plan.originState.origin
        val cam = renderState.scene.camera

        // Origin-relative multi-scale ground grid
        if (renderState.scene.showGrid) {
            val step = computeDynamicGridStep(cam.distance)
            val snapX = floor(cam.targetX / step) * step - origin.x
            val snapZ = floor(cam.targetZ / step) * step - origin.z
            val yPlane = (-origin.y).toFloat()
            val halfSpan = (step * 6.0).toFloat()
            for (i in -6..6) {
                val off = (i * step).toFloat()
                val gx = snapX.toFloat() + off
                val gz = snapZ.toFloat() + off
                val p1 = Math3D.projectPoint(Vec3(gx, yPlane, snapZ.toFloat() - halfSpan), vp, w, h)
                val p2 = Math3D.projectPoint(Vec3(gx, yPlane, snapZ.toFloat() + halfSpan), vp, w, h)
                if (p1 != null && p2 != null) {
                    drawLine(Color(0xFF222222), Offset(p1.first, p1.second), Offset(p2.first, p2.second), 1f)
                }
                val p3 = Math3D.projectPoint(Vec3(snapX.toFloat() - halfSpan, yPlane, gz), vp, w, h)
                val p4 = Math3D.projectPoint(Vec3(snapX.toFloat() + halfSpan, yPlane, gz), vp, w, h)
                if (p3 != null && p4 != null) {
                    drawLine(Color(0xFF222222), Offset(p3.first, p3.second), Offset(p4.first, p4.second), 1f)
                }
            }
        }

        if (renderState.scene.showAxes) {
            val axOrigin = (Vec3d(cam.targetX, 0.0, cam.targetZ) - origin).toVec3()
            val len = (cam.distance * 0.35).coerceIn(3.0, 2000.0).toFloat()
            val o = Math3D.projectPoint(axOrigin, vp, w, h)
            val px = Math3D.projectPoint(axOrigin + Vec3(len, 0f, 0f), vp, w, h)
            val py = Math3D.projectPoint(axOrigin + Vec3(0f, len, 0f), vp, w, h)
            val pz = Math3D.projectPoint(axOrigin + Vec3(0f, 0f, len), vp, w, h)
            if (o != null && px != null) drawLine(Color(0xFFEF4444), Offset(o.first, o.second), Offset(px.first, px.second), 2.5f)
            if (o != null && py != null) drawLine(Color(0xFF22C55E), Offset(o.first, o.second), Offset(py.first, py.second), 2.5f)
            if (o != null && pz != null) drawLine(Color(0xFF3B82F6), Offset(o.first, o.second), Offset(pz.first, pz.second), 2.5f)
        }

        for (batch in plan.batches) {
            val mesh = PrimitiveMeshGenerator.generateForObject(batch.prototypeObj, renderState.maxSegmentsCap, batch.lodTier)
            for (inst in batch.instances) {
                val mvp = Math3D.multiply(vp, inst.modelMatrix)
                val strokeColor = if (inst.isSelected) Color.White else Color(0xFF8C8C8C)
                val strokeWidth = if (inst.isSelected) 3.0f else 1.2f
                var i = 0
                while (i + 1 < mesh.wireIndices.size) {
                    val ia = mesh.wireIndices[i].toInt() * 3
                    val ib = mesh.wireIndices[i + 1].toInt() * 3
                    if (ia + 2 < mesh.vertices.size && ib + 2 < mesh.vertices.size) {
                        val pa = Math3D.projectPoint(Vec3(mesh.vertices[ia], mesh.vertices[ia + 1], mesh.vertices[ia + 2]), mvp, w, h)
                        val pb = Math3D.projectPoint(Vec3(mesh.vertices[ib], mesh.vertices[ib + 1], mesh.vertices[ib + 2]), mvp, w, h)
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

private class HeavenGLRenderer(
    initialState: Viewport3DRenderState,
    private val onTelemetry: (WorldRenderTelemetry) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    private var state: Viewport3DRenderState = initialState
    private var viewportW = 1
    private var viewportH = 1

    private val worldEngine = LargeWorldEngine()
    private var lastRebaseNonce = 0L

    private var program = 0
    private var posHandle = 0
    private var normHandle = 0
    private var mvpHandle = 0
    private var modelHandle = 0
    private var colorHandle = 0
    private var lightDirHandle = 0
    private var useLightingHandle = 0

    // Reusable dynamic multi-scale grid & axis scratch buffers (zero GC churn per frame)
    private val gridVertCapacity = 28 * 4 * 2 * 3 // up to +/-12 lines along X and Z
    private val gridScratch = FloatArray(gridVertCapacity)
    private lateinit var gridBuffer: FloatBuffer
    private val axisScratch = FloatArray(18)
    private lateinit var axisBuffer: FloatBuffer

    private data class GlMeshCacheEntry(
        val signature: String,
        val vbo: FloatBuffer,
        val nbo: FloatBuffer,
        val triIbo: ShortBuffer,
        val wireIbo: ShortBuffer,
        val normalsLineBuf: FloatBuffer,
        val triCount: Int,
        val wireCount: Int,
        val normalVertCount: Int
    )
    private val meshCache = LinkedHashMap<String, GlMeshCacheEntry>(64, 0.75f, true)

    fun updateState(next: Viewport3DRenderState) {
        state = next
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vs = """
            uniform mat4 uMVP;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vWorldNormal;
            void main() {
                vWorldNormal = mat3(uModel) * aNormal;
                gl_Position = uMVP * vec4(aPos, 1.0);
                gl_PointSize = 10.0;
            }
        """.trimIndent()

        val fs = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLightDir;
            uniform float uUseLighting;
            varying vec3 vWorldNormal;
            void main() {
                if (uUseLighting < 0.5) {
                    gl_FragColor = uColor;
                } else {
                    vec3 n = normalize(vWorldNormal);
                    float diff = max(dot(n, normalize(uLightDir)), 0.0);
                    float rim = max(dot(n, normalize(vec3(-0.4, 0.3, -0.7))), 0.0) * 0.25;
                    float lit = 0.26 + diff * 0.66 + rim;
                    gl_FragColor = vec4(uColor.rgb * lit, uColor.a);
                }
            }
        """.trimIndent()

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vShader)
            GLES20.glAttachShader(it, fShader)
            GLES20.glLinkProgram(it)
        }
        posHandle = GLES20.glGetAttribLocation(program, "aPos")
        normHandle = GLES20.glGetAttribLocation(program, "aNormal")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        modelHandle = GLES20.glGetUniformLocation(program, "uModel")
        colorHandle = GLES20.glGetUniformLocation(program, "uColor")
        lightDirHandle = GLES20.glGetUniformLocation(program, "uLightDir")
        useLightingHandle = GLES20.glGetUniformLocation(program, "uUseLighting")

        gridBuffer = ByteBuffer.allocateDirect(gridVertCapacity * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        axisBuffer = ByteBuffer.allocateDirect(axisScratch.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val current = state
        if (current.manualOriginRebaseNonce != lastRebaseNonce) {
            lastRebaseNonce = current.manualOriginRebaseNonce
            val c = current.scene.camera
            worldEngine.manualRebase(Vec3d(c.targetX, c.targetY, c.targetZ))
        }

        val envBg = current.scene.environment.backgroundArgb
        val bgR = ((envBg ushr 16) and 0xFF) / 255f
        val bgG = ((envBg ushr 8) and 0xFF) / 255f
        val bgB = (envBg and 0xFF) / 255f
        GLES20.glClearColor(bgR, bgG, bgB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        GLES20.glUseProgram(program)

        val aspect = viewportW.toFloat() / viewportH.toFloat()
        val plan = worldEngine.planFrame(
            scene = current.scene,
            selectedIds = current.selectedObjectIds,
            aspect = aspect,
            adaptive = current.adaptiveConfig
        )
        onTelemetry(plan.telemetry)

        val origin = plan.originState.origin
        val cam = current.scene.camera
        val vp = plan.vpMatrix
        val identity = Math3D.identity()

        // Primary light direction in origin-relative space
        val firstLight = current.scene.objects.firstOrNull { it.kind == ObjectKind3D.LIGHT && it.isVisible }
        val lx = ((firstLight?.transform?.locX ?: (cam.targetX + 35.0)) - origin.x).toFloat()
        val ly = ((firstLight?.transform?.locY ?: (cam.targetY + 60.0)) - origin.y).toFloat()
        val lz = ((firstLight?.transform?.locZ ?: (cam.targetZ + 40.0)) - origin.z).toFloat()
        GLES20.glUniform3f(lightDirHandle, lx, ly, lz)

        // Draw Floating-Origin-Snapped Multi-Scale Ground Grid
        if (current.scene.showGrid) {
            val step = computeDynamicGridStep(cam.distance)
            val snapX = (floor(cam.targetX / step) * step - origin.x).toFloat()
            val snapZ = (floor(cam.targetZ / step) * step - origin.z).toFloat()
            val yPlane = (-origin.y).toFloat()
            val gridRange = 10
            val halfSpan = (gridRange * step).toFloat()
            var ptr = 0
            for (i in -gridRange..gridRange) {
                val off = (i * step).toFloat()
                // Line along Z
                gridScratch[ptr++] = snapX + off; gridScratch[ptr++] = yPlane; gridScratch[ptr++] = snapZ - halfSpan
                gridScratch[ptr++] = snapX + off; gridScratch[ptr++] = yPlane; gridScratch[ptr++] = snapZ + halfSpan
                // Line along X
                gridScratch[ptr++] = snapX - halfSpan; gridScratch[ptr++] = yPlane; gridScratch[ptr++] = snapZ + off
                gridScratch[ptr++] = snapX + halfSpan; gridScratch[ptr++] = yPlane; gridScratch[ptr++] = snapZ + off
            }
            val gridVertCount = ptr / 3
            gridBuffer.clear()
            gridBuffer.put(gridScratch, 0, ptr)
            gridBuffer.position(0)

            GLES20.glUniformMatrix4fv(mvpHandle, 1, false, vp, 0)
            GLES20.glUniformMatrix4fv(modelHandle, 1, false, identity, 0)
            GLES20.glUniform1f(useLightingHandle, 0f)
            GLES20.glUniform4f(colorHandle, 0.1333f, 0.1333f, 0.1333f, 1.0f)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, gridBuffer)
            GLES20.glDisableVertexAttribArray(normHandle)
            GLES20.glLineWidth(1.1f)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridVertCount)
        }

        // Draw Semantic World Axes (X=Red, Y=Green, Z=Blue) scaled cleanly to camera distance
        if (current.scene.showAxes) {
            val axOrigin = (Vec3d(cam.targetX, 0.0, cam.targetZ) - origin).toVec3()
            val axisLen = (cam.distance * 0.4).coerceIn(4.0, 5000.0).toFloat()
            val yLift = axOrigin.y + 0.01f
            axisScratch[0] = axOrigin.x; axisScratch[1] = yLift; axisScratch[2] = axOrigin.z
            axisScratch[3] = axOrigin.x + axisLen; axisScratch[4] = yLift; axisScratch[5] = axOrigin.z
            axisScratch[6] = axOrigin.x; axisScratch[7] = axOrigin.y; axisScratch[8] = axOrigin.z
            axisScratch[9] = axOrigin.x; axisScratch[10] = axOrigin.y + axisLen; axisScratch[11] = axOrigin.z
            axisScratch[12] = axOrigin.x; axisScratch[13] = yLift; axisScratch[14] = axOrigin.z
            axisScratch[15] = axOrigin.x; axisScratch[16] = yLift; axisScratch[17] = axOrigin.z + axisLen
            axisBuffer.clear()
            axisBuffer.put(axisScratch)
            axisBuffer.position(0)

            GLES20.glUniformMatrix4fv(mvpHandle, 1, false, vp, 0)
            GLES20.glUniformMatrix4fv(modelHandle, 1, false, identity, 0)
            GLES20.glUniform1f(useLightingHandle, 0f)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, axisBuffer)
            GLES20.glDisableVertexAttribArray(normHandle)
            GLES20.glLineWidth(2.6f)
            GLES20.glUniform4f(colorHandle, 0.94f, 0.27f, 0.27f, 1f)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
            GLES20.glUniform4f(colorHandle, 0.13f, 0.77f, 0.37f, 1f)
            GLES20.glDrawArrays(GLES20.GL_LINES, 2, 2)
            GLES20.glUniform4f(colorHandle, 0.23f, 0.51f, 0.96f, 1f)
            GLES20.glDrawArrays(GLES20.GL_LINES, 4, 2)
        }

        // Draw Culled & LOD-Sorted Instanced Batches (1 VBO/NBO/IBO bind per batch!)
        val matsById = current.scene.materials.associateBy { it.id }
        val display = current.scene.displayMode

        for (batch in plan.batches) {
            val obj = batch.prototypeObj
            val entry = getOrBuildMeshEntry(
                obj = obj,
                maxSegs = current.maxSegmentsCap,
                lodTier = batch.lodTier,
                cacheLimit = current.adaptiveConfig.meshCacheLimit
            )

            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, entry.vbo)
            GLES20.glEnableVertexAttribArray(normHandle)
            GLES20.glVertexAttribPointer(normHandle, 3, GLES20.GL_FLOAT, false, 0, entry.nbo)

            val mat = obj.materialId?.let { matsById[it] }
            val useMatColor = display == ViewportDisplayMode.MATERIAL_PREVIEW || display == ViewportDisplayMode.RENDERED_PREVIEW
            val baseArgb = when {
                obj.kind == ObjectKind3D.LIGHT -> 0xFFF59E0BL
                obj.kind == ObjectKind3D.CAMERA -> 0xFFD4D4D4L
                useMatColor && mat != null -> mat.baseColorArgb
                else -> 0xFFB0B0B0L // Monochrome neutral studio clay
            }
            val r = ((baseArgb ushr 16) and 0xFF) / 255f
            val g = ((baseArgb ushr 8) and 0xFF) / 255f
            val b = (baseArgb and 0xFF) / 255f
            val alpha = when {
                display == ViewportDisplayMode.X_RAY -> 0.42f
                useMatColor && mat != null -> mat.alpha
                else -> 1f
            }

            for (inst in batch.instances) {
                val model = inst.modelMatrix
                val mvp = Math3D.multiply(vp, model)
                val isSelected = inst.isSelected

                GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0)
                GLES20.glUniformMatrix4fv(modelHandle, 1, false, model, 0)

                if (display != ViewportDisplayMode.WIREFRAME && entry.triCount > 0) {
                    GLES20.glUniform1f(useLightingHandle, 1f)
                    GLES20.glUniform4f(colorHandle, r, g, b, alpha)
                    GLES20.glDrawElements(GLES20.GL_TRIANGLES, entry.triCount, GLES20.GL_UNSIGNED_SHORT, entry.triIbo)
                }

                val showWire = display == ViewportDisplayMode.WIREFRAME ||
                    display == ViewportDisplayMode.X_RAY ||
                    isSelected ||
                    (current.activeMode == Mode3D.EDIT && isSelected) ||
                    obj.kind != ObjectKind3D.MESH

                if (showWire && entry.wireCount > 0) {
                    GLES20.glUniform1f(useLightingHandle, 0f)
                    if (isSelected) {
                        // Thicker Pure White selection outline per monochrome specification
                        GLES20.glUniform4f(colorHandle, 1.0f, 1.0f, 1.0f, 1.0f)
                        GLES20.glLineWidth(3.8f)
                    } else {
                        GLES20.glUniform4f(colorHandle, 0.72f, 0.72f, 0.72f, 0.78f)
                        GLES20.glLineWidth(1.3f)
                    }
                    GLES20.glDrawElements(GLES20.GL_LINES, entry.wireCount, GLES20.GL_UNSIGNED_SHORT, entry.wireIbo)
                }

                if (current.activeMode == Mode3D.EDIT && isSelected && current.editSelectionMode == EditSelectionMode.VERTEX) {
                    GLES20.glUniform1f(useLightingHandle, 0f)
                    GLES20.glUniform4f(colorHandle, 0.96f, 0.62f, 0.04f, 1f)
                    GLES20.glDrawArrays(GLES20.GL_POINTS, 0, entry.vbo.capacity() / 3)
                }

                if (current.scene.showNormals && isSelected && entry.normalVertCount > 0) {
                    GLES20.glUniform1f(useLightingHandle, 0f)
                    GLES20.glUniform4f(colorHandle, 0.13f, 0.77f, 0.37f, 0.9f)
                    GLES20.glLineWidth(1.5f)
                    GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, entry.normalsLineBuf)
                    GLES20.glDisableVertexAttribArray(normHandle)
                    GLES20.glDrawArrays(GLES20.GL_LINES, 0, entry.normalVertCount)
                    // Restore normal mesh buffers for subsequent instances in batch
                    GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, entry.vbo)
                    GLES20.glEnableVertexAttribArray(normHandle)
                }
            }
        }
    }

    private fun getOrBuildMeshEntry(
        obj: SceneObject3D,
        maxSegs: Int,
        lodTier: LodTier,
        cacheLimit: Int
    ): GlMeshCacheEntry {
        val sig = PrimitiveMeshGenerator.meshSignature(obj, maxSegs, lodTier)
        meshCache[sig]?.let { return it }

        val mesh = PrimitiveMeshGenerator.generateForObject(obj, maxSegs, lodTier)
        val vbo = floatBufferOf(mesh.vertices)
        val nbo = floatBufferOf(mesh.normals)
        val triIbo = shortBufferOf(mesh.triangleIndices)
        val wireIbo = shortBufferOf(mesh.wireIndices)

        val normLines = FloatArray(mesh.vertexCount * 6)
        for (i in 0 until mesh.vertexCount) {
            val s = i * 3
            val d = i * 6
            normLines[d] = mesh.vertices[s]
            normLines[d + 1] = mesh.vertices[s + 1]
            normLines[d + 2] = mesh.vertices[s + 2]
            normLines[d + 3] = mesh.vertices[s] + mesh.normals[s] * 0.25f
            normLines[d + 4] = mesh.vertices[s + 1] + mesh.normals[s + 1] * 0.25f
            normLines[d + 5] = mesh.vertices[s + 2] + mesh.normals[s + 2] * 0.25f
        }
        val normBuf = floatBufferOf(normLines)

        val entry = GlMeshCacheEntry(
            signature = sig,
            vbo = vbo,
            nbo = nbo,
            triIbo = triIbo,
            wireIbo = wireIbo,
            normalsLineBuf = normBuf,
            triCount = mesh.triangleIndices.size,
            wireCount = mesh.wireIndices.size,
            normalVertCount = mesh.vertexCount * 2
        )
        while (meshCache.size >= cacheLimit.coerceAtLeast(12)) {
            val firstKey = meshCache.keys.firstOrNull() ?: break
            meshCache.remove(firstKey)
        }
        meshCache[sig] = entry
        return entry
    }

    private fun floatBufferOf(arr: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(arr); position(0) }

    private fun shortBufferOf(arr: ShortArray): ShortBuffer =
        ByteBuffer.allocateDirect(arr.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply { put(arr); position(0) }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }
}
