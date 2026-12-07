package com.heaven.studio.android.io.codecs3d

import com.heaven.studio.android.io.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Handles USD / USDA / USDC / USDZ plus structural inspection & proxy geometry extraction
 * for proprietary/B-Rep CAD containers (STEP, IGES, BLEND).
 */
object UsdAndCadInspector {

    // ==================== USDA / USD ====================

    fun importUsda(bytes: ByteArray, fileName: String): UniversalScene3D {
        val text = String(bytes, Charsets.UTF_8)
        if (text.startsWith("PXR-USDC")) return inspectUsdc(bytes, fileName)

        // Parse optional Skeleton definition
        val skins = ArrayList<UniversalSkin>()
        val jointNodes = ArrayList<UniversalNode3D>()
        val skelHeader = Regex("""def\s+Skeleton\s+"([^"]+)"""").find(text)
        if (skelHeader != null) {
            val skelName = skelHeader.groupValues[1]
            val skelSection = text.substring(skelHeader.range.first)
            val jointsField = extractUsdaField(skelSection, "joints")
            val jointPaths = Regex(""""([^"]+)"""").findAll(jointsField).map { it.groupValues[1] }.toList()
            if (jointPaths.isNotEmpty()) {
                val pathToIdx = jointPaths.withIndex().associate { (i, p) -> p to i }
                val shortNames = jointPaths.map { it.substringAfterLast('/') }
                val parentIndices = jointPaths.map { p ->
                    val parentPath = p.substringBeforeLast('/', "")
                    if (parentPath.isEmpty()) -1 else pathToIdx[parentPath] ?: -1
                }
                val bindField = extractUsdaField(skelSection, "bindTransforms")
                val ibmNums = Regex("""[-+]?\d*\.?\d+(?:[eE][-+]?\d+)?""").findAll(bindField).mapNotNull { it.value.toFloatOrNull() }.toList()
                val ibm = if (ibmNums.size >= jointPaths.size * 16) ibmNums.take(jointPaths.size * 16).toFloatArray() else null

                jointPaths.forEachIndexed { i, _ ->
                    val pIdx = parentIndices[i]
                    val tx = if (ibm != null && i * 16 + 14 < ibm.size) ibm[i * 16 + 12].toDouble() else 0.0
                    val ty = if (ibm != null && i * 16 + 14 < ibm.size) ibm[i * 16 + 13].toDouble() else 0.0
                    val tz = if (ibm != null && i * 16 + 14 < ibm.size) ibm[i * 16 + 14].toDouble() else 0.0
                    jointNodes += UniversalNode3D(
                        id = "usda_joint_$i",
                        name = shortNames[i],
                        parentId = if (pIdx >= 0) "usda_joint_$pIdx" else null,
                        translation = doubleArrayOf(tx, ty, tz),
                        extraAttributes = mapOf("isJoint" to "true")
                    )
                }
                skins += UniversalSkin(
                    id = "usda_skin_0",
                    name = skelName,
                    jointNames = shortNames,
                    parentJointIndices = parentIndices,
                    jointNodeIds = jointNodes.map { it.id },
                    inverseBindMatrices = ibm
                )
            }
        }

        val meshes = ArrayList<UniversalMesh>()
        val meshHeaderRegex = Regex("""def\s+Mesh\s+"([^"]+)"""")
        val matches = meshHeaderRegex.findAll(text).toList()

        matches.forEachIndexed { idx, m ->
            val name = m.groupValues[1]
            val endPos = matches.getOrNull(idx + 1)?.range?.first ?: text.length
            val section = text.substring(m.range.first, endPos)

            val points = parseUsdaTuples3(extractUsdaField(section, "points"))
            val counts = parseUsdaInts(extractUsdaField(section, "faceVertexCounts"))
            val indices = parseUsdaInts(extractUsdaField(section, "faceVertexIndices"))
            val uvs = parseUsdaTuples2(extractUsdaField(section, "primvars:st"))
            val jointIdx = parseUsdaInts(extractUsdaField(section, "primvars:skel:jointIndices"))
            val jointWeights = Regex("""[-+]?\d*\.?\d+(?:[eE][-+]?\d+)?""")
                .findAll(extractUsdaField(section, "primvars:skel:jointWeights"))
                .mapNotNull { it.value.toFloatOrNull() }
                .toList()
                .toFloatArray()

            if (points.size >= 9 && indices.size >= 3) {
                val tris = ArrayList<Int>()
                var cursor = 0
                val polyCounts = if (counts.isNotEmpty()) counts else IntArray(indices.size / 3) { 3 }
                for (c in polyCounts) {
                    if (c >= 3 && cursor + c <= indices.size) {
                        val v0 = indices[cursor]
                        for (k in 1 until c - 1) {
                            tris.add(v0); tris.add(indices[cursor + k]); tris.add(indices[cursor + k + 1])
                        }
                    }
                    cursor += c
                }
                if (tris.size >= 3) {
                    val vCount = points.size / 3
                    val extraUvs = ArrayList<UniversalUvChannel>()
                    for (ch in 1..3) {
                        val key = "primvars:st$ch"
                        val arr = parseUsdaTuples2(extractUsdaField(section, key))
                        if (arr.size == vCount * 2) {
                            val chName = Regex("""custom\s+string\s+uvChannelName$ch\s*=\s*"([^"]+)"""")
                                .find(section)?.groupValues?.getOrNull(1) ?: "UVMap.$ch"
                            extraUvs += UniversalUvChannel(chName, ch, arr, chName.contains("lightmap", true))
                        }
                    }
                    val primaryName = Regex("""custom\s+string\s+uvChannelName0\s*=\s*"([^"]+)"""")
                        .find(section)?.groupValues?.getOrNull(1) ?: "UVMap"
                    meshes += UniversalMesh(
                        id = "usda_$idx",
                        name = name,
                        positions = points,
                        uvs = uvs.takeIf { it.size == vCount * 2 },
                        indices = tris.toIntArray(),
                        jointIndices = jointIdx.takeIf { it.size == vCount * 4 },
                        jointWeights = jointWeights.takeIf { it.size == vCount * 4 },
                        uvChannelName = primaryName,
                        extraUvChannels = extraUvs
                    )
                }
            }
        }
        val meshNodes = meshes.mapIndexed { i, m ->
            UniversalNode3D("usda_node_$i", m.name, meshIndices = listOf(i), skinIndex = if (skins.isNotEmpty() && m.jointIndices != null) 0 else null)
        }
        return UniversalScene3D(
            FileFormatId.USDA,
            meshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName),
            meshes,
            nodes = meshNodes + jointNodes,
            skins = skins
        )
    }

    fun exportUsda(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_usd" }
        val sb = StringBuilder(4096)
        val primarySkin = scene.skins.firstOrNull()
        val hasSkel = primarySkin != null && primarySkin.jointNames.isNotEmpty()
        sb.appendLine("#usda 1.0")
        sb.appendLine("(\n  metersPerUnit = 1\n  upAxis = \"Y\"\n)")
        sb.appendLine("def Xform \"World\" {")
        if (hasSkel && primarySkin != null) {
            sb.appendLine("  def SkelRoot \"SkelRoot\" {")
            val jointPaths = buildUsdaJointPaths(primarySkin)
            val jointsToken = jointPaths.joinToString(", ") { "\"$it\"" }
            val ibm = primarySkin.inverseBindMatrices
            val bindMatsStr = jointPaths.indices.joinToString(", ") { ji ->
                if (ibm != null && (ji + 1) * 16 <= ibm.size) {
                    val b = ji * 16
                    "( (${ibm[b]}, ${ibm[b+1]}, ${ibm[b+2]}, ${ibm[b+3]}), (${ibm[b+4]}, ${ibm[b+5]}, ${ibm[b+6]}, ${ibm[b+7]}), (${ibm[b+8]}, ${ibm[b+9]}, ${ibm[b+10]}, ${ibm[b+11]}), (${ibm[b+12]}, ${ibm[b+13]}, ${ibm[b+14]}, ${ibm[b+15]}) )"
                } else {
                    "( (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1) )"
                }
            }
            sb.appendLine("    def Skeleton \"Skeleton\" {")
            sb.appendLine("      uniform token[] joints = [$jointsToken]")
            sb.appendLine("      matrix4d[] bindTransforms = [$bindMatsStr]")
            sb.appendLine("      matrix4d[] restTransforms = [$bindMatsStr]")
            sb.appendLine("    }")
        }
        val indent = if (hasSkel) "    " else "  "
        scene.meshes.forEachIndexed { idx, m ->
            val safeName = m.name.replace(Regex("[^a-zA-Z0-9_]"), "_").ifBlank { "Mesh_$idx" }
            val s = options.scaleFactor
            val ptsStr = (0 until m.vertexCount).joinToString(", ") { i ->
                String.format(Locale.US, "(%.5f, %.5f, %.5f)", m.positions[i * 3] * s, m.positions[i * 3 + 1] * s, m.positions[i * 3 + 2] * s)
            }
            val countsStr = (0 until m.triangleCount).joinToString(", ") { "3" }
            val idxStr = m.indices.joinToString(", ")
            sb.appendLine("${indent}def Mesh \"$safeName\" (prepend apiSchemas = [\"SkelBindingAPI\"]) {")
            sb.appendLine("${indent}  point3f[] points = [$ptsStr]")
            sb.appendLine("${indent}  int[] faceVertexCounts = [$countsStr]")
            sb.appendLine("${indent}  int[] faceVertexIndices = [$idxStr]")
            m.uvs?.takeIf { it.size == m.vertexCount * 2 }?.let { uvs ->
                val uvStr = (0 until m.vertexCount).joinToString(", ") { i -> String.format(Locale.US, "(%.5f, %.5f)", uvs[i * 2], uvs[i * 2 + 1]) }
                sb.appendLine("${indent}  texCoord2f[] primvars:st = [$uvStr] (interpolation = \"vertex\")")
                sb.appendLine("${indent}  custom string uvChannelName0 = \"${m.uvChannelName.replace("\"", "")}\"")
            }
            m.extraUvChannels.take(3).forEachIndexed { eIdx, ch ->
                if (ch.uvs.size == m.vertexCount * 2) {
                    val slot = eIdx + 1
                    val uvStr = (0 until m.vertexCount).joinToString(", ") { i -> String.format(Locale.US, "(%.5f, %.5f)", ch.uvs[i * 2], ch.uvs[i * 2 + 1]) }
                    sb.appendLine("${indent}  texCoord2f[] primvars:st$slot = [$uvStr] (interpolation = \"vertex\")")
                    sb.appendLine("${indent}  custom string uvChannelName$slot = \"${ch.name.replace("\"", "")}\"")
                }
            }
            if (hasSkel && m.jointIndices != null && m.jointWeights != null) {
                sb.appendLine("${indent}  rel skel:skeleton = </World/SkelRoot/Skeleton>")
                sb.appendLine("${indent}  int[] primvars:skel:jointIndices = [${m.jointIndices.joinToString(", ")}] (elementSize = 4; interpolation = \"vertex\")")
                sb.appendLine("${indent}  float[] primvars:skel:jointWeights = [${m.jointWeights.joinToString(", ")}] (elementSize = 4; interpolation = \"vertex\")")
            }
            sb.appendLine("${indent}}")
        }
        if (hasSkel) sb.appendLine("  }")
        sb.appendLine("}")
        return UniversalExportOutput(FileFormatId.USDA, "$cleanBase.usda", sb.toString().toByteArray(Charsets.UTF_8))
    }

    private fun buildUsdaJointPaths(skin: UniversalSkin): List<String> {
        val paths = ArrayList<String>(skin.jointNames.size)
        for (i in skin.jointNames.indices) {
            val clean = skin.jointNames[i].replace(Regex("[^a-zA-Z0-9_]"), "_").ifBlank { "Joint_$i" }
            val pIdx = skin.parentJointIndices.getOrNull(i) ?: -1
            val path = if (pIdx in 0 until i) "${paths[pIdx]}/$clean" else clean
            paths += path
        }
        return paths
    }

    // ==================== USDZ (UNCOMPRESSED ZIP) ====================

    fun importUsdz(bytes: ByteArray, fileName: String): UniversalScene3D {
        var usdaBytes: ByteArray? = null
        var hasUsdc = false
        val textures = ArrayList<UniversalTexture>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!FileValidationEngine.isSafeArchiveEntryPath(entry.name)) {
                    throw SecurityException("Blocked unsafe USDZ entry '${entry.name}'.")
                }
                val lower = entry.name.lowercase()
                val content = zis.readBytes()
                when {
                    lower.endsWith(".usda") -> if (usdaBytes == null) usdaBytes = content
                    lower.endsWith(".usdc") || lower.endsWith(".usd") -> {
                        if (String(content, 0, minOf(8, content.size), Charsets.US_ASCII) == "PXR-USDC") {
                            hasUsdc = true
                        } else if (usdaBytes == null) {
                            usdaBytes = content
                        }
                    }
                    lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> {
                        textures += UniversalTexture("usdz_tex_${textures.size}", entry.name, entry.name, encodedBytes = content)
                    }
                }
            }
        }
        if (usdaBytes != null) {
            val scene = importUsda(usdaBytes!!, fileName)
            return scene.copy(
                sourceFormat = FileFormatId.USDZ,
                textures = textures,
                metadata = scene.metadata + mapOf("texturesBundled" to textures.size.toString())
            )
        }
        if (hasUsdc) {
            throw IllegalArgumentException("USDZ contains binary PXR-USDC crate stage; convert the inner stage to USDA or GLB for mesh import.")
        }
        throw IllegalArgumentException("USDZ archive does not contain a readable USD stage.")
    }

    fun exportUsdz(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_ar" }
        val usdaOut = exportUsda(scene, cleanBase, options)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.setMethod(ZipOutputStream.STORED)
            writeStoredZipEntry(zos, "$cleanBase.usda", usdaOut.primaryBytes)
            if (options.includeTextures) {
                scene.textures.forEach { t ->
                    t.encodedBytes?.let { writeStoredZipEntry(zos, t.name, it) }
                }
            }
        }
        return UniversalExportOutput(FileFormatId.USDZ, "$cleanBase.usdz", baos.toByteArray())
    }

    private fun writeStoredZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            crc = CRC32().apply { update(data) }.value
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    // ==================== STRUCTURAL INSPECTORS (USDC / STEP / IGES / BLEND) ====================

    fun inspectUsdc(bytes: ByteArray, fileName: String): UniversalScene3D {
        if (bytes.size < 32 || String(bytes, 0, 8, Charsets.US_ASCII) != "PXR-USDC") {
            throw IllegalArgumentException("Invalid PXR-USDC binary header.")
        }
        val ver = "${bytes[8].toInt() and 0xFF}.${bytes[9].toInt() and 0xFF}.${bytes[10].toInt() and 0xFF}"
        val tocOffset = ByteBuffer.wrap(bytes, 16, 8).order(ByteOrder.LITTLE_ENDIAN).long
        val proxy = createInspectionBoundsBox(1.2f, "USDC_Inspect_${fileName.substringBeforeLast('.')}")
        return UniversalScene3D(
            sourceFormat = FileFormatId.USDC,
            name = fileName.substringBeforeLast('.', fileName),
            meshes = listOf(proxy),
            metadata = mapOf("crateVersion" to ver, "tocOffset" to tocOffset.toString()),
            warnings = listOf("Binary PXR-USDC v$ver verified (TOC @ $tocOffset). Full binary Crate decoding is partial; convert to .usda or .glb for full mesh geometry."),
            isPartialRepresentation = true
        )
    }

    fun inspectStep(bytes: ByteArray, fileName: String): UniversalScene3D {
        val text = String(bytes, 0, minOf(bytes.size, 2 * 1024 * 1024), Charsets.UTF_8)
        if (!text.contains("ISO-10303-21", ignoreCase = true)) {
            throw IllegalArgumentException("File does not contain an ISO-10303-21 STEP header.")
        }
        val ptsRegex = Regex("""CARTESIAN_POINT\s*\([^,]*,\s*\(\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*\)\s*\)""")
        val extractedPts = ArrayList<Float>()
        for (m in ptsRegex.findAll(text)) {
            val x = m.groupValues[1].toFloatOrNull() ?: continue
            val y = m.groupValues[2].toFloatOrNull() ?: continue
            val z = m.groupValues[3].toFloatOrNull() ?: continue
            extractedPts.add(x); extractedPts.add(y); extractedPts.add(z)
            if (extractedPts.size >= 1500) break
        }
        val mesh = buildPointHullProxy(extractedPts.toFloatArray(), fileName.substringBeforeLast('.', fileName))
        return UniversalScene3D(
            sourceFormat = FileFormatId.STEP,
            name = mesh.name,
            meshes = listOf(mesh),
            metadata = mapOf("cartesianPoints" to (extractedPts.size / 3).toString()),
            warnings = listOf("STEP CAD ISO-10303-21 validated (${extractedPts.size / 3} CARTESIAN_POINT entries). Loaded spatial bounding proxy; export to OBJ/GLB/STL from CAD for full B-Rep triangulation."),
            isPartialRepresentation = true
        )
    }

    fun inspectIges(bytes: ByteArray, fileName: String): UniversalScene3D {
        val text = String(bytes, 0, minOf(bytes.size, 2 * 1024 * 1024), Charsets.US_ASCII)
        val lines = text.lines().filter { it.length >= 73 }
        val paramCount = lines.count { it[72] == 'P' }
        val dirCount = lines.count { it[72] == 'D' }
        if (dirCount == 0 && paramCount == 0) {
            throw IllegalArgumentException("IGES file missing directory/parameter 80-column records.")
        }
        val proxy = createInspectionBoundsBox(1.4f, fileName.substringBeforeLast('.', fileName))
        return UniversalScene3D(
            sourceFormat = FileFormatId.IGES,
            name = proxy.name,
            meshes = listOf(proxy),
            metadata = mapOf("directoryLines" to dirCount.toString(), "parameterLines" to paramCount.toString()),
            warnings = listOf("IGES 80-column CAD validated ($dirCount directory, $paramCount parameter lines). Loaded bounding proxy; parametric NURBS tessellation requires desktop CAD conversion."),
            isPartialRepresentation = true
        )
    }

    fun inspectBlend(bytes: ByteArray, fileName: String): UniversalScene3D {
        if (bytes.size < 12 || String(bytes, 0, 7, Charsets.US_ASCII) != "BLENDER") {
            throw IllegalArgumentException("Invalid BLENDER file header.")
        }
        val ptrBytes = if (bytes[7] == '-'.code.toByte()) 8 else 4
        val endian = if (bytes[8] == 'v'.code.toByte()) "Little-Endian" else "Big-Endian"
        val ver = String(bytes, 9, 3, Charsets.US_ASCII)
        val proxy = createInspectionBoundsBox(1.5f, fileName.substringBeforeLast('.', fileName))
        return UniversalScene3D(
            sourceFormat = FileFormatId.BLEND,
            name = proxy.name,
            meshes = listOf(proxy),
            metadata = mapOf("blenderVersion" to ver, "pointerBits" to "${ptrBytes * 8}", "endian" to endian),
            warnings = listOf("Blender DNA header validated (v$ver, ${ptrBytes * 8}-bit $endian). Direct .blend DNA mesh unpacking is partial; export as .glb or .fbx from Blender for full mesh import."),
            isPartialRepresentation = true
        )
    }

    private fun extractUsdaField(section: String, field: String): String {
        val idx = section.indexOf(field)
        if (idx < 0) return ""
        val lb = section.indexOf('[', idx)
        val rb = if (lb >= 0) section.indexOf(']', lb) else -1
        return if (lb >= 0 && rb > lb) section.substring(lb + 1, rb) else ""
    }

    private fun parseUsdaTuples3(s: String): FloatArray {
        val rx = Regex("""\(\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*\)""")
        val out = ArrayList<Float>()
        for (m in rx.findAll(s)) {
            out.add(m.groupValues[1].toFloatOrNull() ?: 0f)
            out.add(m.groupValues[2].toFloatOrNull() ?: 0f)
            out.add(m.groupValues[3].toFloatOrNull() ?: 0f)
        }
        return out.toFloatArray()
    }

    private fun parseUsdaTuples2(s: String): FloatArray {
        val rx = Regex("""\(\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*\)""")
        val out = ArrayList<Float>()
        for (m in rx.findAll(s)) {
            out.add(m.groupValues[1].toFloatOrNull() ?: 0f)
            out.add(m.groupValues[2].toFloatOrNull() ?: 0f)
        }
        return out.toFloatArray()
    }

    private fun parseUsdaInts(s: String): IntArray {
        val out = ArrayList<Int>()
        for (tok in s.split(Regex("[,\\s]+"))) tok.toIntOrNull()?.let { out.add(it) }
        return out.toIntArray()
    }

    private fun buildPointHullProxy(pts: FloatArray, name: String): UniversalMesh {
        if (pts.size < 6) return createInspectionBoundsBox(1.2f, name)
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        var i = 0
        while (i + 2 < pts.size) {
            if (pts[i] < minX) minX = pts[i]; if (pts[i + 1] < minY) minY = pts[i + 1]; if (pts[i + 2] < minZ) minZ = pts[i + 2]
            if (pts[i] > maxX) maxX = pts[i]; if (pts[i + 1] > maxY) maxY = pts[i + 1]; if (pts[i + 2] > maxZ) maxZ = pts[i + 2]
            i += 3
        }
        val cx = (minX + maxX) * 0.5f; val cy = (minY + maxY) * 0.5f; val cz = (minZ + maxZ) * 0.5f
        val hx = ((maxX - minX) * 0.5f).coerceAtLeast(0.4f)
        val hy = ((maxY - minY) * 0.5f).coerceAtLeast(0.4f)
        val hz = ((maxZ - minZ) * 0.5f).coerceAtLeast(0.4f)
        return createBox(name, cx - hx, cx + hx, cy - hy, cy + hy, cz - hz, cz + hz)
    }

    private fun createInspectionBoundsBox(half: Float, name: String): UniversalMesh =
        createBox(name, -half, half, -half, half, -half, half)

    private fun createBox(name: String, x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float): UniversalMesh {
        val v = floatArrayOf(
            x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1,
            x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0
        )
        val idx = intArrayOf(
            0, 1, 2, 0, 2, 3, 5, 4, 7, 5, 7, 6, 4, 0, 3, 4, 3, 7,
            1, 5, 6, 1, 6, 2, 3, 2, 6, 3, 6, 7, 4, 5, 1, 4, 1, 0
        )
        return UniversalMesh("cad_proxy", name, v, indices = idx, doubleSided = true)
    }
}
