package com.heaven.studio.android.io.codecs3d

import com.heaven.studio.android.io.*
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-JVM XML & OPC-ZIP 3D codecs for DAE (Collada), X3D, AMF, and 3MF.
 */
object ColladaX3dAmf3mfCodec {

    // ==================== DAE (COLLADA 1.4/1.5) ====================

    fun importDae(
        bytes: ByteArray,
        fileName: String,
        siblingFiles: Map<String, ByteArray> = emptyMap()
    ): UniversalScene3D {
        val doc = parseXmlSecure(bytes)
        val materials = ArrayList<UniversalMaterial>()
        val deps = ArrayList<DependencyRef>()
        val textures = ArrayList<UniversalTexture>()
        val warnings = ArrayList<String>()

        // Collect image references
        val imageMap = HashMap<String, String>()
        val imgs = doc.getElementsByTagName("image")
        for (i in 0 until imgs.length) {
            val el = imgs.item(i) as? Element ?: continue
            val id = el.getAttribute("id")
            val initFrom = el.getElementsByTagName("init_from").item(0)?.textContent?.trim().orEmpty()
            if (initFrom.isNotEmpty()) {
                val base = initFrom.substringAfterLast('/')
                val hit = siblingFiles[initFrom] ?: siblingFiles[base]
                deps += DependencyRef(initFrom, "Collada Texture", hit != null, base.takeIf { hit != null })
                if (hit != null) {
                    val texId = "dae_tex_${textures.size}"
                    textures += UniversalTexture(texId, base, initFrom, encodedBytes = hit)
                    imageMap[id] = texId
                } else {
                    warnings += "Missing Collada texture '$initFrom'."
                }
            }
        }

        // Effects & Materials
        val effectColorMap = HashMap<String, FloatArray>()
        val effects = doc.getElementsByTagName("effect")
        for (i in 0 until effects.length) {
            val eff = effects.item(i) as? Element ?: continue
            val eid = eff.getAttribute("id")
            val diffuseList = eff.getElementsByTagName("diffuse")
            val colText = (diffuseList.item(0) as? Element)?.getElementsByTagName("color")?.item(0)?.textContent
            val rgba = colText?.trim()?.split(Regex("\\s+"))?.mapNotNull { it.toFloatOrNull() }
            if (rgba != null && rgba.size >= 3) {
                effectColorMap[eid] = floatArrayOf(rgba[0], rgba[1], rgba[2], rgba.getOrElse(3) { 1f })
            }
        }
        val matEls = doc.getElementsByTagName("material")
        val matIdxById = HashMap<String, Int>()
        for (i in 0 until matEls.length) {
            val mEl = matEls.item(i) as? Element ?: continue
            val mid = mEl.getAttribute("id").ifBlank { "mat_$i" }
            val mName = mEl.getAttribute("name").ifBlank { mid }
            val instEff = (mEl.getElementsByTagName("instance_effect").item(0) as? Element)?.getAttribute("url")?.removePrefix("#")
            val rgba = instEff?.let { effectColorMap[it] } ?: floatArrayOf(0.78f, 0.8f, 0.84f, 1f)
            matIdxById[mid] = materials.size
            materials += UniversalMaterial(mid, mName, rgba, opacity = rgba.getOrElse(3) { 1f })
        }

        // Geometries
        val meshes = ArrayList<UniversalMesh>()
        val geomNodes = doc.getElementsByTagName("geometry")
        for (g in 0 until geomNodes.length) {
            val geom = geomNodes.item(g) as? Element ?: continue
            val gName = geom.getAttribute("name").ifBlank { geom.getAttribute("id").ifBlank { "Geometry_$g" } }
            val meshEl = geom.getElementsByTagName("mesh").item(0) as? Element ?: continue
            val sources = HashMap<String, FloatArray>()
            val srcEls = meshEl.getElementsByTagName("source")
            for (s in 0 until srcEls.length) {
                val sEl = srcEls.item(s) as? Element ?: continue
                val sid = sEl.getAttribute("id")
                val fa = sEl.getElementsByTagName("float_array").item(0)?.textContent ?: continue
                sources[sid] = parseFloatList(fa)
            }
            val vertsEls = meshEl.getElementsByTagName("vertices")
            val vertSourceAlias = HashMap<String, String>()
            for (v in 0 until vertsEls.length) {
                val vEl = vertsEls.item(v) as? Element ?: continue
                val vid = vEl.getAttribute("id")
                val inp = vEl.getElementsByTagName("input")
                for (k in 0 until inp.length) {
                    val inEl = inp.item(k) as? Element ?: continue
                    if (inEl.getAttribute("semantic") == "POSITION") {
                        vertSourceAlias[vid] = inEl.getAttribute("source").removePrefix("#")
                    }
                }
            }

            fun extractPrimitives(tagName: String, isPolylist: Boolean) {
                val els = meshEl.getElementsByTagName(tagName)
                for (pIdx in 0 until els.length) {
                    val el = els.item(pIdx) as? Element ?: continue
                    val inputs = el.getElementsByTagName("input")
                    var stride = 0
                    var posOff = -1; var posKey = ""
                    var nrmOff = -1; var nrmKey = ""
                    var uvOff = -1; var uvKey = ""
                    for (k in 0 until inputs.length) {
                        val inEl = inputs.item(k) as? Element ?: continue
                        val off = inEl.getAttribute("offset").toIntOrNull() ?: 0
                        if (off + 1 > stride) stride = off + 1
                        val sem = inEl.getAttribute("semantic").uppercase()
                        val rawSrc = inEl.getAttribute("source").removePrefix("#")
                        val resolvedSrc = vertSourceAlias[rawSrc] ?: rawSrc
                        when (sem) {
                            "VERTEX", "POSITION" -> if (posOff < 0) { posOff = off; posKey = resolvedSrc }
                            "NORMAL" -> if (nrmOff < 0) { nrmOff = off; nrmKey = resolvedSrc }
                            "TEXCOORD" -> if (uvOff < 0) { uvOff = off; uvKey = resolvedSrc }
                        }
                    }
                    if (posOff < 0 || stride <= 0) continue
                    val srcPos = sources[posKey] ?: continue
                    val srcNrm = sources[nrmKey]
                    val srcUv = sources[uvKey]
                    val rawIdx = el.getElementsByTagName("p").item(0)?.textContent?.let { parseIntList(it) } ?: continue
                    val vcounts = if (isPolylist) {
                        el.getElementsByTagName("vcount").item(0)?.textContent?.let { parseIntList(it) }
                    } else null

                    val outPos = ArrayList<Float>()
                    val outNrm = if (srcNrm != null) ArrayList<Float>() else null
                    val outUv = if (srcUv != null) ArrayList<Float>() else null
                    val outIdx = ArrayList<Int>()
                    val cache = HashMap<String, Int>()

                    fun internCorner(cBase: Int): Int {
                        val vi = rawIdx.getOrElse(cBase + posOff) { 0 }
                        val ni = if (nrmOff >= 0) rawIdx.getOrElse(cBase + nrmOff) { -1 } else -1
                        val ti = if (uvOff >= 0) rawIdx.getOrElse(cBase + uvOff) { -1 } else -1
                        return cache.getOrPut("$vi/$ni/$ti") {
                            val idx = outPos.size / 3
                            outPos.add(srcPos.getOrElse(vi * 3) { 0f })
                            outPos.add(srcPos.getOrElse(vi * 3 + 1) { 0f })
                            outPos.add(srcPos.getOrElse(vi * 3 + 2) { 0f })
                            if (outNrm != null && srcNrm != null) {
                                outNrm.add(srcNrm.getOrElse(ni * 3) { 0f })
                                outNrm.add(srcNrm.getOrElse(ni * 3 + 1) { 1f })
                                outNrm.add(srcNrm.getOrElse(ni * 3 + 2) { 0f })
                            }
                            if (outUv != null && srcUv != null) {
                                outUv.add(srcUv.getOrElse(ti * 2) { 0f })
                                outUv.add(srcUv.getOrElse(ti * 2 + 1) { 0f })
                            }
                            idx
                        }
                    }

                    if (vcounts != null) {
                        var cursor = 0
                        for (polyLen in vcounts) {
                            if (polyLen >= 3 && cursor + polyLen * stride <= rawIdx.size) {
                                val v0 = internCorner(cursor)
                                for (k in 1 until polyLen - 1) {
                                    outIdx.add(v0)
                                    outIdx.add(internCorner(cursor + k * stride))
                                    outIdx.add(internCorner(cursor + (k + 1) * stride))
                                }
                            }
                            cursor += polyLen * stride
                        }
                    } else {
                        var cursor = 0
                        while (cursor + 3 * stride <= rawIdx.size) {
                            outIdx.add(internCorner(cursor))
                            outIdx.add(internCorner(cursor + stride))
                            outIdx.add(internCorner(cursor + 2 * stride))
                            cursor += 3 * stride
                        }
                    }

                    if (outIdx.size >= 3) {
                        val matRef = el.getAttribute("material")
                        meshes += UniversalMesh(
                            id = "dae_mesh_${meshes.size}",
                            name = gName,
                            positions = outPos.toFloatArray(),
                            normals = outNrm?.toFloatArray(),
                            uvs = outUv?.toFloatArray(),
                            indices = outIdx.toIntArray(),
                            materialIndex = matIdxById[matRef] ?: 0
                        )
                    }
                }
            }
            extractPrimitives("triangles", isPolylist = false)
            extractPrimitives("polylist", isPolylist = true)
        }

        val name = meshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName)
        val nodes = meshes.mapIndexed { idx, m -> UniversalNode3D("dae_node_$idx", m.name, meshIndices = listOf(idx)) }
        return UniversalScene3D(FileFormatId.DAE, name, meshes, materials, textures, nodes, dependencies = deps, warnings = warnings.distinct())
    }

    fun exportDae(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_scene" }
        val sb = StringBuilder(4096)
        sb.appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.appendLine("""<COLLADA xmlns="http://www.collada.org/2005/11/COLLADASchema" version="1.4.1">""")
        sb.appendLine("""  <asset><contributor><authoring_tool>HEAVEN STUDIO</authoring_tool></contributor><up_axis>Y_UP</up_axis></asset>""")
        sb.appendLine("""  <library_geometries>""")
        scene.meshes.forEachIndexed { i, mesh ->
            val gid = "geom_$i"
            val s = options.scaleFactor
            val scaledPos = FloatArray(mesh.positions.size) { k -> mesh.positions[k] * s }
            sb.appendLine("""    <geometry id="$gid" name="${escapeXml(mesh.name)}"><mesh>""")
            sb.appendLine("""      <source id="${gid}_pos"><float_array id="${gid}_pos_arr" count="${scaledPos.size}">${scaledPos.joinToString(" ")}</float_array>""")
            sb.appendLine("""        <technique_common><accessor source="#${gid}_pos_arr" count="${mesh.vertexCount}" stride="3"><param name="X" type="float"/><param name="Y" type="float"/><param name="Z" type="float"/></accessor></technique_common></source>""")
            sb.appendLine("""      <vertices id="${gid}_verts"><input semantic="POSITION" source="#${gid}_pos"/></vertices>""")
            sb.appendLine("""      <triangles count="${mesh.triangleCount}"><input semantic="VERTEX" source="#${gid}_verts" offset="0"/><p>${mesh.indices.joinToString(" ")}</p></triangles>""")
            sb.appendLine("""    </mesh></geometry>""")
        }
        sb.appendLine("""  </library_geometries>""")
        sb.appendLine("""  <library_visual_scenes><visual_scene id="Scene" name="Scene">""")
        scene.meshes.forEachIndexed { i, m ->
            sb.appendLine("""    <node id="node_$i" name="${escapeXml(m.name)}"><instance_geometry url="#geom_$i"/></node>""")
        }
        sb.appendLine("""  </visual_scene></library_visual_scenes>""")
        sb.appendLine("""  <scene><instance_visual_scene url="#Scene"/></scene>""")
        sb.appendLine("""</COLLADA>""")
        return UniversalExportOutput(FileFormatId.DAE, "$cleanBase.dae", sb.toString().toByteArray(Charsets.UTF_8))
    }

    // ==================== X3D ====================

    fun importX3d(bytes: ByteArray, fileName: String): UniversalScene3D {
        val doc = parseXmlSecure(bytes)
        val ifsList = doc.getElementsByTagName("IndexedFaceSet")
        val meshes = ArrayList<UniversalMesh>()
        for (i in 0 until ifsList.length) {
            val ifs = ifsList.item(i) as? Element ?: continue
            val coordIndex = parseIntList(ifs.getAttribute("coordIndex"))
            val coordEl = ifs.getElementsByTagName("Coordinate").item(0) as? Element ?: continue
            val pts = parseFloatList(coordEl.getAttribute("point"))
            if (pts.size < 9) continue
            val tris = triangulateIndexedMinusOne(coordIndex)
            if (tris.size < 3) continue
            val nrmEl = ifs.getElementsByTagName("Normal").item(0) as? Element
            val norms = nrmEl?.getAttribute("vector")?.let { parseFloatList(it) }?.takeIf { it.size == pts.size }
            val tcEl = ifs.getElementsByTagName("TextureCoordinate").item(0) as? Element
            val uvs = tcEl?.getAttribute("point")?.let { parseFloatList(it) }?.takeIf { it.size == (pts.size / 3) * 2 }
            meshes += UniversalMesh("x3d_$i", "X3DShape_$i", pts, norms, uvs, null, tris)
        }
        val name = fileName.substringBeforeLast('.', fileName)
        return UniversalScene3D(FileFormatId.X3D, name, meshes)
    }

    fun exportX3d(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_x3d" }
        val sb = StringBuilder(2048)
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<X3D profile="Interchange" version="3.3"><Scene>""")
        scene.meshes.forEach { m ->
            val s = options.scaleFactor
            val pts = FloatArray(m.positions.size) { k -> m.positions[k] * s }
            val cIdx = StringBuilder()
            var t = 0
            while (t + 2 < m.indices.size) {
                cIdx.append("${m.indices[t]} ${m.indices[t + 1]} ${m.indices[t + 2]} -1 ")
                t += 3
            }
            sb.appendLine("""  <Shape><IndexedFaceSet coordIndex="${cIdx.toString().trim()}"><Coordinate point="${pts.joinToString(" ")}"/></IndexedFaceSet></Shape>""")
        }
        sb.appendLine("""</Scene></X3D>""")
        return UniversalExportOutput(FileFormatId.X3D, "$cleanBase.x3d", sb.toString().toByteArray(Charsets.UTF_8))
    }

    // ==================== AMF ====================

    fun importAmf(bytes: ByteArray, fileName: String): UniversalScene3D {
        val xmlBytes = if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            extractFirstZipEntryBytes(bytes) ?: throw IllegalArgumentException("Compressed AMF archive is empty.")
        } else bytes
        val doc = parseXmlSecure(xmlBytes)
        val meshes = ArrayList<UniversalMesh>()
        val objEls = doc.getElementsByTagName("object")
        for (oi in 0 until objEls.length) {
            val objEl = objEls.item(oi) as? Element ?: continue
            val meshEl = objEl.getElementsByTagName("mesh").item(0) as? Element ?: continue
            val vertsList = ArrayList<Float>()
            val vertEls = meshEl.getElementsByTagName("vertex")
            for (vi in 0 until vertEls.length) {
                val vEl = vertEls.item(vi) as? Element ?: continue
                val coords = vEl.getElementsByTagName("coordinates").item(0) as? Element ?: continue
                val x = coords.getElementsByTagName("x").item(0)?.textContent?.trim()?.toFloatOrNull() ?: 0f
                val y = coords.getElementsByTagName("y").item(0)?.textContent?.trim()?.toFloatOrNull() ?: 0f
                val z = coords.getElementsByTagName("z").item(0)?.textContent?.trim()?.toFloatOrNull() ?: 0f
                vertsList.add(x); vertsList.add(y); vertsList.add(z)
            }
            val trisList = ArrayList<Int>()
            val triEls = meshEl.getElementsByTagName("triangle")
            for (ti in 0 until triEls.length) {
                val tEl = triEls.item(ti) as? Element ?: continue
                val v1 = tEl.getElementsByTagName("v1").item(0)?.textContent?.trim()?.toIntOrNull() ?: continue
                val v2 = tEl.getElementsByTagName("v2").item(0)?.textContent?.trim()?.toIntOrNull() ?: continue
                val v3 = tEl.getElementsByTagName("v3").item(0)?.textContent?.trim()?.toIntOrNull() ?: continue
                trisList.add(v1); trisList.add(v2); trisList.add(v3)
            }
            if (vertsList.isNotEmpty() && trisList.size >= 3) {
                meshes += UniversalMesh("amf_$oi", "AmfObject_$oi", vertsList.toFloatArray(), indices = trisList.toIntArray(), doubleSided = true)
            }
        }
        return UniversalScene3D(FileFormatId.AMF, fileName.substringBeforeLast('.', fileName), meshes)
    }

    fun exportAmf(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_amf" }
        val sb = StringBuilder(2048)
        sb.appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.appendLine("""<amf unit="millimeter" version="1.1">""")
        scene.meshes.forEachIndexed { idx, m ->
            val s = options.scaleFactor
            sb.appendLine("""  <object id="$idx"><mesh><vertices>""")
            for (i in 0 until m.vertexCount) {
                sb.appendLine(String.format(Locale.US, "    <vertex><coordinates><x>%.5f</x><y>%.5f</y><z>%.5f</z></coordinates></vertex>", m.positions[i * 3] * s, m.positions[i * 3 + 1] * s, m.positions[i * 3 + 2] * s))
            }
            sb.appendLine("""  </vertices><volume>""")
            var t = 0
            while (t + 2 < m.indices.size) {
                sb.appendLine("    <triangle><v1>${m.indices[t]}</v1><v2>${m.indices[t + 1]}</v2><v3>${m.indices[t + 2]}</v3></triangle>")
                t += 3
            }
            sb.appendLine("""  </volume></mesh></object>""")
        }
        sb.appendLine("""</amf>""")
        return UniversalExportOutput(FileFormatId.AMF, "$cleanBase.amf", sb.toString().toByteArray(Charsets.UTF_8))
    }

    // ==================== 3MF (OPC ZIP PACKAGE) ====================

    fun import3mf(bytes: ByteArray, fileName: String): UniversalScene3D {
        var modelXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!FileValidationEngine.isSafeArchiveEntryPath(entry.name)) {
                    throw SecurityException("Blocked unsafe 3MF entry '${entry.name}'.")
                }
                if (entry.name.lowercase().endsWith(".model")) {
                    modelXml = zis.readBytes()
                    break
                }
            }
        }
        val xmlBytes = modelXml ?: throw IllegalArgumentException("3MF container has no .model payload.")
        val doc = parseXmlSecure(xmlBytes)
        val meshes = ArrayList<UniversalMesh>()
        val objEls = doc.getElementsByTagName("object")
        for (oi in 0 until objEls.length) {
            val objEl = objEls.item(oi) as? Element ?: continue
            val meshEl = objEl.getElementsByTagName("mesh").item(0) as? Element ?: continue
            val verts = ArrayList<Float>()
            val vEls = meshEl.getElementsByTagName("vertex")
            for (vi in 0 until vEls.length) {
                val v = vEls.item(vi) as? Element ?: continue
                verts.add(v.getAttribute("x").toFloatOrNull() ?: 0f)
                verts.add(v.getAttribute("y").toFloatOrNull() ?: 0f)
                verts.add(v.getAttribute("z").toFloatOrNull() ?: 0f)
            }
            val tris = ArrayList<Int>()
            val tEls = meshEl.getElementsByTagName("triangle")
            for (ti in 0 until tEls.length) {
                val t = tEls.item(ti) as? Element ?: continue
                val v1 = t.getAttribute("v1").toIntOrNull() ?: continue
                val v2 = t.getAttribute("v2").toIntOrNull() ?: continue
                val v3 = t.getAttribute("v3").toIntOrNull() ?: continue
                tris.add(v1); tris.add(v2); tris.add(v3)
            }
            if (verts.isNotEmpty() && tris.size >= 3) {
                val name = objEl.getAttribute("name").ifBlank { "Part_${oi + 1}" }
                meshes += UniversalMesh("3mf_$oi", name, verts.toFloatArray(), indices = tris.toIntArray(), doubleSided = true)
            }
        }
        return UniversalScene3D(FileFormatId.FMT_3MF, fileName.substringBeforeLast('.', fileName), meshes)
    }

    fun export3mf(scene: UniversalScene3D, baseName: String, options: ExportOptions3D): UniversalExportOutput {
        val cleanBase = baseName.substringBeforeLast('.', baseName).ifBlank { "heaven_3mf" }
        val modelSb = StringBuilder(2048)
        modelSb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        modelSb.appendLine("""<model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">""")
        modelSb.appendLine("""  <resources>""")
        scene.meshes.forEachIndexed { idx, m ->
            val oid = idx + 1
            val s = options.scaleFactor
            modelSb.appendLine("""    <object id="$oid" name="${escapeXml(m.name)}" type="model"><mesh><vertices>""")
            for (i in 0 until m.vertexCount) {
                modelSb.appendLine(String.format(Locale.US, """      <vertex x="%.5f" y="%.5f" z="%.5f" />""", m.positions[i * 3] * s, m.positions[i * 3 + 1] * s, m.positions[i * 3 + 2] * s))
            }
            modelSb.appendLine("""    </vertices><triangles>""")
            var t = 0
            while (t + 2 < m.indices.size) {
                modelSb.appendLine("""      <triangle v1="${m.indices[t]}" v2="${m.indices[t + 1]}" v3="${m.indices[t + 2]}" />""")
                t += 3
            }
            modelSb.appendLine("""    </triangles></mesh></object>""")
        }
        modelSb.appendLine("""  </resources><build>""")
        scene.meshes.indices.forEach { idx -> modelSb.appendLine("""    <item objectid="${idx + 1}" />""") }
        modelSb.appendLine("""  </build></model>""")

        val contentTypes = """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/></Types>"""
        val rels = """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/></Relationships>"""

        val baos = ByteArrayOutputStream(4096)
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml")); zos.write(contentTypes.toByteArray(Charsets.UTF_8)); zos.closeEntry()
            zos.putNextEntry(ZipEntry("_rels/.rels")); zos.write(rels.toByteArray(Charsets.UTF_8)); zos.closeEntry()
            zos.putNextEntry(ZipEntry("3D/3dmodel.model")); zos.write(modelSb.toString().toByteArray(Charsets.UTF_8)); zos.closeEntry()
        }
        return UniversalExportOutput(FileFormatId.FMT_3MF, "$cleanBase.3mf", baos.toByteArray())
    }

    // ==================== XML HELPERS ====================

    private fun parseXmlSecure(bytes: ByteArray): Document {
        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return dbf.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun parseFloatList(s: String): FloatArray {
        val parts = s.trim().split(Regex("[\\s,]+"))
        val out = ArrayList<Float>(parts.size)
        for (p in parts) p.toFloatOrNull()?.let { out.add(it) }
        return out.toFloatArray()
    }

    private fun parseIntList(s: String): IntArray {
        val parts = s.trim().split(Regex("[\\s,]+"))
        val out = ArrayList<Int>(parts.size)
        for (p in parts) p.toIntOrNull()?.let { out.add(it) }
        return out.toIntArray()
    }

    private fun triangulateIndexedMinusOne(indices: IntArray): IntArray {
        val tris = ArrayList<Int>()
        val poly = ArrayList<Int>(8)
        for (v in indices) {
            if (v < 0) {
                if (poly.size >= 3) {
                    for (k in 1 until poly.size - 1) {
                        tris.add(poly[0]); tris.add(poly[k]); tris.add(poly[k + 1])
                    }
                }
                poly.clear()
            } else {
                poly.add(v)
            }
        }
        if (poly.size >= 3) {
            for (k in 1 until poly.size - 1) {
                tris.add(poly[0]); tris.add(poly[k]); tris.add(poly[k + 1])
            }
        }
        return tris.toIntArray()
    }

    private fun extractFirstZipEntryBytes(bytes: ByteArray): ByteArray? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (!e.isDirectory && FileValidationEngine.isSafeArchiveEntryPath(e.name)) {
                    return zis.readBytes()
                }
            }
        }
        return null
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
