package com.heaven.studio.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.Math3D
import com.heaven.studio.android.engine3d.Vec3
import com.heaven.studio.android.engine3d.Vec3d
import com.heaven.studio.android.engine3d.Viewport3DRenderState
import com.heaven.studio.android.engine3d.Viewport3DView
import com.heaven.studio.android.engine3d.computeDynamicGridStep
import com.heaven.studio.android.ui.components.BadgeTone
import com.heaven.studio.android.ui.components.CapabilityBadge
import com.heaven.studio.android.ui.components.ConfirmationDialog
import com.heaven.studio.android.ui.components.NameInputDialog
import com.heaven.studio.android.ui.components.ProjectDetailsDialog
import com.heaven.studio.android.ui.components.StudioIconButton
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.components.UnsavedChangesDialog
import com.heaven.studio.android.ui.components.UvEditorPane
import com.heaven.studio.android.ui.theme.AxisXColor
import com.heaven.studio.android.ui.theme.AxisYColor
import com.heaven.studio.android.ui.theme.AxisZColor
import com.heaven.studio.android.ui.theme.LocalStudioMetrics
import com.heaven.studio.android.ui.theme.StudioBorderBalancedDark
import com.heaven.studio.android.ui.theme.StudioButtonHoverBorder
import com.heaven.studio.android.ui.theme.StudioButtonHoverFill
import com.heaven.studio.android.ui.theme.StudioButtonIdleBorder
import com.heaven.studio.android.ui.theme.StudioButtonIdleFill
import com.heaven.studio.android.ui.theme.StudioButtonIdleLabel
import com.heaven.studio.android.ui.theme.StudioDanger
import com.heaven.studio.android.ui.theme.StudioHairlineBorder
import com.heaven.studio.android.ui.theme.StudioInfo
import com.heaven.studio.android.ui.theme.StudioPanelCharcoal
import com.heaven.studio.android.ui.theme.StudioPureWhite
import com.heaven.studio.android.ui.theme.StudioSelectedOnWhite
import com.heaven.studio.android.ui.theme.StudioSuccess
import com.heaven.studio.android.ui.theme.StudioSurfaceElevatedDark
import com.heaven.studio.android.ui.theme.StudioTextPrimary
import com.heaven.studio.android.ui.theme.StudioTextSecondaryBalanced
import com.heaven.studio.android.ui.theme.StudioWarning
import com.heaven.studio.android.ui.theme.StudioWorkspaceBackdrop
import com.heaven.studio.android.ui.viewmodel.*
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun Workspace3DScreen(
    shellState: WorkspaceShellState,
    ui3D: Workspace3DUiState,
    settings: AppSettings,
    renderTick: Long,
    viewModel: WorkspaceViewModel,
    onUpdateSetting: ((AppSettings) -> AppSettings) -> Unit = {},
    onRequestHome: () -> Unit,
    onOpenToolSearch: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onLeaveConfirmed: () -> Unit
) {
    val doc = shellState.project ?: return
    val scene = doc.state3D
    val selectedObjects = remember(scene.objects, ui3D.selectedObjectIds) {
        scene.objects.filter { it.id in ui3D.selectedObjectIds }
    }
    val primarySelected = selectedObjects.firstOrNull()

    val manualRebaseNonce by viewModel.manualRebaseNonce.collectAsStateWithLifecycle()
    val adaptiveConfig = remember(
        viewModel.deviceCapabilities,
        settings.viewportQuality,
        scene.largeWorld.customRenderDistanceMeters
    ) {
        viewModel.adaptiveConfigFor(settings, scene, isInteracting = false)
    }

    var showProjectMenu by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var showProjectInfoDialog by remember { mutableStateOf(false) }
    var showDeleteObjectConfirm by remember { mutableStateOf(false) }
    var nameDialogError by remember { mutableStateOf<String?>(null) }

    val handleLeaveRequest = {
        if (shellState.saveState == SaveState.MODIFIED || shellState.saveState == SaveState.SAVE_FAILED) {
            showUnsavedDialog = true
        } else {
            onLeaveConfirmed()
        }
    }

    BackHandler {
        when {
            ui3D.nodeEditorOpen -> viewModel.closeShaderNodeEditor()
            ui3D.texture2DEditorOpen -> viewModel.setTexture2DEditorOpen(false)
            ui3D.activeSidePanel == SidePanel3D.LEFT && ui3D.leftNavStack.size > 1 -> viewModel.navigateLeftBack3D()
            ui3D.activeSidePanel == SidePanel3D.RIGHT && ui3D.rightNavStack.size > 1 -> viewModel.navigateRightBack3D()
            ui3D.activeSidePanel != SidePanel3D.NONE -> viewModel.close3DPanels()
            else -> handleLeaveRequest()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioWorkspaceBackdrop)
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).union(WindowInsets.ime))
            .clipToBounds()
    ) {
    val isCompactWorkspaceHeight = maxHeight < 480.dp
    val panelWidth = (maxWidth * 0.27f).coerceIn(196.dp, 240.dp)
    val showLeft = ui3D.activeSidePanel == SidePanel3D.LEFT
    val showRight = ui3D.activeSidePanel == SidePanel3D.RIGHT

    Column(modifier = Modifier.fillMaxSize()) {
        // Clean, Non-Overlapping Centered Top Toolbar
        MinimalTopBar3D(
            canUndo = shellState.canUndo,
            canRedo = shellState.canRedo,
            ui3D = ui3D,
            displayMode = scene.displayMode,
            liveCameraFlow = viewModel.liveCamera3D,
            primarySelected = primarySelected,
            showProjectMenu = showProjectMenu,
            onToggleProjectMenu = { showProjectMenu = it },
            onHomeBack = handleLeaveRequest,
            onSaveNow = { viewModel.saveNow() },
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            onToggleLeftPanel = { viewModel.toggle3DLeftPanel() },
            onToggleOrganizePanel = { viewModel.toggleOrganizePanel3D() },
            onToggleRightPanel = { viewModel.toggle3DRightPanel() },
            onCycleDisplayMode = {
                val entries = ViewportDisplayMode.entries
                val next = entries[(entries.indexOf(scene.displayMode) + 1) % entries.size]
                viewModel.update3DScene("Display: ${next.label}") { it.copy(displayMode = next) }
            },
            onToggleProjection = {
                val curCam = viewModel.liveCamera3D.value
                val next = if (curCam.projection == ProjectionMode.PERSPECTIVE) {
                    ProjectionMode.ORTHOGRAPHIC
                } else {
                    ProjectionMode.PERSPECTIVE
                }
                viewModel.update3DScene("Projection: ${next.label}") { it.copy(camera = curCam.copy(projection = next)) }
            },
            onToggleMoveMode = { viewModel.toggleObjectMoveMode() },
            onToggleAnimateMode = {
                viewModel.set3DMode(if (ui3D.mode == Mode3D.ANIMATE) Mode3D.OBJECT else Mode3D.ANIMATE)
            },
            onOpenRename = { nameDialogError = null; showRenameDialog = true },
            onOpenSaveAs = { nameDialogError = null; showSaveAsDialog = true },
            onOpenDetails = { showProjectInfoDialog = true },
            onOpenExport = onOpenExport,
            onOpenToolSearch = onOpenToolSearch,
            onOpenSettings = onOpenSettings,
            onOpenHelp = onOpenHelp
        )

        // Main Workspace Area below Top Bar: Fixed Viewport + Bottom Dock
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(StudioWorkspaceBackdrop)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Centered 3D Preview Viewport (Auto Fit 16:9 / Compact 16:9 / Expanded)
                val viewportPaddingH = if (settings.viewportLayoutMode == ViewportLayoutMode.EXPANDED) 4.dp else 10.dp
                val viewportPaddingV = if (settings.viewportLayoutMode == ViewportLayoutMode.EXPANDED) 4.dp else 6.dp
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = viewportPaddingH, vertical = viewportPaddingV),
                    contentAlignment = Alignment.Center
                ) {
                    val (vpWidth, vpHeight) = when (settings.viewportLayoutMode) {
                        ViewportLayoutMode.EXPANDED -> maxWidth to maxHeight
                        ViewportLayoutMode.COMPACT -> {
                            val targetAspect = 16f / 9f
                            val widthFromHeight = maxHeight * targetAspect
                            val (fitW, fitH) = if (widthFromHeight <= maxWidth) {
                                widthFromHeight to maxHeight
                            } else {
                                maxWidth to (maxWidth / targetAspect)
                            }
                            (fitW * 0.84f) to (fitH * 0.84f)
                        }
                        ViewportLayoutMode.AUTO_FIT -> {
                            val targetAspect = 16f / 9f
                            val widthFromHeight = maxHeight * targetAspect
                            if (widthFromHeight <= maxWidth) {
                                widthFromHeight to maxHeight
                            } else {
                                maxWidth to (maxWidth / targetAspect)
                            }
                        }
                    }

                    val inUvMode = ui3D.mode == Mode3D.UV_EDIT
                    val uvLayout = if (inUvMode) ui3D.uvEditorLayoutMode else UvEditorLayoutMode.VIEWPORT_ONLY
                    val show2DPaintPane = (ui3D.mode == Mode3D.TEXTURE_PAINT && ui3D.paintSettings.texturePaintLayoutSplit) || ui3D.texture2DEditorOpen
                    val show3DViewport = uvLayout != UvEditorLayoutMode.UV_ONLY
                    val show2DUvEditor = !show2DPaintPane && inUvMode && uvLayout != UvEditorLayoutMode.VIEWPORT_ONLY
                    val activeUvMesh = remember(primarySelected, scene.objects, ui3D.selectedObjectIds) {
                        selectedObjects.firstOrNull { it.kind == ObjectKind3D.MESH }
                            ?: primarySelected?.takeIf { it.kind == ObjectKind3D.MESH }
                    }
                    val activeUvMap = activeUvMesh?.uvData?.activeMap

                    Box(
                        modifier = Modifier
                            .size(width = vpWidth.coerceAtLeast(1.dp), height = vpHeight.coerceAtLeast(1.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(scene.environment.backgroundArgb))
                            .border(1.dp, StudioBorderBalancedDark, RoundedCornerShape(8.dp))
                            .testTag("viewport_3d_frame")
                    ) {
                        val effectiveResScale = if (settings.adaptiveResolution) {
                            settings.viewportQuality.resolutionScale
                        } else {
                            1.0f
                        }
                        val effectiveMaxSegs = settings.viewportQuality.maxSegments

                        val targetArmObj = remember(scene.objects, ui3D.selectedObjectIds) {
                            viewModel.resolveTargetArmatureFromList(scene.objects)
                        }

                        Row(modifier = Modifier.fillMaxSize()) {
                            if (show3DViewport) {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    Viewport3DView(
                                        renderState = Viewport3DRenderState(
                                            scene = scene,
                                            selectedObjectIds = ui3D.selectedObjectIds,
                                            activeMode = ui3D.mode,
                                            editSelectionMode = ui3D.editSelectionMode,
                                            selectedEditIndex = ui3D.selectedEditIndex,
                                            maxSegmentsCap = effectiveMaxSegs,
                                            resolutionScale = effectiveResScale,
                                            fpsCap = settings.fpsCap,
                                            isInteracting = false,
                                            adaptiveConfig = adaptiveConfig,
                                            manualOriginRebaseNonce = manualRebaseNonce,
                                            renderTick = renderTick,
                                            objectMoveMode = ui3D.objectMoveMode,
                                            transformTool = ui3D.transformTool,
                                            boxSelectMode = ui3D.boxSelectMode,
                                            selectedVertices = ui3D.selectedVertices,
                                            selectedEdges = ui3D.selectedEdges,
                                            selectedFaces = ui3D.selectedFaces,
                                            activeSculptBrush = ui3D.activeSculptBrush,
                                            sculptBrushRadius = ui3D.sculptBrushSize,
                                            isolatedObjectIds = ui3D.isolatedObjectIds,
                                            selectedCurvePointIndex = ui3D.selectedCurvePointIdx,
                                            showSkeletons = ui3D.showBoneOverlay,
                                            showWeightHeatmap = ui3D.weightHeatmapEnabled,
                                            activeWeightBoneId = targetArmObj?.armatureData?.activeBoneId,
                                            weightPaintMode = ui3D.weightPaintMode,
                                            weightBrushRadius = ui3D.weightPaintRadius,
                                            rigPoseRevision = ui3D.rigPoseRevision,
                                            showUvSeams = ui3D.showSeamsIn3D,
                                            uvRevision = ui3D.uvRevision,
                                            materialPreviewChannel = scene.materialPreviewChannel,
                                            materialRevision = ui3D.materialRevision,
                                            texturePaintBrushRadiusPx = ui3D.paintSettings.sizePx
                                        ),
                                        liveCameraFlow = viewModel.liveCamera3D,
                                        onOrbitDelta = { dx, dy -> viewModel.orbitCamera3D(dx, dy, settings.touchSensitivity, settings.invertOrbitY) },
                                        onPanDelta = { dx, dy -> viewModel.panCamera3D(dx, dy) },
                                        onZoomFactor = { z -> viewModel.zoomCamera3D(z) },
                                        onTapViewport = { x, y, w, h -> viewModel.selectObjectAtTap3D(x, y, w, h) },
                                        onDoubleTapViewport = { viewModel.focusSelected3D() },
                                        onInteractionStateChanged = { active ->
                                            if (!active) viewModel.commitLiveCameraToProject()
                                        },
                                        onTelemetryUpdate = { viewModel.updateWorldTelemetry(it) },
                                        onViewportDragAction = { dx, dy, px, py, vw, vh, phase ->
                                            viewModel.onViewportDragAction3D(dx, dy, px, py, vw, vh, phase)
                                        },
                                        onBoxSelectComplete = { minX, minY, maxX, maxY, vw, vh ->
                                            viewModel.onBoxSelectComplete3D(minX, minY, maxX, maxY, vw, vh)
                                        },
                                        modifier = Modifier.fillMaxSize().testTag("viewport_3d_surface")
                                    )

                                    Viewport3DOverlayHUD(
                                        scene = scene,
                                        ui3D = ui3D,
                                        liveCameraFlow = viewModel.liveCamera3D,
                                        onFrameAll = { viewModel.frameAll3D() },
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    // Minimal Empty Scene Guidance
                                    if (scene.objects.isEmpty()) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.Center).testTag("empty_3d_scene_hint"),
                                            color = StudioPanelCharcoal.copy(alpha = 0.94f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, StudioHairlineBorder)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text("Empty Scene", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { viewModel.addPrimitive3D(PrimitiveType.CUBE) },
                                                        colors = ButtonDefaults.buttonColors(containerColor = StudioPureWhite, contentColor = StudioSelectedOnWhite),
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.defaultMinSize(minHeight = 38.dp).testTag("empty_add_cube")
                                                    ) {
                                                        Text("+ Cube")
                                                    }
                                                    OutlinedButton(
                                                        onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PRIMITIVE_SHAPES) },
                                                        shape = RoundedCornerShape(8.dp),
                                                        colors = ButtonDefaults.outlinedButtonColors(
                                                            containerColor = StudioButtonIdleFill,
                                                            contentColor = StudioButtonIdleLabel
                                                        ),
                                                        border = BorderStroke(1.dp, StudioButtonIdleBorder),
                                                        modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                                                    ) {
                                                        Text("Primitives")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (show3DViewport && (show2DUvEditor || show2DPaintPane)) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(StudioBorderBalancedDark)
                                )
                            }

                            if (show2DPaintPane) {
                                Texture2DPaintPane(
                                    ui3D = ui3D,
                                    scene = scene,
                                    viewModel = viewModel,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            } else if (show2DUvEditor) {
                                UvEditorPane(
                                    activeObject = activeUvMesh,
                                    uvMap = activeUvMap,
                                    seamCount = activeUvMesh?.uvData?.seamEdges?.size ?: 0,
                                    selection = ui3D.uvSelection,
                                    transformTool = ui3D.uvTransformTool,
                                    overlayMode = ui3D.uvOverlayMode,
                                    layoutMode = ui3D.uvEditorLayoutMode,
                                    snapToGrid = ui3D.uvSnapToGrid,
                                    gridSubdivisions = ui3D.uvGridSubdivisions,
                                    snapToPixels = ui3D.uvSnapToPixels,
                                    previewSnapshot = ui3D.pendingUvPreview,
                                    uvRevision = ui3D.uvRevision,
                                    onLayoutModeChange = { viewModel.setUvEditorLayoutMode(it) },
                                    onSelectionModeChange = { viewModel.setUvSelectionMode(it) },
                                    onTransformToolChange = { viewModel.setUvTransformTool(it) },
                                    onCycleOverlay = { viewModel.cycleUvOverlayMode() },
                                    onToggleGridSnap = { viewModel.setUvSnapToGrid(!ui3D.uvSnapToGrid) },
                                    onTogglePixelSnap = { viewModel.setUvSnapToPixels(!ui3D.uvSnapToPixels) },
                                    onTapSelect = { u, v, r, add -> viewModel.tapSelectUv(u, v, r, add) },
                                    onBoxSelect = { u0, v0, u1, v1, add -> viewModel.boxSelectUv(u0, v0, u1, v1, add) },
                                    onLassoSelect = { poly, add -> viewModel.lassoSelectUv(poly, add) },
                                    onDragTransform = { du, dv, tool -> viewModel.dragTransformUv(du, dv, tool) },
                                    onDragTransformEnd = { viewModel.finishInteractiveEdit3D() },
                                    onConfirmPreview = { viewModel.confirmUvPreview() },
                                    onDiscardPreview = { viewModel.discardUvPreview() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }

                        // Compact UV Split toggle pill when in UV_EDIT & VIEWPORT_ONLY so user can return to 2D UV pane
                        if (inUvMode && !show2DUvEditor) {
                            Surface(
                                color = StudioPanelCharcoal.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, StudioBorderBalancedDark),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.setUvEditorLayoutMode(UvEditorLayoutMode.SPLIT) }
                                    .testTag("uv_reopen_split_button")
                            ) {
                                Text(
                                    text = "Show UV Editor",
                                    color = StudioPureWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Compact Docked Bottom Controls (Animation Dock + Operation Strip + Icon-First Toolbar)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioWorkspaceBackdrop)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Workspace3DPhase6AnimationDock(
                        ui3D = ui3D,
                        scene = scene,
                        primarySelected = primarySelected,
                        viewModel = viewModel,
                        compactHeight = isCompactWorkspaceHeight
                    )

                    ActiveOperationControlStrip3D(
                        ui3D = ui3D,
                        scene = scene,
                        primarySelected = primarySelected,
                        viewModel = viewModel
                    )

                    BottomContextualToolbar3D(
                        ui3D = ui3D,
                        scene = scene,
                        primarySelected = primarySelected,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    // Full-Height Left Slide-In Drawer + Edge Close Arrow Handle (extends over top bar opening button)
    val slideDurationMs = 240
    androidx.compose.animation.AnimatedVisibility(
        visible = showLeft,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .fillMaxHeight(),
        enter = if (settings.reducedMotion) {
            fadeIn(snap())
        } else {
            slideInHorizontally(
                animationSpec = tween(durationMillis = slideDurationMs, easing = FastOutSlowInEasing),
                initialOffsetX = { -it }
            ) + fadeIn(tween(durationMillis = 160, easing = FastOutSlowInEasing))
        },
        exit = if (settings.reducedMotion) {
            fadeOut(snap())
        } else {
            slideOutHorizontally(
                animationSpec = tween(durationMillis = slideDurationMs, easing = FastOutSlowInEasing),
                targetOffsetX = { -it }
            ) + fadeOut(tween(durationMillis = 160, easing = FastOutSlowInEasing))
        },
        label = "leftDrawerSlide"
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LeftPanelContainer3D(
                width = panelWidth,
                ui3D = ui3D,
                scene = scene,
                selectedObjects = selectedObjects,
                primarySelected = primarySelected,
                reducedMotion = settings.reducedMotion,
                viewModel = viewModel,
                onRequestDeleteConfirm = { showDeleteObjectConfirm = true }
            )
            PanelEdgeCloseHandle3D(
                isLeftPanel = true,
                testTag = "left_panel_edge_close",
                onClose = { viewModel.close3DPanels() }
            )
        }
    }

    // Full-Height Right Slide-In Drawer + Edge Close Arrow Handle (extends over top bar opening button)
    androidx.compose.animation.AnimatedVisibility(
        visible = showRight,
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight(),
        enter = if (settings.reducedMotion) {
            fadeIn(snap())
        } else {
            slideInHorizontally(
                animationSpec = tween(durationMillis = slideDurationMs, easing = FastOutSlowInEasing),
                initialOffsetX = { it }
            ) + fadeIn(tween(durationMillis = 160, easing = FastOutSlowInEasing))
        },
        exit = if (settings.reducedMotion) {
            fadeOut(snap())
        } else {
            slideOutHorizontally(
                animationSpec = tween(durationMillis = slideDurationMs, easing = FastOutSlowInEasing),
                targetOffsetX = { it }
            ) + fadeOut(tween(durationMillis = 160, easing = FastOutSlowInEasing))
        },
        label = "rightDrawerSlide"
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PanelEdgeCloseHandle3D(
                isLeftPanel = false,
                testTag = "right_panel_edge_close",
                onClose = { viewModel.close3DPanels() }
            )
            RightPanelContainer3D(
                width = panelWidth,
                ui3D = ui3D,
                scene = scene,
                settings = settings,
                primarySelected = primarySelected,
                adaptiveConfig = adaptiveConfig,
                reducedMotion = settings.reducedMotion,
                viewModel = viewModel,
                onUpdateSetting = onUpdateSetting,
                onRequestDeleteConfirm = { showDeleteObjectConfirm = true }
            )
        }
    }

    if (ui3D.nodeEditorOpen) {
        ShaderNodeEditorOverlay(ui3D = ui3D, scene = scene, viewModel = viewModel)
    }
    }

    if (showUnsavedDialog) {
        UnsavedChangesDialog(
            projectName = doc.metadata.name,
            onSaveAndLeave = {
                showUnsavedDialog = false
                viewModel.saveNow()
                onLeaveConfirmed()
            },
            onLeaveWithoutSaving = {
                showUnsavedDialog = false
                onLeaveConfirmed()
            },
            onCancel = { showUnsavedDialog = false }
        )
    }

    if (showRenameDialog) {
        NameInputDialog(
            title = "Rename Project",
            initialValue = doc.metadata.name,
            confirmLabel = "Rename",
            errorText = nameDialogError,
            onConfirm = { next ->
                viewModel.renameCurrentProject(next) { err ->
                    if (err != null) nameDialogError = err else showRenameDialog = false
                }
            },
            onDismiss = { showRenameDialog = false }
        )
    }

    if (showSaveAsDialog) {
        NameInputDialog(
            title = "Save As / Local Copy",
            initialValue = "${doc.metadata.name} Copy",
            confirmLabel = "Save Copy",
            errorText = nameDialogError,
            onConfirm = { next ->
                viewModel.saveAsCopy(next) { err ->
                    if (err != null) nameDialogError = err else showSaveAsDialog = false
                }
            },
            onDismiss = { showSaveAsDialog = false }
        )
    }

    if (showProjectInfoDialog) {
        ProjectDetailsDialog(project = doc, onDismiss = { showProjectInfoDialog = false })
    }

    if (showDeleteObjectConfirm) {
        ConfirmationDialog(
            title = "Delete Selected Object(s)?",
            message = "Remove ${selectedObjects.size} selected object(s) and their keyframes from the scene?",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteSelected3D()
                showDeleteObjectConfirm = false
            },
            onDismiss = { showDeleteObjectConfirm = false }
        )
    }
}

@Composable
private fun MinimalTopBar3D(
    canUndo: Boolean,
    canRedo: Boolean,
    ui3D: Workspace3DUiState,
    displayMode: ViewportDisplayMode,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>,
    primarySelected: SceneObject3D?,
    showProjectMenu: Boolean,
    onToggleProjectMenu: (Boolean) -> Unit,
    onHomeBack: () -> Unit,
    onSaveNow: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleLeftPanel: () -> Unit,
    onToggleOrganizePanel: () -> Unit,
    onToggleRightPanel: () -> Unit,
    onCycleDisplayMode: () -> Unit,
    onToggleProjection: () -> Unit,
    onToggleMoveMode: () -> Unit,
    onToggleAnimateMode: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenSaveAs: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenToolSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit
) {
    val organizeOpen = ui3D.activeSidePanel == SidePanel3D.LEFT &&
        ui3D.currentLeftPage == LeftPanelPage3D.OBJECT_ORGANIZATION
    val leftPanelOpen = ui3D.activeSidePanel == SidePanel3D.LEFT
    val rightPanelOpen = ui3D.activeSidePanel == SidePanel3D.RIGHT

    Surface(color = StudioPanelCharcoal) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Left cluster: Back, Menu, Organize, and the 4 viewport mode icon controls
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    label = "Home",
                    testTag = "workspace_home_button",
                    shape = CircleShape,
                    compact = true,
                    onClick = onHomeBack
                )
                Box(
                    modifier = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!leftPanelOpen) {
                        StudioIconButton(
                            icon = Icons.Rounded.Menu,
                            label = "Tools Panel",
                            testTag = "left_panel_toggle",
                            selected = false,
                            shape = CircleShape,
                            compact = true,
                            onClick = onToggleLeftPanel
                        )
                    }
                }
                StudioIconButton(
                    icon = Icons.Outlined.FolderOpen,
                    label = "Organize",
                    testTag = "top_organize_button",
                    selected = organizeOpen,
                    shape = CircleShape,
                    compact = true,
                    onClick = onToggleOrganizePanel
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(StudioHairlineBorder)
                )
                val displayIcon = when (displayMode) {
                    ViewportDisplayMode.WIREFRAME -> Icons.Outlined.GridOn
                    ViewportDisplayMode.SOLID -> Icons.Outlined.ViewInAr
                    ViewportDisplayMode.MATERIAL_PREVIEW -> Icons.Outlined.Palette
                    ViewportDisplayMode.RENDERED_PREVIEW -> Icons.Outlined.WbSunny
                    ViewportDisplayMode.X_RAY -> Icons.Outlined.FilterNone
                }
                StudioIconButton(
                    icon = displayIcon,
                    label = "Shading: ${displayMode.label}",
                    testTag = "viewport_display_mode_toggle",
                    selected = displayMode != ViewportDisplayMode.SOLID,
                    shape = CircleShape,
                    compact = true,
                    onClick = onCycleDisplayMode
                )
                TopBarProjectionToggle(
                    liveCameraFlow = liveCameraFlow,
                    onToggleProjection = onToggleProjection
                )
                StudioIconButton(
                    icon = if (ui3D.objectMoveMode) Icons.Outlined.OpenWith else Icons.Outlined.Autorenew,
                    label = if (ui3D.objectMoveMode) "Move Object" else "Orbit Camera",
                    testTag = "object_move_mode_toggle",
                    selected = ui3D.objectMoveMode,
                    shape = CircleShape,
                    compact = true,
                    onClick = onToggleMoveMode
                )
                StudioIconButton(
                    icon = Icons.Outlined.Animation,
                    label = "Animate Mode",
                    testTag = "viewport_animate_mode_toggle",
                    selected = ui3D.mode == Mode3D.ANIMATE,
                    shape = CircleShape,
                    compact = true,
                    onClick = onToggleAnimateMode
                )
            }

            // Center: Geometrically Centered Mode & Selection Pill
            Surface(
                color = StudioButtonIdleFill,
                shape = CircleShape,
                border = BorderStroke(1.dp, StudioButtonIdleBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${ui3D.mode.label} Mode",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = StudioTextPrimary,
                        maxLines = 1,
                        modifier = Modifier.testTag("workspace_mode_label")
                    )
                    Text("·", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Text(
                        text = primarySelected?.name ?: "No Selection",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondaryBalanced,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 100.dp).testTag("workspace_selection_label")
                    )
                }
            }

            // Right cluster: Circular Undo/Redo, Customize (Tune), and subtle Three-Dot Menu
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
            ) {
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    label = "Undo",
                    testTag = "workspace_undo_button",
                    enabled = canUndo,
                    shape = CircleShape,
                    compact = true,
                    onClick = onUndo
                )
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.Redo,
                    label = "Redo",
                    testTag = "workspace_redo_button",
                    enabled = canRedo,
                    shape = CircleShape,
                    compact = true,
                    onClick = onRedo
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(StudioBorderBalancedDark)
                )
                Box(
                    modifier = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!rightPanelOpen) {
                        StudioIconButton(
                            icon = Icons.Outlined.Tune,
                            label = "Properties Panel",
                            testTag = "right_panel_toggle",
                            selected = false,
                            shape = CircleShape,
                            compact = true,
                            onClick = onToggleRightPanel
                        )
                    }
                }
                Box {
                    StudioIconButton(
                        icon = Icons.Outlined.MoreVert,
                        label = "Project Menu",
                        testTag = "workspace_project_menu_button",
                        tint = if (showProjectMenu) StudioTextPrimary else StudioTextSecondaryBalanced,
                        outlined = false,
                        shape = CircleShape,
                        compact = true,
                        onClick = { onToggleProjectMenu(true) }
                    )
                    DropdownMenu(
                        expanded = showProjectMenu,
                        onDismissRequest = { onToggleProjectMenu(false) },
                        containerColor = StudioPanelCharcoal
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save Locally", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Save, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onSaveNow() }
                        )
                        DropdownMenuItem(
                            text = { Text("Save As / Copy…", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.SaveAs, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenSaveAs() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename Project…", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Project Details", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenDetails() }
                        )
                        DropdownMenuItem(
                            text = { Text("Tool Search", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenToolSearch() }
                        )
                        DropdownMenuItem(
                            text = { Text("Export…", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.IosShare, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenExport() }
                        )
                        DropdownMenuItem(
                            text = { Text("Settings", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenSettings() }
                        )
                        DropdownMenuItem(
                            text = { Text("Help & Shortcuts", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onOpenHelp() }
                        )
                        HorizontalDivider(color = StudioBorderBalancedDark)
                        DropdownMenuItem(
                            text = { Text("Close Project", color = StudioTextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Close, null, tint = StudioTextSecondaryBalanced) },
                            onClick = { onToggleProjectMenu(false); onHomeBack() }
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(color = StudioBorderBalancedDark)
}

@Composable
private fun TopBarProjectionToggle(
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>,
    onToggleProjection: () -> Unit
) {
    val cam by liveCameraFlow.collectAsStateWithLifecycle()
    val isOrtho = cam.projection == ProjectionMode.ORTHOGRAPHIC
    StudioIconButton(
        icon = if (isOrtho) Icons.Outlined.CropSquare else Icons.Outlined.Videocam,
        label = if (isOrtho) "Projection: Orthographic" else "Projection: Perspective",
        testTag = "viewport_projection_toggle",
        selected = isOrtho,
        shape = CircleShape,
        compact = true,
        onClick = onToggleProjection
    )
}

// =========================================================================
// BOTTOM CONTEXTUAL OPERATION STRIP + SCROLLABLE HORIZONTAL TOOLBAR
// =========================================================================

@Composable
private fun ActiveOperationControlStrip3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    val op = ui3D.activeBottomOp
    val showStrip = when (op) {
        BottomOp3D.MOVE,
        BottomOp3D.ROTATE,
        BottomOp3D.SCALE,
        BottomOp3D.STRETCH,
        BottomOp3D.TAPER,
        BottomOp3D.UNIFORM_THICKNESS,
        BottomOp3D.EXTRUDE,
        BottomOp3D.INSET,
        BottomOp3D.BEVEL,
        BottomOp3D.LOOP_CUT,
        BottomOp3D.KNIFE,
        BottomOp3D.PROPORTIONAL,
        BottomOp3D.AXIS_CONSTRAINT -> true
        else -> false
    }
    if (!showStrip) return

    Surface(
        color = StudioPanelCharcoal,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioHairlineBorder),
        modifier = Modifier.widthIn(max = 560.dp).testTag("active_op_control_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = op.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = StudioTextPrimary
            )

            if (primarySelected == null && op != BottomOp3D.AXIS_CONSTRAINT && op != BottomOp3D.PROPORTIONAL) {
                Text(
                    "Select an object in the viewport to adjust ${op.label.lowercase()}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondaryBalanced
                )
                return@Row
            }

            when (op) {
                BottomOp3D.MOVE -> {
                    AxisConstraintPills3D(ui3D.axisConstraint, includeAll = false) { viewModel.setAxisConstraint3D(it) }
                    val step = maxOf(0.25, scene.camera.distance * 0.04)
                    val (dx, dy, dz) = axisUnitVector(ui3D.axisConstraint)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Step ${formatCompactMeters(step)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = StudioTextSecondaryBalanced
                    )
                    OpStepButton("-${formatCompactMeters(step)}", "op_move_dec") {
                        nudgeAxisTransform(viewModel, TransformTool3D.MOVE, -dx, -dy, -dz, step)
                    }
                    OpStepButton("+${formatCompactMeters(step)}", "op_move_inc") {
                        nudgeAxisTransform(viewModel, TransformTool3D.MOVE, dx, dy, dz, step)
                    }
                }
                BottomOp3D.ROTATE -> {
                    AxisConstraintPills3D(ui3D.axisConstraint, includeAll = false) { viewModel.setAxisConstraint3D(it) }
                    val t = primarySelected!!.transform
                    val curDeg = when (ui3D.axisConstraint) {
                        AxisConstraint3D.X -> t.rotX
                        AxisConstraint3D.Z -> t.rotZ
                        else -> t.rotY
                    }
                    Slider(
                        value = curDeg.coerceIn(-180f, 180f),
                        onValueChange = { deg ->
                            viewModel.updateSelectedObjects3D("Rotate ${ui3D.axisConstraint.label}", isContinuous = true) { obj ->
                                val next = when (ui3D.axisConstraint) {
                                    AxisConstraint3D.X -> obj.transform.copy(rotX = deg)
                                    AxisConstraint3D.Z -> obj.transform.copy(rotZ = deg)
                                    else -> obj.transform.copy(rotY = deg)
                                }
                                obj.copy(transform = next)
                            }
                        },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = -180f..180f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    Text("${curDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                }
                BottomOp3D.SCALE -> {
                    val t = primarySelected!!.transform
                    val curScale = when (ui3D.axisConstraint) {
                        AxisConstraint3D.X -> t.scaleX
                        AxisConstraint3D.Y -> t.scaleY
                        AxisConstraint3D.Z -> t.scaleZ
                        AxisConstraint3D.ALL -> (t.scaleX + t.scaleY + t.scaleZ) / 3.0
                    }
                    AxisConstraintPills3D(ui3D.axisConstraint, includeAll = true) { viewModel.setAxisConstraint3D(it) }
                    Slider(
                        value = curScale.toFloat().coerceIn(0.1f, 5.0f),
                        onValueChange = { s ->
                            val targetAxis = if (ui3D.symmetricalScale) AxisConstraint3D.ALL else ui3D.axisConstraint
                            viewModel.stretchSelected3D(targetAxis, s.toDouble(), isContinuous = true)
                        },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = 0.1f..5.0f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    Text(String.format("%.2fx", curScale), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                }
                BottomOp3D.STRETCH -> {
                    val axis = if (ui3D.axisConstraint == AxisConstraint3D.ALL) AxisConstraint3D.Y else ui3D.axisConstraint
                    AxisConstraintPills3D(axis, includeAll = false) { viewModel.setAxisConstraint3D(it) }
                    val t = primarySelected!!.transform
                    val curVal = when (axis) {
                        AxisConstraint3D.X -> t.scaleX
                        AxisConstraint3D.Z -> t.scaleZ
                        else -> t.scaleY
                    }
                    Slider(
                        value = curVal.toFloat().coerceIn(0.1f, 6.0f),
                        onValueChange = { v -> viewModel.stretchSelected3D(axis, v.toDouble(), isContinuous = true) },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = 0.1f..6.0f,
                        modifier = Modifier.weight(1f).height(26.dp).testTag("op_stretch_slider")
                    )
                    Text(
                        "${axis.label} ${String.format("%.2fx", curVal)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = StudioPureWhite
                    )
                    OpStepButton("-0.25", "op_stretch_dec") { viewModel.stretchSelected3D(axis, curVal - 0.25) }
                    OpStepButton("+0.25", "op_stretch_inc") { viewModel.stretchSelected3D(axis, curVal + 0.25) }
                }
                BottomOp3D.UNIFORM_THICKNESS -> {
                    val t = primarySelected!!.transform
                    val curThick = if (ui3D.axisConstraint == AxisConstraint3D.Y) (t.scaleX + t.scaleZ) * 0.5 else (t.scaleX + t.scaleY + t.scaleZ) / 3.0
                    StudioSegmentedTab(
                        label = if (ui3D.axisConstraint == AxisConstraint3D.Y) "Radial XZ" else "Uniform XYZ",
                        selected = true,
                        onClick = {
                            viewModel.setAxisConstraint3D(
                                if (ui3D.axisConstraint == AxisConstraint3D.Y) AxisConstraint3D.ALL else AxisConstraint3D.Y
                            )
                        }
                    )
                    Slider(
                        value = curThick.toFloat().coerceIn(0.1f, 5.0f),
                        onValueChange = { v -> viewModel.setUniformThickness3D(v.toDouble(), isContinuous = true) },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = 0.1f..5.0f,
                        modifier = Modifier.weight(1f).height(26.dp).testTag("op_thickness_slider")
                    )
                    Text(String.format("%.2fx", curThick), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    OpStepButton("-0.15", "op_thickness_dec") { viewModel.setUniformThickness3D(curThick - 0.15) }
                    OpStepButton("+0.15", "op_thickness_inc") { viewModel.setUniformThickness3D(curThick + 0.15) }
                }
                BottomOp3D.TAPER -> {
                    val curTaper = primarySelected!!.taperFactor
                    Slider(
                        value = curTaper.coerceIn(-0.85f, 1.5f),
                        onValueChange = { v -> viewModel.setTaperSelected3D(v, isContinuous = true) },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = -0.85f..1.5f,
                        modifier = Modifier.weight(1f).height(26.dp).testTag("op_taper_slider")
                    )
                    Text(String.format("%.2f", curTaper), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    OpStepButton("Reset", "op_taper_reset") { viewModel.setTaperSelected3D(0f) }
                }
                BottomOp3D.EXTRUDE -> {
                    val curExt = primarySelected!!.vertexOffsetScale
                    Slider(
                        value = curExt.coerceIn(-0.5f, 1.25f),
                        onValueChange = { v -> viewModel.setExtrudeOffsetSelected3D(v, isContinuous = true) },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = -0.5f..1.25f,
                        modifier = Modifier.weight(1f).height(26.dp).testTag("op_extrude_slider")
                    )
                    Text(String.format("%.2f", curExt), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    OpStepButton("+0.12", "op_extrude_step") { viewModel.setExtrudeOffsetSelected3D(curExt + 0.12f) }
                    OpStepButton("Reset", "op_extrude_reset") { viewModel.setExtrudeOffsetSelected3D(0f) }
                }
                BottomOp3D.INSET -> {
                    Text("Amount ${String.format("%.2f", ui3D.editAmount)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    Slider(
                        value = ui3D.editAmount.coerceIn(0.05f, 0.85f),
                        onValueChange = { viewModel.updateEditToolParams(amount = it) },
                        valueRange = 0.05f..0.85f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    OpStepButton("Apply", "op_inset_apply") { viewModel.triggerEditTool(EditTool3D.INSET) }
                }
                BottomOp3D.BEVEL -> {
                    Text("Width ${String.format("%.2f", ui3D.editAmount)} · ${ui3D.editSegments}s", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    Slider(
                        value = ui3D.editAmount.coerceIn(0.02f, 0.5f),
                        onValueChange = { viewModel.updateEditToolParams(amount = it) },
                        valueRange = 0.02f..0.5f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    OpStepButton("Apply", "op_bevel_apply") { viewModel.triggerEditTool(EditTool3D.BEVEL) }
                }
                BottomOp3D.LOOP_CUT -> {
                    Text("Cuts: ${ui3D.editSegments}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    Slider(
                        value = ui3D.editSegments.toFloat().coerceIn(1f, 6f),
                        onValueChange = { viewModel.updateEditToolParams(segments = it.toInt()) },
                        valueRange = 1f..6f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    OpStepButton("Cut Loop", "op_loop_cut_apply") { viewModel.triggerEditTool(EditTool3D.LOOP_CUT) }
                }
                BottomOp3D.KNIFE -> {
                    AxisConstraintPills3D(ui3D.axisConstraint, includeAll = false) { viewModel.setAxisConstraint3D(it) }
                    Spacer(Modifier.weight(1f))
                    OpStepButton("Slice Mesh", "op_knife_apply") { viewModel.triggerEditTool(EditTool3D.KNIFE) }
                }
                BottomOp3D.PROPORTIONAL -> {
                    Text("Radius ${String.format("%.1fm", ui3D.proportionalRadius)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Slider(
                        value = ui3D.proportionalRadius.coerceIn(0.2f, 5.0f),
                        onValueChange = { r ->
                            viewModel.notifyInteraction3D()
                            viewModel.setProportionalEditing(true, r)
                        },
                        onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                        valueRange = 0.2f..5.0f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                }
                BottomOp3D.AXIS_CONSTRAINT -> {
                    AxisConstraintPills3D(ui3D.axisConstraint, includeAll = true) { viewModel.setAxisConstraint3D(it) }
                    Spacer(Modifier.weight(1f))
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun BottomContextualToolbar3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    val visibleOps = remember(primarySelected?.id, primarySelected?.kind, ui3D.mode) {
        when {
            primarySelected == null -> listOf(
                BottomOp3D.SELECT,
                BottomOp3D.SNAP,
                BottomOp3D.FRAME_ALL
            )
            primarySelected.kind == ObjectKind3D.MESH && ui3D.mode == Mode3D.EDIT -> listOf(
                BottomOp3D.MOVE,
                BottomOp3D.ROTATE,
                BottomOp3D.SCALE,
                BottomOp3D.EXTRUDE,
                BottomOp3D.SUBDIVIDE,
                BottomOp3D.INSET,
                BottomOp3D.BEVEL,
                BottomOp3D.LOOP_CUT,
                BottomOp3D.KNIFE,
                BottomOp3D.STRETCH,
                BottomOp3D.TAPER,
                BottomOp3D.PROPORTIONAL,
                BottomOp3D.AXIS_CONSTRAINT,
                BottomOp3D.FOCUS
            )
            primarySelected.kind == ObjectKind3D.MESH -> listOf(
                BottomOp3D.SELECT,
                BottomOp3D.MOVE,
                BottomOp3D.ROTATE,
                BottomOp3D.SCALE,
                BottomOp3D.STRETCH,
                BottomOp3D.TAPER,
                BottomOp3D.UNIFORM_THICKNESS,
                BottomOp3D.SYMMETRY_SCALE,
                BottomOp3D.AXIS_CONSTRAINT,
                BottomOp3D.SNAP,
                BottomOp3D.FOCUS,
                BottomOp3D.FRAME_ALL
            )
            ui3D.mode == Mode3D.SKELETON || ui3D.mode == Mode3D.RIGGING -> listOf(
                BottomOp3D.SELECT,
                BottomOp3D.MOVE,
                BottomOp3D.ROTATE,
                BottomOp3D.SCALE,
                BottomOp3D.AXIS_CONSTRAINT,
                BottomOp3D.SNAP,
                BottomOp3D.FOCUS,
                BottomOp3D.FRAME_ALL
            )
            else -> listOf(
                BottomOp3D.SELECT,
                BottomOp3D.MOVE,
                BottomOp3D.ROTATE,
                BottomOp3D.AXIS_CONSTRAINT,
                BottomOp3D.SNAP,
                BottomOp3D.FOCUS,
                BottomOp3D.FRAME_ALL
            )
        }
    }

    val metrics = LocalStudioMetrics.current
    Surface(
        color = StudioPanelCharcoal,
        shape = CircleShape,
        border = BorderStroke(1.dp, StudioHairlineBorder),
        modifier = Modifier.testTag("bottom_context_toolbar")
    ) {
        LazyRow(
            modifier = Modifier
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(visibleOps, key = { it.name }) { op ->
                val isSelected = when (op) {
                    BottomOp3D.SNAP -> scene.snapMode != SnapMode.NONE
                    BottomOp3D.PROPORTIONAL -> ui3D.proportionalEditing
                    BottomOp3D.SYMMETRY_SCALE -> ui3D.symmetricalScale
                    else -> ui3D.activeBottomOp == op
                }
                val interactionSource = remember { MutableInteractionSource() }
                val isHovered by interactionSource.collectIsHoveredAsState()
                val isFocused by interactionSource.collectIsFocusedAsState()
                val isHoverOrFocus = isHovered || isFocused

                val btnBg = when {
                    isSelected -> StudioPureWhite
                    isHoverOrFocus -> StudioButtonHoverFill
                    else -> StudioButtonIdleFill
                }
                val btnBorder = when {
                    isSelected -> StudioPureWhite
                    isHoverOrFocus -> StudioButtonHoverBorder
                    else -> StudioButtonIdleBorder
                }
                val btnContent = when {
                    isSelected -> StudioSelectedOnWhite
                    isHoverOrFocus -> StudioPureWhite
                    else -> StudioButtonIdleLabel
                }
                val icon = bottomOpIcon(op)
                Surface(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
                        .clip(CircleShape)
                        .hoverable(interactionSource = interactionSource)
                        .focusable(interactionSource = interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current
                        ) { viewModel.selectBottomOp3D(op) }
                        .testTag("bottom_op_${op.name.lowercase()}"),
                    color = btnBg,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, btnBorder)
                ) {
                    if (metrics.alwaysShowIconLabels) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = op.label,
                                tint = btnContent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = op.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = btnContent,
                                maxLines = 1
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = op.label,
                                tint = btnContent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun bottomOpIcon(op: BottomOp3D): ImageVector = when (op) {
    BottomOp3D.SELECT -> Icons.Outlined.NearMe
    BottomOp3D.MOVE -> Icons.Outlined.OpenWith
    BottomOp3D.ROTATE -> Icons.AutoMirrored.Outlined.RotateRight
    BottomOp3D.SCALE -> Icons.Outlined.AspectRatio
    BottomOp3D.STRETCH -> Icons.Outlined.Height
    BottomOp3D.TAPER -> Icons.Outlined.FilterList
    BottomOp3D.UNIFORM_THICKNESS -> Icons.Outlined.RadioButtonUnchecked
    BottomOp3D.EXTRUDE -> Icons.Outlined.UnfoldMore
    BottomOp3D.INSET -> Icons.Outlined.CenterFocusStrong
    BottomOp3D.BEVEL -> Icons.Outlined.RoundedCorner
    BottomOp3D.SUBDIVIDE -> Icons.Outlined.GridOn
    BottomOp3D.LOOP_CUT -> Icons.Outlined.ViewStream
    BottomOp3D.KNIFE -> Icons.Outlined.ContentCut
    BottomOp3D.PROPORTIONAL -> Icons.Outlined.BlurOn
    BottomOp3D.SYMMETRY_SCALE -> Icons.Outlined.Flip
    BottomOp3D.AXIS_CONSTRAINT -> Icons.Outlined.Straighten
    BottomOp3D.SNAP -> Icons.Outlined.Grid4x4
    BottomOp3D.FOCUS -> Icons.Outlined.FilterCenterFocus
    BottomOp3D.FRAME_ALL -> Icons.Outlined.CropFree
}

@Composable
private fun Viewport3DOverlayHUD(
    scene: Workspace3DDocument,
    ui3D: Workspace3DUiState,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>,
    onFrameAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.padding(8.dp)) {
        // Motion Arc 3D trajectory overlay when enabled
        if (scene.animPreferences.showMotionArcs && ui3D.motionArcPoints.size >= 2) {
            val cam by liveCameraFlow.collectAsStateWithLifecycle()
            Canvas(modifier = Modifier.fillMaxSize()) {
                val mats = Workspace3DPhase2Controller.buildViewportMatrices(
                    cam = cam,
                    origin = Vec3d(0.0, 0.0, 0.0),
                    maxRenderDist = 2000.0,
                    viewW = size.width,
                    viewH = size.height
                )
                var prevScreen: Pair<Float, Float>? = null
                ui3D.motionArcPoints.forEach { pt ->
                    val proj = Math3D.projectPoint(Vec3(pt.x, pt.y, pt.z), mats.vp, size.width, size.height)
                    if (proj != null && prevScreen != null) {
                        drawLine(
                            color = Color(0xFF38BDF8),
                            start = Offset(prevScreen!!.first, prevScreen!!.second),
                            end = Offset(proj.first, proj.second),
                            strokeWidth = 2.4f
                        )
                    }
                    if (proj != null) {
                        drawCircle(Color(0xFFFACC15), radius = 3.2f, center = Offset(proj.first, proj.second))
                        prevScreen = proj
                    }
                }
            }
        }

        // Top-Right: Live 3D Axis Orientation Gizmo (Isolated leaf observer)
        ViewportAxisGizmoPill(
            liveCameraFlow = liveCameraFlow,
            onFrameAll = onFrameAll,
            modifier = Modifier.align(Alignment.TopEnd)
        )

        // Bottom-Left: Toggleable Dot Icon for Camera Distance & Grid Scale Readout
        ViewportCameraReadoutPill(
            objectCount = scene.objects.size,
            liveCameraFlow = liveCameraFlow,
            modifier = Modifier.align(Alignment.BottomStart)
        )
    }
}

@Composable
private fun ViewportAxisGizmoPill(
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>,
    onFrameAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cam by liveCameraFlow.collectAsStateWithLifecycle()
    Surface(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onFrameAll),
        color = StudioPanelCharcoal.copy(alpha = 0.76f),
        shape = CircleShape,
        border = BorderStroke(1.dp, StudioHairlineBorder)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * 0.42f
            val yaw = Math.toRadians(cam.yawDeg.toDouble())
            val pitch = Math.toRadians(cam.pitchDeg.coerceIn(-85f, 85f).toDouble())
            val cosY = cos(yaw).toFloat(); val sinY = sin(yaw).toFloat()
            val cosP = cos(pitch).toFloat(); val sinP = sin(pitch).toFloat()

            fun projectAxis(ax: Float, ay: Float, az: Float): Triple<Float, Float, Float> {
                val rx = ax * cosY - az * sinY
                val rzTmp = ax * sinY + az * cosY
                val ry = ay * cosP - rzTmp * sinP
                val rz = ay * sinP + rzTmp * cosP
                return Triple(cx + rx * r, cy - ry * r, rz)
            }

            val axes = listOf(
                Triple(projectAxis(1f, 0f, 0f), AxisXColor, 2.2f),
                Triple(projectAxis(0f, 1f, 0f), AxisYColor, 2.2f),
                Triple(projectAxis(0f, 0f, 1f), AxisZColor, 2.2f)
            ).sortedBy { it.first.third }

            for ((pt, col, stroke) in axes) {
                val end = Offset(pt.first, pt.second)
                drawLine(col.copy(alpha = 0.88f), Offset(cx, cy), end, strokeWidth = stroke)
                drawCircle(col, radius = 3.2f, center = end)
            }
            drawCircle(StudioPureWhite.copy(alpha = 0.7f), radius = 2.0f, center = Offset(cx, cy))
        }
    }
}

@Composable
private fun ViewportCameraReadoutPill(
    objectCount: Int,
    liveCameraFlow: kotlinx.coroutines.flow.StateFlow<Camera3DState>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val cam by liveCameraFlow.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .semantics {
                contentDescription = if (expanded) "Hide viewport info" else "Show viewport info"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { expanded = !expanded }
            .testTag("viewport_info_dot_toggle"),
        contentAlignment = Alignment.BottomStart
    ) {
        Surface(
            color = StudioPanelCharcoal.copy(alpha = 0.78f),
            shape = CircleShape,
            border = BorderStroke(1.dp, StudioHairlineBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (expanded) StudioPureWhite else StudioTextSecondaryBalanced)
                )
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandHorizontally(),
                    exit = shrinkHorizontally()
                ) {
                    val gridStep = computeDynamicGridStep(cam.distance)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Dist ${formatCompactMeters(cam.distance)} · Grid ${formatCompactMeters(gridStep)} · $objectCount obj",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            color = StudioTextSecondaryBalanced,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .testTag("viewport_info_readout_text")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelEdgeCloseHandle3D(
    isLeftPanel: Boolean,
    testTag: String,
    onClose: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActive = isHovered || isFocused || isPressed

    val tabShape = if (isLeftPanel) {
        RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
    } else {
        RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
    }

    Box(
        modifier = Modifier
            .offset(x = if (isLeftPanel) (-1).dp else 1.dp)
            .defaultMinSize(minWidth = 48.dp, minHeight = 56.dp)
            .hoverable(interactionSource = interactionSource)
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClose
            )
            .semantics {
                contentDescription = if (isLeftPanel) "Close Tools Panel" else "Close Properties Panel"
            }
            .testTag(testTag),
        contentAlignment = if (isLeftPanel) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        Surface(
            modifier = Modifier
                .width(26.dp)
                .height(52.dp)
                .clip(tabShape)
                .indication(interactionSource = interactionSource, indication = LocalIndication.current),
            color = if (isActive) StudioButtonHoverFill else StudioPanelCharcoal,
            shape = tabShape,
            border = BorderStroke(1.dp, if (isActive) StudioButtonHoverBorder else StudioBorderBalancedDark),
            shadowElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isLeftPanel) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = if (isActive) StudioPureWhite else StudioTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
