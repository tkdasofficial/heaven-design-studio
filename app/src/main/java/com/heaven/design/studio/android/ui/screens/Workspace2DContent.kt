package com.heaven.design.studio.android.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.ui.components.AiCreatePanel
import com.heaven.design.studio.android.ui.components.StudioIconButton
import com.heaven.design.studio.android.ui.theme.StudioHairlineBorder
import com.heaven.design.studio.android.ui.theme.StudioPanelCharcoal
import com.heaven.design.studio.android.ui.theme.StudioTextPrimary
import com.heaven.design.studio.android.ui.theme.StudioTextSecondaryBalanced
import com.heaven.design.studio.android.ui.theme.StudioViewportBg
import com.heaven.design.studio.android.ui.viewmodel.Workspace2DUiState
import com.heaven.design.studio.android.ui.viewmodel.WorkspaceShellState
import com.heaven.design.studio.android.ui.viewmodel.WorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun Workspace2DScreen(
    shellState: WorkspaceShellState,
    ui2D: Workspace2DUiState,
    reducedMotion: Boolean,
    viewModel: WorkspaceViewModel,
    onRequestHome: () -> Unit,
    onOpenToolSearch: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onLeaveConfirmed: () -> Unit
) {
    val doc = shellState.project ?: return
    val state2D = doc.state2D
    val currentFrame = state2D.frames.getOrNull(state2D.currentFrameIndex)
    val activeLayer = currentFrame?.layers?.firstOrNull { it.id == state2D.activeLayerId }
    val context = LocalContext.current
    val aiState by viewModel.aiCreate.collectAsStateWithLifecycle()

    var showTextInsertDialog by remember { mutableStateOf<Offset?>(null) }
    var textInsertContent by remember { mutableStateOf("Heaven Studio") }

    WorkspaceShell(
        shellState = shellState,
        reducedMotion = reducedMotion,
        onToggleAiCreate = { viewModel.toggleAiCreate2D() },
        aiCreateSelected = ui2D.aiCreateActive && shellState.rightPanelOpen && !shellState.viewportFocusMode,
        topBarCenterSlot = {
            // 2D Top Bar Canvas Zoom & Guides Controls
            Text(
                text = "${(ui2D.zoom * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            OutlinedButton(
                onClick = { viewModel.reset2DView(0.85f) },
                modifier = Modifier.defaultMinSize(minHeight = 36.dp).testTag("canvas_fit_button"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text("Fit", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = { viewModel.reset2DView(1.0f) },
                modifier = Modifier.defaultMinSize(minHeight = 36.dp).testTag("canvas_100_button"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text("100%", style = MaterialTheme.typography.labelSmall)
            }
            StudioIconButton(
                icon = Icons.Outlined.GridOn,
                label = "Toggle Grid",
                testTag = "canvas_grid_toggle",
                selected = state2D.showGrid,
                onClick = { viewModel.update2DState("Toggled Grid") { it.copy(showGrid = !it.showGrid) } }
            )
            StudioIconButton(
                icon = Icons.Outlined.CenterFocusStrong,
                label = "Precision Mode",
                testTag = "canvas_precision_toggle",
                selected = ui2D.precisionMode,
                onClick = { viewModel.toggle2DPrecisionMode() }
            )
        },
        leftPanelTitle = "2D Studio",
        leftPanelContent = {
            // 4 Sub-tabs: Tools, Layers, Shapes, Swatches
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Tools", "Layers", "Shapes", "Color").forEachIndexed { idx, lbl ->
                    FilterChip(
                        selected = ui2D.activeLeftTab == idx,
                        onClick = { viewModel.set2DLeftTab(idx) },
                        label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("2d_left_tab_$idx")
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            when (ui2D.activeLeftTab) {
                0 -> {
                    // Categorized 2D Toolbox (9.2)
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToolGroup2D.entries.forEach { group ->
                            Text(group.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            val tools = Tool2D.entries.filter { it.group == group }
                            tools.chunked(2).forEach { rowTools ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    rowTools.forEach { tool ->
                                        val isSel = ui2D.activeTool == tool
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 44.dp)
                                                .clickable {
                                                    when (tool) {
                                                        Tool2D.ROTATE_CANVAS -> viewModel.update2DCanvasConfig("Rotated canvas 90°") {
                                                            it.copy(widthPx = it.heightPx, heightPx = it.widthPx)
                                                        }
                                                        Tool2D.FLIP_CANVAS -> viewModel.select2DTool(tool)
                                                        else -> viewModel.select2DTool(tool)
                                                    }
                                                }
                                                .testTag("tool2d_${tool.name.lowercase()}"),
                                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Box(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                                                Text(
                                                    tool.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                    if (rowTools.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                1 -> {
                    // Layers & Groups (9.3)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.addLayer2D(isGroup = false) },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp).testTag("add_layer_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Layer", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { viewModel.addLayer2D(isGroup = true) },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Group", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val layers = currentFrame?.layers.orEmpty()
                    if (layers.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("No Layers", style = MaterialTheme.typography.titleSmall)
                                Button(onClick = { viewModel.addLayer2D(false) }) { Text("Create Layer") }
                            }
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(layers, key = { it.id }) { layer ->
                                val isActive = layer.id == state2D.activeLayerId
                                var menuOpen by remember { mutableStateOf(false) }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectLayer2D(layer.id) }
                                        .testTag("layer_row_${layer.id}"),
                                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(onClick = { viewModel.toggleLayerVisible2D(layer.id) }, modifier = Modifier.size(36.dp)) {
                                            Icon(
                                                if (layer.isVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                                contentDescription = "Toggle Visibility",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(layer.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${layer.blendMode.label} • ${(layer.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { viewModel.toggleLayerLock2D(layer.id) }, modifier = Modifier.size(32.dp)) {
                                            Icon(
                                                if (layer.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                                contentDescription = "Lock Layer",
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        Box {
                                            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Outlined.MoreVert, contentDescription = "Layer Menu", modifier = Modifier.size(16.dp))
                                            }
                                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuOpen = false; viewModel.duplicateLayer2D(layer.id) })
                                                DropdownMenuItem(text = { Text("Move Up") }, onClick = { menuOpen = false; viewModel.moveLayer2D(layer.id, true) })
                                                DropdownMenuItem(text = { Text("Move Down") }, onClick = { menuOpen = false; viewModel.moveLayer2D(layer.id, false) })
                                                DropdownMenuItem(text = { Text("Merge Down") }, onClick = { menuOpen = false; viewModel.mergeLayerDown2D(layer.id) })
                                                DropdownMenuItem(text = { Text("Toggle Clipping Mask") }, onClick = { menuOpen = false; viewModel.updateLayerProps2D(layer.id) { it.copy(isClippingMask = !it.isClippingMask) } })
                                                DropdownMenuItem(
                                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                    onClick = { menuOpen = false; viewModel.deleteLayer2D(layer.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    // Asset-Free Basic Shapes Quick Insert (16.1)
                    Text("Basic Geometric Shapes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShapeKind2D.entries.forEach { kind ->
                            OutlinedButton(
                                onClick = {
                                    val cx = doc.canvas2D.widthPx * 0.35f
                                    val cy = doc.canvas2D.heightPx * 0.35f
                                    viewModel.add2DShape(kind, cx, cy, 240f, 180f)
                                },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).testTag("insert_shape_${kind.name.lowercase()}")
                            ) {
                                Text("Add ${kind.label}", modifier = Modifier.weight(1f))
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                else -> {
                    // Procedural Color Swatches
                    Text("Foreground / Background Swatches", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    val palette = listOf(
                        0xFF38BDF8L, 0xFF818CF8L, 0xFFF472B6L, 0xFF10B981L,
                        0xFFF59E0BL, 0xFFEF4444L, 0xFFE6EDF3L, 0xFF94A3B8L,
                        0xFF334155L, 0xFF0F172AL, 0xFFFFFFFFL, 0xFF000000L
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        palette.chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { argb ->
                                    val sel = ui2D.toolSettings.foregroundArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(argb))
                                            .border(if (sel) 2.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                                            .clickable { viewModel.update2DToolSettings { it.copy(foregroundArgb = argb) } }
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.update2DToolSettings {
                                    it.copy(foregroundArgb = it.backgroundArgb, backgroundArgb = it.foregroundArgb)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp)
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Swap FG / BG")
                        }
                    }
                }
            }
        },
        rightPanelTitle = if (ui2D.aiCreateActive) "AI Create" else "Properties",
        rightPanelContent = {
            if (ui2D.aiCreateActive) {
                BackHandler(enabled = true) { viewModel.closeAiCreate2D() }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.closeAiCreate2D() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 32.dp).testTag("ai_create_2d_back")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Properties", style = MaterialTheme.typography.labelSmall)
                    }
                }
                AiCreatePanel(
                    is3D = false,
                    state = aiState,
                    capabilities = viewModel.deviceCapabilities,
                    onModeSelected = { viewModel.setAiCreateMode(it) },
                    onUpdateOptions = { viewModel.updateAiCreateOptions(it) },
                    onAssignSlotImage = { slotId, uri -> viewModel.assignAiReferenceImage(slotId, uri, context) },
                    onAddExtraAngles = { uris -> viewModel.addAiExtraAngles(uris, context) },
                    onRemoveSlot = { slotId -> viewModel.removeAiSlotImage(slotId) },
                    onRotateSlot = { slotId -> viewModel.rotateAiSlot(slotId) },
                    onFlipSlotH = { slotId -> viewModel.flipAiSlotH(slotId) },
                    onUpdateExtraAzimuth = { slotId, az -> viewModel.updateAiExtraAngleAzimuth(slotId, az) },
                    onGenerate = { viewModel.generateAiAsset(context) },
                    onCancel = { viewModel.cancelAiGeneration() },
                    onInsertPrimary = { viewModel.applyGeneratedAiAssetToWorkspace(is3D = false, insertReliefToo2D = false) },
                    onInsertCutoutPlusRelief2D = { viewModel.applyGeneratedAiAssetToWorkspace(is3D = false, insertReliefToo2D = true) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Contextual 2D Tool Settings (9.4)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Tool", "Layer", "Canvas").forEachIndexed { idx, lbl ->
                        FilterChip(
                            selected = ui2D.activeRightTab == idx,
                            onClick = { viewModel.set2DRightTab(idx) },
                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                when (ui2D.activeRightTab) {
                    0 -> {
                        val s = ui2D.toolSettings
                        Text("Active: ${ui2D.activeTool.label}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        when (ui2D.activeTool) {
                            Tool2D.BRUSH, Tool2D.PENCIL, Tool2D.FREEHAND_PATH, Tool2D.LINE_DRAW -> {
                                SliderRow("Size", s.brushSize, 2f..64f, "${s.brushSize.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(brushSize = v) } }
                                SliderRow("Hardness", s.hardness, 0.1f..1f, "${(s.hardness * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(hardness = v) } }
                                SliderRow("Opacity", s.opacity, 0.05f..1f, "${(s.opacity * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(opacity = v) } }
                                SliderRow("Flow", s.flow, 0.1f..1f, "${(s.flow * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(flow = v) } }
                                SliderRow("Spacing", s.spacing, 0.05f..1f, "${(s.spacing * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(spacing = v) } }
                                SliderRow("Smoothing", s.smoothing, 0f..1f, "${(s.smoothing * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(smoothing = v) } }
                            }
                            Tool2D.ERASER -> {
                                SliderRow("Size", s.brushSize, 2f..80f, "${s.brushSize.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(brushSize = v) } }
                                SliderRow("Hardness", s.hardness, 0.1f..1f, "${(s.hardness * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(hardness = v) } }
                                SliderRow("Opacity", s.opacity, 0.05f..1f, "${(s.opacity * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(opacity = v) } }
                            }
                            Tool2D.SHAPE_CIRCLE, Tool2D.SHAPE_RECT, Tool2D.SHAPE_TRIANGLE, Tool2D.SHAPE_POLYGON, Tool2D.SHAPE_LINE, Tool2D.SHAPE_ARROW -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = s.useFill, onClick = { viewModel.update2DToolSettings { it.copy(useFill = !it.useFill) } }, label = { Text("Fill") })
                                    FilterChip(selected = s.useStroke, onClick = { viewModel.update2DToolSettings { it.copy(useStroke = !it.useStroke) } }, label = { Text("Stroke") })
                                    FilterChip(selected = s.aspectLock, onClick = { viewModel.update2DToolSettings { it.copy(aspectLock = !it.aspectLock) } }, label = { Text("1:1") })
                                }
                                SliderRow("Stroke Width", s.strokeWidth, 0f..24f, "${s.strokeWidth.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(strokeWidth = v) } }
                                SliderRow("Corner Radius", s.shapeCornerRadius, 0f..48f, "${s.shapeCornerRadius.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(shapeCornerRadius = v) } }
                                if (ui2D.activeTool == Tool2D.SHAPE_POLYGON) {
                                    SliderRow("Polygon Sides", s.polygonSides.toFloat(), 3f..12f, "${s.polygonSides}") { v -> viewModel.update2DToolSettings { it.copy(polygonSides = v.toInt()) } }
                                }
                            }
                            Tool2D.TEXT_TOOL -> {
                                SliderRow("Font Size", s.textSize, 12f..96f, "${s.textSize.toInt()} sp") { v -> viewModel.update2DToolSettings { it.copy(textSize = v) } }
                                SliderRow("Line Spacing", s.textLineSpacing, 0.8f..2.2f, String.format("%.1fx", s.textLineSpacing)) { v -> viewModel.update2DToolSettings { it.copy(textLineSpacing = v) } }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = s.textBold, onClick = { viewModel.update2DToolSettings { it.copy(textBold = !it.textBold) } }, label = { Text("Bold") })
                                    TextAlign2D.entries.forEach { al ->
                                        FilterChip(selected = s.textAlign == al, onClick = { viewModel.update2DToolSettings { it.copy(textAlign = al) } }, label = { Text(al.label) })
                                    }
                                }
                            }
                            Tool2D.PEN_BEZIER, Tool2D.NODE_SELECT, Tool2D.PATH_EDIT -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    BezierNodeType.entries.forEach { nt ->
                                        FilterChip(selected = s.bezierNodeType == nt, onClick = { viewModel.update2DToolSettings { it.copy(bezierNodeType = nt) } }, label = { Text(nt.label) })
                                    }
                                }
                                FilterChip(selected = s.closeBezierPath, onClick = { viewModel.update2DToolSettings { it.copy(closeBezierPath = !it.closeBezierPath) } }, label = { Text("Close Path") })
                                SliderRow("Stroke Width", s.strokeWidth, 1f..20f, "${s.strokeWidth.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(strokeWidth = v) } }
                            }
                            Tool2D.GRADIENT_FILL -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    GradientType2D.entries.forEach { gt ->
                                        FilterChip(selected = s.gradientType == gt, onClick = { viewModel.update2DToolSettings { it.copy(gradientType = gt) } }, label = { Text(gt.label) })
                                    }
                                }
                                SliderRow("Angle", s.gradientAngleDeg, 0f..360f, "${s.gradientAngleDeg.toInt()}°") { v -> viewModel.update2DToolSettings { it.copy(gradientAngleDeg = v) } }
                                SliderRow("Opacity", s.opacity, 0.05f..1f, "${(s.opacity * 100).toInt()}%") { v -> viewModel.update2DToolSettings { it.copy(opacity = v) } }
                            }
                            else -> {
                                SliderRow("Feather", s.feather, 0f..40f, "${s.feather.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(feather = v) } }
                                SliderRow("Expand / Contract", s.expandContract, -20f..20f, "${s.expandContract.toInt()} px") { v -> viewModel.update2DToolSettings { it.copy(expandContract = v) } }
                            }
                        }
                    }
                    1 -> {
                        if (activeLayer != null) {
                            Text("Layer: ${activeLayer.name}", style = MaterialTheme.typography.titleSmall)
                            SliderRow("Layer Opacity", activeLayer.opacity, 0f..1f, "${(activeLayer.opacity * 100).toInt()}%") { v ->
                                viewModel.updateLayerProps2D(activeLayer.id) { it.copy(opacity = v) }
                            }
                            Text("Blend Mode", style = MaterialTheme.typography.labelMedium)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                BlendMode2D.entries.forEach { bm ->
                                    FilterChip(
                                        selected = activeLayer.blendMode == bm,
                                        onClick = { viewModel.updateLayerProps2D(activeLayer.id) { it.copy(blendMode = bm) } },
                                        label = { Text(bm.label) }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Text("Canvas: ${doc.canvas2D.widthPx}×${doc.canvas2D.heightPx}px", style = MaterialTheme.typography.titleSmall)
                        FilterChip(selected = state2D.showRulers, onClick = { viewModel.update2DState("Toggled Rulers") { it.copy(showRulers = !it.showRulers) } }, label = { Text("Show Rulers") })
                        FilterChip(selected = state2D.showGuides, onClick = { viewModel.update2DState("Toggled Guides") { it.copy(showGuides = !it.showGuides) } }, label = { Text("Show Guides") })
                        FilterChip(selected = state2D.snapToGrid, onClick = { viewModel.update2DState("Toggled Grid Snap") { it.copy(snapToGrid = !it.snapToGrid) } }, label = { Text("Snap to Grid") })
                    }
                }
            }
            }
        },
        bottomPanelTitle = "2D Animation Timeline",
        bottomPanelContent = {
            // 9.6 & 13.3: 2D Frame Strip, Playback, Onion Skin
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioIconButton(
                        icon = if (ui2D.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        label = if (ui2D.isPlaying) "Pause" else "Play",
                        testTag = "timeline2d_play_button",
                        selected = ui2D.isPlaying,
                        onClick = { viewModel.togglePlayback2D() }
                    )
                    FilterChip(
                        selected = state2D.loopPlayback,
                        onClick = { viewModel.update2DState { it.copy(loopPlayback = !it.loopPlayback) } },
                        label = { Text("Loop", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = state2D.onionSkinPrev,
                        onClick = { viewModel.update2DState { it.copy(onionSkinPrev = !it.onionSkinPrev) } },
                        label = { Text("Onion Prev", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = state2D.onionSkinNext,
                        onClick = { viewModel.update2DState { it.copy(onionSkinNext = !it.onionSkinNext) } },
                        label = { Text("Onion Next", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { viewModel.addFrame2D(false) }, modifier = Modifier.defaultMinSize(minHeight = 36.dp).testTag("timeline2d_add_frame")) {
                        Text("+ Frame", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { viewModel.addFrame2D(true) }, modifier = Modifier.defaultMinSize(minHeight = 36.dp)) {
                        Text("Duplicate", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onOpenExport, modifier = Modifier.defaultMinSize(minHeight = 36.dp)) {
                        Text("Export Preview", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(state2D.frames) { idx, frame ->
                    val isCur = idx == state2D.currentFrameIndex
                    Surface(
                        modifier = Modifier
                            .width(96.dp)
                            .height(54.dp)
                            .clickable { viewModel.update2DState { it.copy(currentFrameIndex = idx) } }
                            .testTag("frame2d_$idx"),
                        color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(if (isCur) 2.dp else 1.dp, if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(frame.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                Text("${frame.durationMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state2D.frames.size > 1) {
                                IconButton(onClick = { viewModel.deleteFrame2D(idx) }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Delete Frame", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        floatingContextContent = if (ui2D.selectedElementId != null) {
            {
                StudioIconButton(Icons.Outlined.ContentCopy, "Duplicate Element", "ctx2d_duplicate", { viewModel.duplicateSelected2DElement() })
                StudioIconButton(Icons.Outlined.OpenWith, "Move Tool", "ctx2d_move", { viewModel.select2DTool(Tool2D.SELECT_MOVE) })
                StudioIconButton(Icons.Outlined.Delete, "Delete Element", "ctx2d_delete", { viewModel.deleteSelected2DElement() }, tint = MaterialTheme.colorScheme.error)
            }
        } else null,
        viewportContent = {
            Canvas2DViewport(
                doc = doc,
                ui2D = ui2D,
                viewModel = viewModel,
                onRequestTextInsert = { pos -> showTextInsertDialog = pos }
            )
        },
        onRequestHome = onRequestHome,
        onSaveNow = { viewModel.saveNow() },
        onSaveAsCopy = { name, cb -> viewModel.saveAsCopy(name, cb) },
        onRenameProject = { name, cb -> viewModel.renameCurrentProject(name, cb) },
        onUndo = { viewModel.undo() },
        onRedo = { viewModel.redo() },
        onToggleLeftPanel = { viewModel.toggleLeftPanel() },
        onToggleRightPanel = { viewModel.toggleRightPanel() },
        onToggleBottomPanel = { viewModel.toggleBottomPanel() },
        onToggleViewportFocus = { viewModel.toggleViewportFocus() },
        onDismissContextToolbar = { viewModel.setContextualToolbarVisible(false) },
        onOpenToolSearch = onOpenToolSearch,
        onOpenExport = onOpenExport,
        onOpenSettings = onOpenSettings,
        onOpenHelp = onOpenHelp,
        onLeaveConfirmed = onLeaveConfirmed
    )

    showTextInsertDialog?.let { pos ->
        AlertDialog(
            onDismissRequest = { showTextInsertDialog = null },
            title = { Text("Insert 2D Text") },
            text = {
                OutlinedTextField(
                    value = textInsertContent,
                    onValueChange = { textInsertContent = it },
                    label = { Text("Text Content") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.add2DText(textInsertContent, pos.x, pos.y)
                    showTextInsertDialog = null
                }) { Text("Add Text") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTextInsertDialog = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun Canvas2DViewport(
    doc: ProjectDocument,
    ui2D: Workspace2DUiState,
    viewModel: WorkspaceViewModel,
    onRequestTextInsert: (Offset) -> Unit
) {
    val state2D = doc.state2D
    val context = LocalContext.current
    val textMeasurer = rememberTextMeasurer()
    val pathCache = remember { Cached2DPathPool() }
    val imageCache = remember {
        object : LruCache<String, ImageBitmap>(24 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap): Int {
                return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
            }
        }
    }
    DisposableEffect(imageCache) {
        onDispose {
            imageCache.evictAll()
        }
    }
    var imageCacheVersion by remember { mutableIntStateOf(0) }

    val currentFrameForPreload = state2D.frames.getOrNull(state2D.currentFrameIndex)
    val imagePathsToPreload = remember(currentFrameForPreload) {
        currentFrameForPreload?.layers?.flatMap { l -> l.images.map { it.filePath } }?.distinct().orEmpty()
    }
    val decodeCapPx = remember(doc.canvas2D.widthPx, doc.canvas2D.heightPx) {
        maxOf(doc.canvas2D.widthPx, doc.canvas2D.heightPx).coerceIn(512, 1600)
    }
    LaunchedEffect(imagePathsToPreload, decodeCapPx) {
        val missing = imagePathsToPreload.filter { it.isNotBlank() && imageCache.get(it) == null }
        if (missing.isEmpty()) return@LaunchedEffect
        var loadedAny = false
        withContext(Dispatchers.IO) {
            for (relPath in missing) {
                val decoded = decodeStudioImage2D(File(context.filesDir, relPath), decodeCapPx)
                if (decoded != null) {
                    imageCache.put(relPath, decoded)
                    loadedAny = true
                }
            }
        }
        if (loadedAny) imageCacheVersion++
    }

    var viewSize by remember { mutableStateOf(IntSize(1, 1)) }
    val activeStrokePoints = remember { ArrayList<Point2D>(128) }
    val activeStrokePath = remember { Path() }
    var activeStrokeVersion by remember { mutableIntStateOf(0) }
    var dragStartCanvas by remember { mutableStateOf<Offset?>(null) }
    var dragCurrentCanvas by remember { mutableStateOf<Offset?>(null) }
    var lastTouchCanvas by remember { mutableStateOf<Offset?>(null) }

    val canvasW = doc.canvas2D.widthPx.toFloat().coerceAtLeast(1f)
    val canvasH = doc.canvas2D.heightPx.toFloat().coerceAtLeast(1f)

    // Live state holders so pointerInput(Unit) never captures stale zoom/pan/size
    val latestUi2D by rememberUpdatedState(ui2D)
    val latestViewSize by rememberUpdatedState(viewSize)
    val latestCanvasW by rememberUpdatedState(canvasW)
    val latestCanvasH by rememberUpdatedState(canvasH)
    val latestTool by rememberUpdatedState(ui2D.activeTool)

    fun currentBaseScale(): Float {
        val vs = latestViewSize
        val cw = latestCanvasW
        val ch = latestCanvasH
        return minOf(
            (vs.width * 0.78f) / cw,
            (vs.height * 0.78f) / ch
        ).coerceAtLeast(0.05f) * latestUi2D.zoom
    }

    fun screenToCanvas(pos: Offset): Offset {
        val vs = latestViewSize
        val ui = latestUi2D
        val cw = latestCanvasW
        val ch = latestCanvasH
        val cx = vs.width / 2f + ui.panX
        val cy = vs.height / 2f + ui.panY
        val baseScale = currentBaseScale()
        val x = (pos.x - cx) / baseScale + cw / 2f
        val y = (pos.y - cy) / baseScale + ch / 2f
        return Offset(x, y)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioViewportBg)
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                // Dedicated two-finger pinch & pan gesture (never fights 1-finger drawing)
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            // Cancel any active 1-finger stroke when second finger touches down
                            if (activeStrokePoints.isNotEmpty()) {
                                activeStrokePoints.clear()
                                activeStrokePath.rewind()
                                activeStrokeVersion = 0
                            }
                            if (dragStartCanvas != null) {
                                dragStartCanvas = null
                                dragCurrentCanvas = null
                            }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroidSize = event.calculateCentroidSize(useCurrent = true)
                            if (centroidSize > 0f && abs(zoomChange - 1f) > 0.002f) {
                                viewModel.set2DZoom(latestUi2D.zoom * zoomChange)
                            }
                            if (panChange != Offset.Zero) {
                                viewModel.pan2D(panChange.x, panChange.y)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val cp = screenToCanvas(pos)
                    lastTouchCanvas = cp
                    when (latestTool) {
                        Tool2D.SELECT_MOVE, Tool2D.TRANSFORM, Tool2D.NODE_SELECT -> {
                            viewModel.select2DElementAt(cp.x, cp.y)
                        }
                        Tool2D.TEXT_TOOL -> {
                            onRequestTextInsert(cp)
                        }
                        Tool2D.PEN_BEZIER, Tool2D.PATH_EDIT -> {
                            viewModel.add2DBezierNode(Point2D(cp.x, cp.y))
                        }
                        Tool2D.SHAPE_CIRCLE -> viewModel.add2DShape(ShapeKind2D.ELLIPSE, cp.x - 90f, cp.y - 90f, 180f, 180f)
                        Tool2D.SHAPE_RECT -> viewModel.add2DShape(ShapeKind2D.RECTANGLE, cp.x - 100f, cp.y - 75f, 200f, 150f)
                        Tool2D.SHAPE_TRIANGLE -> viewModel.add2DShape(ShapeKind2D.TRIANGLE, cp.x - 90f, cp.y - 80f, 180f, 160f)
                        Tool2D.SHAPE_POLYGON -> viewModel.add2DShape(ShapeKind2D.POLYGON, cp.x - 90f, cp.y - 90f, 180f, 180f)
                        Tool2D.SHAPE_LINE -> viewModel.add2DShape(ShapeKind2D.LINE, cp.x - 100f, cp.y, 200f, 20f)
                        Tool2D.SHAPE_ARROW -> viewModel.add2DShape(ShapeKind2D.ARROW, cp.x - 100f, cp.y - 40f, 200f, 80f)
                        else -> Unit
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        val cp = screenToCanvas(start)
                        lastTouchCanvas = cp
                        when (latestTool) {
                            Tool2D.BRUSH, Tool2D.PENCIL, Tool2D.ERASER, Tool2D.FREEHAND_PATH, Tool2D.LINE_DRAW -> {
                                activeStrokePoints.clear()
                                activeStrokePoints.add(Point2D(cp.x, cp.y))
                                activeStrokePath.rewind()
                                activeStrokePath.moveTo(cp.x, cp.y)
                                activeStrokeVersion++
                            }
                            Tool2D.SHAPE_CIRCLE, Tool2D.SHAPE_RECT, Tool2D.SHAPE_TRIANGLE, Tool2D.SHAPE_POLYGON, Tool2D.SHAPE_LINE, Tool2D.SHAPE_ARROW, Tool2D.GRADIENT_FILL -> {
                                dragStartCanvas = cp
                                dragCurrentCanvas = cp
                            }
                            else -> Unit
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val cp = screenToCanvas(change.position)
                        lastTouchCanvas = cp
                        when (latestTool) {
                            Tool2D.BRUSH, Tool2D.PENCIL, Tool2D.ERASER, Tool2D.FREEHAND_PATH, Tool2D.LINE_DRAW -> {
                                if (latestTool == Tool2D.LINE_DRAW && activeStrokePoints.isNotEmpty()) {
                                    val first = activeStrokePoints[0]
                                    activeStrokePoints.clear()
                                    activeStrokePoints.add(first)
                                    activeStrokePoints.add(Point2D(cp.x, cp.y))
                                    activeStrokePath.rewind()
                                    activeStrokePath.moveTo(first.x, first.y)
                                    activeStrokePath.lineTo(cp.x, cp.y)
                                } else {
                                    if (activeStrokePoints.isEmpty()) {
                                        activeStrokePath.rewind()
                                        activeStrokePath.moveTo(cp.x, cp.y)
                                    } else {
                                        activeStrokePath.lineTo(cp.x, cp.y)
                                    }
                                    activeStrokePoints.add(Point2D(cp.x, cp.y))
                                }
                                activeStrokeVersion++
                            }
                            Tool2D.SELECT_MOVE, Tool2D.TRANSFORM -> {
                                val baseScale = currentBaseScale()
                                viewModel.moveSelected2DElement(dragAmount.x / baseScale, dragAmount.y / baseScale)
                            }
                            Tool2D.SHAPE_CIRCLE, Tool2D.SHAPE_RECT, Tool2D.SHAPE_TRIANGLE, Tool2D.SHAPE_POLYGON, Tool2D.SHAPE_LINE, Tool2D.SHAPE_ARROW, Tool2D.GRADIENT_FILL -> {
                                dragCurrentCanvas = cp
                            }
                            else -> viewModel.pan2D(dragAmount.x, dragAmount.y)
                        }
                    },
                    onDragEnd = {
                        when (latestTool) {
                            Tool2D.BRUSH, Tool2D.PENCIL, Tool2D.ERASER, Tool2D.FREEHAND_PATH, Tool2D.LINE_DRAW -> {
                                if (activeStrokePoints.size >= 2) viewModel.add2DStroke(activeStrokePoints.toList())
                                activeStrokePoints.clear()
                                activeStrokePath.rewind()
                                activeStrokeVersion = 0
                            }
                            Tool2D.SHAPE_CIRCLE, Tool2D.SHAPE_RECT, Tool2D.SHAPE_TRIANGLE, Tool2D.SHAPE_POLYGON, Tool2D.SHAPE_LINE, Tool2D.SHAPE_ARROW, Tool2D.GRADIENT_FILL -> {
                                val s = dragStartCanvas
                                val e = dragCurrentCanvas
                                if (s != null && e != null) {
                                    val x = minOf(s.x, e.x)
                                    val y = minOf(s.y, e.y)
                                    val w = abs(e.x - s.x).coerceAtLeast(48f)
                                    val h = abs(e.y - s.y).coerceAtLeast(48f)
                                    val kind = when (latestTool) {
                                        Tool2D.SHAPE_CIRCLE -> ShapeKind2D.ELLIPSE
                                        Tool2D.SHAPE_TRIANGLE -> ShapeKind2D.TRIANGLE
                                        Tool2D.SHAPE_POLYGON -> ShapeKind2D.POLYGON
                                        Tool2D.SHAPE_LINE -> ShapeKind2D.LINE
                                        Tool2D.SHAPE_ARROW -> ShapeKind2D.ARROW
                                        else -> ShapeKind2D.RECTANGLE
                                    }
                                    viewModel.add2DShape(kind, x, y, w, h)
                                }
                                dragStartCanvas = null
                                dragCurrentCanvas = null
                            }
                            else -> {
                                viewModel.finishInteractiveEdit2D()
                            }
                        }
                    },
                    onDragCancel = {
                        viewModel.finishInteractiveEdit2D()
                        activeStrokePoints.clear()
                        activeStrokePath.rewind()
                        activeStrokeVersion = 0
                        dragStartCanvas = null
                        dragCurrentCanvas = null
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseScale = minOf(
                (size.width * 0.78f) / canvasW,
                (size.height * 0.78f) / canvasH
            ).coerceAtLeast(0.05f) * ui2D.zoom
            val left = size.width / 2f + ui2D.panX - (canvasW * baseScale) / 2f
            val top = size.height / 2f + ui2D.panY - (canvasH * baseScale) / 2f
            val cw = canvasW * baseScale
            val ch = canvasH * baseScale

            // 1. Soft Artboard Drop Shadow on #303030 Studio Backdrop
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.28f),
                topLeft = Offset(left + 4f, top + 6f),
                size = Size(cw, ch),
                cornerRadius = CornerRadius(2f)
            )
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.14f),
                topLeft = Offset(left + 8f, top + 12f),
                size = Size(cw, ch),
                cornerRadius = CornerRadius(4f)
            )

            // 2. Clipped Artboard Region (Prevents checkerboard cutoffs & off-canvas bleed)
            clipRect(left = left, top = top, right = left + cw, bottom = top + ch) {
                when (doc.canvas2D.backgroundMode) {
                    CanvasBackgroundMode.SOLID_WHITE -> drawRect(Color.White, Offset(left, top), Size(cw, ch))
                    CanvasBackgroundMode.SOLID_DARK -> drawRect(Color(0xFF1A1A1E), Offset(left, top), Size(cw, ch))
                    else -> {
                        val tile = (24f * baseScale).coerceIn(10f, 96f)
                        pathCache.drawCheckerboard(this, left, top, cw, ch, tile)
                    }
                }

                // Offscreen layer only when an eraser stroke is present so BlendMode.Clear reveals canvas cleanly without wasting fill-rate on normal frames
                @Suppress("UNUSED_EXPRESSION")
                imageCacheVersion
                val curIdx = state2D.currentFrameIndex
                val prevFrame = if (state2D.onionSkinPrev && curIdx > 0) state2D.frames.getOrNull(curIdx - 1) else null
                val nextFrame = if (state2D.onionSkinNext && curIdx + 1 < state2D.frames.size) state2D.frames.getOrNull(curIdx + 1) else null
                val curFrame = state2D.frames.getOrNull(curIdx)

                val hasActiveStroke = activeStrokeVersion > 0 && activeStrokePoints.size >= 2
                val needsOffscreenLayer = (hasActiveStroke && ui2D.activeTool == Tool2D.ERASER) ||
                    frameContainsEraserStroke(curFrame) ||
                    frameContainsEraserStroke(prevFrame) ||
                    frameContainsEraserStroke(nextFrame)

                if (needsOffscreenLayer) {
                    drawContext.canvas.saveLayer(
                        Rect(left, top, left + cw, top + ch),
                        pathCache.layerPaint
                    )
                }
                try {
                    if (prevFrame != null) {
                        draw2DFrame(prevFrame, left, top, baseScale, state2D.onionSkinOpacity * 0.45f, ui2D.selectedElementId, textMeasurer, pathCache, imageCache)
                    }
                    if (nextFrame != null) {
                        draw2DFrame(nextFrame, left, top, baseScale, state2D.onionSkinOpacity * 0.35f, ui2D.selectedElementId, textMeasurer, pathCache, imageCache)
                    }
                    if (curFrame != null) {
                        draw2DFrame(curFrame, left, top, baseScale, 1f, ui2D.selectedElementId, textMeasurer, pathCache, imageCache)
                    }

                    // Live Active Stroke (O(1) incremental path in canvas space)
                    if (hasActiveStroke) {
                        val isErasing = ui2D.activeTool == Tool2D.ERASER
                        withTransform({
                            translate(left, top)
                            scale(baseScale, baseScale, Offset.Zero)
                        }) {
                            drawPath(
                                path = activeStrokePath,
                                color = if (isErasing) Color.Black else Color(ui2D.toolSettings.foregroundArgb),
                                style = Stroke(width = ui2D.toolSettings.brushSize, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                blendMode = if (isErasing) BlendMode.Clear else BlendMode.SrcOver
                            )
                        }
                    }
                } finally {
                    if (needsOffscreenLayer) {
                        drawContext.canvas.restore()
                    }
                }

                // Adaptive Grid Overlay inside artboard
                if (state2D.showGrid) {
                    val rawPxStep = when {
                        baseScale < 0.25f -> 400f
                        baseScale < 0.6f -> 200f
                        baseScale < 1.5f -> 100f
                        else -> 50f
                    }
                    val step = rawPxStep * baseScale
                    if (step >= 8f) {
                        val gridColor = if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_WHITE) {
                            Color(0x1F0F172A)
                        } else {
                            Color(0x28FFFFFF)
                        }
                        var gx = left + step
                        while (gx < left + cw) {
                            drawLine(gridColor, Offset(gx, top), Offset(gx, top + ch), 1f)
                            gx += step
                        }
                        var gy = top + step
                        while (gy < top + ch) {
                            drawLine(gridColor, Offset(left, gy), Offset(left + cw, gy), 1f)
                            gy += step
                        }
                    }
                }
            }

            // 3. Selection Outlines & Live Drag Preview (Unclipped so corner handles remain visible)
            state2D.frames.getOrNull(state2D.currentFrameIndex)?.let { cur ->
                draw2DSelectionHandles(cur, left, top, baseScale, ui2D.selectedElementId, textMeasurer, pathCache)
            }

            val ds = dragStartCanvas
            val dc = dragCurrentCanvas
            if (ds != null && dc != null) {
                val sx = left + minOf(ds.x, dc.x) * baseScale
                val sy = top + minOf(ds.y, dc.y) * baseScale
                val sw = abs(dc.x - ds.x) * baseScale
                val sh = abs(dc.y - ds.y) * baseScale
                drawRect(Color(0xFF38BDF8), Offset(sx, sy), Size(sw, sh), style = Stroke(2f))
            }

            // Crisp Artboard Hairline Frame
            drawRect(Color(0xFF606060), Offset(left, top), Size(cw, ch), style = Stroke(1.25f))

            // 4. Calibrated Pixel Rulers (Top & Left edges with major/minor ticks & pixel numbers)
            if (state2D.showRulers) {
                drawCalibrated2DRulers(
                    left = left,
                    top = top,
                    baseScale = baseScale,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    textMeasurer = textMeasurer,
                    pathCache = pathCache
                )
            }

            // 5. Precision Mode Reticle
            if (ui2D.precisionMode && lastTouchCanvas != null) {
                val lx = left + lastTouchCanvas!!.x * baseScale
                val ly = top + lastTouchCanvas!!.y * baseScale
                drawCircle(Color(0xFF38BDF8), radius = 24f, center = Offset(lx, ly), style = Stroke(1.75f))
                drawLine(Color(0xFF38BDF8), Offset(lx - 10f, ly), Offset(lx + 10f, ly), 1.5f)
                drawLine(Color(0xFF38BDF8), Offset(lx, ly - 10f), Offset(lx, ly + 10f), 1.5f)
            }
        }

        // Sleek 2D Viewport HUD Pill (Bottom-Right: Artboard Dimensions & Quick Zoom)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            color = StudioPanelCharcoal.copy(alpha = 0.82f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, StudioHairlineBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${doc.canvas2D.widthPx}×${doc.canvas2D.heightPx}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    color = StudioTextSecondaryBalanced
                )
                lastTouchCanvas?.let { pt ->
                    Text(
                        text = "${pt.x.roundToInt()},${pt.y.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                        color = StudioTextSecondaryBalanced
                    )
                }
                Box(Modifier.width(1.dp).height(12.dp).background(StudioHairlineBorder))
                Text(
                    text = "−",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = StudioTextPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { viewModel.set2DZoom((ui2D.zoom * 0.8f).coerceAtLeast(0.2f)) }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
                Text(
                    text = "${(ui2D.zoom * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    color = StudioTextPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { viewModel.reset2DView(1.0f) }
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                )
                Text(
                    text = "+",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = StudioTextPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { viewModel.set2DZoom((ui2D.zoom * 1.25f).coerceAtMost(8f)) }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private fun DrawScope.drawCalibrated2DRulers(
    left: Float,
    top: Float,
    baseScale: Float,
    canvasW: Float,
    canvasH: Float,
    textMeasurer: TextMeasurer,
    pathCache: Cached2DPathPool
) {
    val rulerThickness = 22f
    val rulerBg = Color(0xE61F1F1F)
    val rulerBorder = Color(0xFF424242)
    val tickColor = Color(0xFF8E8E8E)

    drawRect(rulerBg, Offset.Zero, Size(size.width, rulerThickness))
    drawRect(rulerBg, Offset.Zero, Size(rulerThickness, size.height))
    drawLine(rulerBorder, Offset(0f, rulerThickness), Offset(size.width, rulerThickness), 1f)
    drawLine(rulerBorder, Offset(rulerThickness, 0f), Offset(rulerThickness, size.height), 1f)

    val pxStep = when {
        baseScale < 0.20f -> 500
        baseScale < 0.45f -> 200
        baseScale < 1.0f -> 100
        baseScale < 2.2f -> 50
        else -> 25
    }
    val subStep = (pxStep / 5).coerceAtLeast(5)

    // Horizontal ruler ticks
    val minCanvasX = floor(((rulerThickness - left) / baseScale) / subStep).toInt() * subStep
    val maxCanvasX = ceil((size.width - left) / baseScale).toInt()
    var cx = minCanvasX
    while (cx <= maxCanvasX) {
        val sx = left + cx * baseScale
        if (sx >= rulerThickness && sx <= size.width) {
            val isMajor = cx % pxStep == 0
            val tickH = if (isMajor) 10f else 4f
            drawLine(tickColor, Offset(sx, rulerThickness - tickH), Offset(sx, rulerThickness), 1f)
            if (isMajor && cx >= 0 && cx <= canvasW.toInt() + pxStep) {
                val measured = pathCache.rulerLabel(cx, textMeasurer)
                drawText(measured, topLeft = Offset(sx + 2f, 2f))
            }
        }
        cx += subStep
    }

    // Vertical ruler ticks
    val minCanvasY = floor(((rulerThickness - top) / baseScale) / subStep).toInt() * subStep
    val maxCanvasY = ceil((size.height - top) / baseScale).toInt()
    var cy = minCanvasY
    while (cy <= maxCanvasY) {
        val sy = top + cy * baseScale
        if (sy >= rulerThickness && sy <= size.height) {
            val isMajor = cy % pxStep == 0
            val tickW = if (isMajor) 10f else 4f
            drawLine(tickColor, Offset(rulerThickness - tickW, sy), Offset(rulerThickness, sy), 1f)
            if (isMajor && cy >= 0 && cy <= canvasH.toInt() + pxStep) {
                val measured = pathCache.rulerLabel(cy, textMeasurer)
                drawText(measured, topLeft = Offset(2f, sy + 2f))
            }
        }
        cy += subStep
    }

    // Corner origin square
    drawRect(Color(0xFF282828), Offset.Zero, Size(rulerThickness, rulerThickness))
    drawLine(rulerBorder, Offset(0f, rulerThickness), Offset(rulerThickness, rulerThickness), 1f)
    drawLine(rulerBorder, Offset(rulerThickness, 0f), Offset(rulerThickness, rulerThickness), 1f)
}

private fun DrawScope.draw2DSelectionHandles(
    frame: Frame2D,
    left: Float,
    top: Float,
    scale: Float,
    selectedId: String?,
    textMeasurer: TextMeasurer,
    pathCache: Cached2DPathPool
) {
    if (selectedId == null) return
    frame.layers.asReversed().forEach { layer ->
        if (!layer.isVisible) return@forEach
        layer.shapes.forEach { sh ->
            if (sh.id == selectedId) {
                val sx = left + sh.x * scale
                val sy = top + sh.y * scale
                val sw = sh.width * scale
                val shPx = sh.height * scale
                drawRect(Color(0xFF38BDF8), Offset(sx - 4f, sy - 4f), Size(sw + 8f, shPx + 8f), style = Stroke(2f))
                listOf(
                    Offset(sx - 4f, sy - 4f),
                    Offset(sx + sw + 4f, sy - 4f),
                    Offset(sx - 4f, sy + shPx + 4f),
                    Offset(sx + sw + 4f, sy + shPx + 4f)
                ).forEach { h ->
                    drawCircle(Color.White, 6f, h)
                    drawCircle(Color(0xFF38BDF8), 6f, h, style = Stroke(2f))
                }
            }
        }
        layer.texts.forEach { tx ->
            if (tx.id == selectedId) {
                val measured = pathCache.elementTextLayout(tx, scale, 1f, textMeasurer)
                val txPos = Offset(left + tx.x * scale, top + tx.y * scale)
                drawRect(
                    Color(0xFF38BDF8),
                    Offset(txPos.x - 4f, txPos.y - 4f),
                    Size(measured.size.width + 8f, measured.size.height + 8f),
                    style = Stroke(2f)
                )
            }
        }
        layer.images.forEach { img ->
            if (img.id == selectedId) {
                val ix = left + img.x * scale
                val iy = top + img.y * scale
                val iw = img.width * scale
                val ih = img.height * scale
                drawRect(Color(0xFF38BDF8), Offset(ix - 4f, iy - 4f), Size(iw + 8f, ih + 8f), style = Stroke(2f))
                listOf(
                    Offset(ix - 4f, iy - 4f),
                    Offset(ix + iw + 4f, iy - 4f),
                    Offset(ix - 4f, iy + ih + 4f),
                    Offset(ix + iw + 4f, iy + ih + 4f)
                ).forEach { h ->
                    drawCircle(Color.White, 6f, h)
                    drawCircle(Color(0xFF38BDF8), 6f, h, style = Stroke(2f))
                }
            }
        }
    }
}

private fun frameContainsEraserStroke(frame: Frame2D?): Boolean {
    if (frame == null) return false
    for (layer in frame.layers) {
        if (!layer.isVisible) continue
        for (st in layer.strokes) {
            if (st.isEraser && st.points.size >= 2) return true
        }
    }
    return false
}

private class Cached2DPathPool {
    private data class CachedEntry(val signature: Int, val path: Path)
    private data class TextCacheKey(
        val id: String,
        val textHash: Int,
        val fontSizeQuarterSp: Int,
        val bold: Boolean,
        val colorArgb: Long,
        val alphaByte: Int
    )
    private val map = LinkedHashMap<String, CachedEntry>(128, 0.75f, true)
    private val rulerLabels = HashMap<Int, TextLayoutResult>(64)
    private val elementTextLayouts = LinkedHashMap<TextCacheKey, TextLayoutResult>(64, 0.75f, true)
    private val rulerLabelStyle = TextStyle(
        color = Color(0xFFA8A8A8),
        fontSize = 8.5.sp,
        fontFamily = FontFamily.Monospace
    )
    val layerPaint = Paint()
    val scratchPath = Path()

    private val checkerTilePx = 32
    private val checkerMatrix = Matrix()
    private val checkerPaint: android.graphics.Paint by lazy {
        val bmp = Bitmap.createBitmap(checkerTilePx * 2, checkerTilePx * 2, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint()
        p.color = 0xFF242424.toInt()
        c.drawRect(0f, 0f, (checkerTilePx * 2).toFloat(), (checkerTilePx * 2).toFloat(), p)
        p.color = 0xFF343434.toInt()
        c.drawRect(0f, 0f, checkerTilePx.toFloat(), checkerTilePx.toFloat(), p)
        c.drawRect(checkerTilePx.toFloat(), checkerTilePx.toFloat(), (checkerTilePx * 2).toFloat(), (checkerTilePx * 2).toFloat(), p)
        val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        android.graphics.Paint().apply {
            this.shader = shader
            isFilterBitmap = false
        }
    }

    fun drawCheckerboard(scope: DrawScope, left: Float, top: Float, cw: Float, ch: Float, tileSize: Float) {
        val shader = checkerPaint.shader
        val s = (tileSize / checkerTilePx.toFloat()).coerceAtLeast(0.1f)
        checkerMatrix.reset()
        checkerMatrix.setScale(s, s)
        checkerMatrix.postTranslate(left, top)
        shader.setLocalMatrix(checkerMatrix)
        scope.drawContext.canvas.nativeCanvas.drawRect(left, top, left + cw, top + ch, checkerPaint)
    }

    fun rulerLabel(value: Int, textMeasurer: TextMeasurer): TextLayoutResult {
        if (rulerLabels.size > 512) rulerLabels.clear()
        return rulerLabels.getOrPut(value) {
            textMeasurer.measure(value.toString(), rulerLabelStyle)
        }
    }

    fun elementTextLayout(
        tx: TextElement2D,
        scale: Float,
        alpha: Float,
        textMeasurer: TextMeasurer
    ): TextLayoutResult {
        val clampedSp = (tx.fontSizeSp * scale).coerceAtLeast(8f)
        val qSp = (clampedSp * 4f).roundToInt()
        val alphaByte = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val key = TextCacheKey(tx.id, tx.text.hashCode(), qSp, tx.bold, tx.colorArgb, alphaByte)
        elementTextLayouts[key]?.let { return it }
        if (elementTextLayouts.size >= 128) {
            elementTextLayouts.keys.firstOrNull()?.let { elementTextLayouts.remove(it) }
        }
        return textMeasurer.measure(
            text = tx.text,
            style = TextStyle(
                color = Color(tx.colorArgb).copy(alpha = alpha),
                fontSize = clampedSp.sp,
                fontWeight = if (tx.bold) FontWeight.Bold else FontWeight.Normal
            )
        ).also { elementTextLayouts[key] = it }
    }

    fun strokePath(stroke: Stroke2D): Path {
        val sig = stroke.points.size * 31 + stroke.points.firstOrNull().hashCode()
        val existing = map[stroke.id]
        if (existing != null && existing.signature == sig) return existing.path
        val p = Path().apply {
            val first = stroke.points.first()
            moveTo(first.x, first.y)
            for (i in 1 until stroke.points.size) {
                val pt = stroke.points[i]
                lineTo(pt.x, pt.y)
            }
        }
        if (map.size > 256) map.remove(map.keys.first())
        map[stroke.id] = CachedEntry(sig, p)
        return p
    }

    fun bezierPath(bp: BezierPath2D): Path {
        val sig = bp.nodes.size * 37 + (if (bp.closed) 1 else 0)
        val key = "bp_${bp.id}"
        val existing = map[key]
        if (existing != null && existing.signature == sig) return existing.path
        val p = Path().apply {
            val first = bp.nodes.first()
            moveTo(first.x, first.y)
            for (i in 1 until bp.nodes.size) {
                val pt = bp.nodes[i]
                lineTo(pt.x, pt.y)
            }
            if (bp.closed && bp.nodes.size >= 3) close()
        }
        if (map.size > 256) map.remove(map.keys.first())
        map[key] = CachedEntry(sig, p)
        return p
    }
}

private fun DrawScope.draw2DFrame(
    frame: Frame2D,
    left: Float,
    top: Float,
    scale: Float,
    globalAlpha: Float,
    selectedId: String?,
    textMeasurer: TextMeasurer,
    pathCache: Cached2DPathPool,
    imageCache: LruCache<String, ImageBitmap>
) {
    frame.layers.asReversed().forEach { layer ->
        if (!layer.isVisible) return@forEach
        val a = (layer.opacity * globalAlpha).coerceIn(0f, 1f)

        layer.images.forEach { img ->
            val bmp = imageCache.get(img.filePath)
            val ix = left + img.x * scale
            val iy = top + img.y * scale
            val iw = (img.width * scale).roundToInt().coerceAtLeast(1)
            val ih = (img.height * scale).roundToInt().coerceAtLeast(1)
            val imgAlpha = (img.opacity * a).coerceIn(0f, 1f)
            if (bmp != null) {
                withTransform({
                    if (img.rotationDeg != 0f) {
                        rotate(img.rotationDeg, pivot = Offset(ix + iw * 0.5f, iy + ih * 0.5f))
                    }
                }) {
                    drawImage(
                        image = bmp,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = IntOffset(ix.roundToInt(), iy.roundToInt()),
                        dstSize = IntSize(iw, ih),
                        alpha = imgAlpha
                    )
                }
            }
        }

        layer.shapes.forEach { sh ->
            val sx = left + sh.x * scale
            val sy = top + sh.y * scale
            val sw = sh.width * scale
            val shPx = sh.height * scale
            val fillCol = Color(sh.fillArgb).copy(alpha = (Color(sh.fillArgb).alpha * a).coerceIn(0f, 1f))
            val strokeCol = Color(sh.strokeArgb).copy(alpha = (Color(sh.strokeArgb).alpha * a).coerceIn(0f, 1f))

            when (sh.kind) {
                ShapeKind2D.RECTANGLE -> {
                    if (sh.useGradient) {
                        val endCol = Color(sh.gradientEndArgb).copy(alpha = a)
                        drawRoundRect(
                            brush = Brush.linearGradient(listOf(fillCol, endCol), Offset(sx, sy), Offset(sx + sw, sy + shPx)),
                            topLeft = Offset(sx, sy),
                            size = Size(sw, shPx),
                            cornerRadius = CornerRadius(sh.cornerRadius * scale)
                        )
                    } else if (sh.fillArgb != 0L) {
                        drawRoundRect(fillCol, Offset(sx, sy), Size(sw, shPx), CornerRadius(sh.cornerRadius * scale))
                    }
                    if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) {
                        drawRoundRect(strokeCol, Offset(sx, sy), Size(sw, shPx), CornerRadius(sh.cornerRadius * scale), Stroke(sh.strokeWidth * scale))
                    }
                }
                ShapeKind2D.ELLIPSE -> {
                    if (sh.fillArgb != 0L) drawOval(fillCol, Offset(sx, sy), Size(sw, shPx))
                    if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) drawOval(strokeCol, Offset(sx, sy), Size(sw, shPx), style = Stroke(sh.strokeWidth * scale))
                }
                ShapeKind2D.TRIANGLE -> {
                    val path = pathCache.scratchPath.apply {
                        rewind()
                        moveTo(sx + sw / 2f, sy)
                        lineTo(sx + sw, sy + shPx)
                        lineTo(sx, sy + shPx)
                        close()
                    }
                    if (sh.fillArgb != 0L) drawPath(path, fillCol)
                    if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) drawPath(path, strokeCol, style = Stroke(sh.strokeWidth * scale))
                }
                ShapeKind2D.POLYGON -> {
                    val path = pathCache.scratchPath.apply {
                        rewind()
                        val cx = sx + sw / 2f; val cy = sy + shPx / 2f
                        val rx = sw / 2f; val ry = shPx / 2f
                        val sides = sh.sides.coerceIn(3, 12)
                        for (i in 0 until sides) {
                            val ang = (2.0 * Math.PI * i / sides - Math.PI / 2.0).toFloat()
                            val px = cx + rx * cos(ang)
                            val py = cy + ry * sin(ang)
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    if (sh.fillArgb != 0L) drawPath(path, fillCol)
                    if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) drawPath(path, strokeCol, style = Stroke(sh.strokeWidth * scale))
                }
                ShapeKind2D.LINE -> {
                    drawLine(fillCol, Offset(sx, sy), Offset(sx + sw, sy + shPx), (sh.strokeWidth.coerceAtLeast(3f)) * scale)
                }
                ShapeKind2D.ARROW -> {
                    val midY = sy + shPx / 2f
                    drawLine(fillCol, Offset(sx, midY), Offset(sx + sw * 0.85f, midY), (sh.strokeWidth.coerceAtLeast(4f)) * scale)
                    val head = pathCache.scratchPath.apply {
                        rewind()
                        moveTo(sx + sw, midY)
                        lineTo(sx + sw * 0.72f, sy)
                        lineTo(sx + sw * 0.72f, sy + shPx)
                        close()
                    }
                    drawPath(head, fillCol)
                }
            }
        }

        if (layer.strokes.isNotEmpty() || layer.paths.isNotEmpty()) {
            withTransform({
                translate(left, top)
                scale(scale, scale, Offset.Zero)
            }) {
                layer.strokes.forEach { st ->
                    if (st.points.size >= 2) {
                        val col = if (st.isEraser) Color.Black else Color(st.colorArgb).copy(alpha = (st.opacity * a).coerceIn(0f, 1f))
                        drawPath(
                            path = pathCache.strokePath(st),
                            color = col,
                            style = Stroke(width = st.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            blendMode = if (st.isEraser) BlendMode.Clear else BlendMode.SrcOver
                        )
                    }
                }
                layer.paths.forEach { bp ->
                    if (bp.nodes.isNotEmpty()) {
                        drawPath(
                            path = pathCache.bezierPath(bp),
                            color = Color(bp.strokeArgb).copy(alpha = a),
                            style = Stroke(bp.strokeWidth)
                        )
                    }
                }
            }
            layer.paths.forEach { bp ->
                bp.nodes.forEach { n ->
                    val pt = Offset(left + n.x * scale, top + n.y * scale)
                    drawCircle(Color.White, 5f, pt)
                    drawCircle(Color(0xFF38BDF8), 5f, pt, style = Stroke(1.5f))
                }
            }
        }

        layer.texts.forEach { tx ->
            val measured = pathCache.elementTextLayout(tx, scale, a, textMeasurer)
            val txPos = Offset(left + tx.x * scale, top + tx.y * scale)
            drawText(measured, topLeft = txPos)
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(valueLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValueChange, valueRange = range)
    }
}

private fun decodeStudioImage2D(file: File, maxDimPx: Int): ImageBitmap? {
    if (!file.exists()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= maxDimPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp: android.graphics.Bitmap? = null
        try {
            bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            bmp.asImageBitmap()
        } catch (t: Throwable) {
            bmp?.let { if (!it.isRecycled) it.recycle() }
            null
        }
    }.getOrNull()
}
