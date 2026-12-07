package com.heaven.studio.android.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.io.*
import com.heaven.studio.android.io.codecs2d.PlatformRasterCodecHook
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/**
 * Android platform adapter connecting Android Bitmap, PdfRenderer, and MediaMetadataRetriever
 * to the pure-JVM UniversalFileEngine codecs without leaking Android classes into core I/O.
 */
class AndroidPlatformIoHook(private val context: Context) : PlatformRasterCodecHook {

    override fun decodeStandardRaster(bytes: ByteArray, format: FileFormatId): UniversalRasterImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= 2048) sample *= 2

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        return try {
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            UniversalRasterImage(bmp.width, bmp.height, pixels, hasAlpha = bmp.hasAlpha(), sourceFormat = format)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    override fun encodeStandardRaster(image: UniversalRasterImage, format: FileFormatId, quality: Int): ByteArray? {
        val bmp = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        return try {
            bmp.setPixels(image.argbPixels, 0, image.width, 0, 0, image.width, image.height)
            val baos = ByteArrayOutputStream()
            val compressFmt = when (format) {
                FileFormatId.JPG -> Bitmap.CompressFormat.JPEG
                FileFormatId.WEBP -> {
                    @Suppress("DEPRECATION")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                }
                else -> Bitmap.CompressFormat.PNG
            }
            if (!bmp.compress(compressFmt, quality.coerceIn(1, 100), baos)) return null
            baos.toByteArray()
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    override fun renderPdfFirstPage(bytes: ByteArray): UniversalRasterImage? {
        val tmp = File.createTempFile("hs_ai_preview_", ".pdf", context.cacheDir)
        return try {
            tmp.writeBytes(bytes)
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val w = page.width.coerceIn(64, 1536)
                        val h = page.height.coerceIn(64, 1536)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val px = IntArray(w * h)
                            bmp.getPixels(px, 0, w, 0, 0, w, h)
                            UniversalRasterImage(w, h, px, hasAlpha = false, sourceFormat = FileFormatId.AI)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { tmp.delete() }
        }
    }

    override fun renderProjectComposition(doc: ProjectDocument, options: ExportOptions2D): UniversalRasterImage? {
        val w = doc.canvas2D.widthPx.coerceIn(16, 4096)
        val h = doc.canvas2D.heightPx.coerceIn(16, 4096)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            if (!options.transparentBackground) {
                canvas.drawColor(options.backgroundArgb.toInt())
            } else if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_WHITE) {
                canvas.drawColor(android.graphics.Color.WHITE)
            } else if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_DARK) {
                canvas.drawColor(0xFF0F172A.toInt())
            }

            val frame = doc.state2D.frames.getOrNull(doc.state2D.currentFrameIndex)
                ?: doc.state2D.frames.firstOrNull()
            val layers = frame?.layers.orEmpty().filter {
                it.isVisible && (!options.activeLayerOnly || it.id == doc.state2D.activeLayerId)
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            layers.asReversed().forEach { layer ->
                layer.images.forEach { imgElem ->
                    val file = File(context.filesDir, imgElem.filePath)
                    if (file.exists()) {
                        BitmapFactory.decodeFile(file.absolutePath)?.let { assetBmp ->
                            try {
                                paint.alpha = (layer.opacity * imgElem.opacity * 255f).roundToInt().coerceIn(0, 255)
                                val dst = android.graphics.RectF(imgElem.x, imgElem.y, imgElem.x + imgElem.width, imgElem.y + imgElem.height)
                                canvas.save()
                                if (imgElem.rotationDeg != 0f) {
                                    canvas.rotate(imgElem.rotationDeg, dst.centerX(), dst.centerY())
                                }
                                canvas.drawBitmap(assetBmp, null, dst, paint)
                                canvas.restore()
                            } finally {
                                if (!assetBmp.isRecycled) assetBmp.recycle()
                            }
                        }
                    }
                }
                layer.shapes.forEach { sh ->
                    paint.style = Paint.Style.FILL
                    paint.color = sh.fillArgb.toInt()
                    paint.alpha = (layer.opacity * sh.opacity * 255f).roundToInt().coerceIn(0, 255)
                    when (sh.kind) {
                        ShapeKind2D.RECTANGLE -> canvas.drawRoundRect(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, sh.cornerRadius, sh.cornerRadius, paint)
                        ShapeKind2D.ELLIPSE -> canvas.drawOval(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                        ShapeKind2D.LINE, ShapeKind2D.ARROW -> {
                            paint.style = Paint.Style.STROKE; paint.strokeWidth = sh.strokeWidth; paint.color = sh.strokeArgb.toInt()
                            canvas.drawLine(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                        }
                        else -> canvas.drawRect(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                    }
                    if (sh.strokeWidth > 0f && sh.kind != ShapeKind2D.LINE && sh.kind != ShapeKind2D.ARROW) {
                        paint.style = Paint.Style.STROKE; paint.strokeWidth = sh.strokeWidth; paint.color = sh.strokeArgb.toInt()
                        canvas.drawRect(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                    }
                }
                layer.paths.forEach { bp ->
                    if (bp.nodes.size >= 2) {
                        val path = Path().apply {
                            moveTo(bp.nodes.first().x, bp.nodes.first().y)
                            bp.nodes.drop(1).forEach { lineTo(it.x, it.y) }
                            if (bp.closed) close()
                        }
                        bp.fillArgb?.let { f -> paint.style = Paint.Style.FILL; paint.color = f.toInt(); canvas.drawPath(path, paint) }
                        paint.style = Paint.Style.STROKE; paint.strokeWidth = bp.strokeWidth; paint.color = bp.strokeArgb.toInt()
                        canvas.drawPath(path, paint)
                    }
                }
                layer.strokes.filter { !it.isEraser && it.points.size >= 2 }.forEach { st ->
                    val path = Path().apply {
                        moveTo(st.points.first().x, st.points.first().y)
                        st.points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = st.width; paint.color = st.colorArgb.toInt()
                    paint.alpha = (layer.opacity * st.opacity * 255f).roundToInt().coerceIn(0, 255)
                    canvas.drawPath(path, paint)
                }
                layer.texts.forEach { tx ->
                    paint.style = Paint.Style.FILL; paint.color = tx.colorArgb.toInt(); paint.textSize = tx.fontSizeSp
                    canvas.drawText(tx.text, tx.x, tx.y, paint)
                }
            }

            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            UniversalRasterImage(w, h, px, hasAlpha = options.transparentBackground)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun inspectMediaWithAndroid(format: FileFormatId, bytes: ByteArray, fileName: String): MediaAssetInfo? {
        val tmp = File.createTempFile("hs_media_", ".${format.primaryExtension}", context.cacheDir)
        val mmr = MediaMetadataRetriever()
        return try {
            tmp.writeBytes(bytes)
            mmr.setDataSource(tmp.absolutePath)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            val thumbBmp = if (format.category == IoAssetCategory.VIDEO) {
                runCatching { mmr.getFrameAtTime(0L) }.getOrNull()
            } else null
            val thumb = thumbBmp?.let { b ->
                val scaled = Bitmap.createScaledBitmap(b, b.width.coerceAtMost(512), b.height.coerceAtMost(512), true)
                val sw = scaled.width
                val sh = scaled.height
                val px = IntArray(sw * sh)
                scaled.getPixels(px, 0, sw, 0, 0, sw, sh)
                if (scaled !== b && !b.isRecycled) b.recycle()
                if (!scaled.isRecycled) scaled.recycle()
                UniversalRasterImage(sw, sh, px, hasAlpha = false)
            }
            MediaAssetInfo(
                format = format, fileName = fileName, durationMs = dur,
                width = w, height = h, bitrateBps = br,
                codecSummary = "${format.label} (${w ?: "-"}x${h ?: "-"})",
                previewImage = thumb
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
            runCatching { tmp.delete() }
        }
    }
}
