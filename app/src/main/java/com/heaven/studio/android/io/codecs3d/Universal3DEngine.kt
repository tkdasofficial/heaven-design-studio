package com.heaven.studio.android.io.codecs3d

import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.PrimitiveMeshGenerator
import com.heaven.studio.android.io.*
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Facade routing every 3D format to its real parser/exporter and bridging UniversalScene3D
 * seamlessly to/from HEAVEN STUDIO ProjectDocument (meshes, UVs, hierarchy, materials, keyframes).
 */
object Universal3DEngine {

    private const val MAX_VERTS_SHORT = 24_000
    private const val MAX_TRIS = 32_000

    fun importScene3D(
        format: FileFormatId,
        bytes: ByteArray,
        fileName: String,
        options: ImportOptions = ImportOptions()
    ): UniversalScene3D {
        return when (format) {
            FileFormatId.GLB -> GltfGlbCodec.importGlb(bytes, fileName, isVrm = false)
            FileFormatId.VRM -> if (bytes.size >= 4 && bytes[0] == 0x67.toByte() && bytes[1] == 0x6C.toByte() && bytes[2] == 0x54.toByte() && bytes[3] == 0x46.toByte()) {
                GltfGlbCodec.importGlb(bytes, fileName, isVrm = true)
            } else {
                GltfGlbCodec.importGltf(bytes, fileName, options.siblingFiles)
            }
            FileFormatId.GLTF -> GltfGlbCodec.importGltf(bytes, fileName, options.siblingFiles)
            FileFormatId.OBJ -> ObjMtlCodec.importObj(bytes, fileName, options.siblingFiles)
            FileFormatId.STL -> StlPlyCodec.importStl(bytes, fileName)
            FileFormatId.PLY -> StlPlyCodec.importPly(bytes, fileName)
            FileFormatId.DAE -> ColladaX3dAmf3mfCodec.importDae(bytes, fileName, options.siblingFiles)
            FileFormatId.X3D -> ColladaX3dAmf3mfCodec.importX3d(bytes, fileName)
            FileFormatId.AMF -> ColladaX3dAmf3mfCodec.importAmf(bytes, fileName)
            FileFormatId.FMT_3MF -> ColladaX3dAmf3mfCodec.import3mf(bytes, fileName)
            FileFormatId.FMT_3DS -> Fbx3dsCodec.import3ds(bytes, fileName)
            FileFormatId.FBX -> Fbx3dsCodec.importFbx(bytes, fileName)
            FileFormatId.USD, FileFormatId.USDA -> UsdAndCadInspector.importUsda(bytes, fileName)
            FileFormatId.USDC -> UsdAndCadInspector.inspectUsdc(bytes, fileName)
            FileFormatId.USDZ -> UsdAndCadInspector.importUsdz(bytes, fileName)
            FileFormatId.STEP -> UsdAndCadInspector.inspectStep(bytes, fileName)
            FileFormatId.IGES -> UsdAndCadInspector.inspectIges(bytes, fileName)
            FileFormatId.BLEND -> UsdAndCadInspector.inspectBlend(bytes, fileName)
            else -> throw IllegalArgumentException("Format '${format.label}' is not a 3D model format.")
        }.also { scene ->
            if (scene.meshes.isEmpty()) {
                throw IllegalArgumentException("No valid 3D mesh geometry was found in '$fileName'.")
            }
        }
    }

    fun exportScene3D(
        scene: UniversalScene3D,
        format: FileFormatId,
        baseName: String,
        options: ExportOptions3D = ExportOptions3D()
    ): UniversalExportOutput {
        if (!format.canExport || format.category != IoAssetCategory.MODEL_3D) {
            throw IllegalArgumentException("Export to ${format.label} is not supported (${format.capabilitySummary}).")
        }
        return when (format) {
            FileFormatId.GLB -> GltfGlbCodec.exportGltfOrGlb(scene, baseName, FileFormatId.GLB, options)
            FileFormatId.GLTF -> GltfGlbCodec.exportGltfOrGlb(scene, baseName, FileFormatId.GLTF, options)
            FileFormatId.VRM -> GltfGlbCodec.exportGltfOrGlb(scene, baseName, FileFormatId.VRM, options)
            FileFormatId.OBJ -> ObjMtlCodec.exportObj(scene, baseName, options)
            FileFormatId.STL -> StlPlyCodec.exportStl(scene, baseName, options)
            FileFormatId.PLY -> StlPlyCodec.exportPly(scene, baseName, options)
            FileFormatId.DAE -> ColladaX3dAmf3mfCodec.exportDae(scene, baseName, options)
            FileFormatId.X3D -> ColladaX3dAmf3mfCodec.exportX3d(scene, baseName, options)
            FileFormatId.AMF -> ColladaX3dAmf3mfCodec.exportAmf(scene, baseName, options)
            FileFormatId.FMT_3MF -> ColladaX3dAmf3mfCodec.export3mf(scene, baseName, options)
            FileFormatId.FMT_3DS -> Fbx3dsCodec.export3ds(scene, baseName, options)
            FileFormatId.FBX -> Fbx3dsCodec.exportFbx(scene, baseName, options)
            FileFormatId.USD, FileFormatId.USDA -> UsdAndCadInspector.exportUsda(scene, baseName, options)
            FileFormatId.USDZ -> UsdAndCadInspector.exportUsdz(scene, baseName, options)
            else -> throw IllegalArgumentException("Export to ${format.label} is unsupported.")
        }
    }

    fun toProjectDocument(
        scene: UniversalScene3D,
        projectName: String,
        replaceExistingId: String? = null,
        autoNormalize: Boolean = true
    ): ProjectDocument {
        val now = System.currentTimeMillis()
        val materials = if (scene.materials.isEmpty()) {
            listOf(MaterialSlot3D("mat_imp_0", "Imported Surface", baseColorArgb = 0xFFC2C8D0L))
        } else {
            scene.materials.mapIndexed { idx, m -> TextureAndMaterialSystem.toMaterialSlot3D(m, idx) }
        }

        // Shared bounding box normalization so multi-mesh hierarchy stays aligned in studio viewport
        val (centerX, centerY, centerZ, normScale, maxRadius) = computeSceneNormalization(scene.meshes, autoNormalize)
        val meshIndexToObject = HashMap<Int, SceneObject3D>()
        val objects = ArrayList<SceneObject3D>()

        // Create scene objects preserving node hierarchy when available
        if (scene.nodes.isNotEmpty() && scene.nodes.any { it.meshIndices.isNotEmpty() }) {
            scene.nodes.forEachIndexed { nIdx, node ->
                if (node.meshIndices.isEmpty()) {
                    objects += SceneObject3D(
                        id = node.id,
                        name = node.name,
                        kind = ObjectKind3D.EMPTY,
                        parentId = node.parentId,
                        transform = Transform3D(
                            node.translation[0] * normScale,
                            node.translation[1] * normScale,
                            node.translation[2] * normScale,
                            node.rotationEulerDeg[0], node.rotationEulerDeg[1], node.rotationEulerDeg[2],
                            node.scale[0], node.scale[1], node.scale[2]
                        )
                    )
                } else {
                    node.meshIndices.forEachIndexed { subIdx, meshIdx ->
                        val um = scene.meshes.getOrNull(meshIdx) ?: return@forEachIndexed
                        val custom = toCustomMeshData(um, scene.sourceFormat, centerX, centerY, centerZ, normScale)
                        val objId = if (subIdx == 0) node.id else "${node.id}_m$meshIdx"
                        val matId = materials.getOrNull(um.materialIndex)?.id ?: materials.first().id
                        val obj = SceneObject3D(
                            id = objId,
                            name = if (node.meshIndices.size > 1) um.name else node.name,
                            kind = ObjectKind3D.MESH,
                            parentId = node.parentId,
                            materialId = matId,
                            transform = Transform3D(
                                node.translation[0] * normScale,
                                node.translation[1] * normScale,
                                node.translation[2] * normScale,
                                node.rotationEulerDeg[0], node.rotationEulerDeg[1], node.rotationEulerDeg[2],
                                node.scale[0], node.scale[1], node.scale[2]
                            ),
                            customMesh = custom
                        )
                        objects += obj
                        meshIndexToObject[meshIdx] = obj
                    }
                }
            }
        } else {
            scene.meshes.forEachIndexed { idx, um ->
                val custom = toCustomMeshData(um, scene.sourceFormat, centerX, centerY, centerZ, normScale)
                val matId = materials.getOrNull(um.materialIndex)?.id ?: materials.first().id
                objects += SceneObject3D(
                    id = "obj_imp_$idx",
                    name = um.name.ifBlank { "Mesh_${idx + 1}" },
                    kind = ObjectKind3D.MESH,
                    materialId = matId,
                    customMesh = custom
                )
            }
        }

        // Keyframes from imported animation tracks
        val keyframes = ArrayList<Keyframe3D>()
        val clips = if (scene.animations.isNotEmpty()) {
            scene.animations.mapIndexed { idx, clip ->
                val endF = (clip.durationSec * 24f).roundToInt().coerceAtLeast(24)
                clip.tracks.take(16).forEach { track ->
                    if (track.property == "translation" && track.componentsPerSample >= 3) {
                        for (k in track.timesSec.indices) {
                            val f = (track.timesSec[k] * 24f).roundToInt().coerceAtLeast(1)
                            keyframes += Keyframe3D(
                                id = "kf_${idx}_${keyframes.size}",
                                objectId = track.targetNodeId,
                                frame = f,
                                locX = track.values[k * 3].toDouble() * normScale,
                                locY = track.values[k * 3 + 1].toDouble() * normScale,
                                locZ = track.values[k * 3 + 2].toDouble() * normScale,
                                rotX = 0f, rotY = 0f, rotZ = 0f,
                                scaleX = 1.0, scaleY = 1.0, scaleZ = 1.0
                            )
                        }
                    }
                }
                AnimationClip3D(clip.id, clip.name, 1, endF)
            }
        } else {
            listOf(AnimationClip3D("clip_1", "Action_01", 1, 120))
        }

        val hasAnim = scene.animations.isNotEmpty()
        val pType = if (hasAnim) ProjectType.ANIMATION_3D else ProjectType.MODELING_3D
        val fitDist = (maxRadius * 2.8).coerceIn(3.5, 42.0)

        return ProjectDocument(
            metadata = ProjectMetadata(
                id = replaceExistingId ?: UUID.randomUUID().toString(),
                name = projectName,
                type = pType,
                createdAt = now,
                modifiedAt = now,
                lastOpenedAt = now,
                summaryDims = "${scene.totalVertices}v / ${scene.totalTriangles}t",
                itemCount = objects.size
            ),
            config3D = Scene3DConfig(units = SceneUnits.METRIC, showGrid = true, showAxes = true),
            state3D = Workspace3DDocument(
                objects = objects,
                materials = materials,
                keyframes = keyframes,
                clips = clips,
                activeClipId = clips.first().id,
                endFrame = clips.first().endFrame,
                camera = Camera3DState(yawDeg = 38f, pitchDeg = 24f, distance = fitDist)
            )
        )
    }

    fun fromProjectDocument(doc: ProjectDocument, options: ExportOptions3D = ExportOptions3D()): UniversalScene3D {
        val state = doc.state3D
        val targetIds = options.selectedObjectIdsOnly
        val matById = state.materials.withIndex().associate { (idx, slot) ->
            slot.id to (idx to TextureAndMaterialSystem.fromMaterialSlot3D(slot))
        }
        val outMaterials = if (options.includeMaterials) {
            state.materials.map { TextureAndMaterialSystem.fromMaterialSlot3D(it) }
        } else emptyList()

        val meshes = ArrayList<UniversalMesh>()
        val nodes = ArrayList<UniversalNode3D>()
        val meshObjects = state.objects.filter { obj ->
            obj.kind == ObjectKind3D.MESH && (targetIds == null || obj.id in targetIds)
        }
        val objectsToBake = if (meshObjects.isEmpty() && targetIds != null) {
            state.objects.filter { it.kind == ObjectKind3D.MESH }
        } else meshObjects

        objectsToBake.forEachIndexed { idx, obj ->
            val baked = bakeObjectToUniversalMesh(obj, options.applyModifiers, matById[obj.materialId]?.first ?: 0)
            meshes += baked
            nodes += UniversalNode3D(
                id = obj.id,
                name = obj.name,
                parentId = obj.parentId,
                meshIndices = listOf(idx),
                translation = doubleArrayOf(obj.transform.locX, obj.transform.locY, obj.transform.locZ),
                rotationEulerDeg = floatArrayOf(obj.transform.rotX, obj.transform.rotY, obj.transform.rotZ),
                scale = doubleArrayOf(obj.transform.scaleX, obj.transform.scaleY, obj.transform.scaleZ)
            )
        }

        if (meshes.isEmpty()) {
            val fallbackCube = SceneObject3D("fallback", "DefaultCube", ObjectKind3D.MESH, PrimitiveType.CUBE)
            meshes += bakeObjectToUniversalMesh(fallbackCube, true, 0)
            nodes += UniversalNode3D("fallback", "DefaultCube", meshIndices = listOf(0))
        }

        val animations = if (options.includeAnimation && state.keyframes.isNotEmpty()) {
            val fps = state.fps.coerceAtLeast(1).toFloat()
            val byObj = state.keyframes.groupBy { it.objectId }
            val tracks = ArrayList<UniversalKeyframeTrack>()
            byObj.forEach { (objId, kfs) ->
                val sorted = kfs.sortedBy { it.frame }
                val times = FloatArray(sorted.size) { ((sorted[it].frame - state.startFrame).coerceAtLeast(0)) / fps }
                val locs = FloatArray(sorted.size * 3)
                val scales = FloatArray(sorted.size * 3)
                sorted.forEachIndexed { idx, kf ->
                    locs[idx * 3] = kf.locX.toFloat()
                    locs[idx * 3 + 1] = kf.locY.toFloat()
                    locs[idx * 3 + 2] = kf.locZ.toFloat()
                    scales[idx * 3] = kf.scaleX.toFloat()
                    scales[idx * 3 + 1] = kf.scaleY.toFloat()
                    scales[idx * 3 + 2] = kf.scaleZ.toFloat()
                }
                tracks += UniversalKeyframeTrack(objId, "translation", times, locs, 3)
                tracks += UniversalKeyframeTrack(objId, "scale", times, scales, 3)
            }
            val clipName = state.clips.firstOrNull { it.id == state.activeClipId }?.name ?: "Action_01"
            val dur = ((state.endFrame - state.startFrame).coerceAtLeast(1)) / fps
            listOf(UniversalAnimationClip("clip_export", clipName, dur, tracks))
        } else emptyList()

        return UniversalScene3D(
            sourceFormat = FileFormatId.HSTUDIO,
            name = doc.metadata.name,
            meshes = meshes,
            materials = outMaterials,
            nodes = nodes,
            animations = animations
        )
    }

    private fun bakeObjectToUniversalMesh(obj: SceneObject3D, applyModifiers: Boolean, matIndex: Int): UniversalMesh {
        val custom = obj.customMesh
        val bakedObj = if (applyModifiers) obj else obj.copy(modifiers = emptyList(), vertexOffsetScale = 0f, taperFactor = 0f)
        val gen = if (custom != null && !applyModifiers) null else PrimitiveMeshGenerator.generateForObject(bakedObj)

        val localVerts = custom?.vertices ?: gen!!.vertices
        val localNorms = custom?.normals ?: gen!!.normals
        val localCols = custom?.vertexColors ?: gen?.vertexColors
        val localUvs = custom?.uvs
        val idxInt = if (custom != null) {
            IntArray(custom.triangleIndices.size) { i -> custom.triangleIndices[i].toInt() and 0xFFFF }
        } else {
            IntArray(gen!!.triangleIndices.size) { i -> gen.triangleIndices[i].toInt() and 0xFFFF }
        }

        // Apply object transform into world coordinates for universal compatibility across flat exporters (STL/OBJ/PLY/3DS)
        val t = obj.transform
        val outVerts = FloatArray(localVerts.size)
        val sx = t.scaleX.toFloat(); val sy = t.scaleY.toFloat(); val sz = t.scaleZ.toFloat()
        val lx = t.locX.toFloat(); val ly = t.locY.toFloat(); val lz = t.locZ.toFloat()
        var i = 0
        while (i + 2 < localVerts.size) {
            outVerts[i] = localVerts[i] * sx + lx
            outVerts[i + 1] = localVerts[i + 1] * sy + ly
            outVerts[i + 2] = localVerts[i + 2] * sz + lz
            i += 3
        }
        return UniversalMesh(
            id = obj.id,
            name = obj.name,
            positions = outVerts,
            normals = localNorms,
            uvs = localUvs,
            colors = localCols,
            indices = idxInt,
            materialIndex = matIndex,
            doubleSided = custom?.doubleSided ?: false
        )
    }

    private fun toCustomMeshData(
        um: UniversalMesh,
        fmt: FileFormatId,
        cx: Float,
        cy: Float,
        cz: Float,
        scale: Float
    ): CustomMeshData {
        val vCount = um.vertexCount
        val scaled = FloatArray(um.positions.size)
        for (i in 0 until vCount) {
            scaled[i * 3] = (um.positions[i * 3] - cx) * scale
            scaled[i * 3 + 1] = (um.positions[i * 3 + 1] - cy) * scale
            scaled[i * 3 + 2] = (um.positions[i * 3 + 2] - cz) * scale
        }

        val tCount = um.triangleCount
        val built = if (vCount > MAX_VERTS_SHORT || tCount > MAX_TRIS) {
            decimateForShortIndex(scaled, um.uvs, um.colors, um.indices, MAX_VERTS_SHORT, MAX_TRIS, "Imported ${fmt.primaryExtension.uppercase()}")
        } else {
            finalizeMeshPure(
                vertices = scaled,
                triangleIndices = um.indices,
                vertexColors = um.colors,
                meshId = "imp_${UUID.randomUUID().toString().take(8)}",
                doubleSided = um.doubleSided,
                sourceSummary = "Imported ${fmt.primaryExtension.uppercase()} ($vCount verts, $tCount tris)"
            ).let { m ->
                val normOk = um.normals?.takeIf { it.size == scaled.size }
                m.copy(
                    normals = normOk ?: m.normals,
                    uvs = um.uvs?.takeIf { it.size == vCount * 2 }
                )
            }
        }
        return built
    }

    private data class NormInfo(val cx: Float, val cy: Float, val cz: Float, val scale: Float, val radius: Float)

    private fun computeSceneNormalization(meshes: List<UniversalMesh>, autoNormalize: Boolean): NormInfo {
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        for (m in meshes) {
            var i = 0
            while (i + 2 < m.positions.size) {
                val x = m.positions[i]; val y = m.positions[i + 1]; val z = m.positions[i + 2]
                if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
                if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
                i += 3
            }
        }
        val span = maxOf(maxX - minX, maxY - minY, maxZ - minZ, 1e-4f)
        val cx = (minX + maxX) * 0.5f; val cy = (minY + maxY) * 0.5f; val cz = (minZ + maxZ) * 0.5f
        val scale = if (autoNormalize && (span > 16f || span < 0.15f)) 2.6f / span else 1f
        val radius = (sqrt(span * span * 0.75f) * scale).coerceAtLeast(0.5f)
        return NormInfo(cx, cy, cz, scale, radius)
    }

    private fun decimateForShortIndex(
        vertices: FloatArray,
        uvs: FloatArray?,
        colors: FloatArray?,
        triangles: IntArray,
        maxVerts: Int,
        maxTris: Int,
        summary: String
    ): CustomMeshData {
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        val vCount = vertices.size / 3
        for (i in 0 until vCount) {
            val x = vertices[i * 3]; val y = vertices[i * 3 + 1]; val z = vertices[i * 3 + 2]
            if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
            if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
        }
        val span = maxOf(maxX - minX, maxY - minY, maxZ - minZ, 1e-4f)
        val invStep = 56f / span
        val map = HashMap<Long, Int>(maxVerts)
        val oldToNew = IntArray(vCount) { -1 }
        val nVerts = ArrayList<Float>(maxVerts * 3)
        val nUvs = if (uvs != null) ArrayList<Float>(maxVerts * 2) else null
        val nCols = if (colors != null) ArrayList<Float>(maxVerts * 3) else null
        val counts = ArrayList<Int>(maxVerts)

        for (i in 0 until vCount) {
            val gx = ((vertices[i * 3] - minX) * invStep).roundToInt().coerceIn(0, 1023)
            val gy = ((vertices[i * 3 + 1] - minY) * invStep).roundToInt().coerceIn(0, 1023)
            val gz = ((vertices[i * 3 + 2] - minZ) * invStep).roundToInt().coerceIn(0, 1023)
            val key = (gx.toLong() shl 20) or (gy.toLong() shl 10) or gz.toLong()
            val ex = map[key]
            if (ex != null) {
                oldToNew[i] = ex
                counts[ex]++
            } else if (counts.size < maxVerts) {
                val id = counts.size
                map[key] = id
                oldToNew[i] = id
                nVerts.add(vertices[i * 3]); nVerts.add(vertices[i * 3 + 1]); nVerts.add(vertices[i * 3 + 2])
                if (nUvs != null && uvs != null) { nUvs.add(uvs[i * 2]); nUvs.add(uvs[i * 2 + 1]) }
                if (nCols != null && colors != null) { nCols.add(colors[i * 3]); nCols.add(colors[i * 3 + 1]); nCols.add(colors[i * 3 + 2]) }
                counts.add(1)
            }
        }
        val step = ((triangles.size / 3) / maxTris).coerceAtLeast(1)
        val outTris = ArrayList<Int>(min(triangles.size, maxTris * 3))
        var t = 0
        while (t + 2 < triangles.size) {
            val a = triangles[t].let { if (it in oldToNew.indices) oldToNew[it] else -1 }
            val bIdx = triangles[t + 1].let { if (it in oldToNew.indices) oldToNew[it] else -1 }
            val c = triangles[t + 2].let { if (it in oldToNew.indices) oldToNew[it] else -1 }
            if (a >= 0 && bIdx >= 0 && c >= 0 && a != bIdx && bIdx != c && c != a) {
                outTris.add(a); outTris.add(bIdx); outTris.add(c)
                if (outTris.size / 3 >= maxTris) break
            }
            t += 3 * step
        }
        return finalizeMeshPure(
            vertices = nVerts.toFloatArray(),
            triangleIndices = outTris.toIntArray(),
            vertexColors = nCols?.toFloatArray(),
            meshId = "imp_${UUID.randomUUID().toString().take(8)}",
            doubleSided = true,
            sourceSummary = "$summary (simplified)"
        ).copy(uvs = nUvs?.toFloatArray())
    }

    private fun finalizeMeshPure(
        vertices: FloatArray,
        triangleIndices: IntArray,
        vertexColors: FloatArray?,
        meshId: String,
        doubleSided: Boolean,
        sourceSummary: String
    ): CustomMeshData {
        val normals = FloatArray(vertices.size)
        val vCount = vertices.size / 3
        val edgeSet = HashSet<Long>(triangleIndices.size)
        val wires = ArrayList<Short>(triangleIndices.size * 2)
        val triShorts = ShortArray(triangleIndices.size) { i -> triangleIndices[i].toShort() }
        var t = 0
        while (t + 2 < triangleIndices.size) {
            val i0 = triangleIndices[t]; val i1 = triangleIndices[t + 1]; val i2 = triangleIndices[t + 2]
            if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
                val ax = vertices[i0 * 3]; val ay = vertices[i0 * 3 + 1]; val az = vertices[i0 * 3 + 2]
                val ux = vertices[i1 * 3] - ax; val uy = vertices[i1 * 3 + 1] - ay; val uz = vertices[i1 * 3 + 2] - az
                val vx = vertices[i2 * 3] - ax; val vy = vertices[i2 * 3 + 1] - ay; val vz = vertices[i2 * 3 + 2] - az
                val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
                for (vi in intArrayOf(i0, i1, i2)) {
                    normals[vi * 3] += nx; normals[vi * 3 + 1] += ny; normals[vi * 3 + 2] += nz
                }
                for ((a, b) in arrayOf(i0 to i1, i1 to i2, i2 to i0)) {
                    val lo = minOf(a, b).toLong(); val hi = maxOf(a, b).toLong()
                    if (edgeSet.add((lo shl 16) or hi)) {
                        wires.add(a.toShort()); wires.add(b.toShort())
                    }
                }
            }
            t += 3
        }
        for (v in 0 until vCount) {
            val nx = normals[v * 3]; val ny = normals[v * 3 + 1]; val nz = normals[v * 3 + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                normals[v * 3] = nx / len; normals[v * 3 + 1] = ny / len; normals[v * 3 + 2] = nz / len
            } else {
                normals[v * 3 + 1] = 1f
            }
        }
        return CustomMeshData(
            meshId = meshId,
            vertices = vertices,
            normals = normals,
            triangleIndices = triShorts,
            wireIndices = wires.toShortArray(),
            vertexColors = vertexColors,
            doubleSided = doubleSided,
            sourceSummary = sourceSummary
        )
    }
}
