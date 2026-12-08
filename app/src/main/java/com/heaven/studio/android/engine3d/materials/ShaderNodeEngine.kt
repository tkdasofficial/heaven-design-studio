package com.heaven.studio.android.engine3d.materials

import com.heaven.studio.android.domain.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

/**
 * Phase 5 Shader & Material Node Graph Engine.
 * Supports all 25 ShaderNodeType nodes: DAG editing (create, delete, duplicate, select,
 * move, connect with cycle check, disconnect, group, parameter edit, search, auto-layout),
 * pure-Kotlin JSON persistence, and pixel-accurate procedural PBR evaluation & preview rendering.
 */
object ShaderNodeEngine {

    enum class SocketDataType { SHADER, COLOR, FLOAT, VECTOR }

    data class SocketSpec(val name: String, val dataType: SocketDataType)

    data class NodeSignature(
        val inputs: List<SocketSpec>,
        val outputs: List<SocketSpec>
    )

    data class EvaluatedShaderSample(
        val baseR: Float = 0.72f,
        val baseG: Float = 0.72f,
        val baseB: Float = 0.72f,
        val metallic: Float = 0.0f,
        val roughness: Float = 0.5f,
        val emissionR: Float = 0f,
        val emissionG: Float = 0f,
        val emissionB: Float = 0f,
        val normalX: Float = 0f,
        val normalY: Float = 0f,
        val normalZ: Float = 1f,
        val alpha: Float = 1f,
        val specular: Float = 0.5f
    )

    private val shaderOut = listOf(SocketSpec("Shader", SocketDataType.SHADER))
    private val colorOut = listOf(SocketSpec("Color", SocketDataType.COLOR), SocketSpec("Alpha", SocketDataType.FLOAT))
    private val floatOut = listOf(SocketSpec("Value", SocketDataType.FLOAT))
    private val vecOut = listOf(SocketSpec("Vector", SocketDataType.VECTOR))

    fun signatureFor(type: ShaderNodeType): NodeSignature = when (type) {
        ShaderNodeType.PRINCIPLED_PBR -> NodeSignature(
            inputs = listOf(
                SocketSpec("Base Color", SocketDataType.COLOR),
                SocketSpec("Metallic", SocketDataType.FLOAT),
                SocketSpec("Roughness", SocketDataType.FLOAT),
                SocketSpec("Emission", SocketDataType.COLOR),
                SocketSpec("Alpha", SocketDataType.FLOAT),
                SocketSpec("Normal", SocketDataType.VECTOR)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.DIFFUSE_BSDF -> NodeSignature(
            inputs = listOf(
                SocketSpec("Color", SocketDataType.COLOR),
                SocketSpec("Roughness", SocketDataType.FLOAT),
                SocketSpec("Normal", SocketDataType.VECTOR)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.GLOSSY_BSDF -> NodeSignature(
            inputs = listOf(
                SocketSpec("Color", SocketDataType.COLOR),
                SocketSpec("Roughness", SocketDataType.FLOAT),
                SocketSpec("Normal", SocketDataType.VECTOR)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.EMISSION_SHADER -> NodeSignature(
            inputs = listOf(
                SocketSpec("Color", SocketDataType.COLOR),
                SocketSpec("Strength", SocketDataType.FLOAT)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.TRANSPARENT_BSDF -> NodeSignature(
            inputs = listOf(SocketSpec("Color", SocketDataType.COLOR), SocketSpec("Alpha", SocketDataType.FLOAT)),
            outputs = shaderOut
        )
        ShaderNodeType.MIX_SHADER -> NodeSignature(
            inputs = listOf(
                SocketSpec("Factor", SocketDataType.FLOAT),
                SocketSpec("Shader A", SocketDataType.SHADER),
                SocketSpec("Shader B", SocketDataType.SHADER)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.ADD_SHADER -> NodeSignature(
            inputs = listOf(
                SocketSpec("Shader A", SocketDataType.SHADER),
                SocketSpec("Shader B", SocketDataType.SHADER)
            ),
            outputs = shaderOut
        )
        ShaderNodeType.IMAGE_TEXTURE -> NodeSignature(
            inputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR)),
            outputs = colorOut
        )
        ShaderNodeType.UV_COORDS -> NodeSignature(emptyList(), vecOut)
        ShaderNodeType.GENERATED_COORDS -> NodeSignature(emptyList(), vecOut)
        ShaderNodeType.NORMAL_MAP -> NodeSignature(
            inputs = listOf(SocketSpec("Strength", SocketDataType.FLOAT), SocketSpec("Color", SocketDataType.COLOR)),
            outputs = vecOut
        )
        ShaderNodeType.BUMP -> NodeSignature(
            inputs = listOf(SocketSpec("Strength", SocketDataType.FLOAT), SocketSpec("Height", SocketDataType.FLOAT)),
            outputs = vecOut
        )
        ShaderNodeType.COLOR_RAMP -> NodeSignature(
            inputs = listOf(SocketSpec("Fac", SocketDataType.FLOAT)),
            outputs = colorOut
        )
        ShaderNodeType.RGB_COLOR -> NodeSignature(emptyList(), listOf(SocketSpec("Color", SocketDataType.COLOR)))
        ShaderNodeType.VALUE_SCALAR -> NodeSignature(emptyList(), floatOut)
        ShaderNodeType.MATH -> NodeSignature(
            inputs = listOf(SocketSpec("A", SocketDataType.FLOAT), SocketSpec("B", SocketDataType.FLOAT)),
            outputs = floatOut
        )
        ShaderNodeType.VECTOR_MATH -> NodeSignature(
            inputs = listOf(SocketSpec("A", SocketDataType.VECTOR), SocketSpec("B", SocketDataType.VECTOR)),
            outputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR), SocketSpec("Value", SocketDataType.FLOAT))
        )
        ShaderNodeType.MAPPING -> NodeSignature(
            inputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR)),
            outputs = vecOut
        )
        ShaderNodeType.NOISE_TEXTURE -> NodeSignature(
            inputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR), SocketSpec("Scale", SocketDataType.FLOAT)),
            outputs = listOf(SocketSpec("Fac", SocketDataType.FLOAT), SocketSpec("Color", SocketDataType.COLOR))
        )
        ShaderNodeType.VORONOI_TEXTURE -> NodeSignature(
            inputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR), SocketSpec("Scale", SocketDataType.FLOAT)),
            outputs = listOf(SocketSpec("Distance", SocketDataType.FLOAT), SocketSpec("Color", SocketDataType.COLOR))
        )
        ShaderNodeType.CHECKER_TEXTURE -> NodeSignature(
            inputs = listOf(
                SocketSpec("Vector", SocketDataType.VECTOR),
                SocketSpec("Scale", SocketDataType.FLOAT),
                SocketSpec("Color1", SocketDataType.COLOR),
                SocketSpec("Color2", SocketDataType.COLOR)
            ),
            outputs = listOf(SocketSpec("Color", SocketDataType.COLOR), SocketSpec("Fac", SocketDataType.FLOAT))
        )
        ShaderNodeType.GRADIENT_TEXTURE -> NodeSignature(
            inputs = listOf(SocketSpec("Vector", SocketDataType.VECTOR)),
            outputs = listOf(SocketSpec("Color", SocketDataType.COLOR), SocketSpec("Fac", SocketDataType.FLOAT))
        )
        ShaderNodeType.FRESNEL -> NodeSignature(
            inputs = listOf(SocketSpec("IOR", SocketDataType.FLOAT)),
            outputs = listOf(SocketSpec("Fac", SocketDataType.FLOAT))
        )
        ShaderNodeType.SEPARATE_COLOR -> NodeSignature(
            inputs = listOf(SocketSpec("Color", SocketDataType.COLOR)),
            outputs = listOf(
                SocketSpec("Red", SocketDataType.FLOAT),
                SocketSpec("Green", SocketDataType.FLOAT),
                SocketSpec("Blue", SocketDataType.FLOAT)
            )
        )
        ShaderNodeType.COMBINE_COLOR -> NodeSignature(
            inputs = listOf(
                SocketSpec("Red", SocketDataType.FLOAT),
                SocketSpec("Green", SocketDataType.FLOAT),
                SocketSpec("Blue", SocketDataType.FLOAT)
            ),
            outputs = listOf(SocketSpec("Color", SocketDataType.COLOR))
        )
    }

    fun createDefaultPrincipledGraph(mat: MaterialSlot3D): ShaderNodeGraph {
        val uvNode = ShaderNode(id = "n_uv", type = ShaderNodeType.UV_COORDS, x = 40f, y = 140f)
        val noiseNode = ShaderNode(
            id = "n_noise",
            type = ShaderNodeType.NOISE_TEXTURE,
            x = 250f,
            y = 140f,
            floatParams = mapOf("Scale" to 6.0f, "Detail" to 4.0f)
        )
        val rampNode = ShaderNode(
            id = "n_ramp",
            type = ShaderNodeType.COLOR_RAMP,
            x = 460f,
            y = 140f,
            rampStops = listOf(
                ColorRampStop(0.15f, mat.baseColorArgb),
                ColorRampStop(0.85f, lightenArgb(mat.baseColorArgb, 0.25f))
            )
        )
        val pbrNode = ShaderNode(
            id = "n_pbr",
            type = ShaderNodeType.PRINCIPLED_PBR,
            x = 700f,
            y = 120f,
            isOutputRoot = true,
            floatParams = mapOf(
                "Metallic" to mat.metallic,
                "Roughness" to mat.roughness,
                "Alpha" to mat.alpha
            ),
            colorParams = mapOf(
                "Base Color" to mat.baseColorArgb,
                "Emission" to if (mat.emissionStrength > 0f) mat.emissionArgb else 0xFF000000
            )
        )
        val links = listOf(
            ShaderLink("l_uv_noise", uvNode.id, "Vector", noiseNode.id, "Vector"),
            ShaderLink("l_noise_ramp", noiseNode.id, "Fac", rampNode.id, "Fac"),
            ShaderLink("l_ramp_pbr", rampNode.id, "Color", pbrNode.id, "Base Color")
        )
        return ShaderNodeGraph(
            id = "graph_${mat.id}",
            name = "${mat.name} Shader",
            nodes = listOf(uvNode, noiseNode, rampNode, pbrNode),
            links = links,
            outputNodeId = pbrNode.id
        )
    }

    fun createNode(type: ShaderNodeType, x: Float = 180f, y: Float = 180f): ShaderNode {
        val defaultFloats = when (type) {
            ShaderNodeType.PRINCIPLED_PBR -> mapOf("Metallic" to 0.1f, "Roughness" to 0.45f, "Alpha" to 1.0f)
            ShaderNodeType.DIFFUSE_BSDF -> mapOf("Roughness" to 0.85f)
            ShaderNodeType.GLOSSY_BSDF -> mapOf("Roughness" to 0.12f)
            ShaderNodeType.EMISSION_SHADER -> mapOf("Strength" to 2.0f)
            ShaderNodeType.MIX_SHADER -> mapOf("Factor" to 0.5f)
            ShaderNodeType.NORMAL_MAP -> mapOf("Strength" to 1.0f)
            ShaderNodeType.BUMP -> mapOf("Strength" to 0.6f)
            ShaderNodeType.VALUE_SCALAR -> mapOf("Value" to 0.5f)
            ShaderNodeType.MATH -> mapOf("A" to 0.5f, "B" to 0.5f)
            ShaderNodeType.VECTOR_MATH -> mapOf("Scale" to 1.0f)
            ShaderNodeType.MAPPING -> mapOf("ScaleX" to 1f, "ScaleY" to 1f, "OffsetX" to 0f, "OffsetY" to 0f, "RotDeg" to 0f)
            ShaderNodeType.NOISE_TEXTURE -> mapOf("Scale" to 8.0f, "Detail" to 4.0f)
            ShaderNodeType.VORONOI_TEXTURE -> mapOf("Scale" to 6.0f)
            ShaderNodeType.CHECKER_TEXTURE -> mapOf("Scale" to 8.0f)
            ShaderNodeType.FRESNEL -> mapOf("IOR" to 1.45f)
            else -> emptyMap()
        }
        val defaultColors = when (type) {
            ShaderNodeType.PRINCIPLED_PBR,
            ShaderNodeType.DIFFUSE_BSDF,
            ShaderNodeType.GLOSSY_BSDF,
            ShaderNodeType.RGB_COLOR -> mapOf("Color" to 0xFF38BDF8, "Base Color" to 0xFF38BDF8)
            ShaderNodeType.EMISSION_SHADER -> mapOf("Color" to 0xFF38BDF8)
            ShaderNodeType.CHECKER_TEXTURE -> mapOf("Color1" to 0xFF1E293B, "Color2" to 0xFFE2E8F0)
            else -> emptyMap()
        }
        val defaultStrings = when (type) {
            ShaderNodeType.MATH -> mapOf("op" to ShaderMathOp.MULTIPLY.name)
            ShaderNodeType.VECTOR_MATH -> mapOf("op" to ShaderVectorOp.ADD.name)
            ShaderNodeType.GRADIENT_TEXTURE -> mapOf("mode" to "LINEAR")
            else -> emptyMap()
        }
        return ShaderNode(
            type = type,
            title = type.label,
            x = x,
            y = y,
            isOutputRoot = type == ShaderNodeType.PRINCIPLED_PBR,
            floatParams = defaultFloats,
            colorParams = defaultColors,
            stringParams = defaultStrings
        )
    }

    fun addNode(graph: ShaderNodeGraph, type: ShaderNodeType, x: Float, y: Float): Pair<ShaderNodeGraph, ShaderNode> {
        val node = createNode(type, x, y)
        val outId = graph.outputNodeId ?: if (node.isOutputRoot) node.id else null
        return graph.copy(nodes = graph.nodes + node, outputNodeId = outId) to node
    }

    fun deleteNodes(graph: ShaderNodeGraph, nodeIds: Set<String>): ShaderNodeGraph {
        val remaining = graph.nodes.filterNot { it.id in nodeIds }
        val remainingIds = remaining.map { it.id }.toSet()
        val links = graph.links.filter { it.fromNodeId in remainingIds && it.toNodeId in remainingIds }
        val outId = if (graph.outputNodeId in remainingIds) graph.outputNodeId
        else remaining.firstOrNull { it.isOutputRoot }?.id
        return graph.copy(nodes = remaining, links = links, outputNodeId = outId)
    }

    fun duplicateNodes(graph: ShaderNodeGraph, nodeIds: Set<String>, offsetX: Float = 44f, offsetY: Float = 44f): Pair<ShaderNodeGraph, Set<String>> {
        val toDup = graph.nodes.filter { it.id in nodeIds }
        if (toDup.isEmpty()) return graph to emptySet()
        val idMap = HashMap<String, String>()
        val cloned = toDup.map { src ->
            val nid = "snode_${UUID.randomUUID().toString().take(8)}"
            idMap[src.id] = nid
            src.copy(id = nid, title = "${src.title} Copy", x = src.x + offsetX, y = src.y + offsetY, isOutputRoot = false)
        }
        val clonedLinks = graph.links.mapNotNull { l ->
            val nf = idMap[l.fromNodeId]
            val nt = idMap[l.toNodeId]
            if (nf != null && nt != null) {
                ShaderLink(fromNodeId = nf, fromSocket = l.fromSocket, toNodeId = nt, toSocket = l.toSocket)
            } else null
        }
        return graph.copy(nodes = graph.nodes + cloned, links = graph.links + clonedLinks) to idMap.values.toSet()
    }

    fun moveNode(graph: ShaderNodeGraph, nodeId: String, x: Float, y: Float): ShaderNodeGraph =
        graph.copy(nodes = graph.nodes.map { if (it.id == nodeId) it.copy(x = x, y = y) else it })

    fun connectNodes(
        graph: ShaderNodeGraph,
        fromNodeId: String,
        fromSocket: String,
        toNodeId: String,
        toSocket: String
    ): ShaderNodeGraph {
        if (fromNodeId == toNodeId) return graph
        if (wouldCreateCycle(graph, fromNodeId, toNodeId)) return graph
        val cleaned = graph.links.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket }
        val link = ShaderLink(fromNodeId = fromNodeId, fromSocket = fromSocket, toNodeId = toNodeId, toSocket = toSocket)
        return graph.copy(links = cleaned + link)
    }

    fun disconnectInput(graph: ShaderNodeGraph, toNodeId: String, toSocket: String): ShaderNodeGraph =
        graph.copy(links = graph.links.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket })

    fun disconnectLinkById(graph: ShaderNodeGraph, linkId: String): ShaderNodeGraph =
        graph.copy(links = graph.links.filterNot { it.id == linkId })

    fun groupNodes(graph: ShaderNodeGraph, nodeIds: Set<String>, groupName: String): ShaderNodeGraph {
        if (nodeIds.isEmpty()) return graph
        val grp = ShaderNodeGroup("sgrp_${UUID.randomUUID().toString().take(8)}", groupName.ifBlank { "Node Group" })
        return graph.copy(
            groups = graph.groups + grp,
            nodes = graph.nodes.map { if (it.id in nodeIds) it.copy(groupId = grp.id) else it }
        )
    }

    fun autoArrangeNodes(graph: ShaderNodeGraph): ShaderNodeGraph {
        val deps = HashMap<String, MutableList<String>>()
        graph.links.forEach { l -> deps.getOrPut(l.toNodeId) { ArrayList() }.add(l.fromNodeId) }
        val depths = HashMap<String, Int>()
        fun depth(id: String, vis: HashSet<String>): Int {
            depths[id]?.let { return it }
            if (!vis.add(id)) return 0
            val d = (deps[id]?.maxOfOrNull { depth(it, vis) + 1 } ?: 0)
            depths[id] = d
            return d
        }
        graph.nodes.forEach { depth(it.id, HashSet()) }
        val byCol = graph.nodes.groupBy { depths[it.id] ?: 0 }
        val arranged = ArrayList<ShaderNode>(graph.nodes.size)
        byCol.toSortedMap().forEach { (col, list) ->
            list.forEachIndexed { row, node ->
                arranged += node.copy(x = 40f + col * 210f, y = 40f + row * 130f)
            }
        }
        return graph.copy(nodes = arranged)
    }

    fun searchNodeTypes(query: String): List<ShaderNodeType> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return ShaderNodeType.entries
        return ShaderNodeType.entries.filter {
            it.label.lowercase().contains(q) || it.category.lowercase().contains(q)
        }
    }

    private fun wouldCreateCycle(graph: ShaderNodeGraph, fromNodeId: String, toNodeId: String): Boolean {
        val visited = HashSet<String>()
        val stack = ArrayDeque<String>()
        stack.addLast(fromNodeId)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            if (cur == toNodeId) return true
            if (visited.add(cur)) {
                for (l in graph.links) {
                    if (l.toNodeId == cur) stack.addLast(l.fromNodeId)
                }
            }
        }
        return false
    }

    // =========================================================================
    // GRAPH EVALUATION (Compiles DAG into PBR Textures & Live Swatch Preview)
    // =========================================================================

    private data class Vec4Val(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f, val w: Float = 1f)

    fun evaluatePixel(
        graph: ShaderNodeGraph,
        texturesById: Map<String, TextureAsset>,
        u: Float,
        v: Float
    ): EvaluatedShaderSample {
        val nodesById = graph.nodes.associateBy { it.id }
        val linksByTarget = graph.links.associateBy { it.toNodeId to it.toSocket }
        val rootNode = graph.outputNodeId?.let { nodesById[it] }
            ?: graph.nodes.firstOrNull {
                it.isOutputRoot ||
                    it.type == ShaderNodeType.PRINCIPLED_PBR ||
                    it.type == ShaderNodeType.MIX_SHADER ||
                    it.type == ShaderNodeType.ADD_SHADER ||
                    it.type == ShaderNodeType.DIFFUSE_BSDF ||
                    it.type == ShaderNodeType.GLOSSY_BSDF ||
                    it.type == ShaderNodeType.EMISSION_SHADER
            } ?: return EvaluatedShaderSample()

        val vecCache = HashMap<Pair<String, String>, Vec4Val>(16)
        val shaderCache = HashMap<String, EvaluatedShaderSample>(8)

        fun evalValue(nodeId: String, socket: String, depth: Int): Vec4Val {
            if (depth > 24) return Vec4Val()
            vecCache[nodeId to socket]?.let { return it }
            val node = nodesById[nodeId] ?: return Vec4Val()

            fun inVal(sockName: String, fallback: Vec4Val): Vec4Val {
                val link = linksByTarget[nodeId to sockName]
                return if (link != null) evalValue(link.fromNodeId, link.fromSocket, depth + 1) else fallback
            }

            fun vecCoords(): Vec4Val {
                val linked = linksByTarget[nodeId to "Vector"]
                return if (linked != null) evalValue(linked.fromNodeId, linked.fromSocket, depth + 1)
                else Vec4Val(u, v, 0f, 1f)
            }

            val res: Vec4Val = when (node.type) {
                ShaderNodeType.UV_COORDS -> Vec4Val(u, v, 0f, 1f)
                ShaderNodeType.GENERATED_COORDS -> Vec4Val(u * 2f - 1f, v * 2f - 1f, sin((u + v) * 3.14159f) * 0.5f, 1f)
                ShaderNodeType.MAPPING -> {
                    val vec = vecCoords()
                    val sx = node.floatParams["ScaleX"] ?: 1f
                    val sy = node.floatParams["ScaleY"] ?: 1f
                    val ox = node.floatParams["OffsetX"] ?: 0f
                    val oy = node.floatParams["OffsetY"] ?: 0f
                    val rad = Math.toRadians((node.floatParams["RotDeg"] ?: 0f).toDouble())
                    val cosR = cos(rad).toFloat(); val sinR = sin(rad).toFloat()
                    val rx = vec.x * cosR - vec.y * sinR
                    val ry = vec.x * sinR + vec.y * cosR
                    Vec4Val(rx * sx + ox, ry * sy + oy, vec.z, 1f)
                }
                ShaderNodeType.RGB_COLOR -> colorArgbToVec4(node.colorParams["Color"] ?: 0xFF38BDF8)
                ShaderNodeType.VALUE_SCALAR -> {
                    val f = node.floatParams["Value"] ?: 0.5f
                    Vec4Val(f, f, f, 1f)
                }
                ShaderNodeType.FRESNEL -> {
                    val ior = inVal("IOR", Vec4Val(node.floatParams["IOR"] ?: 1.45f)).x.coerceAtLeast(1.0f)
                    val dx = (u - 0.5f) * 2f; val dy = (v - 0.5f) * 2f
                    val ndotv = sqrt((1f - (dx * dx + dy * dy).coerceIn(0f, 0.99f)))
                    val f0 = ((1f - ior) / (1f + ior)).let { it * it }
                    val f = (f0 + (1f - f0) * (1f - ndotv).pow(5)).coerceIn(0f, 1f)
                    Vec4Val(f, f, f, 1f)
                }
                ShaderNodeType.NOISE_TEXTURE -> {
                    val vec = vecCoords()
                    val scale = inVal("Scale", Vec4Val(node.floatParams["Scale"] ?: 6f)).x.coerceIn(0.2f, 64f)
                    val n = (MaterialPresetsAndWorkflows.valueNoise2D(vec.x * scale, vec.y * scale, 17) * 0.6f +
                        MaterialPresetsAndWorkflows.valueNoise2D(vec.x * scale * 2.1f, vec.y * scale * 2.1f, 53) * 0.4f).coerceIn(0f, 1f)
                    if (socket == "Color") Vec4Val(n, n * 0.92f, 1f - n * 0.25f, 1f) else Vec4Val(n, n, n, 1f)
                }
                ShaderNodeType.VORONOI_TEXTURE -> {
                    val vec = vecCoords()
                    val scale = inVal("Scale", Vec4Val(node.floatParams["Scale"] ?: 6f)).x.coerceIn(0.5f, 64f)
                    val (dist, cellCol) = evalVoronoi2D(vec.x * scale, vec.y * scale)
                    if (socket == "Color") cellCol else Vec4Val(dist, dist, dist, 1f)
                }
                ShaderNodeType.CHECKER_TEXTURE -> {
                    val vec = vecCoords()
                    val scale = inVal("Scale", Vec4Val(node.floatParams["Scale"] ?: 8f)).x.coerceIn(1f, 64f)
                    val cx = floor(vec.x * scale).toInt()
                    val cy = floor(vec.y * scale).toInt()
                    val even = ((cx + cy) and 1) == 0
                    val c1 = inVal("Color1", colorArgbToVec4(node.colorParams["Color1"] ?: 0xFF1E293B))
                    val c2 = inVal("Color2", colorArgbToVec4(node.colorParams["Color2"] ?: 0xFFE2E8F0))
                    if (socket == "Fac") {
                        val f = if (even) 0f else 1f
                        Vec4Val(f, f, f, 1f)
                    } else if (even) c1 else c2
                }
                ShaderNodeType.GRADIENT_TEXTURE -> {
                    val vec = vecCoords()
                    val mode = node.stringParams["mode"] ?: "LINEAR"
                    val f = when (mode) {
                        "RADIAL" -> (1f - hypot(vec.x - 0.5f, vec.y - 0.5f) * 2f).coerceIn(0f, 1f)
                        else -> vec.x.coerceIn(0f, 1f)
                    }
                    Vec4Val(f, f, f, 1f)
                }
                ShaderNodeType.IMAGE_TEXTURE -> {
                    val vec = vecCoords()
                    val texId = node.stringParams["textureId"]
                    val tex = texId?.let { texturesById[it] }
                    if (tex != null) {
                        val c = MaterialPresetsAndWorkflows.sampleBilinear(tex, vec.x, vec.y)
                        val r = ((c ushr 16) and 0xFF) / 255f
                        val g = ((c ushr 8) and 0xFF) / 255f
                        val b = (c and 0xFF) / 255f
                        val a = ((c ushr 24) and 0xFF) / 255f
                        if (socket == "Alpha") Vec4Val(a, a, a, 1f) else Vec4Val(r, g, b, a)
                    } else Vec4Val(0.8f, 0.8f, 0.8f, 1f)
                }
                ShaderNodeType.COLOR_RAMP -> {
                    val fac = inVal("Fac", Vec4Val(0.5f)).x.coerceIn(0f, 1f)
                    sampleColorRamp(node.rampStops, fac)
                }
                ShaderNodeType.MATH -> {
                    val a = inVal("A", Vec4Val(node.floatParams["A"] ?: 0.5f)).x
                    val b = inVal("B", Vec4Val(node.floatParams["B"] ?: 0.5f)).x
                    val op = runCatching { ShaderMathOp.valueOf(node.stringParams["op"] ?: "MULTIPLY") }.getOrDefault(ShaderMathOp.MULTIPLY)
                    val vOut = when (op) {
                        ShaderMathOp.ADD -> a + b
                        ShaderMathOp.SUBTRACT -> a - b
                        ShaderMathOp.MULTIPLY -> a * b
                        ShaderMathOp.DIVIDE -> if (abs(b) > 1e-5f) a / b else 0f
                        ShaderMathOp.POWER -> abs(a).pow(b)
                        ShaderMathOp.MIN -> minOf(a, b)
                        ShaderMathOp.MAX -> maxOf(a, b)
                        ShaderMathOp.CLAMP -> a.coerceIn(0f, 1f)
                        ShaderMathOp.SMOOTHSTEP -> {
                            val t = ((a - 0f) / 1f).coerceIn(0f, 1f)
                            t * t * (3f - 2f * t)
                        }
                        ShaderMathOp.INVERT -> 1f - a
                    }
                    Vec4Val(vOut, vOut, vOut, 1f)
                }
                ShaderNodeType.VECTOR_MATH -> {
                    val a = inVal("A", Vec4Val(0f, 0f, 1f, 0f))
                    val b = inVal("B", Vec4Val(0f, 0f, 0f, 0f))
                    val op = runCatching { ShaderVectorOp.valueOf(node.stringParams["op"] ?: "ADD") }.getOrDefault(ShaderVectorOp.ADD)
                    when (op) {
                        ShaderVectorOp.ADD -> Vec4Val(a.x + b.x, a.y + b.y, a.z + b.z, 1f)
                        ShaderVectorOp.SUBTRACT -> Vec4Val(a.x - b.x, a.y - b.y, a.z - b.z, 1f)
                        ShaderVectorOp.SCALE -> {
                            val s = node.floatParams["Scale"] ?: 1f
                            Vec4Val(a.x * s, a.y * s, a.z * s, 1f)
                        }
                        ShaderVectorOp.NORMALIZE -> {
                            val len = sqrt(a.x * a.x + a.y * a.y + a.z * a.z).coerceAtLeast(1e-5f)
                            Vec4Val(a.x / len, a.y / len, a.z / len, 1f)
                        }
                        ShaderVectorOp.DOT -> {
                            val d = a.x * b.x + a.y * b.y + a.z * b.z
                            Vec4Val(d, d, d, 1f)
                        }
                        ShaderVectorOp.CROSS -> Vec4Val(
                            a.y * b.z - a.z * b.y,
                            a.z * b.x - a.x * b.z,
                            a.x * b.y - a.y * b.x,
                            1f
                        )
                    }
                }
                ShaderNodeType.SEPARATE_COLOR -> {
                    val col = inVal("Color", Vec4Val(1f, 1f, 1f, 1f))
                    when (socket) {
                        "Red" -> Vec4Val(col.x, col.x, col.x, 1f)
                        "Green" -> Vec4Val(col.y, col.y, col.y, 1f)
                        else -> Vec4Val(col.z, col.z, col.z, 1f)
                    }
                }
                ShaderNodeType.COMBINE_COLOR -> {
                    val r = inVal("Red", Vec4Val(0f)).x
                    val g = inVal("Green", Vec4Val(0f)).x
                    val b = inVal("Blue", Vec4Val(0f)).x
                    Vec4Val(r, g, b, 1f)
                }
                ShaderNodeType.NORMAL_MAP -> {
                    val strength = inVal("Strength", Vec4Val(node.floatParams["Strength"] ?: 1f)).x
                    val c = inVal("Color", Vec4Val(0.5f, 0.5f, 1f, 1f))
                    val nx = (c.x * 2f - 1f) * strength
                    val ny = (c.y * 2f - 1f) * strength
                    val nz = (c.z * 2f - 1f).coerceAtLeast(0.05f)
                    val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                    Vec4Val(nx / len, ny / len, nz / len, 1f)
                }
                ShaderNodeType.BUMP -> {
                    val strength = inVal("Strength", Vec4Val(node.floatParams["Strength"] ?: 0.5f)).x
                    val h0 = inVal("Height", Vec4Val(0.5f)).x
                    val nx = ((h0 - 0.5f) * 2f * strength).coerceIn(-0.8f, 0.8f)
                    val ny = ((0.5f - h0) * 1.5f * strength).coerceIn(-0.8f, 0.8f)
                    val nz = sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0.1f))
                    Vec4Val(nx, ny, nz, 1f)
                }
                else -> Vec4Val(0.75f, 0.75f, 0.75f, 1f)
            }
            vecCache[nodeId to socket] = res
            return res
        }

        fun evalShader(nodeId: String, depth: Int): EvaluatedShaderSample {
            if (depth > 20) return EvaluatedShaderSample()
            shaderCache[nodeId]?.let { return it }
            val node = nodesById[nodeId] ?: return EvaluatedShaderSample()
            fun inVal(sock: String, fallback: Vec4Val): Vec4Val {
                val l = linksByTarget[nodeId to sock]
                return if (l != null) evalValue(l.fromNodeId, l.fromSocket, depth + 1) else fallback
            }
            fun inShader(sock: String): EvaluatedShaderSample? {
                val l = linksByTarget[nodeId to sock] ?: return null
                return evalShader(l.fromNodeId, depth + 1)
            }

            val s = when (node.type) {
                ShaderNodeType.PRINCIPLED_PBR -> {
                    val col = inVal("Base Color", colorArgbToVec4(node.colorParams["Base Color"] ?: 0xFFB8B8B8))
                    val met = inVal("Metallic", Vec4Val(node.floatParams["Metallic"] ?: 0.1f)).x.coerceIn(0f, 1f)
                    val rgh = inVal("Roughness", Vec4Val(node.floatParams["Roughness"] ?: 0.5f)).x.coerceIn(0.02f, 1f)
                    val emi = inVal("Emission", colorArgbToVec4(node.colorParams["Emission"] ?: 0xFF000000))
                    val alp = inVal("Alpha", Vec4Val(node.floatParams["Alpha"] ?: 1f)).x.coerceIn(0f, 1f)
                    val norm = inVal("Normal", Vec4Val(0f, 0f, 1f, 0f))
                    EvaluatedShaderSample(
                        baseR = col.x, baseG = col.y, baseB = col.z,
                        metallic = met, roughness = rgh,
                        emissionR = emi.x, emissionG = emi.y, emissionB = emi.z,
                        normalX = norm.x, normalY = norm.y, normalZ = norm.z,
                        alpha = alp
                    )
                }
                ShaderNodeType.DIFFUSE_BSDF -> {
                    val col = inVal("Color", colorArgbToVec4(node.colorParams["Color"] ?: 0xFFB8B8B8))
                    val rgh = inVal("Roughness", Vec4Val(node.floatParams["Roughness"] ?: 0.85f)).x.coerceIn(0.1f, 1f)
                    val norm = inVal("Normal", Vec4Val(0f, 0f, 1f, 0f))
                    EvaluatedShaderSample(col.x, col.y, col.z, 0f, rgh, 0f, 0f, 0f, norm.x, norm.y, norm.z, 1f, 0.25f)
                }
                ShaderNodeType.GLOSSY_BSDF -> {
                    val col = inVal("Color", colorArgbToVec4(node.colorParams["Color"] ?: 0xFFE5E7EB))
                    val rgh = inVal("Roughness", Vec4Val(node.floatParams["Roughness"] ?: 0.1f)).x.coerceIn(0.02f, 1f)
                    val norm = inVal("Normal", Vec4Val(0f, 0f, 1f, 0f))
                    EvaluatedShaderSample(col.x, col.y, col.z, 0.95f, rgh, 0f, 0f, 0f, norm.x, norm.y, norm.z, 1f, 1.0f)
                }
                ShaderNodeType.EMISSION_SHADER -> {
                    val col = inVal("Color", colorArgbToVec4(node.colorParams["Color"] ?: 0xFF38BDF8))
                    val str = inVal("Strength", Vec4Val(node.floatParams["Strength"] ?: 2f)).x.coerceIn(0f, 10f)
                    EvaluatedShaderSample(col.x, col.y, col.z, 0f, 0.4f, col.x * str, col.y * str, col.z * str, 0f, 0f, 1f, 1f, 0.2f)
                }
                ShaderNodeType.TRANSPARENT_BSDF -> {
                    val col = inVal("Color", colorArgbToVec4(node.colorParams["Color"] ?: 0xFFFFFFFF))
                    val alp = inVal("Alpha", Vec4Val(node.floatParams["Alpha"] ?: 0.25f)).x.coerceIn(0f, 1f)
                    EvaluatedShaderSample(col.x, col.y, col.z, 0f, 0.05f, 0f, 0f, 0f, 0f, 0f, 1f, alp, 0.8f)
                }
                ShaderNodeType.MIX_SHADER -> {
                    val f = inVal("Factor", Vec4Val(node.floatParams["Factor"] ?: 0.5f)).x.coerceIn(0f, 1f)
                    val a = inShader("Shader A") ?: EvaluatedShaderSample()
                    val b = inShader("Shader B") ?: EvaluatedShaderSample()
                    EvaluatedShaderSample(
                        baseR = a.baseR + (b.baseR - a.baseR) * f,
                        baseG = a.baseG + (b.baseG - a.baseG) * f,
                        baseB = a.baseB + (b.baseB - a.baseB) * f,
                        metallic = a.metallic + (b.metallic - a.metallic) * f,
                        roughness = a.roughness + (b.roughness - a.roughness) * f,
                        emissionR = a.emissionR + (b.emissionR - a.emissionR) * f,
                        emissionG = a.emissionG + (b.emissionG - a.emissionG) * f,
                        emissionB = a.emissionB + (b.emissionB - a.emissionB) * f,
                        normalX = a.normalX + (b.normalX - a.normalX) * f,
                        normalY = a.normalY + (b.normalY - a.normalY) * f,
                        normalZ = a.normalZ + (b.normalZ - a.normalZ) * f,
                        alpha = a.alpha + (b.alpha - a.alpha) * f,
                        specular = a.specular + (b.specular - a.specular) * f
                    )
                }
                ShaderNodeType.ADD_SHADER -> {
                    val a = inShader("Shader A") ?: EvaluatedShaderSample()
                    val b = inShader("Shader B") ?: EvaluatedShaderSample()
                    EvaluatedShaderSample(
                        baseR = (a.baseR + b.baseR).coerceIn(0f, 1f),
                        baseG = (a.baseG + b.baseG).coerceIn(0f, 1f),
                        baseB = (a.baseB + b.baseB).coerceIn(0f, 1f),
                        metallic = maxOf(a.metallic, b.metallic),
                        roughness = (a.roughness + b.roughness) * 0.5f,
                        emissionR = (a.emissionR + b.emissionR),
                        emissionG = (a.emissionG + b.emissionG),
                        emissionB = (a.emissionB + b.emissionB),
                        normalX = a.normalX, normalY = a.normalY, normalZ = a.normalZ,
                        alpha = maxOf(a.alpha, b.alpha),
                        specular = (a.specular + b.specular).coerceIn(0f, 1f)
                    )
                }
                else -> EvaluatedShaderSample()
            }
            shaderCache[nodeId] = s
            return s
        }

        return evalShader(rootNode.id, 0)
    }

    /**
     * Compiles a ShaderNodeGraph into physical TextureAssets (BaseColor, Normal, Roughness, Metallic)
     * that can be uploaded directly to OpenGL ES 3.0 textures or exported to glTF/OBJ!
     */
    fun compileGraphToPbrTextures(
        graph: ShaderNodeGraph,
        texturesById: Map<String, TextureAsset>,
        resolution: Int = 128
    ): Map<TextureMapChannel, TextureAsset> {
        val n = resolution * resolution
        val basePx = IntArray(n)
        val normPx = IntArray(n)
        val roughPx = IntArray(n)
        val metalPx = IntArray(n)
        for (y in 0 until resolution) {
            val v = (y + 0.5f) / resolution
            for (x in 0 until resolution) {
                val u = (x + 0.5f) / resolution
                val s = evaluatePixel(graph, texturesById, u, v)
                val idx = y * resolution + x
                basePx[idx] = MaterialPresetsAndWorkflows.argbFromFloats(s.baseR, s.baseG, s.baseB, s.alpha)
                normPx[idx] = MaterialPresetsAndWorkflows.argbFromFloats(
                    s.normalX * 0.5f + 0.5f,
                    s.normalY * 0.5f + 0.5f,
                    s.normalZ * 0.5f + 0.5f,
                    1f
                )
                roughPx[idx] = MaterialPresetsAndWorkflows.argbFromFloats(s.roughness, s.roughness, s.roughness, 1f)
                metalPx[idx] = MaterialPresetsAndWorkflows.argbFromFloats(s.metallic, s.metallic, s.metallic, 1f)
            }
        }
        fun wrap(ch: TextureMapChannel, px: IntArray) = TextureAsset(
            id = "tex_ng_${graph.id}_${ch.name}",
            name = "${graph.name}_${ch.shortLabel}",
            width = resolution,
            height = resolution,
            channelHint = ch,
            colorSpace = if (ch.isLinear) TextureColorSpace.LINEAR else TextureColorSpace.SRGB,
            purpose = TextureAssetPurpose.BAKED,
            flattenedArgb = px,
            layers = listOf(TextureLayer(name = ch.label, width = resolution, height = resolution, pixelsArgb = px))
        )
        return mapOf(
            TextureMapChannel.BASE_COLOR to wrap(TextureMapChannel.BASE_COLOR, basePx),
            TextureMapChannel.NORMAL to wrap(TextureMapChannel.NORMAL, normPx),
            TextureMapChannel.ROUGHNESS to wrap(TextureMapChannel.ROUGHNESS, roughPx),
            TextureMapChannel.METALLIC to wrap(TextureMapChannel.METALLIC, metalPx)
        )
    }

    /**
     * Renders a compact live PBR Material Sphere swatch (ARGB IntArray) for UI preview cards.
     */
    fun renderMaterialPreviewSphere(
        mat: MaterialSlot3D,
        texturesById: Map<String, TextureAsset>,
        size: Int = 80
    ): IntArray {
        val out = IntArray(size * size)
        val useGraph = mat.useShaderGraph && mat.shaderGraph != null
        val baseTex = mat.textureIdFor(TextureMapChannel.BASE_COLOR)?.let { texturesById[it] }
        val roughTex = mat.textureIdFor(TextureMapChannel.ROUGHNESS)?.let { texturesById[it] }
        val metalTex = mat.textureIdFor(TextureMapChannel.METALLIC)?.let { texturesById[it] }

        val lx = 0.52f; val ly = -0.62f; val lz = 0.58f
        val lLen = sqrt(lx * lx + ly * ly + lz * lz)
        val lnx = lx / lLen; val lny = ly / lLen; val lnz = lz / lLen

        for (py in 0 until size) {
            val nyS = (py + 0.5f) / size * 2f - 1f
            for (px in 0 until size) {
                val nxS = (px + 0.5f) / size * 2f - 1f
                val r2 = nxS * nxS + nyS * nyS
                if (r2 > 0.94f) {
                    val checker = ((px / 8 + py / 8) and 1) == 0
                    out[py * size + px] = if (checker) 0xFF262626.toInt() else 0xFF333333.toInt()
                    continue
                }
                val nzS = sqrt((1f - r2).coerceAtLeast(0.001f))
                val u = 0.5f + atan2(nxS, nzS) / (2f * PI.toFloat())
                val v = 0.5f - asin(nyS.coerceIn(-1f, 1f)) / PI.toFloat()

                val sample = if (useGraph) {
                    evaluatePixel(mat.shaderGraph!!, texturesById, u, v)
                } else {
                    val bc = if (baseTex != null) MaterialPresetsAndWorkflows.sampleBilinear(baseTex, u, v) else mat.baseColorArgb.toInt()
                    val rgh = if (roughTex != null) ((MaterialPresetsAndWorkflows.sampleBilinear(roughTex, u, v) ushr 16) and 0xFF) / 255f else mat.roughness
                    val met = if (metalTex != null) ((MaterialPresetsAndWorkflows.sampleBilinear(metalTex, u, v) ushr 16) and 0xFF) / 255f else mat.metallic
                    val em = colorArgbToVec4(mat.emissionArgb)
                    EvaluatedShaderSample(
                        baseR = ((bc ushr 16) and 0xFF) / 255f,
                        baseG = ((bc ushr 8) and 0xFF) / 255f,
                        baseB = (bc and 0xFF) / 255f,
                        metallic = met,
                        roughness = rgh,
                        emissionR = em.x * mat.emissionStrength,
                        emissionG = em.y * mat.emissionStrength,
                        emissionB = em.z * mat.emissionStrength,
                        alpha = mat.alpha
                    )
                }

                val ndotl = maxOf(0f, nxS * lnx + nyS * lny + nzS * lnz)
                val hx = lnx; val hy = lny; val hz = (lnz + 1f)
                val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-5f)
                val ndoth = maxOf(0f, (nxS * hx + nyS * hy + nzS * hz) / hLen)
                val specPow = (1f - sample.roughness.coerceIn(0.03f, 0.98f)).let { 4f + it * it * 140f }
                val fresnel = 0.04f + (1f - 0.04f) * (1f - nzS).pow(4)
                val spec = ndoth.pow(specPow) * (fresnel + sample.metallic * 0.85f) * 1.4f
                val coatSpec = if (mat.clearcoat > 0.01f) ndoth.pow(180f) * mat.clearcoat * 1.1f else 0f

                val diffWeight = (1f - sample.metallic) * (1f - mat.transmission * 0.7f)
                val litR = sample.baseR * (0.18f + ndotl * 0.85f) * diffWeight +
                    (sample.baseR * sample.metallic + (1f - sample.metallic)) * spec + coatSpec + sample.emissionR
                val litG = sample.baseG * (0.18f + ndotl * 0.85f) * diffWeight +
                    (sample.baseG * sample.metallic + (1f - sample.metallic)) * spec + coatSpec + sample.emissionG
                val litB = sample.baseB * (0.18f + ndotl * 0.85f) * diffWeight +
                    (sample.baseB * sample.metallic + (1f - sample.metallic)) * spec + coatSpec + sample.emissionB

                val toneR = litR / (1f + litR)
                val toneG = litG / (1f + litG)
                val toneB = litB / (1f + litB)
                out[py * size + px] = MaterialPresetsAndWorkflows.argbFromFloats(toneR, toneG, toneB, 1f)
            }
        }
        return out
    }

    private fun evalVoronoi2D(x: Float, y: Float): Pair<Float, Vec4Val> {
        val ix = floor(x).toInt(); val iy = floor(y).toInt()
        var minD = 9f; var bestR = 0.5f; var bestG = 0.5f; var bestB = 0.5f
        for (dy in -1..1) {
            for (dx in -1..1) {
                val cx = ix + dx; val cy = iy + dy
                val px = cx + hash2(cx, cy, 1)
                val py = cy + hash2(cx, cy, 2)
                val d = hypot(px - x, py - y)
                if (d < minD) {
                    minD = d
                    bestR = hash2(cx, cy, 3)
                    bestG = hash2(cx, cy, 4)
                    bestB = hash2(cx, cy, 5)
                }
            }
        }
        return minD.coerceIn(0f, 1f) to Vec4Val(bestR, bestG, bestB, 1f)
    }

    private fun hash2(ix: Int, iy: Int, salt: Int): Float {
        var h = ix * 374761393 + iy * 668265263 + salt * 1597334677
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) ushr 8) / 16777215f
    }

    private fun sampleColorRamp(stops: List<ColorRampStop>, t: Float): Vec4Val {
        if (stops.isEmpty()) return Vec4Val(t, t, t, 1f)
        val sorted = stops.sortedBy { it.position }
        if (t <= sorted.first().position) return colorArgbToVec4(sorted.first().colorArgb)
        if (t >= sorted.last().position) return colorArgbToVec4(sorted.last().colorArgb)
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]; val b = sorted[i + 1]
            if (t in a.position..b.position) {
                val local = ((t - a.position) / (b.position - a.position).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                val ca = colorArgbToVec4(a.colorArgb); val cb = colorArgbToVec4(b.colorArgb)
                return Vec4Val(
                    ca.x + (cb.x - ca.x) * local,
                    ca.y + (cb.y - ca.y) * local,
                    ca.z + (cb.z - ca.z) * local,
                    ca.w + (cb.w - ca.w) * local
                )
            }
        }
        return colorArgbToVec4(sorted.last().colorArgb)
    }

    private fun colorArgbToVec4(argb: Long): Vec4Val = Vec4Val(
        ((argb ushr 16) and 0xFF) / 255f,
        ((argb ushr 8) and 0xFF) / 255f,
        (argb and 0xFF) / 255f,
        ((argb ushr 24) and 0xFF) / 255f
    )

    private fun lightenArgb(argb: Long, factor: Float): Long {
        val c = colorArgbToVec4(argb)
        return MaterialPresetsAndWorkflows.argbFromFloats(
            c.x + (1f - c.x) * factor,
            c.y + (1f - c.y) * factor,
            c.z + (1f - c.z) * factor,
            1f
        ).toLong() and 0xFFFFFFFFL
    }

    // Pure-Kotlin JSON persistence (safe for JVM unit tests + Android)
    fun encodeGraphJson(g: ShaderNodeGraph): JSONObject = JSONObject().apply {
        put("id", g.id)
        put("name", g.name)
        put("outputNodeId", g.outputNodeId ?: JSONObject.NULL)
        put("groups", JSONArray().apply {
            g.groups.forEach { grp ->
                put(JSONObject().apply {
                    put("id", grp.id); put("name", grp.name); put("colorArgb", grp.colorArgb)
                })
            }
        })
        put("nodes", JSONArray().apply {
            g.nodes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("type", n.type.name)
                    put("title", n.title)
                    put("x", n.x.toDouble()); put("y", n.y.toDouble())
                    put("groupId", n.groupId ?: JSONObject.NULL)
                    put("isOutputRoot", n.isOutputRoot)
                    put("floatParams", JSONObject().apply { n.floatParams.forEach { (k, v) -> put(k, v.toDouble()) } })
                    put("colorParams", JSONObject().apply { n.colorParams.forEach { (k, v) -> put(k, v) } })
                    put("stringParams", JSONObject().apply { n.stringParams.forEach { (k, v) -> put(k, v) } })
                    put("rampStops", JSONArray().apply {
                        n.rampStops.forEach { s ->
                            put(JSONObject().apply { put("pos", s.position.toDouble()); put("col", s.colorArgb) })
                        }
                    })
                })
            }
        })
        put("links", JSONArray().apply {
            g.links.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("fromNodeId", l.fromNodeId); put("fromSocket", l.fromSocket)
                    put("toNodeId", l.toNodeId); put("toSocket", l.toSocket)
                })
            }
        })
    }

    fun decodeGraphJson(obj: JSONObject): ShaderNodeGraph {
        val groupsArr = obj.optJSONArray("groups") ?: JSONArray()
        val groups = List(groupsArr.length()) { i ->
            val g = groupsArr.getJSONObject(i)
            ShaderNodeGroup(g.getString("id"), g.optString("name", "Group"), g.optLong("colorArgb", 0xFF334155))
        }
        val nodesArr = obj.optJSONArray("nodes") ?: JSONArray()
        val nodes = List(nodesArr.length()) { i ->
            val n = nodesArr.getJSONObject(i)
            val fp = HashMap<String, Float>()
            n.optJSONObject("floatParams")?.let { o -> o.keys().forEach { k -> fp[k] = o.optDouble(k, 0.0).toFloat() } }
            val cp = HashMap<String, Long>()
            n.optJSONObject("colorParams")?.let { o -> o.keys().forEach { k -> cp[k] = o.optLong(k, 0xFFFFFFFF) } }
            val sp = HashMap<String, String>()
            n.optJSONObject("stringParams")?.let { o -> o.keys().forEach { k -> sp[k] = o.optString(k, "") } }
            val stopsArr = n.optJSONArray("rampStops")
            val stops = if (stopsArr != null) {
                List(stopsArr.length()) { j ->
                    val s = stopsArr.getJSONObject(j)
                    ColorRampStop(s.optDouble("pos", 0.0).toFloat(), s.optLong("col", 0xFFFFFFFF))
                }
            } else listOf(ColorRampStop(0f, 0xFF000000), ColorRampStop(1f, 0xFFFFFFFF))
            val grpStr = n.optString("groupId", "")
            ShaderNode(
                id = n.getString("id"),
                type = runCatching { ShaderNodeType.valueOf(n.optString("type")) }.getOrDefault(ShaderNodeType.PRINCIPLED_PBR),
                title = n.optString("title", "Node"),
                x = n.optDouble("x", 0.0).toFloat(),
                y = n.optDouble("y", 0.0).toFloat(),
                groupId = if (grpStr.isNotEmpty() && grpStr != "null") grpStr else null,
                isOutputRoot = n.optBoolean("isOutputRoot", false),
                floatParams = fp,
                colorParams = cp,
                stringParams = sp,
                rampStops = stops
            )
        }
        val linksArr = obj.optJSONArray("links") ?: JSONArray()
        val links = List(linksArr.length()) { i ->
            val l = linksArr.getJSONObject(i)
            ShaderLink(
                id = l.optString("id", "slink_$i"),
                fromNodeId = l.getString("fromNodeId"),
                fromSocket = l.getString("fromSocket"),
                toNodeId = l.getString("toNodeId"),
                toSocket = l.getString("toSocket")
            )
        }
        val outStr = obj.optString("outputNodeId", "")
        return ShaderNodeGraph(
            id = obj.optString("id", "graph_decoded"),
            name = obj.optString("name", "Material Graph"),
            nodes = nodes,
            links = links,
            groups = groups,
            outputNodeId = if (outStr.isNotEmpty() && outStr != "null") outStr else null
        )
    }
}
