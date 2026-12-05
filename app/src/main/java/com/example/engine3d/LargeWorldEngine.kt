package com.example.engine3d

import com.example.domain.model.*
import kotlin.math.*

enum class LodTier(val label: String, val segmentScale: Float) {
    LOD0_HIGH("LOD0", 1.0f),
    LOD1_MEDIUM("LOD1", 0.55f),
    LOD2_LOW("LOD2", 0.30f),
    LOD3_PROXY_BOX("LOD3 Proxy", 0.0f)
}

data class ChunkCoord(val cx: Int, val cy: Int, val cz: Int)

data class WorldOriginState(
    val origin: Vec3d = Vec3d(0.0, 0.0, 0.0),
    val rebaseCount: Int = 0
)

object FloatingOriginManager {
    fun rebaseIfNeeded(
        current: WorldOriginState,
        cameraTarget: Vec3d,
        thresholdMeters: Double,
        enabled: Boolean
    ): WorldOriginState {
        if (!enabled) {
            return if (current.origin.lengthSquared() == 0.0) current
            else WorldOriginState(Vec3d(0.0, 0.0, 0.0), current.rebaseCount)
        }
        val delta = cameraTarget - current.origin
        val safeThreshold = thresholdMeters.coerceAtLeast(64.0)
        return if (delta.length() > safeThreshold) {
            WorldOriginState(
                origin = cameraTarget,
                rebaseCount = current.rebaseCount + 1
            )
        } else {
            current
        }
    }

    fun rebaseToTarget(current: WorldOriginState, target: Vec3d): WorldOriginState =
        WorldOriginState(origin = target, rebaseCount = current.rebaseCount + 1)
}

data class AdaptiveScalabilityConfig(
    val maxRenderDistanceMeters: Double,
    val maxLoadedChunks: Int,
    val maxDrawInstancesPerFrame: Int,
    val lodMultiplier: Float,
    val meshCacheLimit: Int,
    val qualityTier: ViewportQuality
) {
    companion object {
        fun fromDevice(
            capabilities: DeviceCapabilities?,
            selectedQuality: ViewportQuality,
            customRenderDistanceMeters: Double?
        ): AdaptiveScalabilityConfig {
            val effectiveTier = when {
                capabilities == null -> selectedQuality
                capabilities.isLowRamDevice && selectedQuality == ViewportQuality.HIGH -> ViewportQuality.BALANCED
                else -> selectedQuality
            }
            val baseConfig = when (effectiveTier) {
                ViewportQuality.LOW_BATTERY -> AdaptiveScalabilityConfig(
                    maxRenderDistanceMeters = 2_500.0,
                    maxLoadedChunks = 64,
                    maxDrawInstancesPerFrame = 384,
                    lodMultiplier = 0.70f,
                    meshCacheLimit = 24,
                    qualityTier = effectiveTier
                )
                ViewportQuality.BALANCED -> AdaptiveScalabilityConfig(
                    maxRenderDistanceMeters = 15_000.0,
                    maxLoadedChunks = 192,
                    maxDrawInstancesPerFrame = 1_536,
                    lodMultiplier = 1.0f,
                    meshCacheLimit = 48,
                    qualityTier = effectiveTier
                )
                ViewportQuality.HIGH -> AdaptiveScalabilityConfig(
                    maxRenderDistanceMeters = 100_000.0,
                    maxLoadedChunks = 512,
                    maxDrawInstancesPerFrame = 4_096,
                    lodMultiplier = 1.45f,
                    meshCacheLimit = 96,
                    qualityTier = effectiveTier
                )
            }
            return if (customRenderDistanceMeters != null && customRenderDistanceMeters > 10.0) {
                baseConfig.copy(maxRenderDistanceMeters = customRenderDistanceMeters)
            } else {
                baseConfig
            }
        }
    }
}

data class WorldRenderTelemetry(
    val worldOrigin: Vec3d = Vec3d(0.0, 0.0, 0.0),
    val rebaseCount: Int = 0,
    val cameraDistanceMeters: Double = 7.5,
    val adaptiveRenderDistanceMeters: Double = 15_000.0,
    val chunkSizeMeters: Double = 256.0,
    val totalActiveChunks: Int = 0,
    val loadedChunkCount: Int = 0,
    val unloadedChunkCount: Int = 0,
    val totalObjects: Int = 0,
    val totalInstances: Int = 0,
    val visibleObjects: Int = 0,
    val visibleInstances: Int = 0,
    val culledByDistanceOrChunk: Int = 0,
    val culledByFrustum: Int = 0,
    val culledByOcclusion: Int = 0,
    val drawCalls: Int = 0,
    val instancedBatches: Int = 0,
    val lod0Count: Int = 0,
    val lod1Count: Int = 0,
    val lod2Count: Int = 0,
    val lod3ProxyCount: Int = 0
)

data class InstanceTransformEntry(
    val objectId: String,
    val instanceIndex: Int,
    val worldPos: Vec3d,
    val relPos: Vec3,
    val boundingRadius: Float,
    val isSelected: Boolean,
    val modelMatrix: FloatArray
)

data class InstancedDrawBatch(
    val batchKey: String,
    val prototypeObj: SceneObject3D,
    val lodTier: LodTier,
    val instances: List<InstanceTransformEntry>
)

data class LargeWorldFramePlan(
    val originState: WorldOriginState,
    val frustum: FrustumPlanes,
    val nearPlane: Float,
    val farPlane: Float,
    val vpMatrix: FloatArray,
    val batches: List<InstancedDrawBatch>,
    val telemetry: WorldRenderTelemetry
)

class LargeWorldEngine {

    private var originState = WorldOriginState()
    private val loadedChunks = LinkedHashMap<ChunkCoord, Long>(128, 0.75f, true)
    private var frameCounter = 0L

    fun currentOrigin(): WorldOriginState = originState

    fun manualRebase(target: Vec3d) {
        originState = FloatingOriginManager.rebaseToTarget(originState, target)
    }

    fun chunkFor(pos: Vec3d, chunkSizeMeters: Double): ChunkCoord {
        val cs = chunkSizeMeters.coerceAtLeast(16.0)
        return ChunkCoord(
            cx = floor(pos.x / cs).toInt(),
            cy = floor(pos.y / cs).toInt(),
            cz = floor(pos.z / cs).toInt()
        )
    }

    fun selectLodTier(
        distanceMeters: Double,
        boundingRadius: Double,
        lodBias: Float,
        adaptive: AdaptiveScalabilityConfig,
        lodEnabled: Boolean
    ): LodTier {
        if (!lodEnabled) return LodTier.LOD0_HIGH
        val effectiveRadius = (boundingRadius * lodBias.coerceAtLeast(0.1f) * adaptive.lodMultiplier).coerceAtLeast(0.25)
        val ratio = distanceMeters / effectiveRadius
        return when {
            ratio < 18.0 -> LodTier.LOD0_HIGH
            ratio < 60.0 -> LodTier.LOD1_MEDIUM
            ratio < 180.0 -> LodTier.LOD2_LOW
            else -> LodTier.LOD3_PROXY_BOX
        }
    }

    fun planFrame(
        scene: Workspace3DDocument,
        selectedIds: Set<String>,
        aspect: Float,
        adaptive: AdaptiveScalabilityConfig
    ): LargeWorldFramePlan {
        frameCounter++
        val cam = scene.camera
        val lw = scene.largeWorld
        val camTarget = Vec3d(cam.targetX, cam.targetY, cam.targetZ)

        originState = FloatingOriginManager.rebaseIfNeeded(
            current = originState,
            cameraTarget = camTarget,
            thresholdMeters = lw.originRebaseThresholdMeters,
            enabled = lw.floatingOriginEnabled
        )

        val origin = originState.origin
        val eyeWorld = Math3D.cameraEyeD(cam.targetX, cam.targetY, cam.targetZ, cam.yawDeg, cam.pitchDeg, cam.distance)
        val eyeRel = (eyeWorld - origin).toVec3()
        val targetRel = (camTarget - origin).toVec3()

        val (nearP, farP) = Math3D.computeDynamicNearFar(cam.distance, adaptive.maxRenderDistanceMeters)
        val view = Math3D.lookAt(eyeRel, targetRel, Vec3(0f, 1f, 0f))
        val proj = if (cam.projection == ProjectionMode.PERSPECTIVE) {
            Math3D.perspective(cam.fovDeg, aspect, nearP, farP)
        } else {
            val h = cam.orthoScale.toFloat()
            Math3D.ortho(h * aspect, h, nearP, farP)
        }
        val vp = Math3D.multiply(proj, view)
        val frustum = Math3D.extractFrustumPlanes(vp)

        val chunkSize = lw.chunkSizeMeters.coerceAtLeast(16.0)
        val activeChunks = HashSet<ChunkCoord>()
        val loadedThisFrame = HashSet<ChunkCoord>()

        data class Candidate(
            val obj: SceneObject3D,
            val instanceIdx: Int,
            val worldPos: Vec3d,
            val relPos: Vec3,
            val radius: Float,
            val camDist: Double,
            val lod: LodTier,
            val isSelected: Boolean
        )

        val candidates = ArrayList<Candidate>(scene.objects.size)
        var totalInstances = 0
        var culledDistance = 0
        var culledFrustum = 0
        var culledOcclusion = 0

        for (obj in scene.objects) {
            if (!obj.isVisible) continue
            val isSelected = obj.id in selectedIds
            val radiusD = PrimitiveMeshGenerator.estimateBoundingRadius(obj)
            val radiusF = radiusD.toFloat()
            val instCount = if (lw.gpuInstancingEnabled) obj.instanceCount.coerceIn(1, 256) else 1
            val cols = ceil(sqrt(instCount.toDouble())).toInt().coerceAtLeast(1)

            for (i in 0 until instCount) {
                totalInstances++
                if (totalInstances > adaptive.maxDrawInstancesPerFrame && !isSelected) {
                    culledDistance++
                    continue
                }
                val gx = i % cols
                val gz = i / cols
                val worldPos = Vec3d(
                    obj.transform.locX + gx * obj.instanceSpacing,
                    obj.transform.locY,
                    obj.transform.locZ + gz * obj.instanceSpacing
                )
                val chunk = chunkFor(worldPos, chunkSize)
                activeChunks.add(chunk)

                val camDist = (worldPos - eyeWorld).length()
                // Chunk / render-distance streaming & culling (selected objects always remain streamable/visible)
                if (!isSelected && camDist - radiusD > adaptive.maxRenderDistanceMeters) {
                    culledDistance++
                    continue
                }
                loadedChunks[chunk] = frameCounter
                loadedThisFrame.add(chunk)

                val relPos = (worldPos - origin).toVec3()
                // Frustum culling against bounding sphere in floating-origin relative space
                if (lw.frustumCullingEnabled && !isSelected) {
                    if (!frustum.intersectsSphere(relPos.x, relPos.y, relPos.z, radiusF)) {
                        culledFrustum++
                        continue
                    }
                }

                val lod = selectLodTier(camDist, radiusD, obj.lodBias, adaptive, lw.lodEnabled)
                candidates += Candidate(
                    obj = obj,
                    instanceIdx = i,
                    worldPos = worldPos,
                    relPos = relPos,
                    radius = radiusF,
                    camDist = camDist,
                    lod = lod,
                    isSelected = isSelected
                )
            }
        }

        // Enforce LRU chunk budget eviction for memory efficiency
        while (loadedChunks.size > adaptive.maxLoadedChunks) {
            val eldest = loadedChunks.keys.firstOrNull() ?: break
            loadedChunks.remove(eldest)
        }

        // Conservative front-to-back Occlusion Culling:
        // Large foreground opaque meshes occlude tiny distant objects fully inside their angular cone
        candidates.sortBy { it.camDist }
        data class Occluder(val dir: Vec3, val dist: Double, val halfSin: Double)
        val occluders = ArrayList<Occluder>(16)
        val surviving = ArrayList<Candidate>(candidates.size)

        for (c in candidates) {
            var occluded = false
            if (lw.occlusionCullingEnabled && !c.isSelected && scene.displayMode != ViewportDisplayMode.WIREFRAME && scene.displayMode != ViewportDisplayMode.X_RAY && occluders.isNotEmpty()) {
                val toC = c.relPos - eyeRel
                val cDist = c.camDist.coerceAtLeast(0.01)
                val cDir = toC.normalized()
                val cAngSin = (c.radius / cDist).coerceAtMost(0.95)
                for (occ in occluders) {
                    if (cDist > occ.dist + c.radius) {
                        val dot = cDir.dot(occ.dir).toDouble().coerceIn(-1.0, 1.0)
                        val sepSin = sqrt((1.0 - dot * dot).coerceAtLeast(0.0))
                        if (dot > 0.0 && sepSin + cAngSin < occ.halfSin * 0.72) {
                            occluded = true
                            break
                        }
                    }
                }
            }
            if (occluded) {
                culledOcclusion++
                continue
            }
            surviving += c
            if (c.obj.kind == ObjectKind3D.MESH && c.obj.primitiveType != PrimitiveType.CIRCLE && c.obj.primitiveType != PrimitiveType.PLANE && occluders.size < 16) {
                val ang = (c.radius / c.camDist.coerceAtLeast(0.1))
                if (ang > 0.08) {
                    occluders += Occluder((c.relPos - eyeRel).normalized(), c.camDist, ang.coerceAtMost(0.9))
                }
            }
        }

        // Batch surviving instances by (meshSignature, lodTier) for shared-VBO GPU instanced draws
        val batchMap = LinkedHashMap<String, MutableList<InstanceTransformEntry>>()
        val protoMap = HashMap<String, SceneObject3D>()
        var lod0 = 0; var lod1 = 0; var lod2 = 0; var lod3 = 0
        val visibleObjIds = HashSet<String>()

        for (c in surviving) {
            visibleObjIds.add(c.obj.id)
            when (c.lod) {
                LodTier.LOD0_HIGH -> lod0++
                LodTier.LOD1_MEDIUM -> lod1++
                LodTier.LOD2_LOW -> lod2++
                LodTier.LOD3_PROXY_BOX -> lod3++
            }
            val meshKey = PrimitiveMeshGenerator.meshSignature(c.obj, adaptive.qualityTier.maxSegments, c.lod)
            val batchKey = "$meshKey|${c.obj.materialId}|${c.obj.kind}|${c.isSelected}"
            val model = Math3D.trsMatrixRelative(
                c.worldPos.x, c.worldPos.y, c.worldPos.z,
                origin,
                c.obj.transform.rotX, c.obj.transform.rotY, c.obj.transform.rotZ,
                c.obj.transform.scaleX, c.obj.transform.scaleY, c.obj.transform.scaleZ
            )
            protoMap[batchKey] = c.obj
            batchMap.getOrPut(batchKey) { ArrayList() }.add(
                InstanceTransformEntry(
                    objectId = c.obj.id,
                    instanceIndex = c.instanceIdx,
                    worldPos = c.worldPos,
                    relPos = c.relPos,
                    boundingRadius = c.radius,
                    isSelected = c.isSelected,
                    modelMatrix = model
                )
            )
        }

        val batches = batchMap.entries.map { (key, list) ->
            val proto = protoMap.getValue(key)
            val lod = surviving.first { it.obj.id == proto.id }.lod
            InstancedDrawBatch(key, proto, lod, list)
        }

        val unloadedCount = (activeChunks.size - loadedThisFrame.size).coerceAtLeast(0)
        val telemetry = WorldRenderTelemetry(
            worldOrigin = origin,
            rebaseCount = originState.rebaseCount,
            cameraDistanceMeters = cam.distance,
            adaptiveRenderDistanceMeters = adaptive.maxRenderDistanceMeters,
            chunkSizeMeters = chunkSize,
            totalActiveChunks = activeChunks.size,
            loadedChunkCount = loadedThisFrame.size,
            unloadedChunkCount = unloadedCount,
            totalObjects = scene.objects.count { it.isVisible },
            totalInstances = totalInstances,
            visibleObjects = visibleObjIds.size,
            visibleInstances = surviving.size,
            culledByDistanceOrChunk = culledDistance,
            culledByFrustum = culledFrustum,
            culledByOcclusion = culledOcclusion,
            drawCalls = surviving.size,
            instancedBatches = batches.size,
            lod0Count = lod0,
            lod1Count = lod1,
            lod2Count = lod2,
            lod3ProxyCount = lod3
        )

        return LargeWorldFramePlan(
            originState = originState,
            frustum = frustum,
            nearPlane = nearP,
            farPlane = farP,
            vpMatrix = vp,
            batches = batches,
            telemetry = telemetry
        )
    }
}
