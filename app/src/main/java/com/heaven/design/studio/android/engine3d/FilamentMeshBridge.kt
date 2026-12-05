package com.heaven.design.studio.android.engine3d

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.SurfaceOrientation
import com.google.android.filament.VertexBuffer
import com.heaven.design.studio.android.domain.model.SceneObject3D
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Converts procedural MeshBuffers into cached Google Filament GPU VertexBuffer/IndexBuffer
 * assets with packed quaternion TANGENTS, compact UBYTE4 vertex colors, and exact AABB bounds.
 */
internal class FilamentMeshGpuCache(private val engine: Engine) {

    class GpuMeshAsset(
        val signature: String,
        val vertexBuffer: VertexBuffer,
        val triIndexBuffer: IndexBuffer?,
        val wireIndexBuffer: IndexBuffer?,
        val vertexCount: Int,
        val triIndexCount: Int,
        val wireIndexCount: Int,
        val boundingBox: Box,
        var pointIndexBuffer: IndexBuffer? = null,
        var normVertexBuffer: VertexBuffer? = null,
        var normIndexBuffer: IndexBuffer? = null,
        var normIndexCount: Int = 0
    ) {
        fun destroy(engine: Engine) {
            triIndexBuffer?.let { engine.destroyIndexBuffer(it) }
            wireIndexBuffer?.let { engine.destroyIndexBuffer(it) }
            pointIndexBuffer?.let { engine.destroyIndexBuffer(it) }
            engine.destroyVertexBuffer(vertexBuffer)
            normIndexBuffer?.let { engine.destroyIndexBuffer(it) }
            normVertexBuffer?.let { engine.destroyVertexBuffer(it) }
        }
    }

    private val cache = LinkedHashMap<String, GpuMeshAsset>(64, 0.75f, true)
    private val retiredAssets = ArrayList<GpuMeshAsset>(16)

    fun getCached(
        obj: SceneObject3D,
        maxSegmentsCap: Int,
        lodTier: LodTier
    ): GpuMeshAsset? {
        val sig = PrimitiveMeshGenerator.meshSignature(obj, maxSegmentsCap, lodTier)
        return cache[sig]
    }

    fun getOrCreate(
        obj: SceneObject3D,
        maxSegmentsCap: Int,
        lodTier: LodTier,
        cacheLimit: Int
    ): GpuMeshAsset {
        val sig = PrimitiveMeshGenerator.meshSignature(obj, maxSegmentsCap, lodTier)
        cache[sig]?.let { return it }

        val mesh = PrimitiveMeshGenerator.generateForObject(obj, maxSegmentsCap, lodTier)
        val vCount = mesh.vertexCount.coerceAtLeast(1)

        // Position FLOAT3 + Bounding Box
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        val posByteBuf = ByteBuffer.allocateDirect(vCount * 12).order(ByteOrder.nativeOrder())
        val posFloatBuf = posByteBuf.asFloatBuffer()
        val verts = mesh.vertices
        for (i in 0 until vCount) {
            val base = i * 3
            val x = if (base < verts.size) verts[base] else 0f
            val y = if (base + 1 < verts.size) verts[base + 1] else 0f
            val z = if (base + 2 < verts.size) verts[base + 2] else 0f
            posFloatBuf.put(x).put(y).put(z)
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (z < minZ) minZ = z
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            if (z > maxZ) maxZ = z
        }
        posFloatBuf.flip()
        posByteBuf.position(0).limit(vCount * 12)

        if (!minX.isFinite()) {
            minX = -0.5f; minY = -0.5f; minZ = -0.5f
            maxX = 0.5f; maxY = 0.5f; maxZ = 0.5f
        }
        val boundingBox = Box(
            floatArrayOf((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f),
            floatArrayOf(
                ((maxX - minX) * 0.5f).coerceAtLeast(0.05f),
                ((maxY - minY) * 0.5f).coerceAtLeast(0.05f),
                ((maxZ - minZ) * 0.5f).coerceAtLeast(0.05f)
            )
        )

        // Sanitized unit normals -> Filament SurfaceOrientation SHORT4 TANGENTS
        val normByteBuf = ByteBuffer.allocateDirect(vCount * 12).order(ByteOrder.nativeOrder())
        val normFloatBuf = normByteBuf.asFloatBuffer()
        val norms = mesh.normals
        for (i in 0 until vCount) {
            val base = i * 3
            var nx = if (base < norms.size) norms[base] else 0f
            var ny = if (base + 1 < norms.size) norms[base + 1] else 1f
            var nz = if (base + 2 < norms.size) norms[base + 2] else 0f
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-5f) {
                val inv = 1f / len
                nx *= inv; ny *= inv; nz *= inv
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }
            normFloatBuf.put(nx).put(ny).put(nz)
        }
        normFloatBuf.flip()
        normByteBuf.position(0).limit(vCount * 12)

        val orientation = SurfaceOrientation.Builder()
            .vertexCount(vCount)
            .normals(normByteBuf)
            .build()
        val tangentByteBuf = ByteBuffer.allocateDirect(vCount * 8).order(ByteOrder.nativeOrder())
        val tangentShortBuf = tangentByteBuf.asShortBuffer()
        orientation.getQuatsAsShort(tangentShortBuf)
        orientation.destroy()
        tangentByteBuf.position(0).limit(vCount * 8)

        // Compact UBYTE4 RGBA vertex colors (4 bytes/vertex)
        val colorByteBuf = ByteBuffer.allocateDirect(vCount * 4).order(ByteOrder.nativeOrder())
        val vc = mesh.vertexColors
        for (i in 0 until vCount) {
            val base = i * 3
            if (vc != null && base + 2 < vc.size) {
                colorByteBuf.put((vc[base].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
                colorByteBuf.put((vc[base + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
                colorByteBuf.put((vc[base + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
                colorByteBuf.put(0xFF.toByte())
            } else {
                colorByteBuf.put(0xFF.toByte())
                colorByteBuf.put(0xFF.toByte())
                colorByteBuf.put(0xFF.toByte())
                colorByteBuf.put(0xFF.toByte())
            }
        }
        colorByteBuf.flip()

        val vb = VertexBuffer.Builder()
            .vertexCount(vCount)
            .bufferCount(3)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.SHORT4, 0, 8)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 2, VertexBuffer.AttributeType.UBYTE4, 0, 4)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)

        vb.setBufferAt(engine, 0, posByteBuf)
        vb.setBufferAt(engine, 1, tangentByteBuf)
        vb.setBufferAt(engine, 2, colorByteBuf)

        val triIb = if (mesh.triangleIndices.isNotEmpty()) {
            val triBytes = ByteBuffer.allocateDirect(mesh.triangleIndices.size * 2).order(ByteOrder.nativeOrder())
            triBytes.asShortBuffer().apply { put(mesh.triangleIndices); flip() }
            triBytes.position(0).limit(mesh.triangleIndices.size * 2)
            IndexBuffer.Builder()
                .indexCount(mesh.triangleIndices.size)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT)
                .build(engine)
                .also { it.setBuffer(engine, triBytes) }
        } else null

        val wireIb = if (mesh.wireIndices.isNotEmpty()) {
            val wireBytes = ByteBuffer.allocateDirect(mesh.wireIndices.size * 2).order(ByteOrder.nativeOrder())
            wireBytes.asShortBuffer().apply { put(mesh.wireIndices); flip() }
            wireBytes.position(0).limit(mesh.wireIndices.size * 2)
            IndexBuffer.Builder()
                .indexCount(mesh.wireIndices.size)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT)
                .build(engine)
                .also { it.setBuffer(engine, wireBytes) }
        } else null

        val asset = GpuMeshAsset(
            signature = sig,
            vertexBuffer = vb,
            triIndexBuffer = triIb,
            wireIndexBuffer = wireIb,
            vertexCount = vCount,
            triIndexCount = mesh.triangleIndices.size,
            wireIndexCount = mesh.wireIndices.size,
            boundingBox = boundingBox
        )

        val safeLimit = cacheLimit.coerceAtLeast(16)
        while (cache.size >= safeLimit) {
            val eldestKey = cache.keys.firstOrNull() ?: break
            cache.remove(eldestKey)?.let { retiredAssets.add(it) }
        }
        cache[sig] = asset
        return asset
    }

    fun ensurePointIndexBuffer(asset: GpuMeshAsset): IndexBuffer? {
        asset.pointIndexBuffer?.let { return it }
        if (asset.vertexCount <= 0) return null
        val count = asset.vertexCount
        val idxBytes = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
        val shortBuf = idxBytes.asShortBuffer()
        for (i in 0 until count) {
            shortBuf.put(i.toShort())
        }
        shortBuf.flip()
        val ib = IndexBuffer.Builder()
            .indexCount(count)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        ib.setBuffer(engine, idxBytes)
        asset.pointIndexBuffer = ib
        return ib
    }

    fun ensureNormalsGeometry(
        asset: GpuMeshAsset,
        obj: SceneObject3D,
        maxSegmentsCap: Int,
        lodTier: LodTier
    ) {
        if (asset.normVertexBuffer != null || asset.vertexCount <= 0) return
        val mesh = PrimitiveMeshGenerator.generateForObject(obj, maxSegmentsCap, lodTier)
        val lineVertCount = mesh.vertexCount * 2

        val posBytes = ByteBuffer.allocateDirect(lineVertCount * 12).order(ByteOrder.nativeOrder())
        val posF = posBytes.asFloatBuffer()
        val colBytes = ByteBuffer.allocateDirect(lineVertCount * 4).order(ByteOrder.nativeOrder())
        val idxBytes = ByteBuffer.allocateDirect(lineVertCount * 2).order(ByteOrder.nativeOrder())
        val idxS = idxBytes.asShortBuffer()

        for (i in 0 until mesh.vertexCount) {
            val s = i * 3
            val vx = mesh.vertices[s]
            val vy = mesh.vertices[s + 1]
            val vz = mesh.vertices[s + 2]
            val nx = mesh.normals[s]
            val ny = mesh.normals[s + 1]
            val nz = mesh.normals[s + 2]
            posF.put(vx).put(vy).put(vz)
            posF.put(vx + nx * 0.25f).put(vy + ny * 0.25f).put(vz + nz * 0.25f)

            colBytes.put(0x22.toByte()).put(0xC5.toByte()).put(0x5E.toByte()).put(0xE6.toByte())
            colBytes.put(0x22.toByte()).put(0xC5.toByte()).put(0x5E.toByte()).put(0xE6.toByte())

            idxS.put((i * 2).toShort()).put((i * 2 + 1).toShort())
        }
        posF.flip()
        colBytes.flip()
        idxS.flip()

        val nVb = VertexBuffer.Builder()
            .vertexCount(lineVertCount)
            .bufferCount(2)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 1, VertexBuffer.AttributeType.UBYTE4, 0, 4)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)
        nVb.setBufferAt(engine, 0, posBytes)
        nVb.setBufferAt(engine, 1, colBytes)

        val nIb = IndexBuffer.Builder()
            .indexCount(lineVertCount)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        nIb.setBuffer(engine, idxBytes)

        asset.normVertexBuffer = nVb
        asset.normIndexBuffer = nIb
        asset.normIndexCount = lineVertCount
    }

    fun flushRetired() {
        if (retiredAssets.isEmpty()) return
        for (i in retiredAssets.indices) {
            retiredAssets[i].destroy(engine)
        }
        retiredAssets.clear()
    }

    fun destroyAll() {
        flushRetired()
        for (asset in cache.values) {
            asset.destroy(engine)
        }
        cache.clear()
    }
}
