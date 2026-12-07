package com.heaven.studio.android.engine3d

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.heaven.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.studio.android.domain.model.*
import kotlin.math.sqrt

/**
 * Custom Native C++ OpenGL ES 3.0 viewport host backed by a TextureView + ANativeWindow +
 * dedicated C++ GL render thread. Preserves all clipping, HUD overlays, large-world floating origin
 * precision, instanced drawing, dynamic shadows, MSAA + FXAA, wireframe, X-ray, normals, edit-mode
 * vertex points, and selection gizmo behavior.
 */
class NativeViewportHost(
    context: Context,
    initialState: Viewport3DRenderState,
    private val onTelemetry: (WorldRenderTelemetry) -> Unit
) {
    companion object {
        private const val INT_STRIDE = 3
        private const val FLOAT_STRIDE = 15
        private const val FLAG_DRAW_TRIS = 1 shl 0
        private const val FLAG_TRANSPARENT = 1 shl 1
        private const val FLAG_DOUBLE_SIDED = 1 shl 2
        private const val FLAG_CAST_SHADOWS = 1 shl 3
        private const val FLAG_DRAW_WIRE = 1 shl 4
        private const val FLAG_DRAW_POINTS = 1 shl 5
        private const val FLAG_DRAW_NORMALS = 1 shl 6
        private const val MAX_MESH_UPLOADS_PER_FRAME = 6
    }

    val textureView: TextureView = TextureView(context).apply {
        isOpaque = true
    }

    private val largeWorldEngine = LargeWorldEngine()

    @Volatile
    private var state: Viewport3DRenderState = initialState

    @Volatile
    private var liveCamera: Camera3DState = initialState.scene.camera

    private var nativeHandle: Long = 0L
    private var nativeReady = false
    private var disposed = false
    private var paused = false
    private var surfaceAvailable = false
    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var lastRebaseNonce = initialState.manualOriginRebaseNonce
    private var frameSequence = 0L
    private var needsRender = true
    private var choreographed = false
    private var lastSubmittedNs = 0L
    private val hostCreatedNs = System.nanoTime()
    private var recordedFirstFrame = false

    // Reusable per-frame scratch buffers to avoid allocations during gestures
    private var batchSigScratch = Array(64) { "" }
    private var batchIntScratch = IntArray(64 * INT_STRIDE)
    private var batchFloatScratch = FloatArray(64 * FLOAT_STRIDE)
    private var matrixScratch = FloatArray(256 * 16)
    private var missingQueryScratch = Array(32) { "" }
    private val pendingSigOrder = ArrayList<String>(32)
    private val pendingBatchBySig = HashMap<String, InstancedDrawBatch>(32)
    private val materialLookupScratch = HashMap<String, MaterialSlot3D>(16)

    private val choreographer = Choreographer.getInstance()
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            choreographed = false
            if (disposed || paused || !surfaceAvailable || !nativeReady) return

            val minIntervalNs = if (state.fpsCap <= 30) 31_000_000L else 0L
            if (minIntervalNs > 0L && lastSubmittedNs != 0L && (frameTimeNanos - lastSubmittedNs) < minIntervalNs) {
                scheduleNextFrame()
                return
            }

            if (needsRender) {
                needsRender = false
                lastSubmittedNs = frameTimeNanos
                renderFrame()
            }

            if (needsRender || (!recordedFirstFrame && nativeHandle != 0L)) {
                scheduleNextFrame()
            }
        }
    }

    init {
        val initSpan = PerformanceDiagnostics.startSpan("NativeRenderer.InitHost")
        val libOk = NativeRendererBridge.ensureNativeLoaded()
        if (libOk) {
            nativeHandle = NativeRendererBridge.nativeCreate()
            nativeReady = nativeHandle != 0L
        }
        val initMs = PerformanceDiagnostics.endSpan(initSpan)
        PerformanceDiagnostics.recordNativeRendererInitDuration(initMs)

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                if (disposed || !nativeReady) return
                surfaceWidth = width.coerceAtLeast(1)
                surfaceHeight = height.coerceAtLeast(1)
                surfaceAvailable = true
                val surface = Surface(surfaceTexture)
                try {
                    NativeRendererBridge.nativeOnSurfaceAvailable(nativeHandle, surface)
                    NativeRendererBridge.nativeOnSurfaceResized(nativeHandle, surfaceWidth, surfaceHeight)
                } finally {
                    surface.release()
                }
                requestRender()
            }

            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                if (disposed || !nativeReady) return
                surfaceWidth = width.coerceAtLeast(1)
                surfaceHeight = height.coerceAtLeast(1)
                NativeRendererBridge.nativeOnSurfaceResized(nativeHandle, surfaceWidth, surfaceHeight)
                requestRender()
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                surfaceAvailable = false
                if (nativeReady && nativeHandle != 0L) {
                    NativeRendererBridge.nativeOnSurfaceDestroyed(nativeHandle)
                }
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
        }
    }

    fun updateStateIfChanged(newState: Viewport3DRenderState) {
        val prev = state
        if (prev == newState) return
        state = newState
        if (prev.scene.camera != newState.scene.camera) {
            liveCamera = newState.scene.camera
        }
        if (newState.manualOriginRebaseNonce != lastRebaseNonce) {
            lastRebaseNonce = newState.manualOriginRebaseNonce
            val cam = liveCamera
            largeWorldEngine.manualRebase(Vec3d(cam.targetX, cam.targetY, cam.targetZ))
        }
        requestRender()
    }

    fun updateCamera(camera: Camera3DState) {
        if (liveCamera == camera) return
        liveCamera = camera
        requestRender()
    }

    fun onPause() {
        paused = true
        if (nativeReady && nativeHandle != 0L) {
            NativeRendererBridge.nativeSetPaused(nativeHandle, true)
        }
        if (choreographed) {
            choreographer.removeFrameCallback(frameCallback)
            choreographed = false
        }
    }

    fun onResume() {
        if (disposed) return
        paused = false
        if (nativeReady && nativeHandle != 0L) {
            NativeRendererBridge.nativeSetPaused(nativeHandle, false)
        }
        requestRender()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        surfaceAvailable = false
        if (choreographed) {
            choreographer.removeFrameCallback(frameCallback)
            choreographed = false
        }
        if (nativeReady && nativeHandle != 0L) {
            NativeRendererBridge.nativeOnSurfaceDestroyed(nativeHandle)
            NativeRendererBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
            nativeReady = false
        }
    }

    private fun requestRender() {
        needsRender = true
        if (!disposed && !paused && surfaceAvailable && nativeReady) {
            scheduleNextFrame()
        }
    }

    private fun scheduleNextFrame() {
        if (!choreographed && !disposed && !paused && surfaceAvailable) {
            choreographed = true
            choreographer.postFrameCallback(frameCallback)
        }
    }

    private fun renderFrame() {
        val curState = state
        val cam = liveCamera
        val effectiveScene = if (curState.scene.camera == cam) {
            curState.scene
        } else {
            curState.scene.copy(camera = cam)
        }

        val visibleScene = if (curState.isolatedObjectIds.isNotEmpty()) {
            effectiveScene.copy(objects = effectiveScene.objects.filter { it.id in curState.isolatedObjectIds })
        } else effectiveScene

        com.heaven.studio.android.engine3d.rigging.RigRenderPoseRegistry.syncScene(
            objects = effectiveScene.objects,
            showWeightHeatmap = curState.showWeightHeatmap,
            activeWeightBoneId = curState.activeWeightBoneId
        )

        val w = surfaceWidth.coerceAtLeast(1)
        val h = surfaceHeight.coerceAtLeast(1)
        val aspect = (w.toFloat() / h.toFloat()).coerceAtLeast(0.1f)

        val plan = largeWorldEngine.planFrame(
            scene = visibleScene,
            selectedIds = curState.selectedObjectIds,
            aspect = aspect,
            adaptive = curState.adaptiveConfig
        )
        onTelemetry(plan.telemetry)

        uploadMissingMeshes(plan.batches, curState.maxSegmentsCap, effectiveScene.objects)

        val origin = plan.originState.origin
        val eyeWorld = Math3D.cameraEyeD(cam.targetX, cam.targetY, cam.targetZ, cam.yawDeg, cam.pitchDeg, cam.distance)
        val eyeRelX = (eyeWorld.x - origin.x).toFloat()
        val eyeRelY = (eyeWorld.y - origin.y).toFloat()
        val eyeRelZ = (eyeWorld.z - origin.z).toFloat()
        val targetRelX = (cam.targetX - origin.x).toFloat()
        val targetRelY = (cam.targetY - origin.y).toFloat()
        val targetRelZ = (cam.targetZ - origin.z).toFloat()

        // Key light direction (from scene LIGHT object if present, otherwise studio key angle)
        var keyDirX = -0.46f
        var keyDirY = -0.78f
        var keyDirZ = -0.42f
        val objs = effectiveScene.objects
        for (i in objs.indices) {
            val o = objs[i]
            if (o.isVisible && o.kind == ObjectKind3D.LIGHT) {
                val dx = (cam.targetX - o.transform.locX).toFloat()
                val dy = (cam.targetY - o.transform.locY).toFloat()
                val dz = (cam.targetZ - o.transform.locZ).toFloat()
                val len = sqrt(dx * dx + dy * dy + dz * dz)
                if (len > 1e-3f) {
                    keyDirX = dx / len
                    keyDirY = dy / len
                    keyDirZ = dz / len
                }
                break
            }
        }

        materialLookupScratch.clear()
        for (i in effectiveScene.materials.indices) {
            val mat = effectiveScene.materials[i]
            materialLookupScratch[mat.id] = mat
        }

        val displayMode = effectiveScene.displayMode
        val displayModeInt = when (displayMode) {
            ViewportDisplayMode.WIREFRAME -> 0
            ViewportDisplayMode.SOLID -> 1
            ViewportDisplayMode.MATERIAL_PREVIEW -> 2
            ViewportDisplayMode.RENDERED_PREVIEW -> 3
            ViewportDisplayMode.X_RAY -> 4
        }
        val qualityTierInt = when (curState.adaptiveConfig.qualityTier) {
            ViewportQuality.LOW_BATTERY -> 0
            ViewportQuality.BALANCED -> 1
            ViewportQuality.HIGH -> 2
        }

        val batches = plan.batches
        val batchCount = batches.size
        if (batchSigScratch.size < batchCount) {
            val cap = maxOf(batchCount, batchSigScratch.size * 2)
            batchSigScratch = Array(cap) { "" }
            batchIntScratch = IntArray(cap * INT_STRIDE)
            batchFloatScratch = FloatArray(cap * FLOAT_STRIDE)
        }

        var totalMatrixFloats = 0
        for (bIdx in 0 until batchCount) {
            val instCount = batches[bIdx].instances.size
            totalMatrixFloats += instCount * 16
        }
        if (matrixScratch.size < totalMatrixFloats) {
            matrixScratch = FloatArray(maxOf(totalMatrixFloats, matrixScratch.size * 2))
        }

        var matWriteCursor = 0
        for (bIdx in 0 until batchCount) {
            val batch = batches[bIdx]
            val proto = batch.prototypeObj
            val meshSig = PrimitiveMeshGenerator.meshSignature(proto, curState.maxSegmentsCap, batch.lodTier)
            batchSigScratch[bIdx] = meshSig

            val instances = batch.instances
            val instCount = instances.size
            val matOffset = matWriteCursor
            for (k in 0 until instCount) {
                val m = instances[k].modelMatrix
                System.arraycopy(m, 0, matrixScratch, matWriteCursor, 16)
                matWriteCursor += 16
            }

            val isSelected = instances.firstOrNull()?.isSelected == true
            val isMesh = proto.kind == ObjectKind3D.MESH || proto.kind == ObjectKind3D.CURVE
            val matSlot = proto.materialId?.let { materialLookupScratch[it] }
            val hasVertexColors = proto.customMesh?.vertexColors != null ||
                (com.heaven.studio.android.engine3d.rigging.RigRenderPoseRegistry.showWeightHeatmap && proto.rigBinding != null)

            val drawTris = isMesh && displayMode != ViewportDisplayMode.WIREFRAME
            val matAlpha = (matSlot?.alpha ?: 1.0f).coerceIn(0.05f, 1.0f)
            val isXRay = displayMode == ViewportDisplayMode.X_RAY
            val isTransparent = isXRay || matAlpha < 0.99f
            val doubleSided = isXRay ||
                proto.primitiveType == PrimitiveType.PLANE ||
                proto.primitiveType == PrimitiveType.GRID ||
                proto.primitiveType == PrimitiveType.CIRCLE ||
                proto.customMesh?.doubleSided == true
            val castShadows = drawTris && !isTransparent
            val drawWire = !isMesh ||
                displayMode == ViewportDisplayMode.WIREFRAME ||
                isXRay ||
                isSelected
            val drawPoints = isMesh &&
                isSelected &&
                curState.activeMode == Mode3D.EDIT &&
                curState.editSelectionMode == EditSelectionMode.VERTEX
            val drawNormals = isMesh && effectiveScene.showNormals

            var flags = 0
            if (drawTris) flags = flags or FLAG_DRAW_TRIS
            if (isTransparent) flags = flags or FLAG_TRANSPARENT
            if (doubleSided) flags = flags or FLAG_DOUBLE_SIDED
            if (castShadows) flags = flags or FLAG_CAST_SHADOWS
            if (drawWire) flags = flags or FLAG_DRAW_WIRE
            if (drawPoints) flags = flags or FLAG_DRAW_POINTS
            if (drawNormals) flags = flags or FLAG_DRAW_NORMALS

            val iBase = bIdx * INT_STRIDE
            batchIntScratch[iBase] = instCount
            batchIntScratch[iBase + 1] = matOffset
            batchIntScratch[iBase + 2] = flags

            val argb = when {
                displayMode == ViewportDisplayMode.SOLID -> matSlot?.baseColorArgb ?: 0xFFC2C6CE
                else -> matSlot?.baseColorArgb ?: 0xFFB8BEC8
            }
            val baseR = ((argb shr 16) and 0xFF) / 255.0f
            val baseG = ((argb shr 8) and 0xFF) / 255.0f
            val baseB = (argb and 0xFF) / 255.0f
            val alphaOut = if (isXRay) 0.36f else matAlpha

            val metallicOut: Float
            val roughnessOut: Float
            val emR: Float
            val emG: Float
            val emB: Float
            if (displayMode == ViewportDisplayMode.MATERIAL_PREVIEW || displayMode == ViewportDisplayMode.RENDERED_PREVIEW) {
                metallicOut = (matSlot?.metallic ?: 0.08f).coerceIn(0f, 1f)
                roughnessOut = (matSlot?.roughness ?: 0.48f).coerceIn(0.08f, 1f)
                val eStrength = (matSlot?.emissionStrength ?: 0f).coerceAtLeast(0f)
                val eArgb = matSlot?.emissionArgb ?: 0xFF000000
                emR = (((eArgb shr 16) and 0xFF) / 255.0f) * eStrength
                emG = (((eArgb shr 8) and 0xFF) / 255.0f) * eStrength
                emB = ((eArgb and 0xFF) / 255.0f) * eStrength
            } else {
                metallicOut = 0.05f
                roughnessOut = 0.56f
                emR = 0f
                emG = 0f
                emB = 0f
            }

            val wireR: Float
            val wireG: Float
            val wireB: Float
            val wireA: Float
            when {
                isSelected -> {
                    wireR = 1.0f; wireG = 0.68f; wireB = 0.16f; wireA = 0.96f
                }
                proto.kind == ObjectKind3D.LIGHT -> {
                    wireR = 1.0f; wireG = 0.88f; wireB = 0.38f; wireA = 0.95f
                }
                proto.kind == ObjectKind3D.CAMERA -> {
                    wireR = 0.45f; wireG = 0.78f; wireB = 1.0f; wireA = 0.95f
                }
                displayMode == ViewportDisplayMode.WIREFRAME -> {
                    wireR = 0.84f; wireG = 0.86f; wireB = 0.90f; wireA = 0.92f
                }
                else -> {
                    wireR = 0.68f; wireG = 0.74f; wireB = 0.82f; wireA = 0.60f
                }
            }

            val fBase = bIdx * FLOAT_STRIDE
            batchFloatScratch[fBase + 0] = baseR
            batchFloatScratch[fBase + 1] = baseG
            batchFloatScratch[fBase + 2] = baseB
            batchFloatScratch[fBase + 3] = alphaOut
            batchFloatScratch[fBase + 4] = metallicOut
            batchFloatScratch[fBase + 5] = roughnessOut
            batchFloatScratch[fBase + 6] = emR
            batchFloatScratch[fBase + 7] = emG
            batchFloatScratch[fBase + 8] = emB
            batchFloatScratch[fBase + 9] = if (hasVertexColors && displayMode != ViewportDisplayMode.SOLID) 1.0f else 0.0f
            batchFloatScratch[fBase + 10] = wireR
            batchFloatScratch[fBase + 11] = wireG
            batchFloatScratch[fBase + 12] = wireB
            batchFloatScratch[fBase + 13] = wireA
            batchFloatScratch[fBase + 14] = 0f
        }

        // Compute selection pivot gizmo centroid in origin-relative coordinates
        var showGizmo = false
        var gizmoX = 0f
        var gizmoY = 0f
        var gizmoZ = 0f
        if (curState.selectedObjectIds.isNotEmpty()) {
            var sumX = 0.0
            var sumY = 0.0
            var sumZ = 0.0
            var count = 0
            for (i in objs.indices) {
                val o = objs[i]
                if (o.id in curState.selectedObjectIds && o.isVisible) {
                    sumX += o.transform.locX - origin.x
                    sumY += o.transform.locY - origin.y
                    sumZ += o.transform.locZ - origin.z
                    count++
                }
            }
            if (count > 0) {
                showGizmo = true
                gizmoX = (sumX / count).toFloat()
                gizmoY = (sumY / count).toFloat()
                gizmoZ = (sumZ / count).toFloat()
            }
        }
        val gizmoScale = (cam.distance * 0.14).coerceIn(0.45, 45.0).toFloat()

        val bgArgb = if (effectiveScene.environment.transparentBackground) 0xFF202226 else effectiveScene.environment.backgroundArgb
        val bgR = ((bgArgb shr 16) and 0xFF) / 255.0f
        val bgG = ((bgArgb shr 8) and 0xFF) / 255.0f
        val bgB = (bgArgb and 0xFF) / 255.0f

        val submittedSigs = if (batchCount == batchSigScratch.size) {
            batchSigScratch
        } else {
            Array(batchCount) { idx -> batchSigScratch[idx] }
        }

        frameSequence++
        NativeRendererBridge.nativeSubmitFrame(
            handle = nativeHandle,
            sequence = frameSequence,
            qualityTier = qualityTierInt,
            displayMode = displayModeInt,
            resolutionScale = curState.resolutionScale,
            bgR = bgR,
            bgG = bgG,
            bgB = bgB,
            viewMatrix = plan.viewMatrix,
            projMatrix = plan.projMatrix,
            eyeX = eyeRelX,
            eyeY = eyeRelY,
            eyeZ = eyeRelZ,
            targetRelX = targetRelX,
            targetRelY = targetRelY,
            targetRelZ = targetRelZ,
            targetWorldX = cam.targetX,
            targetWorldZ = cam.targetZ,
            originX = origin.x,
            originY = origin.y,
            originZ = origin.z,
            camDistance = cam.distance,
            keyDirX = keyDirX,
            keyDirY = keyDirY,
            keyDirZ = keyDirZ,
            ambientStrength = effectiveScene.environment.ambientStrength,
            showGrid = effectiveScene.showGrid,
            showAxes = effectiveScene.showAxes,
            showGizmo = showGizmo,
            gizmoX = gizmoX,
            gizmoY = gizmoY,
            gizmoZ = gizmoZ,
            gizmoScale = gizmoScale,
            meshCacheLimit = curState.adaptiveConfig.meshCacheLimit,
            batchMeshSigs = submittedSigs,
            batchIntParams = batchIntScratch,
            batchIntStride = INT_STRIDE,
            batchFloatParams = batchFloatScratch,
            batchFloatStride = FLOAT_STRIDE,
            instanceMatrices = matrixScratch,
            instanceMatricesFloatCount = totalMatrixFloats
        )

        if (!recordedFirstFrame && NativeRendererBridge.nativeHasPresentedFirstFrame(nativeHandle)) {
            recordedFirstFrame = true
            val latencyMs = ((System.nanoTime() - hostCreatedNs) / 1_000_000L).coerceAtLeast(0L)
            PerformanceDiagnostics.record3DFirstFrameLatency(latencyMs)
        }
    }

    private fun uploadMissingMeshes(
        batches: List<InstancedDrawBatch>,
        maxSegmentsCap: Int,
        sceneObjects: List<SceneObject3D>
    ) {
        if (batches.isEmpty() || !nativeReady || nativeHandle == 0L) return
        pendingSigOrder.clear()
        pendingBatchBySig.clear()
        for (i in batches.indices) {
            val batch = batches[i]
            val sig = PrimitiveMeshGenerator.meshSignature(batch.prototypeObj, maxSegmentsCap, batch.lodTier)
            if (!pendingBatchBySig.containsKey(sig)) {
                pendingSigOrder.add(sig)
                pendingBatchBySig[sig] = batch
            }
        }
        val queryCount = pendingSigOrder.size
        if (queryCount == 0) return

        val queryArr = if (missingQueryScratch.size == queryCount) {
            for (i in 0 until queryCount) missingQueryScratch[i] = pendingSigOrder[i]
            missingQueryScratch
        } else {
            Array(queryCount) { idx -> pendingSigOrder[idx] }
        }

        val missingFlags = NativeRendererBridge.nativeFindMissingMeshes(nativeHandle, queryArr)
        val lookup: (String) -> SceneObject3D? = { targetId -> sceneObjects.firstOrNull { it.id == targetId } }
        var uploads = 0
        for (i in 0 until minOf(queryCount, missingFlags.size)) {
            if (!missingFlags[i]) continue
            if (uploads >= MAX_MESH_UPLOADS_PER_FRAME) {
                needsRender = true
                break
            }
            val sig = pendingSigOrder[i]
            val batch = pendingBatchBySig[sig] ?: continue
            val mesh = PrimitiveMeshGenerator.generateForObject(
                obj = batch.prototypeObj,
                maxSegmentsCap = maxSegmentsCap,
                lodTier = batch.lodTier,
                sceneLookup = lookup
            )
            NativeRendererBridge.nativeUploadMesh(
                handle = nativeHandle,
                signature = sig,
                vertices = mesh.vertices,
                normals = mesh.normals,
                vertexColors = mesh.vertexColors,
                triIndices = mesh.triangleIndices,
                wireIndices = mesh.wireIndices
            )
            uploads++
        }
    }
}
