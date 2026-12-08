package com.heaven.studio.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.LodTier
import com.heaven.studio.android.engine3d.Math3D
import com.heaven.studio.android.engine3d.PrimitiveMeshGenerator
import com.heaven.studio.android.engine3d.Vec3
import com.heaven.studio.android.engine3d.Vec3d
import com.heaven.studio.android.ui.theme.LocalStudioMetrics
import com.heaven.studio.android.ui.theme.StudioButtonIdleBorder
import com.heaven.studio.android.ui.theme.StudioDanger
import com.heaven.studio.android.ui.theme.StudioDisabledBalanced
import com.heaven.studio.android.ui.theme.StudioInfo
import com.heaven.studio.android.ui.theme.StudioSuccess
import com.heaven.studio.android.ui.theme.StudioWarning
import java.text.SimpleDateFormat
import java.util.*

enum class BadgeTone {
    NEUTRAL,
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

@Composable
fun HeavenStudioBrandLogo(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val primaryText = MaterialTheme.colorScheme.onSurface
    val subtleText = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("brand_logo"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .size(26.dp)
                .semantics { contentDescription = "Heaven Studio Logo" }
        ) {
            val w = size.width
            val h = size.height
            val top = Path().apply {
                moveTo(w * 0.5f, h * 0.08f)
                lineTo(w * 0.9f, h * 0.30f)
                lineTo(w * 0.5f, h * 0.52f)
                lineTo(w * 0.1f, h * 0.30f)
                close()
            }
            val left = Path().apply {
                moveTo(w * 0.1f, h * 0.35f)
                lineTo(w * 0.48f, h * 0.56f)
                lineTo(w * 0.48f, h * 0.92f)
                lineTo(w * 0.1f, h * 0.70f)
                close()
            }
            val right = Path().apply {
                moveTo(w * 0.9f, h * 0.35f)
                lineTo(w * 0.9f, h * 0.70f)
                lineTo(w * 0.52f, h * 0.92f)
                lineTo(w * 0.52f, h * 0.56f)
                close()
            }
            drawPath(top, color = primaryText)
            drawPath(left, color = primaryText.copy(alpha = 0.68f))
            drawPath(right, color = subtleText.copy(alpha = 0.55f))
        }
        Text(
            text = "HEAVEN STUDIO",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StudioIconButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    shape: Shape = RoundedCornerShape(8.dp),
    outlined: Boolean = true,
    compact: Boolean = false
) {
    val metrics = LocalStudioMetrics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHoverOrFocus = enabled && (isHovered || isFocused)
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f

    val bg = when {
        !enabled -> if (outlined) MaterialTheme.colorScheme.surface else Color.Transparent
        selected -> MaterialTheme.colorScheme.primary
        isHoverOrFocus -> MaterialTheme.colorScheme.surfaceContainerHigh
        outlined -> MaterialTheme.colorScheme.surfaceContainer
        else -> Color.Transparent
    }
    val idleBorderColor = if (isDark) StudioButtonIdleBorder else MaterialTheme.colorScheme.outlineVariant
    val border = when {
        !enabled -> if (outlined) MaterialTheme.colorScheme.outlineVariant else Color.Transparent
        selected -> MaterialTheme.colorScheme.primary
        isHoverOrFocus -> MaterialTheme.colorScheme.outline
        tint != null -> tint.copy(alpha = 0.72f)
        outlined -> idleBorderColor
        else -> Color.Transparent
    }
    val iconColor = tint ?: when {
        !enabled -> if (isDark) StudioDisabledBalanced else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        selected -> MaterialTheme.colorScheme.onPrimary
        isHoverOrFocus -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.secondary
    }
    val minSize = if (compact) 40.dp else metrics.minTouchTarget
    val iconSize = if (compact) 19.dp else 21.dp

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minSize, minHeight = minSize)
            .clip(shape)
            .background(bg)
            .then(
                if (border != Color.Transparent) Modifier.border(1.dp, border, shape) else Modifier
            )
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (metrics.alwaysShowIconLabels) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, contentDescription = label, tint = iconColor, modifier = Modifier.size(iconSize))
                Text(label, style = MaterialTheme.typography.labelSmall, color = iconColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Icon(icon, contentDescription = label, tint = iconColor, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
fun StudioSegmentedTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHoverOrFocus = enabled && (isHovered || isFocused)
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f

    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surface
        selected -> MaterialTheme.colorScheme.primary
        isHoverOrFocus -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fg = when {
        !enabled -> if (isDark) StudioDisabledBalanced else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        selected -> MaterialTheme.colorScheme.onPrimary
        isHoverOrFocus -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.secondary
    }
    val border = when {
        !enabled -> MaterialTheme.colorScheme.outlineVariant
        selected -> MaterialTheme.colorScheme.primary
        isHoverOrFocus -> MaterialTheme.colorScheme.outline
        else -> if (isDark) StudioButtonIdleBorder else MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick
            ),
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CapabilityBadge(
    text: String,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier,
    tone: BadgeTone = if (isWarning) BadgeTone.WARNING else BadgeTone.NEUTRAL
) {
    val (bg, fg, borderColor) = when (tone) {
        BadgeTone.NEUTRAL -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant
        )
        BadgeTone.INFO -> Triple(
            StudioInfo.copy(alpha = 0.16f),
            StudioInfo,
            StudioInfo.copy(alpha = 0.55f)
        )
        BadgeTone.SUCCESS -> Triple(
            StudioSuccess.copy(alpha = 0.16f),
            StudioSuccess,
            StudioSuccess.copy(alpha = 0.55f)
        )
        BadgeTone.WARNING -> Triple(
            StudioWarning.copy(alpha = 0.16f),
            StudioWarning,
            StudioWarning.copy(alpha = 0.55f)
        )
        BadgeTone.ERROR -> Triple(
            StudioDanger.copy(alpha = 0.16f),
            StudioDanger,
            StudioDanger.copy(alpha = 0.55f)
        )
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

private class PreprojectedWireThumbnail(
    val gridLines: FloatArray,
    val wireLines: FloatArray
)

@Composable
fun ProjectContentThumbnail(
    doc: ProjectDocument,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    val border = MaterialTheme.colorScheme.outlineVariant
    val primaryWire = MaterialTheme.colorScheme.onSurface
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (doc.metadata.type.is3D) {
            val objects = remember(doc.metadata.id, doc.metadata.modifiedAt, doc.state3D.objects) {
                doc.state3D.objects.filter { it.isVisible }
            }
            if (objects.isEmpty()) {
                Icon(
                    imageVector = Icons.Outlined.ViewInAr,
                    contentDescription = "Blank 3D Project",
                    tint = neutral.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            } else {
                // Pre-project once per project snapshot in remember() so scrolling grids never re-runs mesh/matrix math
                val projected = remember(doc.metadata.id, doc.metadata.modifiedAt, doc.state3D.camera, objects) {
                    val cam = doc.state3D.camera
                    val origin = Vec3d(cam.targetX, cam.targetY, cam.targetZ)
                    val eyeRel = Math3D.cameraEyeD(
                        cam.targetX, cam.targetY, cam.targetZ,
                        cam.yawDeg, cam.pitchDeg, cam.distance
                    ) - origin
                    val view = Math3D.lookAt(eyeRel.toVec3(), Vec3(0f, 0f, 0f), Vec3(0f, 1f, 0f))
                    val (nearP, farP) = Math3D.computeDynamicNearFar(cam.distance, 10_000.0)
                    val proj = Math3D.perspective(45f, 1.75f, nearP, farP)
                    val vp = Math3D.multiply(proj, view)

                    val gridOut = ArrayList<Float>(20)
                    for (g in -2..2) {
                        val a = Math3D.projectPoint(Vec3(g.toFloat(), 0f, -2f), vp, 1f, 1f)
                        val b = Math3D.projectPoint(Vec3(g.toFloat(), 0f, 2f), vp, 1f, 1f)
                        if (a != null && b != null) {
                            gridOut.add(a.first); gridOut.add(a.second)
                            gridOut.add(b.first); gridOut.add(b.second)
                        }
                    }

                    val wireOut = ArrayList<Float>(512)
                    val mvpScratch = FloatArray(16)
                    for (obj in objects.take(8)) {
                        val mesh = PrimitiveMeshGenerator.generateForObject(obj, 12, LodTier.LOD2_LOW)
                        val model = Math3D.trsMatrixRelative(
                            obj.transform.locX, obj.transform.locY, obj.transform.locZ,
                            origin,
                            obj.transform.rotX, obj.transform.rotY, obj.transform.rotZ,
                            obj.transform.scaleX, obj.transform.scaleY, obj.transform.scaleZ
                        )
                        Math3D.multiplyInto(mvpScratch, vp, model)
                        var idx = 0
                        while (idx + 1 < mesh.wireIndices.size) {
                            val ia = mesh.wireIndices[idx].toInt() * 3
                            val ib = mesh.wireIndices[idx + 1].toInt() * 3
                            if (ia + 2 < mesh.vertices.size && ib + 2 < mesh.vertices.size) {
                                val pa = Math3D.projectPoint(Vec3(mesh.vertices[ia], mesh.vertices[ia + 1], mesh.vertices[ia + 2]), mvpScratch, 1f, 1f)
                                val pb = Math3D.projectPoint(Vec3(mesh.vertices[ib], mesh.vertices[ib + 1], mesh.vertices[ib + 2]), mvpScratch, 1f, 1f)
                                if (pa != null && pb != null) {
                                    wireOut.add(pa.first); wireOut.add(pa.second)
                                    wireOut.add(pb.first); wireOut.add(pb.second)
                                }
                            }
                            idx += 2
                        }
                    }
                    PreprojectedWireThumbnail(gridOut.toFloatArray(), wireOut.toFloatArray())
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val gLines = projected.gridLines
                    val gridColor = neutral.copy(alpha = 0.22f)
                    var gi = 0
                    while (gi + 3 < gLines.size) {
                        drawLine(
                            gridColor,
                            Offset(gLines[gi] * w, gLines[gi + 1] * h),
                            Offset(gLines[gi + 2] * w, gLines[gi + 3] * h),
                            1f
                        )
                        gi += 4
                    }
                    val wLines = projected.wireLines
                    val wireColor = primaryWire.copy(alpha = 0.88f)
                    var wi = 0
                    while (wi + 3 < wLines.size) {
                        drawLine(
                            wireColor,
                            Offset(wLines[wi] * w, wLines[wi + 1] * h),
                            Offset(wLines[wi + 2] * w, wLines[wi + 3] * h),
                            1.3f
                        )
                        wi += 4
                    }
                }
            }
        } else {
            val frame = doc.state2D.frames.firstOrNull()
            val hasContent = frame != null && frame.layers.any {
                it.strokes.isNotEmpty() || it.shapes.isNotEmpty() || it.texts.isNotEmpty() || it.paths.isNotEmpty()
            }
            if (!hasContent) {
                Icon(
                    imageVector = if (doc.metadata.type.isAnimated) Icons.Outlined.MovieCreation else Icons.Outlined.Brush,
                    contentDescription = "Blank 2D Project",
                    tint = neutral.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = doc.canvas2D.widthPx.toFloat().coerceAtLeast(1f)
                    val ch = doc.canvas2D.heightPx.toFloat().coerceAtLeast(1f)
                    val sx = size.width / cw
                    val sy = size.height / ch
                    frame!!.layers.asReversed().forEach { layer ->
                        if (!layer.isVisible) return@forEach
                        layer.shapes.forEach { sh ->
                            val c = Color(sh.fillArgb)
                            when (sh.kind) {
                                ShapeKind2D.ELLIPSE -> drawOval(c, topLeft = Offset(sh.x * sx, sh.y * sy), size = Size(sh.width * sx, sh.height * sy))
                                ShapeKind2D.LINE, ShapeKind2D.ARROW -> drawLine(c, Offset(sh.x * sx, sh.y * sy), Offset((sh.x + sh.width) * sx, (sh.y + sh.height) * sy), strokeWidth = 2f)
                                else -> drawRect(c, topLeft = Offset(sh.x * sx, sh.y * sy), size = Size(sh.width * sx, sh.height * sy))
                            }
                        }
                        layer.strokes.forEach { st ->
                            if (st.points.size >= 2) {
                                val p = Path()
                                p.moveTo(st.points.first().x * sx, st.points.first().y * sy)
                                st.points.drop(1).forEach { pt -> p.lineTo(pt.x * sx, pt.y * sy) }
                                drawPath(p, color = Color(st.colorArgb), style = Stroke(width = (st.width * sx).coerceAtLeast(1.5f)))
                            }
                        }
                        layer.texts.forEach { tx ->
                            drawRect(
                                color = primaryWire.copy(alpha = 0.7f),
                                topLeft = Offset(tx.x * sx, tx.y * sy),
                                size = Size(24f, 6f)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun formatRelativeTimestamp(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    val mins = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatExactTimestamp(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
