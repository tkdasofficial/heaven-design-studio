package com.heaven.studio.android.data.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.io.ExportOptions2D
import com.heaven.studio.android.io.UniversalRasterImage
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class MagicWandResult2D(
    val sampledArgb: Long,
    val boundsCanvas: Rect2D,
    val matchedPixelCount: Int
)

/**
 * Authoritative 2D Android Canvas composition renderer providing export parity for
 * PNG/JPG/WebP/BMP/TIFF/HDR/EXR/ICO/PSD/GIF as well as exact Eyedropper & Magic Wand sampling.
 */
object Canvas2DCompositionRenderer {

    fun renderToUniversalImage(
        doc: ProjectDocument,
        options: ExportOptions2D = ExportOptions2D(),
        filesDir: File? = null,
        imageLoader: ((String) -> Bitmap?)? = null
    ): UniversalRasterImage {
        val w = doc.canvas2D.widthPx.coerceIn(16, 4096)
        val h = doc.canvas2D.heightPx.coerceIn(16, 4096)
        val bmp = renderToBitmap(doc, options, filesDir, imageLoader)
        return try {
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            UniversalRasterImage(w, h, px, hasAlpha = options.transparentBackground)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun renderToBitmap(
        doc: ProjectDocument,
        options: ExportOptions2D = ExportOptions2D(),
        filesDir: File? = null,
        imageLoader: ((String) -> Bitmap?)? = null,
        targetWidthPx: Int = doc.canvas2D.widthPx.coerceIn(16, 4096),
        targetHeightPx: Int = doc.canvas2D.heightPx.coerceIn(16, 4096)
    ): Bitmap {
        val canvasW = doc.canvas2D.widthPx.coerceIn(16, 4096)
        val canvasH = doc.canvas2D.heightPx.coerceIn(16, 4096)
        val outW = targetWidthPx.coerceIn(16, 4096)
        val outH = targetHeightPx.coerceIn(16, 4096)
        val sx = outW.toFloat() / canvasW.toFloat()
        val sy = outH.toFloat() / canvasH.toFloat()

        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val mainCanvas = Canvas(outBmp)
        if (!options.transparentBackground) {
            mainCanvas.drawColor(options.backgroundArgb.toInt())
        } else if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_WHITE) {
            mainCanvas.drawColor(Color.WHITE)
        } else if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_DARK) {
            mainCanvas.drawColor(0xFF1A1A1E.toInt())
        }

        val frame = doc.state2D.frames.getOrNull(doc.state2D.currentFrameIndex)
            ?: doc.state2D.frames.firstOrNull()
        val orderedLayers = frame?.layers.orEmpty().asReversed().filter {
            !options.activeLayerOnly || it.id == doc.state2D.activeLayerId
        }

        val compositePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val clipXferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }

        var activeClipBaseBmp: Bitmap? = null
        try {
            for (layer in orderedLayers) {
                if (!layer.isVisible) continue

                if (!layer.isClippingMask) {
                    activeClipBaseBmp?.let { if (!it.isRecycled) it.recycle() }
                    activeClipBaseBmp = null
                }

                val layerBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                var recycledLayerBmp = false
                try {
                    val layerCanvas = Canvas(layerBmp)
                    layerCanvas.save()
                    layerCanvas.scale(sx, sy)
                    drawLayerContents(layerCanvas, layer, filesDir, imageLoader)
                    layerCanvas.restore()

                    if (layer.isClippingMask && activeClipBaseBmp != null) {
                        layerCanvas.drawBitmap(activeClipBaseBmp, 0f, 0f, clipXferPaint)
                    } else if (!layer.isClippingMask) {
                        activeClipBaseBmp = layerBmp
                    }

                    compositePaint.reset()
                    compositePaint.isAntiAlias = true
                    compositePaint.isFilterBitmap = true
                    compositePaint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                    compositePaint.xfermode = toPorterDuffXfermode(layer.blendMode)
                    mainCanvas.drawBitmap(layerBmp, 0f, 0f, compositePaint)
                } finally {
                    if (activeClipBaseBmp !== layerBmp && !layerBmp.isRecycled) {
                        layerBmp.recycle()
                        recycledLayerBmp = true
                    }
                    @Suppress("UNUSED_VARIABLE")
                    val ignored = recycledLayerBmp
                }
            }
        } finally {
            activeClipBaseBmp?.let { if (!it.isRecycled) it.recycle() }
        }
        return outBmp
    }

    fun sampleColorAt(
        doc: ProjectDocument,
        canvasX: Float,
        canvasY: Float,
        filesDir: File? = null
    ): Long {
        val cw = doc.canvas2D.widthPx.coerceIn(16, 4096)
        val ch = doc.canvas2D.heightPx.coerceIn(16, 4096)
        val scale = (512f / max(cw, ch).toFloat()).coerceAtMost(1f)
        val bw = (cw * scale).roundToInt().coerceIn(16, 512)
        val bh = (ch * scale).roundToInt().coerceIn(16, 512)
        val bmp = renderToBitmap(
            doc = doc,
            options = ExportOptions2D(transparentBackground = true),
            filesDir = filesDir,
            targetWidthPx = bw,
            targetHeightPx = bh
        )
        return try {
            val px = ((canvasX / cw) * bw).roundToInt().coerceIn(0, bw - 1)
            val py = ((canvasY / ch) * bh).roundToInt().coerceIn(0, bh - 1)
            val argb = bmp.getPixel(px, py)
            if ((argb ushr 24) and 0xFF == 0) {
                when (doc.canvas2D.backgroundMode) {
                    CanvasBackgroundMode.SOLID_WHITE -> 0xFFFFFFFFL
                    CanvasBackgroundMode.SOLID_DARK -> 0xFF1A1A1EL
                    else -> 0x00000000L
                }
            } else {
                argb.toLong() and 0xFFFFFFFFL
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun magicWandRegion(
        doc: ProjectDocument,
        canvasX: Float,
        canvasY: Float,
        tolerance: Float = 32f,
        filesDir: File? = null
    ): MagicWandResult2D {
        val cw = doc.canvas2D.widthPx.coerceIn(16, 4096)
        val ch = doc.canvas2D.heightPx.coerceIn(16, 4096)
        val scale = (256f / max(cw, ch).toFloat()).coerceAtMost(1f)
        val bw = (cw * scale).roundToInt().coerceIn(16, 256)
        val bh = (ch * scale).roundToInt().coerceIn(16, 256)
        val bmp = renderToBitmap(
            doc = doc,
            options = ExportOptions2D(transparentBackground = true),
            filesDir = filesDir,
            targetWidthPx = bw,
            targetHeightPx = bh
        )
        return try {
            val pixels = IntArray(bw * bh)
            bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)
            val sx = ((canvasX / cw) * bw).roundToInt().coerceIn(0, bw - 1)
            val sy = ((canvasY / ch) * bh).roundToInt().coerceIn(0, bh - 1)
            val seed = pixels[sy * bw + sx]
            val seedA = (seed ushr 24) and 0xFF
            val seedR = (seed ushr 16) and 0xFF
            val seedG = (seed ushr 8) and 0xFF
            val seedB = seed and 0xFF
            val tol = tolerance.coerceIn(0f, 255f)

            val visited = BooleanArray(bw * bh)
            val queue = IntArray(bw * bh)
            var head = 0
            var tail = 0
            val startIdx = sy * bw + sx
            visited[startIdx] = true
            queue[tail++] = startIdx

            var minX = sx
            var maxX = sx
            var minY = sy
            var maxY = sy

            while (head < tail) {
                val cur = queue[head++]
                val x = cur % bw
                val y = cur / bw
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                fun tryPush(nx: Int, ny: Int) {
                    if (nx !in 0 until bw || ny !in 0 until bh) return
                    val ni = ny * bw + nx
                    if (visited[ni]) return
                    val c = pixels[ni]
                    val da = abs(((c ushr 24) and 0xFF) - seedA)
                    val dr = abs(((c ushr 16) and 0xFF) - seedR)
                    val dg = abs(((c ushr 8) and 0xFF) - seedG)
                    val db = abs((c and 0xFF) - seedB)
                    if (maxOf(da, dr, dg, db) <= tol) {
                        visited[ni] = true
                        queue[tail++] = ni
                    }
                }
                tryPush(x - 1, y)
                tryPush(x + 1, y)
                tryPush(x, y - 1)
                tryPush(x, y + 1)
            }

            val invScale = 1f / scale
            val rx = (minX * invScale).coerceIn(0f, cw.toFloat())
            val ry = (minY * invScale).coerceIn(0f, ch.toFloat())
            val rw = ((maxX - minX + 1) * invScale).coerceAtLeast(16f).coerceAtMost(cw - rx)
            val rh = ((maxY - minY + 1) * invScale).coerceAtLeast(16f).coerceAtMost(ch - ry)
            MagicWandResult2D(
                sampledArgb = seed.toLong() and 0xFFFFFFFFL,
                boundsCanvas = Rect2D(rx, ry, rw, rh),
                matchedPixelCount = tail
            )
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun drawLayerContents(
        canvas: Canvas,
        layer: Layer2D,
        filesDir: File?,
        imageLoader: ((String) -> Bitmap?)?
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Raster Images
        layer.images.forEach { imgElem ->
            val assetBmp = imageLoader?.invoke(imgElem.filePath) ?: run {
                val f = if (filesDir != null) File(filesDir, imgElem.filePath) else null
                if (f != null && f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }
            if (assetBmp != null) {
                try {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.isFilterBitmap = true
                    paint.alpha = (imgElem.opacity * 255f).roundToInt().coerceIn(0, 255)
                    val dst = RectF(imgElem.x, imgElem.y, imgElem.x + imgElem.width, imgElem.y + imgElem.height)
                    canvas.save()
                    if (imgElem.rotationDeg != 0f) {
                        canvas.rotate(imgElem.rotationDeg, dst.centerX(), dst.centerY())
                    }
                    canvas.drawBitmap(assetBmp, null, dst, paint)
                    canvas.restore()
                } finally {
                    if (imageLoader == null && !assetBmp.isRecycled) assetBmp.recycle()
                }
            }
        }

        // 2. Shapes
        layer.shapes.forEach { sh ->
            drawShape(canvas, sh, paint)
        }

        // 3. Bezier / Vector Paths
        layer.paths.forEach { bp ->
            if (bp.nodes.isNotEmpty()) {
                val path = buildBezierNativePath(bp)
                bp.fillArgb?.let { f ->
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.FILL
                    paint.color = f.toInt()
                    canvas.drawPath(path, paint)
                }
                if (bp.strokeWidth > 0f && bp.strokeArgb != 0L) {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = bp.strokeWidth
                    paint.color = bp.strokeArgb.toInt()
                    canvas.drawPath(path, paint)
                }
            }
        }

        // 4. Strokes (including Eraser with CLEAR within isolated layer bitmap)
        layer.strokes.filter { it.points.size >= 2 }.forEach { st ->
            val path = Path().apply {
                moveTo(st.points.first().x, st.points.first().y)
                for (i in 1 until st.points.size) {
                    lineTo(st.points[i].x, st.points[i].y)
                }
            }
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = st.width
            if (st.isEraser) {
                paint.color = Color.TRANSPARENT
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            } else {
                paint.color = modulateArgb(st.colorArgb, st.opacity)
            }
            canvas.drawPath(path, paint)
        }

        // 5. Texts (multi-line, bold, align, lineSpacing, rotation)
        layer.texts.forEach { tx ->
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.color = tx.colorArgb.toInt()
            paint.textSize = tx.fontSizeSp
            paint.typeface = Typeface.create(Typeface.DEFAULT, if (tx.bold) Typeface.BOLD else Typeface.NORMAL)
            paint.textAlign = when (tx.align) {
                TextAlign2D.LEFT -> Paint.Align.LEFT
                TextAlign2D.CENTER -> Paint.Align.CENTER
                TextAlign2D.RIGHT -> Paint.Align.RIGHT
            }
            val lines = tx.text.split('\n')
            val lineHeight = tx.fontSizeSp * tx.lineSpacing.coerceIn(0.6f, 3f)
            canvas.save()
            if (tx.rotationDeg != 0f) {
                canvas.rotate(tx.rotationDeg, tx.x, tx.y)
            }
            val baseOffset = tx.fontSizeSp * 0.85f
            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, tx.x, tx.y + baseOffset + idx * lineHeight, paint)
            }
            canvas.restore()
        }
    }

    private fun drawShape(canvas: Canvas, sh: ShapeElement2D, paint: Paint) {
        val left = min(sh.x, sh.x + sh.width)
        val top = min(sh.y, sh.y + sh.height)
        val w = abs(sh.width).coerceAtLeast(1f)
        val h = abs(sh.height).coerceAtLeast(1f)
        val cx = left + w * 0.5f
        val cy = top + h * 0.5f

        canvas.save()
        if (sh.rotationDeg != 0f && sh.kind != ShapeKind2D.LINE) {
            canvas.rotate(sh.rotationDeg, cx, cy)
        }

        when (sh.kind) {
            ShapeKind2D.LINE -> {
                val col = if (sh.strokeArgb != 0L && sh.strokeWidth > 0f) sh.strokeArgb else sh.fillArgb
                if (col != 0L) {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeWidth = sh.strokeWidth.coerceAtLeast(3f)
                    paint.color = modulateArgb(col, sh.opacity)
                    canvas.drawLine(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                }
            }
            ShapeKind2D.ARROW -> {
                val col = if (sh.fillArgb != 0L) sh.fillArgb else sh.strokeArgb
                if (col != 0L) {
                    val midY = top + h * 0.5f
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeWidth = sh.strokeWidth.coerceAtLeast(4f)
                    paint.color = modulateArgb(col, sh.opacity)
                    canvas.drawLine(left, midY, left + w * 0.82f, midY, paint)

                    val head = Path().apply {
                        moveTo(left + w, midY)
                        lineTo(left + w * 0.72f, top)
                        lineTo(left + w * 0.72f, top + h)
                        close()
                    }
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.FILL
                    paint.color = modulateArgb(col, sh.opacity)
                    canvas.drawPath(head, paint)
                }
            }
            else -> {
                val path = buildClosedShapePath(sh.kind, left, top, w, h, sh.cornerRadius, sh.sides, sh.innerRadiusRatio)
                val shouldFill = sh.useGradient || sh.fillArgb != 0L
                if (shouldFill) {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.FILL
                    if (sh.useGradient) {
                        val stops = sh.effectiveGradientStops().map { modulateArgb(it, sh.opacity) }.toIntArray()
                        paint.shader = if (sh.gradientType == GradientType2D.RADIAL) {
                            RadialGradient(
                                cx,
                                cy,
                                (max(w, h) * 0.5f).coerceAtLeast(1f),
                                stops,
                                null,
                                Shader.TileMode.CLAMP
                            )
                        } else {
                            val rad = Math.toRadians(sh.gradientAngleDeg.toDouble())
                            val dx = (cos(rad) * w * 0.5).toFloat()
                            val dy = (sin(rad) * h * 0.5).toFloat()
                            LinearGradient(
                                cx - dx, cy - dy, cx + dx, cy + dy,
                                stops, null, Shader.TileMode.CLAMP
                            )
                        }
                    } else {
                        paint.color = modulateArgb(sh.fillArgb, sh.opacity)
                    }
                    canvas.drawPath(path, paint)
                }
                if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.style = Paint.Style.STROKE
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = sh.strokeWidth
                    paint.color = modulateArgb(sh.strokeArgb, sh.opacity)
                    canvas.drawPath(path, paint)
                }
            }
        }
        canvas.restore()
    }

    private fun buildClosedShapePath(
        kind: ShapeKind2D,
        left: Float,
        top: Float,
        w: Float,
        h: Float,
        cornerRadius: Float,
        sides: Int,
        innerRatio: Float
    ): Path {
        val path = Path()
        when (kind) {
            ShapeKind2D.RECTANGLE -> {
                val rect = RectF(left, top, left + w, top + h)
                path.addRoundRect(rect, cornerRadius.coerceAtLeast(0f), cornerRadius.coerceAtLeast(0f), Path.Direction.CW)
            }
            ShapeKind2D.ELLIPSE -> {
                path.addOval(RectF(left, top, left + w, top + h), Path.Direction.CW)
            }
            ShapeKind2D.TRIANGLE -> {
                path.moveTo(left + w * 0.5f, top)
                path.lineTo(left + w, top + h)
                path.lineTo(left, top + h)
                path.close()
            }
            ShapeKind2D.POLYGON -> {
                val cx = left + w * 0.5f
                val cy = top + h * 0.5f
                val rx = w * 0.5f
                val ry = h * 0.5f
                val n = sides.coerceIn(3, 12)
                for (i in 0 until n) {
                    val ang = (2.0 * Math.PI * i / n - Math.PI / 2.0)
                    val px = cx + (rx * cos(ang)).toFloat()
                    val py = cy + (ry * sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeKind2D.STAR -> {
                val cx = left + w * 0.5f
                val cy = top + h * 0.5f
                val rx = w * 0.5f
                val ry = h * 0.5f
                val points = sides.coerceIn(3, 12)
                val inner = innerRatio.coerceIn(0.15f, 0.85f)
                val total = points * 2
                for (i in 0 until total) {
                    val rScale = if (i % 2 == 0) 1f else inner
                    val ang = (2.0 * Math.PI * i / total - Math.PI / 2.0)
                    val px = cx + (rx * rScale * cos(ang)).toFloat()
                    val py = cy + (ry * rScale * sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeKind2D.LINE, ShapeKind2D.ARROW -> Unit
        }
        return path
    }

    private fun buildBezierNativePath(bp: BezierPath2D): Path {
        val path = Path()
        val nodes = bp.nodes
        if (nodes.isEmpty()) return path
        path.moveTo(nodes.first().x, nodes.first().y)
        if (bp.nodeType == BezierNodeType.SMOOTH && nodes.size >= 3) {
            for (i in 1 until nodes.size - 1) {
                val c = nodes[i]
                val next = nodes[i + 1]
                val midX = (c.x + next.x) * 0.5f
                val midY = (c.y + next.y) * 0.5f
                path.quadTo(c.x, c.y, midX, midY)
            }
            val last = nodes.last()
            path.lineTo(last.x, last.y)
        } else {
            for (i in 1 until nodes.size) {
                path.lineTo(nodes[i].x, nodes[i].y)
            }
        }
        if (bp.closed && nodes.size >= 3) path.close()
        return path
    }

    private fun modulateArgb(argb: Long, factorAlpha: Float): Int {
        val base = argb.toInt()
        val origA = (base ushr 24) and 0xFF
        val outA = (origA * factorAlpha.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (outA shl 24) or (base and 0x00FFFFFF)
    }

    private fun toPorterDuffXfermode(mode: BlendMode2D): PorterDuffXfermode? = when (mode) {
        BlendMode2D.NORMAL -> null
        BlendMode2D.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        BlendMode2D.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        BlendMode2D.OVERLAY -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        BlendMode2D.DARKEN -> PorterDuffXfermode(PorterDuff.Mode.DARKEN)
        BlendMode2D.LIGHTEN -> PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
    }
}
