package com.heaven.design.studio.android.engine3d

import android.content.Context
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.View as FilamentView
import com.heaven.design.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.design.studio.android.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Lightweight, high-quality OpenGL ES 3.0 viewport host powered by Google Filament.
 * Uses demand-driven Choreographer rendering on TextureView with hardware MSAA,
 * ACES Filmic tone mapping, dynamic resolution scaling, 3-point studio PBR lighting,
 * and pooled GPU entities to eliminate GC/allocation stalls during gestures.
 */
internal class FilamentViewportHost(
    context: Context,
    initialState: Viewport3DRenderState,
    private val onTelemetry: (WorldRenderTelemetry) -> Unit
) {
    val textureView: TextureView = TextureView(context)

    private val hostCreatedNs = System.nanoTime()

    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: FilamentView
    private val cameraEntity: Int
    private val camera: Camera
    private var colorGrading: ColorGrading? = null
    private var indirectLight: IndirectLight? = null
    private val materials: FilamentMaterialCatalog.EngineMaterials
    private val meshCache: FilamentMeshGpuCache
    private val uiHelper: UiHelper

    private var swapChain: SwapChain? = null
    private var viewportW = 1
    private var viewportH = 1
    private var isPaused = false
    private var isDisposed = false
    private var firstFramePresented = false
    private var firstFrameRecorded = false
    private var secondaryEnvironmentReady = false

    @Volatile
    private var state: Viewport3DRenderState = initialState
    @Volatile
    private var liveCameraOverride: Camera3DState? = null
    private var sceneDirty = true
    private var renderPending = true
    private var settleFramesRemaining = 2

    private val worldEngine = LargeWorldEngine()
    private var lastRebaseNonce = 0L

    private var lastTelemetryPostMs = 0L
    private var lastReportedObjects = -1
    private var lastReportedVisible = -1
    private var lastReportedRebases = -1
    private val pendingTelemetry = AtomicReference<WorldRenderTelemetry?>(null)
    private val dispatchTelemetryRunnable = Runnable {
        if (!isDisposed) pendingTelemetry.getAndSet(null)?.let(onTelemetry)
    }

    // 3-point Studio Lights (key initialized immediately; fill & rim staged lazily on first render)
    private val keyLightEntity: Int
    private var fillLightEntity: Int = 0
    private var rimLightEntity: Int = 0
    private var lastKeyDirX = Float.NaN
    private var lastKeyDirY = Float.NaN
    private var lastKeyDirZ = Float.NaN

    // Floor Grid GPU Assets (lazily allocated only when grid is enabled)
    private val gridRange = 10
    private val gridSegmentsPerLine = 8
    private val gridLineCount = (gridRange * 2 + 1) * 2
    private val gridMaxVerts = gridLineCount * gridSegmentsPerLine * 2
    private var gridResourcesReady = false
    private var gridEntity: Int = 0
    private var gridVb: VertexBuffer? = null
    private var gridIb: IndexBuffer? = null
    private var gridMatInst: MaterialInstance? = null
    private val gridPosArray = FloatArray(gridMaxVerts * 3)
    private val gridColArray = ByteArray(gridMaxVerts * 4)
    private var lastGridStep = Double.NaN
    private var lastGridSnapX = Float.NaN
    private var lastGridSnapZ = Float.NaN
    private var lastGridYPlane = Float.NaN
    private var gridAdded = false

    // World Ground Axes GPU Assets (lazily allocated only when axes are enabled)
    private var axesResourcesReady = false
    private var axesEntity: Int = 0
    private var axesVb: VertexBuffer? = null
    private var axesIb: IndexBuffer? = null
    private var axesMatInst: MaterialInstance? = null
    private val axesPosArray = FloatArray(8 * 3)
    private val axesColArray = ByteArray(8 * 4)
    private var lastAxesSnapX = Float.NaN
    private var lastAxesSnapZ = Float.NaN
    private var lastAxesYPlane = Float.NaN
    private var lastAxesOriginX = Double.NaN
    private var lastAxesOriginZ = Double.NaN
    private var lastAxesSpan = Float.NaN
    private var axesAdded = false

    // Static RGB Selection Pivot Gizmo (lazily allocated only when an object is selected in Object Mode)
    private var gizmoResourcesReady = false
    private var gizmoEntity: Int = 0
    private var gizmoVb: VertexBuffer? = null
    private var gizmoIb: IndexBuffer? = null
    private var gizmoMatInst: MaterialInstance? = null
    private val gizmoMatrixScratch = FloatArray(16)
    private var gizmoAdded = false

    // Pooled Renderable Slots (reused across frames cleanly without destroying/recreating entities)
    private class RenderableSlot(
        val key: String,
        val entity: Int,
        var topologyKey: String,
        var materialInstance: MaterialInstance,
        var inScene: Boolean = false,
        var lastR: Float = -1f,
        var lastG: Float = -1f,
        var lastB: Float = -1f,
        var lastA: Float = -1f,
        var lastMetallic: Float = -1f,
        var lastRoughness: Float = -1f,
        var lastUseVc: Float = -1f,
        var usedThisFrame: Boolean = false
    )

    private val slotPool = LinkedHashMap<String, RenderableSlot>(64)
    private var cachedMatsRef: List<MaterialSlot3D>? = null
    private var cachedMatsById: Map<String, MaterialSlot3D> = emptyMap()

    // Track applied View quality config to avoid redundant native reconfiguration
    private var lastAppliedQuality: ViewportQuality? = null
    private var lastAppliedResScale = Float.NaN
    private var lastAppliedDisplayMode: ViewportDisplayMode? = null
    private var lastAppliedPolish = false
    private var lastAppliedBgArgb = Long.MIN_VALUE
    private val clearOptions = Renderer.ClearOptions()

    private val choreographer = Choreographer.getInstance()
    private var frameCallbackPosted = false
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameCallbackPosted = false
            if (isDisposed || isPaused) return
            renderFrame(frameTimeNanos)
        }
    }

    init {
        val initSpan = PerformanceDiagnostics.startSpan("FilamentViewportHost.init")
        FilamentMaterialCatalog.ensureNativeInitialized()
        engine = Engine.Builder()
            .backend(Engine.Backend.OPENGL)
            .build()
        engine.isAutomaticInstancingEnabled = true

        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        val em = engine.entityManager
        cameraEntity = em.create()
        camera = engine.createCamera(cameraEntity)
        camera.setExposure(16.0f, 1.0f / 125.0f, 100.0f)

        view.scene = scene
        view.camera = camera
        view.blendMode = FilamentView.BlendMode.TRANSLUCENT

        materials = FilamentMaterialCatalog.instantiateForEngine(engine)
        meshCache = FilamentMeshGpuCache(engine)

        // Stage A: Essential key directional light only; secondary IBL, fill/rim lights,
        // grid/axes/gizmo buffers, ACES LUT, MSAA, and PCF shadows are staged lazily.
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.98f, 0.95f)
            .intensity(92_000f)
            .direction(-0.46f, -0.78f, -0.42f)
            .castShadows(true)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        applyViewSettings(initialState, allowDeferredPolish = false)

        // Attach UiHelper to TextureView so rounded clips & HUD overlays compose seamlessly
        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.CHECK).apply {
            isOpaque = true
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, swapChainFlags)
                    sceneDirty = true
                    settleFramesRemaining = 2
                    requestRender()
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        engine.destroySwapChain(it)
                        swapChain = null
                    }
                    // Non-blocking flush avoids Main-thread GL driver stalls during navigation transitions
                    if (!isDisposed) {
                        engine.flush()
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    viewportW = width.coerceAtLeast(1)
                    viewportH = height.coerceAtLeast(1)
                    view.viewport = Viewport(0, 0, viewportW, viewportH)
                    sceneDirty = true
                    settleFramesRemaining = 2
                    requestRender()
                }
            }
            attachTo(textureView)
        }
        val initMs = PerformanceDiagnostics.endSpan(initSpan)
        PerformanceDiagnostics.recordFilamentInitDuration(initMs)
    }

    private fun ensureSecondaryEnvironment() {
        if (secondaryEnvironmentReady || isDisposed) return
        secondaryEnvironmentReady = true
        val em = engine.entityManager

        // Procedural 3-band Spherical Harmonics Studio IBL (zero .ktx asset overhead)
        val studioSh = floatArrayOf(
            // L0
            0.56f, 0.57f, 0.60f,
            // L1 (-Y, +Z, -X)
            0.22f, 0.23f, 0.25f,
            0.14f, 0.14f, 0.15f,
            -0.08f, -0.07f, -0.06f,
            // L2
            0.05f, 0.05f, 0.06f,
            -0.04f, -0.04f, -0.04f,
            0.08f, 0.08f, 0.09f,
            0.04f, 0.04f, 0.05f,
            -0.03f, -0.03f, -0.03f
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, studioSh)
            .intensity(24_000f)
            .build(engine)
        scene.indirectLight = indirectLight

        fillLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.84f, 0.90f, 1.0f)
            .intensity(36_000f)
            .direction(0.72f, -0.34f, 0.60f)
            .castShadows(false)
            .build(engine, fillLightEntity)
        scene.addEntity(fillLightEntity)

        rimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.95f, 0.96f, 1.0f)
            .intensity(28_000f)
            .direction(-0.25f, -0.45f, 0.85f)
            .castShadows(false)
            .build(engine, rimLightEntity)
        scene.addEntity(rimLightEntity)
    }

    private fun ensureGridResources() {
        if (gridResourcesReady || isDisposed) return
        gridResourcesReady = true
        val em = engine.entityManager
        gridEntity = em.create()
        val vb = VertexBuffer.Builder()
            .vertexCount(gridMaxVerts)
            .bufferCount(2)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 1, VertexBuffer.AttributeType.UBYTE4, 0, 4)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)
        val ib = buildSequentialIndexBuffer(gridMaxVerts)
        val mat = materials.unlitLine.createInstance("GridMat").apply {
            setParameter("tintColor", 1f, 1f, 1f, 1f)
            setParameter("useVertexColor", 1f)
            setDepthWrite(false)
            setDepthCulling(true)
        }
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.LINES, vb, ib)
            .material(0, mat)
            .boundingBox(Box(floatArrayOf(0f, 0f, 0f), floatArrayOf(1e6f, 1e6f, 1e6f)))
            .culling(false)
            .castShadows(false)
            .receiveShadows(false)
            .priority(1)
            .build(engine, gridEntity)
        gridVb = vb
        gridIb = ib
        gridMatInst = mat
    }

    private fun ensureAxesResources() {
        if (axesResourcesReady || isDisposed) return
        axesResourcesReady = true
        val em = engine.entityManager
        axesEntity = em.create()
        val vb = VertexBuffer.Builder()
            .vertexCount(8)
            .bufferCount(2)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 1, VertexBuffer.AttributeType.UBYTE4, 0, 4)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)
        val ib = buildSequentialIndexBuffer(8)
        val mat = materials.unlitLine.createInstance("AxesMat").apply {
            setParameter("tintColor", 1f, 1f, 1f, 1f)
            setParameter("useVertexColor", 1f)
            setDepthWrite(false)
            setDepthCulling(true)
        }
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.LINES, vb, ib)
            .material(0, mat)
            .boundingBox(Box(floatArrayOf(0f, 0f, 0f), floatArrayOf(1e6f, 1e6f, 1e6f)))
            .culling(false)
            .castShadows(false)
            .receiveShadows(false)
            .priority(2)
            .build(engine, axesEntity)
        axesVb = vb
        axesIb = ib
        axesMatInst = mat
    }

    private fun ensureGizmoResources() {
        if (gizmoResourcesReady || isDisposed) return
        gizmoResourcesReady = true
        val em = engine.entityManager
        gizmoEntity = em.create()
        val gizmoPos = floatArrayOf(
            0f, 0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 0f, 1f, 0f,
            0f, 0f, 0f, 0f, 0f, 1f
        )
        val gizmoCol = byteArrayOf(
            0xF2.toByte(), 0x4D.toByte(), 0x4D.toByte(), 0xFF.toByte(),
            0xF2.toByte(), 0x4D.toByte(), 0x4D.toByte(), 0xFF.toByte(),
            0x40.toByte(), 0xD9.toByte(), 0x6B.toByte(), 0xFF.toByte(),
            0x40.toByte(), 0xD9.toByte(), 0x6B.toByte(), 0xFF.toByte(),
            0x47.toByte(), 0x94.toByte(), 0xFA.toByte(), 0xFF.toByte(),
            0x47.toByte(), 0x94.toByte(), 0xFA.toByte(), 0xFF.toByte()
        )
        val vb = VertexBuffer.Builder()
            .vertexCount(6)
            .bufferCount(2)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 1, VertexBuffer.AttributeType.UBYTE4, 0, 4)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)
        vb.setBufferAt(engine, 0, directFloatBuffer(gizmoPos, gizmoPos.size))
        vb.setBufferAt(engine, 1, directByteBuffer(gizmoCol, gizmoCol.size))
        val ib = buildSequentialIndexBuffer(6)
        val mat = materials.unlitLine.createInstance("GizmoMat").apply {
            setParameter("tintColor", 1f, 1f, 1f, 1f)
            setParameter("useVertexColor", 1f)
            setDepthWrite(false)
            setDepthCulling(false)
        }
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.LINES, vb, ib)
            .material(0, mat)
            .boundingBox(Box(floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(1f, 1f, 1f)))
            .culling(false)
            .castShadows(false)
            .receiveShadows(false)
            .priority(7)
            .build(engine, gizmoEntity)
        engine.transformManager.create(gizmoEntity)
        gizmoVb = vb
        gizmoIb = ib
        gizmoMatInst = mat
    }

    fun updateCamera(cameraState: Camera3DState) {
        liveCameraOverride = cameraState
        requestRender()
    }

    fun updateStateIfChanged(next: Viewport3DRenderState): Boolean {
        val prev = state
        if (prev == next) return false
        if (prev.scene.camera != next.scene.camera) {
            liveCameraOverride = next.scene.camera
        }
        state = next
        sceneDirty = true
        settleFramesRemaining = 2
        requestRender()
        return true
    }

    fun requestRender() {
        if (isDisposed || isPaused) return
        renderPending = true
        if (!frameCallbackPosted) {
            frameCallbackPosted = true
            choreographer.postFrameCallback(frameCallback)
        }
    }

    fun onPause() {
        isPaused = true
        if (frameCallbackPosted) {
            choreographer.removeFrameCallback(frameCallback)
            frameCallbackPosted = false
        }
    }

    fun onResume() {
        if (isDisposed) return
        isPaused = false
        settleFramesRemaining = 2
        requestRender()
    }

    fun dispose() {
        if (isDisposed) return
        isDisposed = true
        if (frameCallbackPosted) {
            choreographer.removeFrameCallback(frameCallback)
            frameCallbackPosted = false
        }
        uiHelper.detach()

        val em = EntityManager.get()
        for (slot in slotPool.values) {
            if (slot.inScene) scene.removeEntity(slot.entity)
            engine.destroyEntity(slot.entity)
            engine.destroyMaterialInstance(slot.materialInstance)
            em.destroy(slot.entity)
        }
        slotPool.clear()

        if (gridResourcesReady) {
            if (gridAdded) scene.removeEntity(gridEntity)
            engine.destroyEntity(gridEntity)
            gridMatInst?.let { engine.destroyMaterialInstance(it) }
            gridVb?.let { engine.destroyVertexBuffer(it) }
            gridIb?.let { engine.destroyIndexBuffer(it) }
            em.destroy(gridEntity)
            gridResourcesReady = false
        }

        if (axesResourcesReady) {
            if (axesAdded) scene.removeEntity(axesEntity)
            engine.destroyEntity(axesEntity)
            axesMatInst?.let { engine.destroyMaterialInstance(it) }
            axesVb?.let { engine.destroyVertexBuffer(it) }
            axesIb?.let { engine.destroyIndexBuffer(it) }
            em.destroy(axesEntity)
            axesResourcesReady = false
        }

        if (gizmoResourcesReady) {
            if (gizmoAdded) scene.removeEntity(gizmoEntity)
            engine.destroyEntity(gizmoEntity)
            gizmoMatInst?.let { engine.destroyMaterialInstance(it) }
            gizmoVb?.let { engine.destroyVertexBuffer(it) }
            gizmoIb?.let { engine.destroyIndexBuffer(it) }
            em.destroy(gizmoEntity)
            gizmoResourcesReady = false
        }

        scene.removeEntity(keyLightEntity)
        engine.destroyEntity(keyLightEntity)
        em.destroy(keyLightEntity)
        if (fillLightEntity != 0) {
            scene.removeEntity(fillLightEntity)
            engine.destroyEntity(fillLightEntity)
            em.destroy(fillLightEntity)
            fillLightEntity = 0
        }
        if (rimLightEntity != 0) {
            scene.removeEntity(rimLightEntity)
            engine.destroyEntity(rimLightEntity)
            em.destroy(rimLightEntity)
            rimLightEntity = 0
        }

        meshCache.destroyAll()
        materials.destroy()
        indirectLight?.let {
            engine.destroyIndirectLight(it)
            indirectLight = null
        }
        colorGrading?.let {
            engine.destroyColorGrading(it)
            colorGrading = null
        }
        engine.destroyCameraComponent(cameraEntity)
        engine.destroyEntity(cameraEntity)
        em.destroy(cameraEntity)

        swapChain?.let {
            engine.destroySwapChain(it)
            swapChain = null
        }
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.flushAndWait()
        engine.destroy()
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val sc = swapChain
        if (sc == null || !uiHelper.isReadyToRender) return
        if (!renderPending && settleFramesRemaining <= 0) return

        val current = state
        ensureSecondaryEnvironment()
        applyViewSettings(current, allowDeferredPolish = firstFramePresented)

        val activeCam = liveCameraOverride ?: current.scene.camera
        val effectiveScene = if (activeCam === current.scene.camera) {
            current.scene
        } else {
            current.scene.copy(camera = activeCam)
        }
        if (current.manualOriginRebaseNonce != lastRebaseNonce) {
            lastRebaseNonce = current.manualOriginRebaseNonce
            worldEngine.manualRebase(Vec3d(activeCam.targetX, activeCam.targetY, activeCam.targetZ))
            sceneDirty = true
        }

        val aspect = viewportW.toFloat() / viewportH.toFloat().coerceAtLeast(1f)
        val plan = worldEngine.planFrame(
            scene = effectiveScene,
            selectedIds = current.selectedObjectIds,
            aspect = aspect,
            adaptive = current.adaptiveConfig
        )
        postTelemetryThrottled(plan.telemetry)

        val origin = plan.originState.origin
        val cam = effectiveScene.camera

        // Update Filament Camera exact match with Math3D projection & eye
        val eyeWorld = Math3D.cameraEyeD(cam.targetX, cam.targetY, cam.targetZ, cam.yawDeg, cam.pitchDeg, cam.distance)
        camera.lookAt(
            eyeWorld.x - origin.x, eyeWorld.y - origin.y, eyeWorld.z - origin.z,
            cam.targetX - origin.x, cam.targetY - origin.y, cam.targetZ - origin.z,
            0.0, 1.0, 0.0
        )
        if (cam.projection == ProjectionMode.PERSPECTIVE) {
            camera.setProjection(
                cam.fovDeg.toDouble(),
                aspect.toDouble(),
                plan.nearPlane.toDouble(),
                plan.farPlane.toDouble(),
                Camera.Fov.VERTICAL
            )
        } else {
            val h = cam.orthoScale.coerceAtLeast(0.1)
            camera.setProjection(
                Camera.Projection.ORTHO,
                -h * aspect, h * aspect,
                -h, h,
                plan.nearPlane.toDouble(),
                plan.farPlane.toDouble()
            )
        }

        updateKeyLight(effectiveScene, origin, cam)
        updateGridAndAxes(effectiveScene, origin, cam)
        val (primarySelectedMatrix, remainingMeshUploads) = syncSceneEntities(current, effectiveScene, plan)
        updatePivotGizmo(current, primarySelectedMatrix, cam.distance)
        sceneDirty = false

        renderPending = remainingMeshUploads
        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
            meshCache.flushRetired()
            if (!firstFrameRecorded) {
                firstFrameRecorded = true
                PerformanceDiagnostics.record3DFirstFrameLatency(
                    ((System.nanoTime() - hostCreatedNs) / 1_000_000L).coerceAtLeast(0L)
                )
            }
            if (!firstFramePresented) {
                // Stage C: Apply ACES ToneMapping ColorGrading, MSAA, and PCF shadows on the next frame
                firstFramePresented = true
                settleFramesRemaining = maxOf(settleFramesRemaining, 1)
                requestNextVsync()
            } else if (remainingMeshUploads) {
                requestNextVsync()
            } else if (settleFramesRemaining > 0) {
                settleFramesRemaining--
                if (settleFramesRemaining > 0) requestNextVsync()
            }
        } else {
            // Driver pipeline busy: retry cleanly on next VSync without blocking UI thread
            renderPending = true
            requestNextVsync()
        }
    }

    private fun requestNextVsync() {
        if (!isDisposed && !isPaused && !frameCallbackPosted) {
            frameCallbackPosted = true
            choreographer.postFrameCallback(frameCallback)
        }
    }

    private fun applyViewSettings(current: Viewport3DRenderState, allowDeferredPolish: Boolean) {
        val bgArgb = current.scene.environment.backgroundArgb
        if (bgArgb != lastAppliedBgArgb) {
            lastAppliedBgArgb = bgArgb
            val bgR = ((bgArgb ushr 16) and 0xFF) / 255f
            val bgG = ((bgArgb ushr 8) and 0xFF) / 255f
            val bgB = (bgArgb and 0xFF) / 255f
            clearOptions.clear = true
            clearOptions.discard = true
            clearOptions.clearColor = floatArrayOf(bgR, bgG, bgB, 1f)
            renderer.clearOptions = clearOptions
        }

        val qualityTier = current.adaptiveConfig.qualityTier
        val resScale = current.resolutionScale.coerceIn(0.55f, 1.0f)
        val displayMode = current.scene.displayMode
        if (qualityTier == lastAppliedQuality &&
            abs(resScale - lastAppliedResScale) < 0.01f &&
            displayMode == lastAppliedDisplayMode &&
            allowDeferredPolish == lastAppliedPolish
        ) {
            return
        }
        lastAppliedQuality = qualityTier
        lastAppliedResScale = resScale
        lastAppliedDisplayMode = displayMode
        lastAppliedPolish = allowDeferredPolish

        if (allowDeferredPolish && colorGrading == null) {
            val cg = ColorGrading.Builder()
                .toneMapper(ToneMapper.ACESLegacy())
                .build(engine)
            colorGrading = cg
            view.colorGrading = cg
        }

        view.antiAliasing = FilamentView.AntiAliasing.FXAA
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
            enabled = allowDeferredPolish && qualityTier != ViewportQuality.LOW_BATTERY
            sampleCount = if (qualityTier == ViewportQuality.HIGH) 4 else 2
        }
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
            enabled = resScale < 0.99f || qualityTier == ViewportQuality.LOW_BATTERY
            minScale = when {
                resScale < 0.99f -> resScale
                qualityTier == ViewportQuality.LOW_BATTERY -> 0.72f
                qualityTier == ViewportQuality.BALANCED -> 0.88f
                else -> 0.95f
            }
            maxScale = resScale
            sharpness = 0.6f
            quality = when (qualityTier) {
                ViewportQuality.LOW_BATTERY -> FilamentView.QualityLevel.LOW
                ViewportQuality.BALANCED -> FilamentView.QualityLevel.MEDIUM
                ViewportQuality.HIGH -> FilamentView.QualityLevel.HIGH
            }
        }
        view.renderQuality = view.renderQuality.apply {
            hdrColorBuffer = if (!allowDeferredPolish || qualityTier == ViewportQuality.LOW_BATTERY) {
                FilamentView.QualityLevel.MEDIUM
            } else {
                FilamentView.QualityLevel.HIGH
            }
        }
        val enableShadows = allowDeferredPolish && (
            displayMode == ViewportDisplayMode.RENDERED_PREVIEW ||
                (qualityTier == ViewportQuality.HIGH && displayMode != ViewportDisplayMode.WIREFRAME && displayMode != ViewportDisplayMode.X_RAY)
            )
        view.setShadowingEnabled(enableShadows)
        if (enableShadows) {
            view.setShadowType(FilamentView.ShadowType.PCF)
        }
    }

    private fun updateKeyLight(sceneDoc: Workspace3DDocument, origin: Vec3d, cam: Camera3DState) {
        val firstLight = sceneDoc.objects.firstOrNull { it.kind == ObjectKind3D.LIGHT && it.isVisible }
        // Direction FROM light TO origin: negative of normalized light position relative to target/origin
        val lx = ((firstLight?.transform?.locX ?: (cam.targetX + 24.0)) - origin.x).toFloat()
        val ly = ((firstLight?.transform?.locY ?: (cam.targetY + 42.0)) - origin.y).toFloat()
        val lz = ((firstLight?.transform?.locZ ?: (cam.targetZ + 28.0)) - origin.z).toFloat()
        val len = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(1e-4f)
        val dx = -lx / len
        val dy = -ly / len
        val dz = -lz / len
        if (abs(dx - lastKeyDirX) > 1e-3f || abs(dy - lastKeyDirY) > 1e-3f || abs(dz - lastKeyDirZ) > 1e-3f) {
            lastKeyDirX = dx; lastKeyDirY = dy; lastKeyDirZ = dz
            val lm = engine.lightManager
            val li = lm.getInstance(keyLightEntity)
            if (li != 0) lm.setDirection(li, dx, dy, dz)
        }
    }

    private fun updateGridAndAxes(sceneDoc: Workspace3DDocument, origin: Vec3d, cam: Camera3DState) {
        val step = computeDynamicGridStep(cam.distance)
        val snapX = (floor(cam.targetX / step) * step - origin.x).toFloat()
        val snapZ = (floor(cam.targetZ / step) * step - origin.z).toFloat()
        val yPlane = (-origin.y).toFloat()
        val halfSpan = (gridRange * step).toFloat()

        if (sceneDoc.showGrid) {
            ensureGridResources()
            if (!gridAdded) {
                scene.addEntity(gridEntity)
                gridAdded = true
            }
            val gridChanged = lastGridStep != step ||
                abs(lastGridSnapX - snapX) > 1e-4f ||
                abs(lastGridSnapZ - snapZ) > 1e-4f ||
                abs(lastGridYPlane - yPlane) > 1e-4f

            if (gridChanged) {
                lastGridStep = step
                lastGridSnapX = snapX
                lastGridSnapZ = snapZ
                lastGridYPlane = yPlane

                val invHalfSpan = 1f / halfSpan.coerceAtLeast(0.001f)
                fun fadeAlpha(dx: Float, dz: Float, baseAlpha: Float): Int {
                    val r = sqrt(dx * dx + dz * dz) * invHalfSpan
                    val t = ((r - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    val smooth = t * t * (3f - 2f * t)
                    return (baseAlpha * (1f - smooth) * 255f + 0.5f).toInt().coerceIn(0, 255)
                }

                var vIdx = 0
                fun pushSeg(x0: Float, z0: Float, x1: Float, z1: Float, cByte: Byte, baseA: Float) {
                    val a0 = fadeAlpha(x0 - snapX, z0 - snapZ, baseA).toByte()
                    val a1 = fadeAlpha(x1 - snapX, z1 - snapZ, baseA).toByte()
                    val pBase = vIdx * 3
                    gridPosArray[pBase] = x0; gridPosArray[pBase + 1] = yPlane; gridPosArray[pBase + 2] = z0
                    gridPosArray[pBase + 3] = x1; gridPosArray[pBase + 4] = yPlane; gridPosArray[pBase + 5] = z1
                    val cBase = vIdx * 4
                    gridColArray[cBase] = cByte; gridColArray[cBase + 1] = cByte; gridColArray[cBase + 2] = cByte; gridColArray[cBase + 3] = a0
                    gridColArray[cBase + 4] = cByte; gridColArray[cBase + 5] = cByte; gridColArray[cBase + 6] = cByte; gridColArray[cBase + 7] = a1
                    vIdx += 2
                }

                val minorByte = 0x48.toByte()
                val majorByte = 0x5E.toByte()
                val baseIdxX = floor(cam.targetX / step).toLong()
                val baseIdxZ = floor(cam.targetZ / step).toLong()

                for (i in -gridRange..gridRange) {
                    val off = (i * step).toFloat()
                    val isMajorX = (baseIdxX + i) % 5L == 0L
                    val isMajorZ = (baseIdxZ + i) % 5L == 0L

                    val gx = snapX + off
                    val cxByte = if (isMajorX) majorByte else minorByte
                    val ax = if (isMajorX) 0.72f else 0.40f
                    for (s in 0 until gridSegmentsPerLine) {
                        val f0 = -1f + 2f * s / gridSegmentsPerLine
                        val f1 = -1f + 2f * (s + 1) / gridSegmentsPerLine
                        pushSeg(gx, snapZ + f0 * halfSpan, gx, snapZ + f1 * halfSpan, cxByte, ax)
                    }

                    val gz = snapZ + off
                    val czByte = if (isMajorZ) majorByte else minorByte
                    val az = if (isMajorZ) 0.72f else 0.40f
                    for (s in 0 until gridSegmentsPerLine) {
                        val f0 = -1f + 2f * s / gridSegmentsPerLine
                        val f1 = -1f + 2f * (s + 1) / gridSegmentsPerLine
                        pushSeg(snapX + f0 * halfSpan, gz, snapX + f1 * halfSpan, gz, czByte, az)
                    }
                }

                while (vIdx < gridMaxVerts) {
                    val pBase = vIdx * 3
                    gridPosArray[pBase] = snapX; gridPosArray[pBase + 1] = yPlane; gridPosArray[pBase + 2] = snapZ
                    val cBase = vIdx * 4
                    gridColArray[cBase] = 0; gridColArray[cBase + 1] = 0; gridColArray[cBase + 2] = 0; gridColArray[cBase + 3] = 0
                    vIdx++
                }

                gridVb?.setBufferAt(engine, 0, directFloatBuffer(gridPosArray, gridMaxVerts * 3))
                gridVb?.setBufferAt(engine, 1, directByteBuffer(gridColArray, gridMaxVerts * 4))
            }
        } else if (gridAdded) {
            scene.removeEntity(gridEntity)
            gridAdded = false
        }

        if (sceneDoc.showAxes) {
            ensureAxesResources()
            if (!axesAdded) {
                scene.addEntity(axesEntity)
                axesAdded = true
            }
            val worldZ0 = (-origin.z).toFloat()
            val worldX0 = (-origin.x).toFloat()
            val span = halfSpan * 0.95f
            val axesChanged = abs(lastAxesSnapX - snapX) > 1e-4f ||
                abs(lastAxesSnapZ - snapZ) > 1e-4f ||
                abs(lastAxesYPlane - yPlane) > 1e-4f ||
                lastAxesOriginX != origin.x ||
                lastAxesOriginZ != origin.z ||
                abs(lastAxesSpan - span) > 1e-4f

            if (axesChanged) {
                lastAxesSnapX = snapX; lastAxesSnapZ = snapZ; lastAxesYPlane = yPlane
                lastAxesOriginX = origin.x; lastAxesOriginZ = origin.z; lastAxesSpan = span

                var vIdx = 0
                fun pushAxis(x0: Float, z0: Float, x1: Float, z1: Float, r: Byte, g: Byte, b: Byte, a0: Byte, a1: Byte) {
                    val pBase = vIdx * 3
                    axesPosArray[pBase] = x0; axesPosArray[pBase + 1] = yPlane + 0.002f; axesPosArray[pBase + 2] = z0
                    axesPosArray[pBase + 3] = x1; axesPosArray[pBase + 4] = yPlane + 0.002f; axesPosArray[pBase + 5] = z1
                    val cBase = vIdx * 4
                    axesColArray[cBase] = r; axesColArray[cBase + 1] = g; axesColArray[cBase + 2] = b; axesColArray[cBase + 3] = a0
                    axesColArray[cBase + 4] = r; axesColArray[cBase + 5] = g; axesColArray[cBase + 6] = b; axesColArray[cBase + 7] = a1
                    vIdx += 2
                }

                if (abs(worldZ0 - snapZ) < halfSpan) {
                    pushAxis(snapX - span, worldZ0, snapX, worldZ0, 0xE6.toByte(), 0x4D.toByte(), 0x4D.toByte(), 0, 0xD9.toByte())
                    pushAxis(snapX, worldZ0, snapX + span, worldZ0, 0xE6.toByte(), 0x4D.toByte(), 0x4D.toByte(), 0xD9.toByte(), 0)
                }
                if (abs(worldX0 - snapX) < halfSpan) {
                    pushAxis(worldX0, snapZ - span, worldX0, snapZ, 0x47.toByte(), 0x8F.toByte(), 0xF2.toByte(), 0, 0xD9.toByte())
                    pushAxis(worldX0, snapZ, worldX0, snapZ + span, 0x47.toByte(), 0x8F.toByte(), 0xF2.toByte(), 0xD9.toByte(), 0)
                }
                while (vIdx < 8) {
                    val pBase = vIdx * 3
                    axesPosArray[pBase] = snapX; axesPosArray[pBase + 1] = yPlane; axesPosArray[pBase + 2] = snapZ
                    val cBase = vIdx * 4
                    axesColArray[cBase] = 0; axesColArray[cBase + 1] = 0; axesColArray[cBase + 2] = 0; axesColArray[cBase + 3] = 0
                    vIdx++
                }
                axesVb?.setBufferAt(engine, 0, directFloatBuffer(axesPosArray, 24))
                axesVb?.setBufferAt(engine, 1, directByteBuffer(axesColArray, 32))
            }
        } else if (axesAdded) {
            scene.removeEntity(axesEntity)
            axesAdded = false
        }
    }

    private fun syncSceneEntities(
        current: Viewport3DRenderState,
        effectiveScene: Workspace3DDocument,
        plan: LargeWorldFramePlan
    ): Pair<FloatArray?, Boolean> {
        for (slot in slotPool.values) {
            slot.usedThisFrame = false
        }

        val mats = current.scene.materials
        val matsById = if (mats.isEmpty()) {
            emptyMap()
        } else if (cachedMatsRef === mats) {
            cachedMatsById
        } else {
            mats.associateBy { it.id }.also {
                cachedMatsRef = mats
                cachedMatsById = it
            }
        }

        val display = current.scene.displayMode
        val primarySelectedId = current.selectedObjectIds.firstOrNull()
        var primarySelectedMatrix: FloatArray? = null
        val tm = engine.transformManager
        val em = EntityManager.get()
        var uncachedBuildsThisFrame = 0
        val maxUncachedBuildsPerFrame = 6
        var remainingUploads = false

        for (bIdx in plan.batches.indices) {
            val batch = plan.batches[bIdx]
            val obj = batch.prototypeObj
            val cachedAsset = meshCache.getCached(obj, current.maxSegmentsCap, batch.lodTier)
            val meshAsset = if (cachedAsset != null) {
                cachedAsset
            } else if (uncachedBuildsThisFrame < maxUncachedBuildsPerFrame) {
                uncachedBuildsThisFrame++
                meshCache.getOrCreate(
                    obj = obj,
                    maxSegmentsCap = current.maxSegmentsCap,
                    lodTier = batch.lodTier,
                    cacheLimit = current.adaptiveConfig.meshCacheLimit
                )
            } else {
                remainingUploads = true
                for (iIdx in batch.instances.indices) {
                    val inst = batch.instances[iIdx]
                    val prefix = "${inst.objectId}#${inst.instanceIndex}#"
                    slotPool["${prefix}tri"]?.let { it.usedThisFrame = true }
                    slotPool["${prefix}wire"]?.let { it.usedThisFrame = true }
                    slotPool["${prefix}pts"]?.let { it.usedThisFrame = true }
                    slotPool["${prefix}norm"]?.let { it.usedThisFrame = true }
                }
                continue
            }

            val mat = obj.materialId?.let { matsById[it] }
            val useMatColor = display == ViewportDisplayMode.MATERIAL_PREVIEW || display == ViewportDisplayMode.RENDERED_PREVIEW
            val hasVertexColors = display != ViewportDisplayMode.WIREFRAME && display != ViewportDisplayMode.X_RAY
            val baseArgb = when {
                obj.kind == ObjectKind3D.LIGHT -> 0xFFF59E0BL
                obj.kind == ObjectKind3D.CAMERA -> 0xFFD4D4D4L
                useMatColor && mat != null -> mat.baseColorArgb
                else -> 0xFFC2C6CCL
            }
            val r = ((baseArgb ushr 16) and 0xFF) / 255f
            val g = ((baseArgb ushr 8) and 0xFF) / 255f
            val b = (baseArgb and 0xFF) / 255f
            val alpha = when {
                display == ViewportDisplayMode.X_RAY -> 0.42f
                useMatColor && mat != null -> mat.alpha.coerceIn(0.05f, 1f)
                else -> 1f
            }
            val metallic = if (useMatColor && mat != null) mat.metallic else 0.08f
            val roughness = if (useMatColor && mat != null) mat.roughness else 0.48f
            val useVcFloat = if (hasVertexColors) 1f else 0f

            val negScale = (obj.transform.scaleX * obj.transform.scaleY * obj.transform.scaleZ) < 0.0
            val isTransparent = display == ViewportDisplayMode.X_RAY || alpha < 0.99f
            val needsDoubleSided = negScale ||
                obj.primitiveType == PrimitiveType.PLANE ||
                obj.primitiveType == PrimitiveType.CIRCLE ||
                obj.customMesh?.doubleSided == true

            val pbrMaterialKind = when {
                isTransparent -> "xray"
                needsDoubleSided -> "ds"
                else -> "op"
            }

            val instances = batch.instances
            for (iIdx in instances.indices) {
                val inst = instances[iIdx]
                val model = inst.modelMatrix
                val isSelected = inst.isSelected
                if (isSelected && primarySelectedMatrix == null && inst.objectId == primarySelectedId) {
                    primarySelectedMatrix = model
                }

                // 1. Shaded PBR Mesh Pass
                val triIb = meshAsset.triIndexBuffer
                if (display != ViewportDisplayMode.WIREFRAME && triIb != null) {
                    val triKey = "${inst.objectId}#${inst.instanceIndex}#tri"
                    val topoKey = "${meshAsset.signature}|$pbrMaterialKind|tri"
                    val slot = acquireSlot(triKey, topoKey) {
                        val matObj = when (pbrMaterialKind) {
                            "xray" -> materials.pbrTransparent
                            "ds" -> materials.pbrDoubleSided
                            else -> materials.pbrOpaque
                        }
                        val matInst = matObj.createInstance()
                        val entity = em.create()
                        tm.create(entity)
                        RenderableManager.Builder(1)
                            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, meshAsset.vertexBuffer, triIb)
                            .material(0, matInst)
                            .boundingBox(meshAsset.boundingBox)
                            .culling(false) // Already frustum/occlusion culled accurately by LargeWorldEngine
                            .castShadows(!isTransparent && obj.kind == ObjectKind3D.MESH)
                            .receiveShadows(!isTransparent)
                            .priority(if (isTransparent) 5 else 3)
                            .build(engine, entity)
                        RenderableSlot(triKey, entity, topoKey, matInst)
                    }
                    slot.usedThisFrame = true
                    if (!slot.inScene) {
                        scene.addEntity(slot.entity)
                        slot.inScene = true
                    }
                    val tmInst = tm.getInstance(slot.entity)
                    if (tmInst != 0) tm.setTransform(tmInst, model)

                    if (slot.lastR != r || slot.lastG != g || slot.lastB != b || slot.lastA != alpha) {
                        slot.lastR = r; slot.lastG = g; slot.lastB = b; slot.lastA = alpha
                        slot.materialInstance.setParameter("baseColorFactor", Colors.RgbaType.SRGB, r, g, b, alpha)
                    }
                    if (slot.lastMetallic != metallic) {
                        slot.lastMetallic = metallic
                        slot.materialInstance.setParameter("metallicFactor", metallic)
                    }
                    if (slot.lastRoughness != roughness) {
                        slot.lastRoughness = roughness
                        slot.materialInstance.setParameter("roughnessFactor", roughness)
                    }
                    if (slot.lastUseVc != useVcFloat) {
                        slot.lastUseVc = useVcFloat
                        slot.materialInstance.setParameter("useVertexColor", useVcFloat)
                    }
                }

                // 2. Wireframe / Selection Outline Pass
                val wireIb = meshAsset.wireIndexBuffer
                val showWire = wireIb != null && (
                    display == ViewportDisplayMode.WIREFRAME ||
                        display == ViewportDisplayMode.X_RAY ||
                        isSelected ||
                        obj.kind != ObjectKind3D.MESH
                    )
                if (showWire) {
                    val nonNullWireIb = wireIb
                    val wireKey = "${inst.objectId}#${inst.instanceIndex}#wire"
                    val topoKey = "${meshAsset.signature}|wire"
                    val slot = acquireSlot(wireKey, topoKey) {
                        val matInst = materials.unlitLine.createInstance().apply {
                            setParameter("useVertexColor", 0f)
                            setDepthWrite(false)
                            setPolygonOffset(-1f, -2f)
                        }
                        val entity = em.create()
                        tm.create(entity)
                        RenderableManager.Builder(1)
                            .geometry(0, RenderableManager.PrimitiveType.LINES, meshAsset.vertexBuffer, nonNullWireIb)
                            .material(0, matInst)
                            .boundingBox(meshAsset.boundingBox)
                            .culling(false)
                            .castShadows(false)
                            .receiveShadows(false)
                            .priority(6)
                            .build(engine, entity)
                        RenderableSlot(wireKey, entity, topoKey, matInst)
                    }
                    slot.usedThisFrame = true
                    if (!slot.inScene) {
                        scene.addEntity(slot.entity)
                        slot.inScene = true
                    }
                    val tmInst = tm.getInstance(slot.entity)
                    if (tmInst != 0) tm.setTransform(tmInst, model)

                    val wr: Float
                    val wg: Float
                    val wb: Float
                    val wa: Float
                    if (isSelected && current.activeMode == Mode3D.EDIT) {
                        wr = 0.98f; wg = 0.72f; wb = 0.22f; wa = 0.94f
                    } else if (isSelected) {
                        wr = 1.0f; wg = 1.0f; wb = 1.0f; wa = 0.94f
                    } else {
                        wr = 0.78f; wg = 0.80f; wb = 0.84f; wa = 0.65f
                    }
                    if (slot.lastR != wr || slot.lastG != wg || slot.lastB != wb || slot.lastA != wa) {
                        slot.lastR = wr; slot.lastG = wg; slot.lastB = wb; slot.lastA = wa
                        slot.materialInstance.setParameter("tintColor", Colors.RgbaType.SRGB, wr, wg, wb, wa)
                    }
                }

                // 3. Edit-Mode Vertices Overlay (selected objects only)
                if (isSelected && current.activeMode == Mode3D.EDIT && current.editSelectionMode == EditSelectionMode.VERTEX) {
                    val ptsIb = meshCache.ensurePointIndexBuffer(meshAsset)
                    if (ptsIb != null) {
                        val ptsKey = "${inst.objectId}#${inst.instanceIndex}#pts"
                        val topoKey = "${meshAsset.signature}|pts"
                        val slot = acquireSlot(ptsKey, topoKey) {
                            val matInst = materials.unlitPoint.createInstance().apply {
                                setParameter("useVertexColor", 0f)
                                setParameter("tintColor", 0.96f, 0.62f, 0.04f, 1f)
                                setDepthWrite(false)
                                setDepthCulling(false)
                            }
                            val entity = em.create()
                            tm.create(entity)
                            RenderableManager.Builder(1)
                                .geometry(0, RenderableManager.PrimitiveType.POINTS, meshAsset.vertexBuffer, ptsIb)
                                .material(0, matInst)
                                .boundingBox(meshAsset.boundingBox)
                                .culling(false)
                                .castShadows(false)
                                .receiveShadows(false)
                                .priority(7)
                                .build(engine, entity)
                            RenderableSlot(ptsKey, entity, topoKey, matInst)
                        }
                        slot.usedThisFrame = true
                        if (!slot.inScene) {
                            scene.addEntity(slot.entity)
                            slot.inScene = true
                        }
                        val tmInst = tm.getInstance(slot.entity)
                        if (tmInst != 0) tm.setTransform(tmInst, model)
                    }
                }

                // 4. Normals Overlay (lazy GPU normals buffer, selected objects only)
                if (isSelected && effectiveScene.showNormals) {
                    meshCache.ensureNormalsGeometry(meshAsset, obj, current.maxSegmentsCap, batch.lodTier)
                    val nVb = meshAsset.normVertexBuffer
                    val nIb = meshAsset.normIndexBuffer
                    if (nVb != null && nIb != null && meshAsset.normIndexCount > 0) {
                        val normKey = "${inst.objectId}#${inst.instanceIndex}#norm"
                        val topoKey = "${meshAsset.signature}|norm"
                        val slot = acquireSlot(normKey, topoKey) {
                            val matInst = materials.unlitLine.createInstance().apply {
                                setParameter("useVertexColor", 1f)
                                setParameter("tintColor", 1f, 1f, 1f, 1f)
                                setDepthWrite(false)
                            }
                            val entity = em.create()
                            tm.create(entity)
                            RenderableManager.Builder(1)
                                .geometry(0, RenderableManager.PrimitiveType.LINES, nVb, nIb)
                                .material(0, matInst)
                                .boundingBox(meshAsset.boundingBox)
                                .culling(false)
                                .castShadows(false)
                                .receiveShadows(false)
                                .priority(6)
                                .build(engine, entity)
                            RenderableSlot(normKey, entity, topoKey, matInst)
                        }
                        slot.usedThisFrame = true
                        if (!slot.inScene) {
                            scene.addEntity(slot.entity)
                            slot.inScene = true
                        }
                        val tmInst = tm.getInstance(slot.entity)
                        if (tmInst != 0) tm.setTransform(tmInst, model)
                    }
                }
            }
        }

        // Remove/destroy any stale entities no longer in frame plan
        val iter = slotPool.entries.iterator()
        while (iter.hasNext()) {
            val slot = iter.next().value
            if (!slot.usedThisFrame) {
                if (slot.inScene) {
                    scene.removeEntity(slot.entity)
                    slot.inScene = false
                }
                engine.destroyEntity(slot.entity)
                engine.destroyMaterialInstance(slot.materialInstance)
                em.destroy(slot.entity)
                iter.remove()
            }
        }

        return primarySelectedMatrix to remainingUploads
    }

    private inline fun acquireSlot(
        key: String,
        topologyKey: String,
        create: () -> RenderableSlot
    ): RenderableSlot {
        val existing = slotPool[key]
        if (existing != null) {
            if (existing.topologyKey == topologyKey) return existing
            if (existing.inScene) {
                scene.removeEntity(existing.entity)
                existing.inScene = false
            }
            engine.destroyEntity(existing.entity)
            engine.destroyMaterialInstance(existing.materialInstance)
            EntityManager.get().destroy(existing.entity)
            slotPool.remove(key)
        }
        return create().also { slotPool[key] = it }
    }

    private fun updatePivotGizmo(
        current: Viewport3DRenderState,
        primarySelectedMatrix: FloatArray?,
        cameraDistance: Double
    ) {
        if (primarySelectedMatrix != null && current.activeMode == Mode3D.OBJECT) {
            ensureGizmoResources()
            val scale = (cameraDistance * 0.14).coerceIn(0.6, 500.0).toFloat()
            gizmoMatrixScratch[0] = scale; gizmoMatrixScratch[1] = 0f; gizmoMatrixScratch[2] = 0f; gizmoMatrixScratch[3] = 0f
            gizmoMatrixScratch[4] = 0f; gizmoMatrixScratch[5] = scale; gizmoMatrixScratch[6] = 0f; gizmoMatrixScratch[7] = 0f
            gizmoMatrixScratch[8] = 0f; gizmoMatrixScratch[9] = 0f; gizmoMatrixScratch[10] = scale; gizmoMatrixScratch[11] = 0f
            gizmoMatrixScratch[12] = primarySelectedMatrix[12]
            gizmoMatrixScratch[13] = primarySelectedMatrix[13]
            gizmoMatrixScratch[14] = primarySelectedMatrix[14]
            gizmoMatrixScratch[15] = 1f

            val tmInst = engine.transformManager.getInstance(gizmoEntity)
            if (tmInst != 0) engine.transformManager.setTransform(tmInst, gizmoMatrixScratch)
            if (!gizmoAdded) {
                scene.addEntity(gizmoEntity)
                gizmoAdded = true
            }
        } else if (gizmoAdded) {
            scene.removeEntity(gizmoEntity)
            gizmoAdded = false
        }
    }

    private fun postTelemetryThrottled(telemetry: WorldRenderTelemetry) {
        val now = SystemClock.uptimeMillis()
        val significantChange = telemetry.totalObjects != lastReportedObjects ||
            telemetry.visibleInstances != lastReportedVisible ||
            telemetry.rebaseCount != lastReportedRebases
        if (significantChange || now - lastTelemetryPostMs >= 250L) {
            lastTelemetryPostMs = now
            lastReportedObjects = telemetry.totalObjects
            lastReportedVisible = telemetry.visibleInstances
            lastReportedRebases = telemetry.rebaseCount
            if (pendingTelemetry.getAndSet(telemetry) == null) {
                textureView.post(dispatchTelemetryRunnable)
            }
        }
    }

    private fun buildSequentialIndexBuffer(count: Int): IndexBuffer {
        val bytes = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
        val sb = bytes.asShortBuffer()
        for (i in 0 until count) sb.put(i.toShort())
        sb.flip()
        return IndexBuffer.Builder()
            .indexCount(count)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
            .also { it.setBuffer(engine, bytes) }
    }

    private fun directFloatBuffer(arr: FloatArray, count: Int): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        buf.asFloatBuffer().apply {
            put(arr, 0, count)
            flip()
        }
        buf.position(0).limit(count * 4)
        return buf
    }

    private fun directByteBuffer(arr: ByteArray, count: Int): ByteBuffer {
        return ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder()).apply {
            put(arr, 0, count)
            flip()
        }
    }
}
