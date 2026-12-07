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
                    val uvInputs = ArrayList<Triple<Int, Int, String>>() // (setIndex, offset, srcKey)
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
                            "TEXCOORD" -> {
                                val setIdx = inEl.getAttribute("set").toIntOrNull() ?: uvInputs.size
                                uvInputs += Triple(setIdx, off, resolvedSrc)
                            }
                        }
                    }
                    uvInputs.sortBy { it.first }
                    if (posOff < 0 || stride <= 0) continue
                    val srcPos = sources[posKey] ?: continue
                    val srcNrm = sources[nrmKey]
                    val activeUvSources = uvInputs.mapNotNull { (setIdx, off, key) ->
                        sources[key]?.let { arr -> Triple(setIdx, off, arr) }
                    }
                    val rawIdx = el.getElementsByTagName("p").item(0)?.textContent?.let { parseIntList(it) } ?: continue
                    val vcounts = if (isPolylist) {
                        el.getElementsByTagName("vcount").item(0)?.textContent?.let { parseIntList(it) }
                    } else null

                    val outPos = ArrayList<Float>()
                    val outNrm = if (srcNrm != null) ArrayList<Float>() else null
                    val outUvs = Array(activeUvSources.size) { ArrayList<Float>() }
                    val outIdx = ArrayList<Int>()
                    val cache = HashMap<String, Int>()

                    fun internCorner(cBase: Int): Int {
                        val vi = rawIdx.getOrElse(cBase + posOff) { 0 }
                        val ni = if (nrmOff >= 0) rawIdx.getOrElse(cBase + nrmOff) { -1 } else -1
                        val key = if (activeUvSources.isEmpty()) "$vi/$ni" else buildString {
                            append(vi).append('/').append(ni)
                            for ((_, uOff, _) in activeUvSources) {
                                append('/').append(rawIdx.getOrElse(cBase + uOff) { -1 })
                            }
                        }
                        return cache.getOrPut(key) {
                            val idx = outPos.size / 3
                            outPos.add(srcPos.getOrElse(vi * 3) { 0f })
                            outPos.add(srcPos.getOrElse(vi * 3 + 1) { 0f })
                            outPos.add(srcPos.getOrElse(vi * 3 + 2) { 0f })
                            if (outNrm != null && srcNrm != null) {
                                outNrm.add(srcNrm.getOrElse(ni * 3) { 0f })
                                outNrm.add(srcNrm.getOrElse(ni * 3 + 1) { 1f })
                                outNrm.add(srcNrm.getOrElse(ni * 3 + 2) { 0f })
                            }
                            activeUvSources.forEachIndexed { ui, (_, uOff, srcArr) ->
                                val ti = rawIdx.getOrElse(cBase + uOff) { -1 }
                                outUvs[ui].add(srcArr.getOrElse(ti * 2) { 0f })
                                outUvs[ui].add(srcArr.getOrElse(ti * 2 + 1) { 0f })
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
                        val primaryUv = outUvs.firstOrNull()?.toFloatArray()
                        val extraChannels = if (outUvs.size > 1) {
                            (1 until outUvs.size).map { ci ->
                                UniversalUvChannel("UVMap.$ci", ci, outUvs[ci].toFloatArray(), false)
                            }
                        } else emptyList()
                        meshes += UniversalMesh(
                            id = "dae_mesh_${meshes.size}",
                            name = gName,
                            positions = outPos.toFloatArray(),
                            normals = outNrm?.toFloatArray(),
                            uvs = primaryUv,
                            indices = outIdx.toIntArray(),
                            materialIndex = matIdxById[matRef] ?: 0,
                            extraUvChannels = extraChannels
                        )
                    }
                }
            }
            extractPrimitives("triangles", isPolylist = false)
            extractPrimitives("polylist", isPolylist = true)
        }

        // Parse JOINT hierarchy & skin controllers if present
        val skins = ArrayList<UniversalSkin>()
        val jointNodes = ArrayList<UniversalNode3D>()
        val nodeEls = doc.getElementsByTagName("node")
        val jointIdToIdx = HashMap<String, Int>()
        val daeJointParentIds = HashMap<String, String?>()
        val jointElements = ArrayList<Element>()
        for (i in 0 until nodeEls.length) {
            val nEl = nodeEls.item(i) as? Element ?: continue
            if (nEl.getAttribute("type").equals("JOINT", ignoreCase = true)) {
                val jid = nEl.getAttribute("id").ifBlank { "joint_${jointElements.size}" }
                jointIdToIdx[jid] = jointElements.size
                jointElements += nEl
                val pEl = nEl.parentNode as? Element
                daeJointParentIds[jid] = if (pEl != null && pEl.tagName == "node" && pEl.getAttribute("type").equals("JOINT", ignoreCase = true)) {
                    pEl.getAttribute("id").ifBlank { null }
                } else null
            }
        }
        jointElements.forEachIndexed { ji, el ->
            val jid = el.getAttribute("id").ifBlank { "joint_$ji" }
            val jName = el.getAttribute("name").ifBlank { jid }
            val transText = (el.getElementsByTagName("translate").item(0) as? Element)?.textContent
            val tVals = transText?.let { parseFloatList(it) }
            val tx = tVals?.getOrNull(0)?.toDouble() ?: 0.0
            val ty = tVals?.getOrNull(1)?.toDouble() ?: 0.0
            val tz = tVals?.getOrNull(2)?.toDouble() ?: 0.0
            jointNodes += UniversalNode3D(
                id = "dae_joint_$ji",
                name = jName,
                parentId = daeJointParentIds[jid]?.let { pid -> jointIdToIdx[pid]?.let { "dae_joint_$it" } },
                translation = doubleArrayOf(tx, ty, tz),
                extraAttributes = mapOf("isJoint" to "true")
            )
        }

        val skinEls = doc.getElementsByTagName("skin")
        val finalMeshes = meshes.toMutableList()
        val skinnedMeshIndices = HashSet<Int>()
        if (skinEls.length > 0 || jointNodes.isNotEmpty()) {
            var jointNames = jointNodes.map { it.name }
            var ibmFloats: FloatArray? = null
            for (sIdx in 0 until skinEls.length) {
                val skinEl = skinEls.item(sIdx) as? Element ?: continue
                val sourceAttr = skinEl.getAttribute("source").removePrefix("#")
                val targetMeshIdx = if (sourceAttr.startsWith("geom_")) {
                    sourceAttr.removePrefix("geom_").toIntOrNull()?.coerceIn(0, (finalMeshes.size - 1).coerceAtLeast(0)) ?: sIdx
                } else {
                    sIdx.coerceIn(0, (finalMeshes.size - 1).coerceAtLeast(0))
                }

                val srcNamesMap = HashMap<String, List<String>>()
                val naEls = skinEl.getElementsByTagName("Name_array")
                for (i in 0 until naEls.length) {
                    val na = naEls.item(i) as? Element ?: continue
                    val pSrc = (na.parentNode as? Element)?.getAttribute("id").orEmpty()
                    srcNamesMap[pSrc] = na.textContent.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                }
                val faMap = HashMap<String, FloatArray>()
                val faEls = skinEl.getElementsByTagName("float_array")
                for (i in 0 until faEls.length) {
                    val fa = faEls.item(i) as? Element ?: continue
                    val pSrc = (fa.parentNode as? Element)?.getAttribute("id").orEmpty()
                    faMap[pSrc] = parseFloatList(fa.textContent)
                }

                val jointsEl = skinEl.getElementsByTagName("joints").item(0) as? Element
                var jointKey = ""; var ibmKey = ""
                if (jointsEl != null) {
                    val jIn = jointsEl.getElementsByTagName("input")
                    for (i in 0 until jIn.length) {
                        val el = jIn.item(i) as? Element ?: continue
                        when (el.getAttribute("semantic").uppercase()) {
                            "JOINT" -> jointKey = el.getAttribute("source").removePrefix("#")
                            "INV_BIND_MATRIX" -> ibmKey = el.getAttribute("source").removePrefix("#")
                        }
                    }
                }
                if (sIdx == 0) {
                    srcNamesMap[jointKey]?.takeIf { it.isNotEmpty() }?.let { jointNames = it }
                    ibmFloats = faMap[ibmKey]
                }

                val vwEl = skinEl.getElementsByTagName("vertex_weights").item(0) as? Element
                if (vwEl != null && targetMeshIdx in finalMeshes.indices) {
                    var wKey = ""; var jOff = 0; var wOff = 1
                    val vwIn = vwEl.getElementsByTagName("input")
                    for (i in 0 until vwIn.length) {
                        val el = vwIn.item(i) as? Element ?: continue
                        val off = el.getAttribute("offset").toIntOrNull() ?: 0
                        when (el.getAttribute("semantic").uppercase()) {
                            "JOINT" -> jOff = off
                            "WEIGHT" -> { wOff = off; wKey = el.getAttribute("source").removePrefix("#") }
                        }
                    }
                    val stride = maxOf(jOff, wOff) + 1
                    val wArr = faMap[wKey]
                    val vcounts = vwEl.getElementsByTagName("vcount").item(0)?.textContent?.let { parseIntList(it) }
                    val vRaw = vwEl.getElementsByTagName("v").item(0)?.textContent?.let { parseIntList(it) }
                    if (wArr != null && vcounts != null && vRaw != null) {
                        val targetMesh = finalMeshes[targetMeshIdx]
                        val vc = targetMesh.vertexCount
                        val jIdxOut = IntArray(vc * 4)
                        val jWOut = FloatArray(vc * 4)
                        var cur = 0
                        for (v in 0 until minOf(vc, vcounts.size)) {
                            val nInf = vcounts[v]
                            val list = ArrayList<Pair<Int, Float>>(nInf)
                            for (k in 0 until nInf) {
                                if (cur + stride <= vRaw.size) {
                                    val ji = vRaw[cur + jOff].coerceAtLeast(0)
                                    val wi = vRaw[cur + wOff]
                                    val w = wArr.getOrElse(wi) { 0f }
                                    if (w > 1e-4f) list += ji to w
                                }
                                cur += stride
                            }
                            val top = list.sortedByDescending { it.second }.take(4)
                            val sum = top.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1e-6f)
                            top.forEachIndexed { slot, (ji, w) ->
                                jIdxOut[v * 4 + slot] = ji
                                jWOut[v * 4 + slot] = w / sum
                            }
                        }
                        finalMeshes[targetMeshIdx] = targetMesh.copy(jointIndices = jIdxOut, jointWeights = jWOut)
                        skinnedMeshIndices += targetMeshIdx
                    }
                }
            }

            val pJointIdx = jointElements.map { el ->
                val jid = el.getAttribute("id")
                val pid = daeJointParentIds[jid]
                if (pid != null) jointIdToIdx[pid] ?: -1 else -1
            }
            if (jointNames.isNotEmpty()) {
                skins += UniversalSkin(
                    id = "dae_skin_0",
                    name = "ColladaSkin",
                    jointNames = jointNames,
                    parentJointIndices = pJointIdx,
                    jointNodeIds = jointNodes.map { it.id },
                    inverseBindMatrices = ibmFloats
                )
            }
        }

        val name = finalMeshes.firstOrNull()?.name ?: fileName.substringBeforeLast('.', fileName)
        val meshNodes = finalMeshes.mapIndexed { idx, m ->
            UniversalNode3D("dae_node_$idx", m.name, meshIndices = listOf(idx), skinIndex = if (skins.isNotEmpty() && (idx in skinnedMeshIndices || idx == 0)) 0 else null)
        }
        return UniversalScene3D(FileFormatId.DAE, name, finalMeshes, materials, textures, meshNodes + jointNodes, skins = skins, dependencies = deps, warnings = warnings.distinct())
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
            val uvSets = ArrayList<Pair<Int, FloatArray>>()
            mesh.uvs?.takeIf { it.size == mesh.vertexCount * 2 }?.let { uvSets += 0 to it }
            mesh.extraUvChannels.take(3).forEachIndexed { ei, ch ->
                if (ch.uvs.size == mesh.vertexCount * 2) uvSets += (ei + 1) to ch.uvs
            }
            for ((setIdx, arr) in uvSets) {
                sb.appendLine("""      <source id="${gid}_uv_$setIdx"><float_array id="${gid}_uv_${setIdx}_arr" count="${arr.size}">${arr.joinToString(" ")}</float_array>""")
                sb.appendLine("""        <technique_common><accessor source="#${gid}_uv_${setIdx}_arr" count="${mesh.vertexCount}" stride="2"><param name="S" type="float"/><param name="T" type="float"/></accessor></technique_common></source>""")
            }
            sb.appendLine("""      <vertices id="${gid}_verts"><input semantic="POSITION" source="#${gid}_pos"/></vertices>""")
            val uvInputsXml = uvSets.joinToString("") { (setIdx, _) ->
                """<input semantic="TEXCOORD" source="#${gid}_uv_$setIdx" offset="0" set="$setIdx"/>"""
            }
            sb.appendLine("""      <triangles count="${mesh.triangleCount}"><input semantic="VERTEX" source="#${gid}_verts" offset="0"/>$uvInputsXml<p>${mesh.indices.joinToString(" ")}</p></triangles>""")
            sb.appendLine("""    </mesh></geometry>""")
        }
        sb.appendLine("""  </library_geometries>""")

        val primarySkin = scene.skins.firstOrNull()
        val hasSkin = primarySkin != null && primarySkin.jointNames.isNotEmpty() && scene.meshes.isNotEmpty()
        val skinnedMeshSet = HashSet<Int>()
        if (hasSkin && primarySkin != null) {
            val jc = primarySkin.jointNames.size
            val jNames = primarySkin.jointNames.joinToString(" ") { escapeXml(it.replace(' ', '_')) }
            val ibmFloats = primarySkin.inverseBindMatrices?.takeIf { it.size == jc * 16 } ?: FloatArray(jc * 16).apply {
                for (j in 0 until jc) {
                    val b = j * 16
                    this[b] = 1f; this[b + 5] = 1f; this[b + 10] = 1f; this[b + 15] = 1f
                }
            }
            sb.appendLine("""  <library_controllers>""")
            scene.meshes.forEachIndexed { mIdx, mesh ->
                val jiArr = mesh.jointIndices
                val jwArr = mesh.jointWeights
                if (mIdx > 0 && (jiArr == null || jwArr == null)) return@forEachIndexed
                skinnedMeshSet += mIdx
                val weightsList = ArrayList<Float>()
                val vcounts = IntArray(mesh.vertexCount)
                val pairs = ArrayList<Int>()
                for (v in 0 until mesh.vertexCount) {
                    var cnt = 0
                    if (jiArr != null && jwArr != null) {
                        for (slot in 0 until 4) {
                            val ji = jiArr[v * 4 + slot]
                            val w = jwArr[v * 4 + slot]
                            if (w > 1e-4f && ji in 0 until jc) {
                                val wIdx = weightsList.size
                                weightsList += w
                                pairs += ji
                                pairs += wIdx
                                cnt++
                            }
                        }
                    }
                    vcounts[v] = cnt
                }
                if (weightsList.isEmpty()) weightsList += 1.0f
                val ctrlPrefix = "skin_${mIdx}"
                sb.appendLine("""    <controller id="skin_ctrl_$mIdx" name="${escapeXml("${primarySkin.name}_$mIdx")}">""")
                sb.appendLine("""      <skin source="#geom_$mIdx">""")
                sb.appendLine("""        <bind_shape_matrix>1 0 0 0 0 1 0 0 0 0 1 0 0 0 0 1</bind_shape_matrix>""")
                sb.appendLine("""        <source id="${ctrlPrefix}_joints"><Name_array id="${ctrlPrefix}_joints_arr" count="$jc">$jNames</Name_array><technique_common><accessor source="#${ctrlPrefix}_joints_arr" count="$jc" stride="1"><param name="JOINT" type="name"/></accessor></technique_common></source>""")
                sb.appendLine("""        <source id="${ctrlPrefix}_ibm"><float_array id="${ctrlPrefix}_ibm_arr" count="${ibmFloats.size}">${ibmFloats.joinToString(" ")}</float_array><technique_common><accessor source="#${ctrlPrefix}_ibm_arr" count="$jc" stride="16"><param name="TRANSFORM" type="float4x4"/></accessor></technique_common></source>""")
                sb.appendLine("""        <source id="${ctrlPrefix}_weights"><float_array id="${ctrlPrefix}_weights_arr" count="${weightsList.size}">${weightsList.joinToString(" ")}</float_array><technique_common><accessor source="#${ctrlPrefix}_weights_arr" count="${weightsList.size}" stride="1"><param name="WEIGHT" type="float"/></accessor></technique_common></source>""")
                sb.appendLine("""        <joints><input semantic="JOINT" source="#${ctrlPrefix}_joints"/><input semantic="INV_BIND_MATRIX" source="#${ctrlPrefix}_ibm"/></joints>""")
                sb.appendLine("""        <vertex_weights count="${mesh.vertexCount}"><input semantic="JOINT" source="#${ctrlPrefix}_joints" offset="0"/><input semantic="WEIGHT" source="#${ctrlPrefix}_weights" offset="1"/><vcount>${vcounts.joinToString(" ")}</vcount><v>${pairs.joinToString(" ")}</v></vertex_weights>""")
                sb.appendLine("""      </skin>""")
                sb.appendLine("""    </controller>""")
            }
            sb.appendLine("""  </library_controllers>""")
        }

        sb.appendLine("""  <library_visual_scenes><visual_scene id="Scene" name="Scene">""")
        if (hasSkin && primarySkin != null) {
            val nodeById = scene.nodes.associateBy { it.id }
            val childrenByParent = HashMap<Int, MutableList<Int>>()
            val roots = ArrayList<Int>()
            primarySkin.jointNames.indices.forEach { ji ->
                val p = primarySkin.parentJointIndices.getOrNull(ji) ?: -1
                if (p >= 0 && p != ji) childrenByParent.getOrPut(p) { ArrayList() }.add(ji) else roots += ji
            }
            fun emitJointNode(ji: Int, indent: String) {
                val jName = escapeXml(primarySkin.jointNames[ji].replace(' ', '_'))
                val node = primarySkin.jointNodeIds.getOrNull(ji)?.let { nodeById[it] }
                val tx = (node?.translation?.getOrNull(0) ?: 0.0) * options.scaleFactor
                val ty = (node?.translation?.getOrNull(1) ?: 0.0) * options.scaleFactor
                val tz = (node?.translation?.getOrNull(2) ?: 0.0) * options.scaleFactor
                sb.appendLine("""$indent<node id="joint_$ji" name="$jName" sid="$jName" type="JOINT">""")
                sb.appendLine("""$indent  <translate>$tx $ty $tz</translate>""")
                childrenByParent[ji]?.forEach { childIdx -> emitJointNode(childIdx, "$indent  ") }
                sb.appendLine("""$indent</node>""")
            }
            roots.forEach { emitJointNode(it, "    ") }
            val firstRootId = roots.firstOrNull()?.let { "joint_$it" } ?: "joint_0"
            scene.meshes.forEachIndexed { i, m ->
                if (i in skinnedMeshSet) {
                    sb.appendLine("""    <node id="node_$i" name="${escapeXml(m.name)}"><instance_controller url="#skin_ctrl_$i"><skeleton>#$firstRootId</skeleton></instance_controller></node>""")
                } else {
                    sb.appendLine("""    <node id="node_$i" name="${escapeXml(m.name)}"><instance_geometry url="#geom_$i"/></node>""")
                }
            }
        } else {
            scene.meshes.forEachIndexed { i, m ->
                sb.appendLine("""    <node id="node_$i" name="${escapeXml(m.name)}"><instance_geometry url="#geom_$i"/></node>""")
            }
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
