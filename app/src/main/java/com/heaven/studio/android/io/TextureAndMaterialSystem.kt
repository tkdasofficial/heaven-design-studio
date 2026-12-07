package com.heaven.studio.android.io

import com.heaven.studio.android.domain.model.MaterialSlot3D
import java.util.Base64
import kotlin.math.roundToInt

/**
 * Handles MTL parsing/generation, PBR material conversion to MaterialSlot3D,
 * Base64/data-URI texture extraction, and pure-JVM thumbnail resampling.
 */
object TextureAndMaterialSystem {

    fun parseMtl(mtlText: String, prefixId: String = "mtl"): List<UniversalMaterial> {
        val out = mutableListOf<UniversalMaterial>()
        var currentName: String? = null
        var kd = floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
        var ke = floatArrayOf(0f, 0f, 0f)
        var alpha = 1f
        var roughness = 0.55f
        var metallic = 0.1f
        var mapKd: String? = null
        var mapNormal: String? = null

        fun flush() {
            val name = currentName ?: return
            kd[3] = alpha.coerceIn(0f, 1f)
            out += UniversalMaterial(
                id = "${prefixId}_${out.size}",
                name = name,
                baseColorRgba = kd.copyOf(),
                metallic = metallic.coerceIn(0f, 1f),
                roughness = roughness.coerceIn(0.04f, 1f),
                emissionRgb = ke.copyOf(),
                opacity = alpha.coerceIn(0f, 1f),
                baseColorTextureId = mapKd,
                normalTextureId = mapNormal
            )
        }

        mtlText.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('#')) return@forEach
            val parts = line.split(Regex("\\s+"))
            if (parts.isEmpty()) return@forEach
            when (parts[0].lowercase()) {
                "newmtl" -> {
                    flush()
                    currentName = line.substring(6).trim().ifBlank { "Material_${out.size + 1}" }
                    kd = floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
                    ke = floatArrayOf(0f, 0f, 0f)
                    alpha = 1f
                    roughness = 0.55f
                    metallic = 0.1f
                    mapKd = null
                    mapNormal = null
                }
                "kd" -> if (parts.size >= 4) {
                    kd[0] = (parts[1].toFloatOrNull() ?: 0.76f).coerceIn(0f, 1f)
                    kd[1] = (parts[2].toFloatOrNull() ?: 0.78f).coerceIn(0f, 1f)
                    kd[2] = (parts[3].toFloatOrNull() ?: 0.82f).coerceIn(0f, 1f)
                }
                "ke" -> if (parts.size >= 4) {
                    ke[0] = (parts[1].toFloatOrNull() ?: 0f).coerceIn(0f, 10f)
                    ke[1] = (parts[2].toFloatOrNull() ?: 0f).coerceIn(0f, 10f)
                    ke[2] = (parts[3].toFloatOrNull() ?: 0f).coerceIn(0f, 10f)
                }
                "d" -> parts.getOrNull(1)?.toFloatOrNull()?.let { alpha = it.coerceIn(0f, 1f) }
                "tr" -> parts.getOrNull(1)?.toFloatOrNull()?.let { alpha = (1f - it).coerceIn(0f, 1f) }
                "pr" -> parts.getOrNull(1)?.toFloatOrNull()?.let { roughness = it.coerceIn(0.04f, 1f) }
                "pm" -> parts.getOrNull(1)?.toFloatOrNull()?.let { metallic = it.coerceIn(0f, 1f) }
                "ns" -> parts.getOrNull(1)?.toFloatOrNull()?.let { ns ->
                    roughness = (1f - (ns.coerceIn(0f, 1000f) / 1000f) * 0.85f).coerceIn(0.05f, 1f)
                }
                "map_kd" -> mapKd = extractTexturePathToken(line.substring(6))
                "map_bump", "bump", "norm" -> mapNormal = extractTexturePathToken(line.substringAfter(' '))
            }
        }
        flush()
        return out
    }

    fun writeMtl(materials: List<UniversalMaterial>): String {
        val sb = StringBuilder()
        sb.appendLine("# Exported by HEAVEN STUDIO")
        val used = if (materials.isEmpty()) listOf(UniversalMaterial("mat_default", "DefaultMaterial")) else materials
        for (mat in used) {
            val safeName = mat.name.replace(Regex("[^a-zA-Z0-9_.-]"), "_").ifBlank { mat.id }
            sb.appendLine("newmtl $safeName")
            sb.appendLine("Ka 0.100 0.100 0.100")
            sb.appendLine(String.format(java.util.Locale.US, "Kd %.4f %.4f %.4f", mat.baseColorRgba[0], mat.baseColorRgba[1], mat.baseColorRgba[2]))
            sb.appendLine("Ks 0.250 0.250 0.250")
            sb.appendLine(String.format(java.util.Locale.US, "Ke %.4f %.4f %.4f", mat.emissionRgb[0], mat.emissionRgb[1], mat.emissionRgb[2]))
            sb.appendLine(String.format(java.util.Locale.US, "d %.4f", mat.opacity))
            sb.appendLine(String.format(java.util.Locale.US, "Pr %.4f", mat.roughness))
            sb.appendLine(String.format(java.util.Locale.US, "Pm %.4f", mat.metallic))
            sb.appendLine("Ns ${((1f - mat.roughness) * 500f).roundToInt().coerceIn(8, 500)}")
            mat.baseColorTextureId?.takeIf { it.isNotBlank() }?.let { tex ->
                sb.appendLine("map_Kd $tex")
            }
            mat.normalTextureId?.takeIf { it.isNotBlank() }?.let { norm ->
                sb.appendLine("map_Bump $norm")
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun toMaterialSlot3D(mat: UniversalMaterial, index: Int): MaterialSlot3D {
        val argb = rgbaFloatToArgb(mat.baseColorRgba)
        val emArgb = rgbaFloatToArgb(floatArrayOf(mat.emissionRgb[0], mat.emissionRgb[1], mat.emissionRgb[2], 1f))
        val emStrength = maxOf(mat.emissionRgb[0], mat.emissionRgb[1], mat.emissionRgb[2])
        return MaterialSlot3D(
            id = mat.id.ifBlank { "mat_imp_$index" },
            name = mat.name.ifBlank { "Material ${index + 1}" },
            baseColorArgb = argb,
            alpha = mat.opacity.coerceIn(0f, 1f),
            metallic = mat.metallic.coerceIn(0f, 1f),
            roughness = mat.roughness.coerceIn(0.04f, 1f),
            specular = 0.5f,
            emissionArgb = emArgb,
            emissionStrength = emStrength,
            normalMapLabel = mat.normalTextureId ?: mat.baseColorTextureId ?: "None",
            textureResolution = "1K",
            uvChannel = 0
        )
    }

    fun fromMaterialSlot3D(slot: MaterialSlot3D): UniversalMaterial {
        return UniversalMaterial(
            id = slot.id,
            name = slot.name,
            baseColorRgba = argbToRgbaFloat(slot.baseColorArgb, slot.alpha),
            metallic = slot.metallic,
            roughness = slot.roughness,
            emissionRgb = argbToRgbaFloat(slot.emissionArgb, 1f).let {
                floatArrayOf(it[0] * slot.emissionStrength, it[1] * slot.emissionStrength, it[2] * slot.emissionStrength)
            },
            opacity = slot.alpha
        )
    }

    fun decodeDataUri(uri: String): Pair<String, ByteArray>? {
        if (!uri.startsWith("data:", ignoreCase = true)) return null
        val comma = uri.indexOf(',')
        if (comma < 0) return null
        val meta = uri.substring(5, comma)
        val mime = meta.substringBefore(';').ifBlank { "application/octet-stream" }
        val payload = uri.substring(comma + 1)
        val bytes = if (meta.contains(";base64", ignoreCase = true)) {
            runCatching { Base64.getDecoder().decode(payload.trim()) }.getOrNull() ?: return null
        } else {
            payload.toByteArray(Charsets.UTF_8)
        }
        return mime to bytes
    }

    fun resizeBilinearArgb(src: UniversalRasterImage, targetW: Int, targetH: Int): UniversalRasterImage {
        if (targetW == src.width && targetH == src.height) return src
        val w = targetW.coerceAtLeast(1)
        val h = targetH.coerceAtLeast(1)
        val out = IntArray(w * h)
        val sw = src.width.coerceAtLeast(1)
        val sh = src.height.coerceAtLeast(1)
        for (y in 0 until h) {
            val sy = (y.toFloat() / h) * (sh - 1).coerceAtLeast(0)
            val y0 = sy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceIn(0, sh - 1)
            val fy = sy - y0
            for (x in 0 until w) {
                val sx = (x.toFloat() / w) * (sw - 1).coerceAtLeast(0)
                val x0 = sx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceIn(0, sw - 1)
                val fx = sx - x0
                val c00 = src.argbPixels[y0 * sw + x0]
                val c10 = src.argbPixels[y0 * sw + x1]
                val c01 = src.argbPixels[y1 * sw + x0]
                val c11 = src.argbPixels[y1 * sw + x1]
                out[y * w + x] = bilerpArgb(c00, c10, c01, c11, fx, fy)
            }
        }
        return src.copy(width = w, height = h, argbPixels = out, floatRgba = null)
    }

    fun rgbaFloatToArgb(rgba: FloatArray): Long {
        val a = ((rgba.getOrElse(3) { 1f }.coerceIn(0f, 1f)) * 255f).roundToInt()
        val r = ((rgba.getOrElse(0) { 0.8f }.coerceIn(0f, 1f)) * 255f).roundToInt()
        val g = ((rgba.getOrElse(1) { 0.8f }.coerceIn(0f, 1f)) * 255f).roundToInt()
        val b = ((rgba.getOrElse(2) { 0.8f }.coerceIn(0f, 1f)) * 255f).roundToInt()
        return ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
    }

    fun argbToRgbaFloat(argb: Long, alphaOverride: Float? = null): FloatArray {
        val v = argb.toInt()
        val a = alphaOverride ?: (((v ushr 24) and 0xFF) / 255f)
        val r = ((v ushr 16) and 0xFF) / 255f
        val g = ((v ushr 8) and 0xFF) / 255f
        val b = (v and 0xFF) / 255f
        return floatArrayOf(r, g, b, a.coerceIn(0f, 1f))
    }

    private fun extractTexturePathToken(afterDirective: String): String? {
        val cleaned = afterDirective.trim()
        if (cleaned.isEmpty()) return null
        val tokens = cleaned.split(Regex("\\s+"))
        return tokens.lastOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun bilerpArgb(c00: Int, c10: Int, c01: Int, c11: Int, fx: Float, fy: Float): Int {
        fun ch(shift: Int): Int {
            val v00 = (c00 ushr shift) and 0xFF
            val v10 = (c10 ushr shift) and 0xFF
            val v01 = (c01 ushr shift) and 0xFF
            val v11 = (c11 ushr shift) and 0xFF
            val top = v00 + (v10 - v00) * fx
            val bot = v01 + (v11 - v01) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
