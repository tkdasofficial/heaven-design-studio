package com.heaven.studio.android.io.codecs3d

import com.heaven.studio.android.io.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.Inflater

/**
 * Pure-JVM Autodesk 3DS binary chunk codec and FBX ASCII 7.x + Binary 7100-7700 codec.
 */
object Fbx3dsCodec {

    // ==================== 3DS BINARY CODEC ====================

    fun import3ds(bytes: ByteArray, fileName: String): UniversalScene3D {
        if (bytes.size < 16) throw IllegalArgumentException("3DS file is truncated.")
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootId = bb.getShort(0).toInt() and 0xFFFF
        if (rootId != 0x4D4D) throw IllegalArgumentException("Invalid 3DS main chunk magic (expected 0x4D4D).")

        val meshes = ArrayList<UniversalMesh>()
        val materials = ArrayList<UniversalMaterial>()

        fun readCString(pos: Int, end: Int): Pair<String, Int> {
            var p = pos
            while (p < end && bytes[p] != 0.toByte()) p++
            val str = String(bytes, pos, (p - pos).coerceAtLeast(0), Charsets.US_ASCII)
            return str to (if (p < end) p + 1 else p)
        }

        var currentObjName = "3dsObject"
        var pendingVerts: FloatArray? = null
        var pendingUvs: FloatArray? = null
        var pendingTris: IntArray? = null

        fun flushMesh() {
            val v = pendingVerts
            val t = pendingTris
            if (v != null && t != null && v.size >= 9 && t.size >= 3) {
                meshes += UniversalMesh(
                    id = "3ds_${meshes.size}",
                    name = currentObjName,
                    positions = v,
                    uvs = pendingUvs?.takeIf { it.size == (v.size / 3) * 2 },
                    indices = t,
                    doubleSided = true
                )
            }
            pendingVerts = null; pendingUvs = null; pendingTris = null
        }

        fun walkChunks(start: Int, end: Int) {
            var off = start
            while (off + 6 <= end) {
                val id = bb.getShort(off).toInt() and 0xFFFF
                val len = bb.getInt(off + 2)
                if (len < 6 || off + len > end) break
                val body = off + 6
                val chunkEnd = off + len
                when (id) {
                    0x3D3D -> walkChunks(body, chunkEnd) // 3D Editor chunk
                    0xAFFF -> { // Material block
                        walkMaterialChunk(bytes, bb, body, chunkEnd)?.let { materials += it }
                    }
                    0x4000 -> { // Object block
                        flushMesh()
                        val (name, nextPos) = readCString(body, chunkEnd)
                        currentObjName = name.ifBlank { "Object_${meshes.size}" }
                        walkChunks(nextPos, chunkEnd)
                        flushMesh()
                    }
                    0x4100 -> walkChunks(body, chunkEnd) // Triangular mesh
                    0x4110 -> { // Vertices list
                        val count = bb.getShort(body).toInt() and 0xFFFF
                        val arr = FloatArray(count * 3)
                        var p = body + 2
                        for (i in 0 until count) {
                            if (p + 12 > chunkEnd) break
                            arr[i * 3] = bb.getFloat(p)
                            arr[i * 3 + 1] = bb.getFloat(p + 8) // 3DS is Z-up -> Y-up
                            arr[i * 3 + 2] = -bb.getFloat(p + 4)
                            p += 12
                        }
                        pendingVerts = arr
                    }
                    0x4120 -> { // Face description
                        val count = bb.getShort(body).toInt() and 0xFFFF
                        val tris = IntArray(count * 3)
                        var p = body + 2
                        for (i in 0 until count) {
                            if (p + 8 > chunkEnd) break
                            tris[i * 3] = bb.getShort(p).toInt() and 0xFFFF
                            tris[i * 3 + 1] = bb.getShort(p + 2).toInt() and 0xFFFF
                            tris[i * 3 + 2] = bb.getShort(p + 4).toInt() and 0xFFFF
                            p += 8
                        }
                        pendingTris = tris
                    }
                    0x4140 -> { // Mapping coords (UVs)
                        val count = bb.getShort(body).toInt() and 0xFFFF
                        val uvs = FloatArray(count * 2)
                        var p = body + 2
                        for (i in 0 until count) {
                            if (p + 8 > chunkEnd) break
                            uvs[i * 2] = bb.getFloat(p)
                            uvs[i * 2 + 1] = bb.getFloat(p + 4)
                            p += 8
                        }
                        pendingUvs = uvs
                    }
                }
                off = chunkEnd
            }
        }

        walkChunks(6, bytes.size)
        flushMesh()
        val sceneName = meshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName)
        return UniversalScene3D(FileFormatId.FMT_3DS, sceneName, meshes, materials)
    }

    private fun walkMaterialChunk(bytes: ByteArray, bb: ByteBuffer, start: Int, end: Int): UniversalMaterial? {
        var matName = "Material3DS"
        val rgba = floatArrayOf(0.8f, 0.8f, 0.82f, 1f)
        var off = start
        while (off + 6 <= end) {
            val id = bb.getShort(off).toInt() and 0xFFFF
            val len = bb.getInt(off + 2)
            if (len < 6 || off + len > end) break
            val body = off + 6
            when (id) {
                0xA000 -> {
                    var p = body
                    while (p < off + len && bytes[p] != 0.toByte()) p++
                    matName = String(bytes, body, p - body, Charsets.US_ASCII).ifBlank { matName }
                }
                0xA020 -> { // Diffuse color subchunk
                    if (body + 9 <= off + len && (bb.getShort(body).toInt() and 0xFFFF) == 0x0011) {
                        rgba[0] = (bytes[body + 6].toInt() and 0xFF) / 255f
                        rgba[1] = (bytes[body + 7].toInt() and 0xFF) / 255f
                        rgba[2] = (bytes[body + 8].toInt() and 0xFF) / 255f
                    }
                }
            }
            off += len
        }
        return UniversalMaterial("3ds_$matName", matName, rgba)
    }

    fun export3ds(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_3ds" }
        val editorChildren = ByteArrayOutputStream()

        scene.meshes.forEachIndexed { idx, mesh ->
            val vCount = mesh.vertexCount.coerceAtMost(65535)
            val tCount = mesh.triangleCount.coerceAtMost(65535)
            val triBody = ByteArrayOutputStream()
            // 0x4110 Vertices
            val vBuf = ByteBuffer.allocate(2 + vCount * 12).order(ByteOrder.LITTLE_ENDIAN)
            vBuf.putShort(vCount.toShort())
            val s = options.scaleFactor
            for (i in 0 until vCount) {
                vBuf.putFloat(mesh.positions[i * 3] * s)
                vBuf.putFloat(-mesh.positions[i * 3 + 2] * s)
                vBuf.putFloat(mesh.positions[i * 3 + 1] * s)
            }
            writeChunk(triBody, 0x4110, vBuf.array())
            // 0x4120 Faces
            val fBuf = ByteArray(2 + tCount * 8)
            val fb = ByteBuffer.wrap(fBuf).order(ByteOrder.LITTLE_ENDIAN)
            fb.putShort(tCount.toShort())
            for (t in 0 until tCount) {
                fb.putShort(mesh.indices[t * 3].toShort())
                fb.putShort(mesh.indices[t * 3 + 1].toShort())
                fb.putShort(mesh.indices[t * 3 + 2].toShort())
                fb.putShort(0x0007.toShort())
            }
            writeChunk(triBody, 0x4120, fBuf)
            // 0x4140 UVs if present
            mesh.uvs?.takeIf { it.size >= vCount * 2 }?.let { uvs ->
                val uBuf = ByteBuffer.allocate(2 + vCount * 8).order(ByteOrder.LITTLE_ENDIAN)
                uBuf.putShort(vCount.toShort())
                for (i in 0 until vCount) {
                    uBuf.putFloat(uvs[i * 2]); uBuf.putFloat(uvs[i * 2 + 1])
                }
                writeChunk(triBody, 0x4140, uBuf.array())
            }

            val triChunk = ByteArrayOutputStream().also { writeChunk(it, 0x4100, triBody.toByteArray()) }.toByteArray()
            val objBody = ByteArrayOutputStream()
            objBody.write((mesh.name.ifBlank { "Mesh_$idx" }.take(24) + "\u0000").toByteArray(Charsets.US_ASCII))
            objBody.write(triChunk)
            writeChunk(editorChildren, 0x4000, objBody.toByteArray())
        }

        val editorChunk = ByteArrayOutputStream().also { writeChunk(it, 0x3D3D, editorChildren.toByteArray()) }.toByteArray()
        val mainChunk = ByteArrayOutputStream().also { writeChunk(it, 0x4D4D, editorChunk) }.toByteArray()
        return UniversalExportOutput(FileFormatId.FMT_3DS, "$cleanBase.3ds", mainChunk)
    }

    private fun writeChunk(out: ByteArrayOutputStream, chunkId: Int, body: ByteArray) {
        val hdr = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putShort(chunkId.toShort())
        hdr.putInt(6 + body.size)
        out.write(hdr.array())
        out.write(body)
    }

    // ==================== FBX ASCII & BINARY CODEC ====================

    fun importFbx(bytes: ByteArray, fileName: String): UniversalScene3D {
        val isBinary = bytes.size >= 27 && String(bytes, 0, 18, Charsets.US_ASCII) == "Kaydara FBX Binary"
        return if (isBinary) parseBinaryFbx(bytes, fileName) else parseAsciiFbx(bytes, fileName)
    }

    private fun parseAsciiFbx(bytes: ByteArray, fileName: String): UniversalScene3D {
        val text = String(bytes, Charsets.UTF_8)
        val meshes = ArrayList<UniversalMesh>()
        val geomIds = ArrayList<Long>()
        var searchPos = 0
        while (true) {
            val geomStart = text.indexOf("Geometry:", searchPos)
            if (geomStart < 0) break
            val blockEnd = findMatchingBrace(text, text.indexOf('{', geomStart)) ?: break
            val block = text.substring(geomStart, blockEnd)
            val vertBlock = extractFbxArrayBlock(block, "Vertices:")
            val idxBlock = extractFbxArrayBlock(block, "PolygonVertexIndex:")
            val uvBlock = extractFbxArrayBlock(block, "UV:")
            val nrmBlock = extractFbxArrayBlock(block, "Normals:")

            val verts = vertBlock?.let { parseDoubleFloats(it) }
            val polyIdx = idxBlock?.let { parseInts(it) }
            if (verts != null && polyIdx != null && verts.size >= 9) {
                val tris = triangulateFbxPolygons(polyIdx)
                if (tris.size >= 3) {
                    val vCount = verts.size / 3
                    // Parse all LayerElementUV channels (0, 1, 2, ...) preserving names
                    val layerUvRegex = Regex("""LayerElementUV:\s*(\d+)\s*\{""")
                    val parsedChannels = ArrayList<Pair<String, FloatArray>>()
                    for (lm in layerUvRegex.findAll(block)) {
                        val bStart = block.indexOf('{', lm.range.first)
                        val bEnd = findMatchingBrace(block, bStart) ?: continue
                        val sub = block.substring(bStart, bEnd)
                        val chName = Regex("""Name:\s*"([^"]*)"""").find(sub)?.groupValues?.getOrNull(1)
                            ?.takeIf { it.isNotBlank() } ?: "UVMap${if (parsedChannels.isEmpty()) "" else ".${parsedChannels.size}"}"
                        val arrStr = extractFbxArrayBlock(sub, "UV:")
                        val arr = arrStr?.let { parseDoubleFloats(it) }?.takeIf { it.size >= vCount * 2 }?.copyOf(vCount * 2)
                        if (arr != null) parsedChannels += chName to arr
                    }
                    val uvs = parsedChannels.firstOrNull()?.second
                        ?: uvBlock?.let { parseDoubleFloats(it) }?.takeIf { it.size >= vCount * 2 }?.copyOf(vCount * 2)
                    val primaryUvName = parsedChannels.firstOrNull()?.first ?: "UVMap"
                    val extraUvs = if (parsedChannels.size > 1) {
                        parsedChannels.drop(1).mapIndexed { i, (cn, arr) ->
                            UniversalUvChannel(cn, i + 1, arr, cn.contains("lightmap", true))
                        }
                    } else emptyList()
                    val norms = nrmBlock?.let { parseDoubleFloats(it) }?.takeIf { it.size >= verts.size }?.copyOf(verts.size)
                    val header = text.substring(geomStart, minOf(geomStart + 160, text.length))
                    val geomId = Regex("""Geometry:\s*(\d+)""").find(header)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: (100_000L + meshes.size * 10L)
                    val nameMatch = Regex("Geometry::([^\"\\r\\n]+)").find(header)
                    val name = nameMatch?.groupValues?.getOrNull(1) ?: "FbxMesh_${meshes.size}"
                    geomIds += geomId
                    meshes += UniversalMesh(
                        id = "fbx_${meshes.size}",
                        name = name,
                        positions = verts,
                        normals = norms,
                        uvs = uvs,
                        colors = null,
                        indices = tris,
                        uvChannelName = primaryUvName,
                        extraUvChannels = extraUvs
                    )
                }
            }
            searchPos = blockEnd
        }
        // Parse joint LimbNodes and Skin Clusters if present
        val limbRegex = Regex("""Model:\s*(\d+),\s*"Model::([^"]+)",\s*"LimbNode"\s*\{""")
        val limbMatches = limbRegex.findAll(text).toList()
        val connRegex = Regex("""C:\s*"OO"\s*,\s*(\d+)\s*,\s*(\d+)""")
        val childToParent = HashMap<Long, Long>()
        for (cm in connRegex.findAll(text)) {
            val child = cm.groupValues[1].toLongOrNull() ?: continue
            val parent = cm.groupValues[2].toLongOrNull() ?: continue
            childToParent[child] = parent
        }

        val limbIds = limbMatches.mapNotNull { m ->
            val id = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            id to m.groupValues[2]
        }
        val jointNodes = ArrayList<UniversalNode3D>()
        val fbxIdToNodeId = HashMap<Long, String>()
        limbIds.forEachIndexed { idx, (id, _) -> fbxIdToNodeId[id] = "fbx_joint_$idx" }

        limbIds.forEachIndexed { idx, (id, jName) ->
            val parentFbx = childToParent[id]
            val parentNode = parentFbx?.let { fbxIdToNodeId[it] }
            val startIdx = limbMatches[idx].range.first
            val endIdx = findMatchingBrace(text, text.indexOf('{', startIdx)) ?: (startIdx + 200)
            val block = text.substring(startIdx, minOf(endIdx, text.length))
            val lclTrans = Regex("""Lcl Translation[^,]*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)""").find(block)
            val tx = lclTrans?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val ty = lclTrans?.groupValues?.getOrNull(2)?.toDoubleOrNull() ?: 0.0
            val tz = lclTrans?.groupValues?.getOrNull(3)?.toDoubleOrNull() ?: 0.0
            jointNodes += UniversalNode3D(
                id = fbxIdToNodeId[id]!!,
                name = jName,
                parentId = parentNode,
                translation = doubleArrayOf(tx, ty, tz),
                extraAttributes = mapOf("isJoint" to "true")
            )
        }

        // Parse Cluster vertex weights (per Skin -> Geometry when connected, else fallback to mesh 0)
        val clusterRegex = Regex("""Deformer:\s*(\d+),\s*"SubDeformer::([^"]+)",\s*"Cluster"\s*\{""")
        val clusterList = clusterRegex.findAll(text).toList()
        val skinRegex = Regex("""Deformer:\s*(\d+),\s*"Deformer::[^"]*",\s*"Skin"\s*\{""")
        val skinIdToMeshIdx = HashMap<Long, Int>()
        val geomIdToMeshIdx = geomIds.withIndex().associate { (idx, gid) -> gid to idx }
        for (sm in skinRegex.findAll(text)) {
            val sId = sm.groupValues[1].toLongOrNull() ?: continue
            val gId = childToParent[sId]
            val mIdx = gId?.let { geomIdToMeshIdx[it] } ?: 0
            skinIdToMeshIdx[sId] = mIdx
        }

        val skins = ArrayList<UniversalSkin>()
        val finalMeshes = meshes.toMutableList()
        val skinnedMeshes = HashSet<Int>()
        if (limbIds.isNotEmpty() || clusterList.isNotEmpty()) {
            val limbIdSet = limbIds.map { it.first }.toSet()
            val limbIndexById = limbIds.withIndex().associate { (i, p) -> p.first to i }
            val limbNameToIndex = limbIds.withIndex().associate { (i, p) -> p.second to i }
            val jointNames = limbIds.map { it.second }.ifEmpty { clusterList.map { it.groupValues[2].removePrefix("Cluster_") } }
            val parentJointIndices = limbIds.map { (id, _) ->
                val p = childToParent[id]
                if (p != null && p in limbIdSet) limbIndexById[p] ?: -1 else -1
            }

            if (finalMeshes.isNotEmpty() && clusterList.isNotEmpty()) {
                val perMeshPerVert = Array(finalMeshes.size) { mIdx ->
                    Array(finalMeshes[mIdx].vertexCount) { ArrayList<Pair<Int, Float>>(4) }
                }
                val touchedMeshes = HashSet<Int>()
                clusterList.forEachIndexed { cIdx, cm ->
                    val cId = cm.groupValues[1].toLongOrNull() ?: -1L
                    val parentSkinId = childToParent[cId]
                    val targetMeshIdx = (parentSkinId?.let { skinIdToMeshIdx[it] } ?: 0).coerceIn(0, finalMeshes.size - 1)
                    val targetMesh = finalMeshes[targetMeshIdx]
                    val vCount = targetMesh.vertexCount

                    val cBlockEnd = findMatchingBrace(text, text.indexOf('{', cm.range.first)) ?: cm.range.last
                    val cBlock = text.substring(cm.range.first, minOf(cBlockEnd, text.length))
                    val cVerts = extractFbxArrayBlock(cBlock, "Indexes:")?.let { parseInts(it) } ?: IntArray(0)
                    val cWeights = extractFbxArrayBlock(cBlock, "Weights:")?.let { parseDoubleFloats(it) } ?: FloatArray(0)
                    val rawName = cm.groupValues[2].removePrefix("Cluster_")
                    val jIdx = limbNameToIndex[rawName] ?: cIdx.coerceAtMost((jointNames.size - 1).coerceAtLeast(0))
                    val pv = perMeshPerVert[targetMeshIdx]
                    for (k in 0 until minOf(cVerts.size, cWeights.size)) {
                        val vi = cVerts[k]
                        if (vi in 0 until vCount && cWeights[k] > 1e-4f) {
                            pv[vi] += jIdx to cWeights[k]
                            touchedMeshes += targetMeshIdx
                        }
                    }
                }
                for (mIdx in touchedMeshes) {
                    val mesh = finalMeshes[mIdx]
                    val vCount = mesh.vertexCount
                    val pv = perMeshPerVert[mIdx]
                    val jIndices = IntArray(vCount * 4)
                    val jWeights = FloatArray(vCount * 4)
                    for (v in 0 until vCount) {
                        val top = pv[v].sortedByDescending { it.second }.take(4)
                        val sum = top.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1e-6f)
                        top.forEachIndexed { slot, (ji, w) ->
                            jIndices[v * 4 + slot] = ji
                            jWeights[v * 4 + slot] = w / sum
                        }
                    }
                    finalMeshes[mIdx] = mesh.copy(jointIndices = jIndices, jointWeights = jWeights)
                    skinnedMeshes += mIdx
                }
            }

            skins += UniversalSkin(
                id = "fbx_skin_0",
                name = "FBXSkin",
                jointNames = jointNames,
                parentJointIndices = parentJointIndices,
                jointNodeIds = limbIds.indices.map { "fbx_joint_$it" }
            )
        }

        val meshNodes = finalMeshes.mapIndexed { idx, m ->
            UniversalNode3D(
                id = "fbx_node_$idx",
                name = m.name,
                meshIndices = listOf(idx),
                skinIndex = if (skins.isNotEmpty() && (idx in skinnedMeshes || idx == 0)) 0 else null
            )
        }
        val sceneName = finalMeshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName)
        return UniversalScene3D(
            FileFormatId.FBX,
            sceneName,
            finalMeshes,
            nodes = meshNodes + jointNodes,
            skins = skins,
            metadata = mapOf("variant" to "ASCII")
        )
    }

    private fun parseBinaryFbx(bytes: ByteArray, fileName: String): UniversalScene3D {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = bb.getInt(23)
        val use64Offsets = version >= 7500
        val hdrSize = if (use64Offsets) 25 else 13

        val meshes = ArrayList<UniversalMesh>()
        var currentVerts: FloatArray? = null
        var currentPolyIdx: IntArray? = null
        var currentNormals: FloatArray? = null
        var currentUvs: FloatArray? = null

        fun flushGeom(name: String) {
            val v = currentVerts; val p = currentPolyIdx
            if (v != null && p != null && v.size >= 9) {
                val tris = triangulateFbxPolygons(p)
                if (tris.size >= 3) {
                    val vCount = v.size / 3
                    meshes += UniversalMesh(
                        "fbx_bin_${meshes.size}",
                        name,
                        v,
                        currentNormals?.takeIf { it.size == v.size },
                        currentUvs?.takeIf { it.size == vCount * 2 },
                        null,
                        tris
                    )
                }
            }
            currentVerts = null; currentPolyIdx = null; currentNormals = null; currentUvs = null
        }

        fun readNode(offset: Int, limit: Int): Int {
            if (offset + hdrSize > limit) return limit
            val endOffset = if (use64Offsets) bb.getLong(offset).toInt() else bb.getInt(offset)
            val numProps = if (use64Offsets) bb.getLong(offset + 8).toInt() else bb.getInt(offset + 4)
            val propListLen = if (use64Offsets) bb.getLong(offset + 16).toInt() else bb.getInt(offset + 8)
            val nameLen = bytes[offset + hdrSize - 1].toInt() and 0xFF
            if (endOffset == 0) return offset + hdrSize
            val nameStart = offset + hdrSize
            val nodeName = if (nameStart + nameLen <= limit) String(bytes, nameStart, nameLen, Charsets.US_ASCII) else ""
            val propsStart = nameStart + nameLen
            val childrenStart = propsStart + propListLen

            if (numProps > 0 && propsStart < limit) {
                val parsedProp = readFirstFbxProp(bytes, bb, propsStart, limit)
                when (nodeName) {
                    "Vertices" -> (parsedProp as? FloatArray)?.let { currentVerts = it }
                    "PolygonVertexIndex" -> (parsedProp as? IntArray)?.let { currentPolyIdx = it }
                    "Normals" -> (parsedProp as? FloatArray)?.let { currentNormals = it }
                    "UV" -> (parsedProp as? FloatArray)?.let { currentUvs = it }
                }
            }

            if (childrenStart < endOffset && endOffset <= limit) {
                var childPos = childrenStart
                while (childPos + hdrSize <= endOffset) {
                    val next = readNode(childPos, endOffset)
                    if (next <= childPos) break
                    childPos = next
                    if (childPos + hdrSize <= endOffset) {
                        val peekEnd = if (use64Offsets) bb.getLong(childPos).toInt() else bb.getInt(childPos)
                        if (peekEnd == 0) break
                    }
                }
            }
            if (nodeName == "Geometry") {
                flushGeom("FbxGeometry_${meshes.size}")
            }
            return endOffset.coerceAtMost(limit)
        }

        var cursor = 27
        while (cursor + hdrSize <= bytes.size) {
            val next = readNode(cursor, bytes.size)
            if (next <= cursor) break
            cursor = next
        }
        val nodes = meshes.mapIndexed { idx, m ->
            UniversalNode3D(id = "fbx_bin_node_$idx", name = m.name, meshIndices = listOf(idx))
        }
        return UniversalScene3D(
            FileFormatId.FBX,
            meshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName),
            meshes,
            nodes = nodes,
            metadata = mapOf("variant" to "Binary v$version")
        )
    }

    private fun readFirstFbxProp(bytes: ByteArray, bb: ByteBuffer, pos: Int, limit: Int): Any? {
        if (pos + 1 > limit) return null
        val typeCode = bytes[pos].toInt().toChar()
        if (typeCode !in listOf('d', 'f', 'i', 'l')) return null
        if (pos + 13 > limit) return null
        val arrayLen = bb.getInt(pos + 1)
        val encoding = bb.getInt(pos + 5)
        val compressedLen = bb.getInt(pos + 9)
        val payloadStart = pos + 13
        if (arrayLen <= 0 || arrayLen > 2_000_000) return null

        val rawBytes = if (encoding == 1) {
            if (payloadStart + compressedLen > limit) return null
            val out = ByteArray(arrayLen * if (typeCode == 'd' || typeCode == 'l') 8 else 4)
            val inf = Inflater()
            inf.setInput(bytes, payloadStart, compressedLen)
            val n = runCatching { inf.inflate(out) }.getOrDefault(0)
            inf.end()
            if (n <= 0) return null
            out
        } else {
            val elemSize = if (typeCode == 'd' || typeCode == 'l') 8 else 4
            val need = arrayLen * elemSize
            if (payloadStart + need > limit) return null
            bytes.copyOfRange(payloadStart, payloadStart + need)
        }

        val pbb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        return when (typeCode) {
            'd' -> FloatArray(arrayLen) { pbb.double.toFloat() }
            'f' -> FloatArray(arrayLen) { pbb.float }
            'i' -> IntArray(arrayLen) { pbb.int }
            'l' -> IntArray(arrayLen) { pbb.long.toInt() }
            else -> null
        }
    }

    fun exportFbx(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_fbx" }
        val sb = StringBuilder(4096)
        sb.appendLine("; FBX 7.4.0 project file generated by HEAVEN STUDIO")
        sb.appendLine("""FBXHeaderExtension:  { FBXHeaderVersion: 1003 FBXVersion: 7400 Creator: "HEAVEN STUDIO" }""")
        sb.appendLine("Objects:  {")
        val connections = StringBuilder()

        scene.meshes.forEachIndexed { idx, mesh ->
            val geomId = 100_000L + idx * 10L
            val modelId = 200_000L + idx * 10L
            val s = options.scaleFactor
            val verts = FloatArray(mesh.positions.size) { k -> mesh.positions[k] * s }
            val polyIdx = IntArray(mesh.indices.size)
            for (t in mesh.indices.indices) {
                polyIdx[t] = if (t % 3 == 2) -(mesh.indices[t] + 1) else mesh.indices[t]
            }
            sb.appendLine("""  Geometry: $geomId, "Geometry::${mesh.name}", "Mesh" {""")
            sb.appendLine("""    Vertices: *${verts.size} { a: ${verts.joinToString(",")} }""")
            sb.appendLine("""    PolygonVertexIndex: *${polyIdx.size} { a: ${polyIdx.joinToString(",")} }""")
            mesh.normals?.takeIf { it.size == mesh.positions.size }?.let { norms ->
                sb.appendLine("""    LayerElementNormal: 0 { Normals: *${norms.size} { a: ${norms.joinToString(",")} } }""")
            }
            mesh.uvs?.takeIf { it.size == mesh.vertexCount * 2 }?.let { uvs ->
                val chName = mesh.uvChannelName.replace("\"", "").ifBlank { "UVMap" }
                sb.appendLine("""    LayerElementUV: 0 { Version: 101 Name: "$chName" MappingInformationType: "ByVertice" ReferenceInformationType: "Direct" UV: *${uvs.size} { a: ${uvs.joinToString(",")} } }""")
            }
            mesh.extraUvChannels.take(7).forEachIndexed { eIdx, ch ->
                if (ch.uvs.size == mesh.vertexCount * 2) {
                    val slot = eIdx + 1
                    val chName = ch.name.replace("\"", "").ifBlank { "UVMap.$slot" }
                    sb.appendLine("""    LayerElementUV: $slot { Version: 101 Name: "$chName" MappingInformationType: "ByVertice" ReferenceInformationType: "Direct" UV: *${ch.uvs.size} { a: ${ch.uvs.joinToString(",")} } }""")
                }
            }
            sb.appendLine("""    GeometryVersion: 124""")
            sb.appendLine("  }")
            sb.appendLine("""  Model: $modelId, "Model::${mesh.name}", "Mesh" { Version: 232 Shading: Y Culling: "CullingOff" }""")
            connections.appendLine("""  C: "OO",$geomId,$modelId""")
            connections.appendLine("""  C: "OO",$modelId,0""")
        }

        // Export skeleton LimbNodes + Deformer Skin/Clusters
        val primarySkin = scene.skins.firstOrNull()
        val jointModelIds = HashMap<Int, Long>()
        if (primarySkin != null && primarySkin.jointNames.isNotEmpty()) {
            val skinId = 500_000L
            val nodeById = scene.nodes.associateBy { it.id }
            primarySkin.jointNames.forEachIndexed { ji, jName ->
                val limbId = 300_000L + ji * 10L
                val attrId = 350_000L + ji * 10L
                jointModelIds[ji] = limbId
                val node = primarySkin.jointNodeIds.getOrNull(ji)?.let { nodeById[it] }
                val tx = (node?.translation?.getOrNull(0) ?: 0.0) * options.scaleFactor
                val ty = (node?.translation?.getOrNull(1) ?: 0.0) * options.scaleFactor
                val tz = (node?.translation?.getOrNull(2) ?: 0.0) * options.scaleFactor
                sb.appendLine("""  NodeAttribute: $attrId, "NodeAttribute::$jName", "LimbNode" { TypeFlags: "Skeleton" }""")
                sb.appendLine("""  Model: $limbId, "Model::$jName", "LimbNode" { Version: 232 Properties70: { P: "Lcl Translation", "Lcl Translation", "", "A", $tx,$ty,$tz } }""")
                connections.appendLine("""  C: "OO",$attrId,$limbId""")
                val pJi = primarySkin.parentJointIndices.getOrNull(ji) ?: -1
                val parentFbx = if (pJi >= 0) (300_000L + pJi * 10L) else 0L
                connections.appendLine("""  C: "OO",$limbId,$parentFbx""")
            }

            scene.meshes.forEachIndexed { mIdx, targetMesh ->
                val jIndices = targetMesh.jointIndices
                val jWeights = targetMesh.jointWeights
                if (mIdx > 0 && (jIndices == null || jWeights == null)) return@forEachIndexed
                val skinId = 500_000L + mIdx * 1000L
                val geomId = 100_000L + mIdx * 10L
                sb.appendLine("""  Deformer: $skinId, "Deformer::${primarySkin.name}_$mIdx", "Skin" { Version: 101 Link_DeformAcuracy: 50 }""")
                connections.appendLine("""  C: "OO",$skinId,$geomId""")
                val vCount = targetMesh.vertexCount
                primarySkin.jointNames.forEachIndexed { ji, jName ->
                    val clusterId = 600_000L + mIdx * 10_000L + ji * 10L
                    val vertIdxList = ArrayList<Int>()
                    val vertWeightList = ArrayList<Float>()
                    if (jIndices != null && jWeights != null) {
                        for (v in 0 until vCount) {
                            for (slot in 0 until 4) {
                                if (jIndices[v * 4 + slot] == ji && jWeights[v * 4 + slot] > 1e-4f) {
                                    vertIdxList += v
                                    vertWeightList += jWeights[v * 4 + slot]
                                }
                            }
                        }
                    }
                    sb.appendLine("""  Deformer: $clusterId, "SubDeformer::Cluster_$jName", "Cluster" {""")
                    if (vertIdxList.isNotEmpty()) {
                        sb.appendLine("""    Indexes: *${vertIdxList.size} { a: ${vertIdxList.joinToString(",")} }""")
                        sb.appendLine("""    Weights: *${vertWeightList.size} { a: ${vertWeightList.joinToString(",")} }""")
                    }
                    sb.appendLine("""    TransformLink: *16 { a: 1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1 }""")
                    sb.appendLine("  }")
                    connections.appendLine("""  C: "OO",$clusterId,$skinId""")
                    jointModelIds[ji]?.let { limbId ->
                        connections.appendLine("""  C: "OO",$limbId,$clusterId""")
                    }
                }
            }
        }

        // Export AnimationStacks / AnimationLayers / AnimationCurveNodes when animation clips are present
        if (options.includeAnimation && scene.animations.isNotEmpty()) {
            val kTimeSec = 46186158000L
            val jointIdToFbxModel = HashMap<String, Long>()
            primarySkin?.jointNodeIds?.forEachIndexed { ji, jNodeId ->
                jointModelIds[ji]?.let { jointIdToFbxModel[jNodeId] = it }
            }
            scene.meshes.indices.forEach { mIdx ->
                val nodeForMesh = scene.nodes.firstOrNull { mIdx in it.meshIndices }
                if (nodeForMesh != null) jointIdToFbxModel[nodeForMesh.id] = 200_000L + mIdx * 10L
            }
            var animUid = 800_000L
            scene.animations.forEachIndexed { clipIdx, clip ->
                val stackId = animUid++
                val layerId = animUid++
                sb.appendLine("""  AnimationStack: $stackId, "AnimStack::${clip.name}", "" {""")
                sb.appendLine("""    Properties70: { P: "LocalStop", "KTime", "Time", "",${(clip.durationSec * kTimeSec).toLong()} }""")
                sb.appendLine("  }")
                sb.appendLine("""  AnimationLayer: $layerId, "AnimLayer::BaseLayer_$clipIdx", "" {}""")
                connections.appendLine("""  C: "OO",$layerId,$stackId""")
                clip.tracks.forEach { trk ->
                    val targetModelId = jointIdToFbxModel[trk.targetNodeId] ?: return@forEach
                    val propAttr = when (trk.property.lowercase()) {
                        "translation" -> "Lcl Translation"
                        "rotation", "rotation_euler" -> "Lcl Rotation"
                        "scale" -> "Lcl Scaling"
                        else -> return@forEach
                    }
                    val cnId = animUid++
                    sb.appendLine("""  AnimationCurveNode: $cnId, "AnimCurveNode::$propAttr", "" {}""")
                    connections.appendLine("""  C: "OO",$cnId,$layerId""")
                    connections.appendLine("""  C: "OP",$cnId,$targetModelId,"$propAttr"""")
                    val axisNames = arrayOf("d|X", "d|Y", "d|Z")
                    val timesFbx = trk.timesSec.joinToString(",") { ((it * kTimeSec).toLong()).toString() }
                    for (axis in 0..2) {
                        val cId = animUid++
                        val axisVals = trk.timesSec.indices.joinToString(",") { ki ->
                            if (trk.property == "rotation" && trk.componentsPerSample >= 4) {
                                val euler = com.heaven.studio.android.engine3d.animation.InterpolationEngine.quatToEulerDeg(
                                    com.heaven.studio.android.engine3d.animation.Quat4(
                                        trk.values.getOrElse(ki * 4) { 0f },
                                        trk.values.getOrElse(ki * 4 + 1) { 0f },
                                        trk.values.getOrElse(ki * 4 + 2) { 0f },
                                        trk.values.getOrElse(ki * 4 + 3) { 1f }
                                    )
                                )
                                when (axis) { 0 -> euler.first; 1 -> euler.second; else -> euler.third }.toString()
                            } else {
                                trk.values.getOrElse(ki * trk.componentsPerSample + axis) { 0f }.toString()
                            }
                        }
                        sb.appendLine("""  AnimationCurve: $cId, "AnimCurve::", "" {""")
                        sb.appendLine("""    KeyTime: *${trk.timesSec.size} { a: $timesFbx }""")
                        sb.appendLine("""    KeyValueFloat: *${trk.timesSec.size} { a: $axisVals }""")
                        sb.appendLine("  }")
                        connections.appendLine("""  C: "OP",$cId,$cnId,"${axisNames[axis]}"""")
                    }
                }
            }
        }

        sb.appendLine("}")
        sb.appendLine("Connections:  {\n$connections}")
        return UniversalExportOutput(FileFormatId.FBX, "$cleanBase.fbx", sb.toString().toByteArray(Charsets.UTF_8))
    }

    private fun extractFbxArrayBlock(block: String, key: String): String? {
        val kPos = block.indexOf(key)
        if (kPos < 0) return null
        val aPos = block.indexOf("a:", kPos)
        if (aPos < 0) return null
        val endBrace = block.indexOf('}', aPos)
        if (endBrace < 0) return null
        return block.substring(aPos + 2, endBrace)
    }

    private fun findMatchingBrace(text: String, openIdx: Int): Int? {
        if (openIdx < 0) return null
        var depth = 0
        for (i in openIdx until text.length) {
            if (text[i] == '{') depth++
            else if (text[i] == '}') {
                depth--
                if (depth == 0) return i + 1
            }
        }
        return null
    }

    private fun parseDoubleFloats(csv: String): FloatArray {
        val tok = csv.trim().split(Regex("[,\\s]+"))
        val out = ArrayList<Float>(tok.size)
        for (t in tok) t.toFloatOrNull()?.let { out.add(it) }
        return out.toFloatArray()
    }

    private fun parseInts(csv: String): IntArray {
        val tok = csv.trim().split(Regex("[,\\s]+"))
        val out = ArrayList<Int>(tok.size)
        for (t in tok) t.toIntOrNull()?.let { out.add(it) }
        return out.toIntArray()
    }

    private fun triangulateFbxPolygons(polyIdx: IntArray): IntArray {
        val tris = ArrayList<Int>(polyIdx.size)
        val poly = ArrayList<Int>(6)
        for (raw in polyIdx) {
            if (raw < 0) {
                poly.add((-raw) - 1)
                if (poly.size >= 3) {
                    for (k in 1 until poly.size - 1) {
                        tris.add(poly[0]); tris.add(poly[k]); tris.add(poly[k + 1])
                    }
                }
                poly.clear()
            } else {
                poly.add(raw)
            }
        }
        return tris.toIntArray()
    }
}
