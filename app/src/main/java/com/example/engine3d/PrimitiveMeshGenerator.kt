package com.example.engine3d

import com.example.domain.model.Modifier3D
import com.example.domain.model.ModifierType
import com.example.domain.model.PrimitiveType
import com.example.domain.model.SceneObject3D
import kotlin.math.*

data class MeshBuffers(
    val vertices: FloatArray,        // 3 floats per vertex
    val normals: FloatArray,         // 3 floats per vertex
    val triangleIndices: ShortArray, // 3 shorts per triangle
    val wireIndices: ShortArray,     // 2 shorts per edge
    val vertexCount: Int,
    val edgeCount: Int,
    val faceCount: Int,
    val triangleCount: Int,
    val nonManifoldCount: Int = 0,
    val duplicateVertexCount: Int = 0
)

object PrimitiveMeshGenerator {

    fun meshSignature(obj: SceneObject3D, maxSegmentsCap: Int = 32, lodTier: LodTier = LodTier.LOD0_HIGH): String {
        val modSig = obj.modifiers.joinToString(";") { "${it.type.name}:${it.enabled}:${it.paramInt}:${it.paramFloat}:${it.axis}" }
        return "${obj.primitiveType}|${obj.paramA}|${obj.paramB}|${obj.vertexOffsetScale}|${obj.taperFactor}|${obj.extraSubdivisions}|$maxSegmentsCap|${lodTier.name}|$modSig"
    }

    fun estimateBoundingRadius(obj: SceneObject3D): Double {
        val maxScale = maxOf(abs(obj.transform.scaleX), abs(obj.transform.scaleY), abs(obj.transform.scaleZ), 0.1)
        val baseRadius = when (obj.primitiveType) {
            PrimitiveType.CUBE, PrimitiveType.PLANE -> obj.paramA.toDouble() * 0.9
            PrimitiveType.CYLINDER, PrimitiveType.CONE, PrimitiveType.CAPSULE -> obj.paramA.toDouble() * 1.4
            PrimitiveType.TORUS -> obj.paramA.toDouble() * 1.35
            null -> 0.6
            else -> obj.paramA.toDouble()
        }
        val arrayBoost = obj.modifiers
            .filter { it.enabled && it.type == ModifierType.ARRAY }
            .maxOfOrNull { it.paramInt * it.paramFloat.coerceAtLeast(0.4f) * 2.2 } ?: 0.0
        return (baseRadius + arrayBoost) * maxScale
    }

    fun generateForObject(
        obj: SceneObject3D,
        maxSegmentsCap: Int = 32,
        lodTier: LodTier = LodTier.LOD0_HIGH
    ): MeshBuffers {
        if (lodTier == LodTier.LOD3_PROXY_BOX && obj.primitiveType != null) {
            return createCube(obj.paramA.coerceAtLeast(0.5f), 1)
        }
        val effectiveSegCap = when (lodTier) {
            LodTier.LOD0_HIGH -> maxSegmentsCap
            LodTier.LOD1_MEDIUM -> (maxSegmentsCap * 0.55f).toInt().coerceAtLeast(8)
            LodTier.LOD2_LOW -> (maxSegmentsCap * 0.30f).toInt().coerceAtLeast(6)
            LodTier.LOD3_PROXY_BOX -> 6
        }
        val effectiveSubdiv = when (lodTier) {
            LodTier.LOD0_HIGH -> obj.extraSubdivisions
            LodTier.LOD1_MEDIUM -> (obj.extraSubdivisions / 2)
            LodTier.LOD2_LOW, LodTier.LOD3_PROXY_BOX -> 0
        }
        val base = when (obj.primitiveType) {
            PrimitiveType.CUBE -> createCube(obj.paramA, (obj.paramB + effectiveSubdiv).coerceIn(1, 5).let { if (lodTier == LodTier.LOD2_LOW) 1 else it })
            PrimitiveType.UV_SPHERE -> createUvSphere(obj.paramA, obj.paramB.coerceIn(6, effectiveSegCap), (obj.paramB / 2).coerceIn(4, (effectiveSegCap / 2).coerceAtLeast(4)))
            PrimitiveType.ICOSPHERE -> createIcosphere(obj.paramA, (obj.paramB + effectiveSubdiv).coerceIn(0, if (lodTier == LodTier.LOD0_HIGH) 3 else 1))
            PrimitiveType.PLANE -> createPlane(obj.paramA, (obj.paramB + effectiveSubdiv).coerceIn(1, 8).let { if (lodTier == LodTier.LOD2_LOW) 1 else it })
            PrimitiveType.CIRCLE -> createCircle(obj.paramA, obj.paramB.coerceIn(6, effectiveSegCap))
            PrimitiveType.CYLINDER -> createCylinder(obj.paramA, obj.paramA * 2f, obj.paramB.coerceIn(6, effectiveSegCap))
            PrimitiveType.CONE -> createCone(obj.paramA, obj.paramA * 2f, obj.paramB.coerceIn(6, effectiveSegCap))
            PrimitiveType.TORUS -> createTorus(obj.paramA, obj.paramA * 0.35f, obj.paramB.coerceIn(8, effectiveSegCap), (obj.paramB / 2).coerceIn(6, 16))
            PrimitiveType.CAPSULE -> createCapsule(obj.paramA, obj.paramA * 1.6f, obj.paramB.coerceIn(8, effectiveSegCap))
            null -> createEmptyGizmo()
        }

        // Apply interactive vertex offset (Extrude/Sculpt) and procedural Taper along Y axis
        val hasOffset = abs(obj.vertexOffsetScale) > 0.001f && lodTier != LodTier.LOD2_LOW
        val hasTaper = abs(obj.taperFactor) > 0.001f && obj.primitiveType != null
        var result = if (hasOffset || hasTaper) {
            val vOut = base.vertices.copyOf()
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            if (hasTaper) {
                for (i in 0 until base.vertexCount) {
                    val y = vOut[i * 3 + 1]
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
            val spanY = (maxY - minY).coerceAtLeast(0.001f)
            for (i in 0 until base.vertexCount) {
                val ix = i * 3
                if (hasOffset) {
                    vOut[ix] += base.normals[ix] * obj.vertexOffsetScale
                    vOut[ix + 1] += base.normals[ix + 1] * obj.vertexOffsetScale
                    vOut[ix + 2] += base.normals[ix + 2] * obj.vertexOffsetScale
                }
                if (hasTaper) {
                    val normY = ((vOut[ix + 1] - minY) / spanY) - 0.5f
                    val radialMul = (1f - obj.taperFactor * normY).coerceIn(0.15f, 3.0f)
                    vOut[ix] *= radialMul
                    vOut[ix + 2] *= radialMul
                }
            }
            base.copy(vertices = vOut)
        } else base

        // Apply lightweight non-destructive procedural modifier previews
        for (mod in obj.modifiers) {
            if (!mod.enabled) continue
            result = applyModifierPreview(result, mod)
        }
        return result
    }

    private fun applyModifierPreview(src: MeshBuffers, mod: Modifier3D): MeshBuffers {
        return when (mod.type) {
            ModifierType.MIRROR -> {
                val ax = if (mod.axis == "X") -1f else 1f
                val ay = if (mod.axis == "Y") -1f else 1f
                val az = if (mod.axis == "Z") -1f else 1f
                val offset = 0.75f
                val ox = if (mod.axis == "X") offset else 0f
                val oy = if (mod.axis == "Y") offset else 0f
                val oz = if (mod.axis == "Z") offset else 0f
                if (src.vertexCount * 2 > 16000) return src
                val v = FloatArray(src.vertices.size * 2)
                val n = FloatArray(src.normals.size * 2)
                System.arraycopy(src.vertices, 0, v, 0, src.vertices.size)
                System.arraycopy(src.normals, 0, n, 0, src.normals.size)
                for (i in 0 until src.vertexCount) {
                    val s = i * 3
                    val d = (src.vertexCount + i) * 3
                    v[d] = src.vertices[s] * ax + ox
                    v[d + 1] = src.vertices[s + 1] * ay + oy
                    v[d + 2] = src.vertices[s + 2] * az + oz
                    n[d] = src.normals[s] * ax
                    n[d + 1] = src.normals[s + 1] * ay
                    n[d + 2] = src.normals[s + 2] * az
                }
                val t = ShortArray(src.triangleIndices.size * 2)
                val w = ShortArray(src.wireIndices.size * 2)
                System.arraycopy(src.triangleIndices, 0, t, 0, src.triangleIndices.size)
                System.arraycopy(src.wireIndices, 0, w, 0, src.wireIndices.size)
                val vOff = src.vertexCount
                for (i in src.triangleIndices.indices) {
                    t[src.triangleIndices.size + i] = (src.triangleIndices[i].toInt() + vOff).toShort()
                }
                for (i in src.wireIndices.indices) {
                    w[src.wireIndices.size + i] = (src.wireIndices[i].toInt() + vOff).toShort()
                }
                src.copy(
                    vertices = v,
                    normals = n,
                    triangleIndices = t,
                    wireIndices = w,
                    vertexCount = src.vertexCount * 2,
                    edgeCount = src.edgeCount * 2,
                    faceCount = src.faceCount * 2,
                    triangleCount = src.triangleCount * 2
                )
            }
            ModifierType.ARRAY -> {
                val count = mod.paramInt.coerceIn(1, 5)
                if (count <= 1 || src.vertexCount * count > 18000) return src
                val step = (mod.paramFloat.coerceAtLeast(0.4f)) * 2.2f
                val v = FloatArray(src.vertices.size * count)
                val n = FloatArray(src.normals.size * count)
                val t = ShortArray(src.triangleIndices.size * count)
                val w = ShortArray(src.wireIndices.size * count)
                for (c in 0 until count) {
                    val dx = if (mod.axis == "X") c * step else 0f
                    val dy = if (mod.axis == "Y") c * step else 0f
                    val dz = if (mod.axis == "Z") c * step else 0f
                    val vOff = c * src.vertexCount
                    for (i in 0 until src.vertexCount) {
                        val s = i * 3
                        val d = (vOff + i) * 3
                        v[d] = src.vertices[s] + dx
                        v[d + 1] = src.vertices[s + 1] + dy
                        v[d + 2] = src.vertices[s + 2] + dz
                        n[d] = src.normals[s]
                        n[d + 1] = src.normals[s + 1]
                        n[d + 2] = src.normals[s + 2]
                    }
                    val tOff = c * src.triangleIndices.size
                    for (i in src.triangleIndices.indices) {
                        t[tOff + i] = (src.triangleIndices[i].toInt() + vOff).toShort()
                    }
                    val wOff = c * src.wireIndices.size
                    for (i in src.wireIndices.indices) {
                        w[wOff + i] = (src.wireIndices[i].toInt() + vOff).toShort()
                    }
                }
                src.copy(
                    vertices = v,
                    normals = n,
                    triangleIndices = t,
                    wireIndices = w,
                    vertexCount = src.vertexCount * count,
                    edgeCount = src.edgeCount * count,
                    faceCount = src.faceCount * count,
                    triangleCount = src.triangleCount * count
                )
            }
            ModifierType.SOLIDIFY -> {
                val scale = 1f + mod.paramFloat.coerceIn(0.02f, 0.5f)
                val v = src.vertices.copyOf()
                for (i in v.indices) v[i] *= scale
                src.copy(vertices = v)
            }
            else -> src
        }
    }

    private fun createCube(size: Float, sub: Int): MeshBuffers {
        val half = size * 0.5f
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        fun addFace(
            origin: Vec3, uAxis: Vec3, vAxis: Vec3, normal: Vec3
        ) {
            val baseIdx = verts.size / 3
            val n = sub.coerceIn(1, 6)
            for (iy in 0..n) {
                val fv = iy.toFloat() / n
                for (ix in 0..n) {
                    val fu = ix.toFloat() / n
                    val p = origin + uAxis * (fu * size) + vAxis * (fv * size)
                    verts += p.x; verts += p.y; verts += p.z
                    norms += normal.x; norms += normal.y; norms += normal.z
                }
            }
            val stride = n + 1
            for (iy in 0 until n) {
                for (ix in 0 until n) {
                    val i0 = (baseIdx + iy * stride + ix).toShort()
                    val i1 = (baseIdx + iy * stride + ix + 1).toShort()
                    val i2 = (baseIdx + (iy + 1) * stride + ix).toShort()
                    val i3 = (baseIdx + (iy + 1) * stride + ix + 1).toShort()
                    tris += i0; tris += i1; tris += i3
                    tris += i0; tris += i3; tris += i2
                    wires += i0; wires += i1
                    wires += i0; wires += i2
                    if (ix == n - 1) { wires += i1; wires += i3 }
                    if (iy == n - 1) { wires += i2; wires += i3 }
                }
            }
        }

        // Front (+Z), Back (-Z), Right (+X), Left (-X), Top (+Y), Bottom (-Y)
        addFace(Vec3(-half, -half, half), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f))
        addFace(Vec3(half, -half, -half), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, -1f))
        addFace(Vec3(half, -half, half), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f))
        addFace(Vec3(-half, -half, -half), Vec3(0f, 0f, 1f), Vec3(0f, 1f, 0f), Vec3(-1f, 0f, 0f))
        addFace(Vec3(-half, half, half), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f))
        addFace(Vec3(-half, -half, -half), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, -1f, 0f))

        val vc = verts.size / 3
        val tc = tris.size / 3
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = vc,
            edgeCount = wires.size / 2,
            faceCount = 6 * sub * sub,
            triangleCount = tc
        )
    }

    private fun createPlane(size: Float, sub: Int): MeshBuffers {
        val half = size * 0.5f
        val n = sub.coerceIn(1, 10)
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        for (iz in 0..n) {
            val fz = iz.toFloat() / n
            for (ix in 0..n) {
                val fx = ix.toFloat() / n
                verts += -half + fx * size
                verts += 0f
                verts += -half + fz * size
                norms += 0f; norms += 1f; norms += 0f
            }
        }
        val stride = n + 1
        for (iz in 0 until n) {
            for (ix in 0 until n) {
                val i0 = (iz * stride + ix).toShort()
                val i1 = (iz * stride + ix + 1).toShort()
                val i2 = ((iz + 1) * stride + ix).toShort()
                val i3 = ((iz + 1) * stride + ix + 1).toShort()
                tris += i0; tris += i2; tris += i3
                tris += i0; tris += i3; tris += i1
                wires += i0; wires += i1
                wires += i0; wires += i2
                if (ix == n - 1) { wires += i1; wires += i3 }
                if (iz == n - 1) { wires += i2; wires += i3 }
            }
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = wires.size / 2,
            faceCount = n * n,
            triangleCount = tris.size / 3,
            nonManifoldCount = n * 4
        )
    }

    private fun createCircle(radius: Float, segs: Int): MeshBuffers {
        val s = segs.coerceIn(6, 48)
        val verts = mutableListOf(0f, 0f, 0f)
        val norms = mutableListOf(0f, 1f, 0f)
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()
        for (i in 0 until s) {
            val a = (2.0 * PI * i / s).toFloat()
            verts += radius * cos(a); verts += 0f; verts += radius * sin(a)
            norms += 0f; norms += 1f; norms += 0f
        }
        for (i in 0 until s) {
            val next = (i + 1) % s
            tris += 0.toShort(); tris += (next + 1).toShort(); tris += (i + 1).toShort()
            wires += (i + 1).toShort(); wires += (next + 1).toShort()
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = s + 1,
            edgeCount = s,
            faceCount = 1,
            triangleCount = s,
            nonManifoldCount = s
        )
    }

    private fun createUvSphere(radius: Float, segs: Int, rings: Int): MeshBuffers {
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        for (r in 0..rings) {
            val phi = PI * r / rings
            val y = cos(phi).toFloat()
            val sinPhi = sin(phi).toFloat()
            for (s in 0..segs) {
                val theta = 2.0 * PI * s / segs
                val x = (sinPhi * cos(theta)).toFloat()
                val z = (sinPhi * sin(theta)).toFloat()
                verts += x * radius; verts += y * radius; verts += z * radius
                norms += x; norms += y; norms += z
            }
        }
        val stride = segs + 1
        for (r in 0 until rings) {
            for (s in 0 until segs) {
                val i0 = (r * stride + s).toShort()
                val i1 = (i0 + 1).toShort()
                val i2 = ((r + 1) * stride + s).toShort()
                val i3 = (i2 + 1).toShort()
                if (r > 0) {
                    tris += i0; tris += i1; tris += i2
                }
                if (r < rings - 1) {
                    tris += i1; tris += i3; tris += i2
                }
                wires += i0; wires += i1
                wires += i0; wires += i2
            }
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = wires.size / 2,
            faceCount = rings * segs,
            triangleCount = tris.size / 3
        )
    }

    private fun createIcosphere(radius: Float, subdivisions: Int): MeshBuffers {
        val t = (1f + sqrt(5f)) * 0.5f
        var verts = mutableListOf(
            Vec3(-1f, t, 0f), Vec3(1f, t, 0f), Vec3(-1f, -t, 0f), Vec3(1f, -t, 0f),
            Vec3(0f, -1f, t), Vec3(0f, 1f, t), Vec3(0f, -1f, -t), Vec3(0f, 1f, -t),
            Vec3(t, 0f, -1f), Vec3(t, 0f, 1f), Vec3(-t, 0f, -1f), Vec3(-t, 0f, 1f)
        ).map { it.normalized() }.toMutableList()

        var faces = mutableListOf(
            Triple(0, 11, 5), Triple(0, 5, 1), Triple(0, 1, 7), Triple(0, 7, 10), Triple(0, 10, 11),
            Triple(1, 5, 9), Triple(5, 11, 4), Triple(11, 10, 2), Triple(10, 7, 6), Triple(7, 1, 8),
            Triple(3, 9, 4), Triple(3, 4, 2), Triple(3, 2, 6), Triple(3, 6, 8), Triple(3, 8, 9),
            Triple(4, 9, 5), Triple(2, 4, 11), Triple(6, 2, 10), Triple(8, 6, 7), Triple(9, 8, 1)
        )

        repeat(subdivisions.coerceIn(0, 3)) {
            val midCache = HashMap<Long, Int>()
            fun midPoint(i1: Int, i2: Int): Int {
                val min = min(i1, i2).toLong()
                val max = max(i1, i2).toLong()
                val key = (min shl 32) + max
                midCache[key]?.let { return it }
                val m = ((verts[i1] + verts[i2]) * 0.5f).normalized()
                val idx = verts.size
                verts.add(m)
                midCache[key] = idx
                return idx
            }
            val nextFaces = mutableListOf<Triple<Int, Int, Int>>()
            for ((a, b, c) in faces) {
                val ab = midPoint(a, b)
                val bc = midPoint(b, c)
                val ca = midPoint(c, a)
                nextFaces += Triple(a, ab, ca)
                nextFaces += Triple(b, bc, ab)
                nextFaces += Triple(c, ca, bc)
                nextFaces += Triple(ab, bc, ca)
            }
            faces = nextFaces
        }

        val vArr = FloatArray(verts.size * 3)
        val nArr = FloatArray(verts.size * 3)
        for (i in verts.indices) {
            val n = verts[i]
            vArr[i * 3] = n.x * radius
            vArr[i * 3 + 1] = n.y * radius
            vArr[i * 3 + 2] = n.z * radius
            nArr[i * 3] = n.x
            nArr[i * 3 + 1] = n.y
            nArr[i * 3 + 2] = n.z
        }
        val tArr = ShortArray(faces.size * 3)
        val wList = mutableListOf<Short>()
        for (i in faces.indices) {
            val (a, b, c) = faces[i]
            tArr[i * 3] = a.toShort()
            tArr[i * 3 + 1] = b.toShort()
            tArr[i * 3 + 2] = c.toShort()
            wList += a.toShort(); wList += b.toShort()
            wList += b.toShort(); wList += c.toShort()
            wList += c.toShort(); wList += a.toShort()
        }
        return MeshBuffers(
            vertices = vArr,
            normals = nArr,
            triangleIndices = tArr,
            wireIndices = wList.toShortArray(),
            vertexCount = verts.size,
            edgeCount = faces.size * 3 / 2,
            faceCount = faces.size,
            triangleCount = faces.size
        )
    }

    private fun createCylinder(radius: Float, height: Float, segs: Int): MeshBuffers {
        val halfH = height * 0.5f
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        // Top center (0), Bottom center (1)
        verts += 0f; verts += halfH; verts += 0f
        norms += 0f; norms += 1f; norms += 0f
        verts += 0f; verts += -halfH; verts += 0f
        norms += 0f; norms += -1f; norms += 0f

        for (i in 0 until segs) {
            val a = (2.0 * PI * i / segs).toFloat()
            val cx = cos(a)
            val cz = sin(a)
            // Top ring (2 + i*2)
            verts += cx * radius; verts += halfH; verts += cz * radius
            norms += cx; norms += 0.3f; norms += cz
            // Bottom ring (3 + i*2)
            verts += cx * radius; verts += -halfH; verts += cz * radius
            norms += cx; norms += -0.3f; norms += cz
        }
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            val t0 = (2 + i * 2).toShort()
            val b0 = (3 + i * 2).toShort()
            val t1 = (2 + next * 2).toShort()
            val b1 = (3 + next * 2).toShort()
            // Top cap
            tris += 0.toShort(); tris += t1; tris += t0
            // Bottom cap
            tris += 1.toShort(); tris += b0; tris += b1
            // Side quad
            tris += t0; tris += t1; tris += b1
            tris += t0; tris += b1; tris += b0

            wires += t0; wires += t1
            wires += b0; wires += b1
            wires += t0; wires += b0
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = segs * 3,
            faceCount = segs + 2,
            triangleCount = tris.size / 3
        )
    }

    private fun createCone(radius: Float, height: Float, segs: Int): MeshBuffers {
        val halfH = height * 0.5f
        val verts = mutableListOf(0f, halfH, 0f, 0f, -halfH, 0f)
        val norms = mutableListOf(0f, 1f, 0f, 0f, -1f, 0f)
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        for (i in 0 until segs) {
            val a = (2.0 * PI * i / segs).toFloat()
            val cx = cos(a)
            val cz = sin(a)
            verts += cx * radius; verts += -halfH; verts += cz * radius
            norms += cx; norms += 0.35f; norms += cz
        }
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            val b0 = (2 + i).toShort()
            val b1 = (2 + next).toShort()
            tris += 0.toShort(); tris += b1; tris += b0
            tris += 1.toShort(); tris += b0; tris += b1
            wires += b0; wires += b1
            wires += 0.toShort(); wires += b0
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = segs * 2,
            faceCount = segs + 1,
            triangleCount = tris.size / 3
        )
    }

    private fun createTorus(majorR: Float, minorR: Float, majorSegs: Int, minorSegs: Int): MeshBuffers {
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        for (i in 0..majorSegs) {
            val u = 2.0 * PI * i / majorSegs
            val cu = cos(u).toFloat(); val su = sin(u).toFloat()
            for (j in 0..minorSegs) {
                val v = 2.0 * PI * j / minorSegs
                val cv = cos(v).toFloat(); val sv = sin(v).toFloat()
                val r = majorR + minorR * cv
                verts += r * cu; verts += minorR * sv; verts += r * su
                norms += cv * cu; norms += sv; norms += cv * su
            }
        }
        val stride = minorSegs + 1
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val i0 = (i * stride + j).toShort()
                val i1 = (i0 + 1).toShort()
                val i2 = ((i + 1) * stride + j).toShort()
                val i3 = (i2 + 1).toShort()
                tris += i0; tris += i2; tris += i3
                tris += i0; tris += i3; tris += i1
                wires += i0; wires += i1
                wires += i0; wires += i2
            }
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = wires.size / 2,
            faceCount = majorSegs * minorSegs,
            triangleCount = tris.size / 3
        )
    }

    private fun createCapsule(radius: Float, bodyLength: Float, segs: Int): MeshBuffers {
        val rings = (segs / 2).coerceIn(4, 14)
        val halfLen = bodyLength * 0.5f
        val verts = mutableListOf<Float>()
        val norms = mutableListOf<Float>()
        val tris = mutableListOf<Short>()
        val wires = mutableListOf<Short>()

        for (r in 0..rings) {
            val phi = PI * r / rings
            val ny = cos(phi).toFloat()
            val sinPhi = sin(phi).toFloat()
            val yOff = if (r <= rings / 2) halfLen else -halfLen
            for (s in 0..segs) {
                val theta = 2.0 * PI * s / segs
                val nx = (sinPhi * cos(theta)).toFloat()
                val nz = (sinPhi * sin(theta)).toFloat()
                verts += nx * radius; verts += ny * radius + yOff; verts += nz * radius
                norms += nx; norms += ny; norms += nz
            }
        }
        val stride = segs + 1
        for (r in 0 until rings) {
            for (s in 0 until segs) {
                val i0 = (r * stride + s).toShort()
                val i1 = (i0 + 1).toShort()
                val i2 = ((r + 1) * stride + s).toShort()
                val i3 = (i2 + 1).toShort()
                tris += i0; tris += i1; tris += i2
                tris += i1; tris += i3; tris += i2
                wires += i0; wires += i1
                wires += i0; wires += i2
            }
        }
        return MeshBuffers(
            vertices = verts.toFloatArray(),
            normals = norms.toFloatArray(),
            triangleIndices = tris.toShortArray(),
            wireIndices = wires.toShortArray(),
            vertexCount = verts.size / 3,
            edgeCount = wires.size / 2,
            faceCount = rings * segs,
            triangleCount = tris.size / 3
        )
    }

    private fun createEmptyGizmo(): MeshBuffers {
        val s = 0.45f
        val v = floatArrayOf(
            -s, 0f, 0f, s, 0f, 0f,
            0f, -s, 0f, 0f, s, 0f,
            0f, 0f, -s, 0f, 0f, s
        )
        val n = floatArrayOf(
            -1f, 0f, 0f, 1f, 0f, 0f,
            0f, -1f, 0f, 0f, 1f, 0f,
            0f, 0f, -1f, 0f, 0f, 1f
        )
        val w = shortArrayOf(0, 1, 2, 3, 4, 5)
        return MeshBuffers(v, n, ShortArray(0), w, 6, 3, 0, 0)
    }
}
