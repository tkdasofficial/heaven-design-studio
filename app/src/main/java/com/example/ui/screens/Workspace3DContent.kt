package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.engine3d.AdaptiveScalabilityConfig
import com.example.engine3d.PrimitiveMeshGenerator
import com.example.engine3d.Viewport3DRenderState
import com.example.engine3d.Viewport3DView
import com.example.engine3d.WorldRenderTelemetry
import com.example.ui.components.BadgeTone
import com.example.ui.components.CapabilityBadge
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.NameInputDialog
import com.example.ui.components.ProjectDetailsDialog
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioSegmentedTab
import com.example.ui.components.UnsavedChangesDialog
import com.example.ui.theme.LocalStudioMetrics
import com.example.ui.theme.AxisXColor
import com.example.ui.theme.AxisYColor
import com.example.ui.theme.AxisZColor
import com.example.ui.theme.StudioBorderBalancedDark
import com.example.ui.theme.StudioButtonHoverBorder
import com.example.ui.theme.StudioButtonHoverFill
import com.example.ui.theme.StudioButtonIdleBorder
import com.example.ui.theme.StudioButtonIdleFill
import com.example.ui.theme.StudioButtonIdleLabel
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDisabledBalanced
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.theme.StudioInfo
import com.example.ui.theme.StudioPanelCharcoal
import com.example.ui.theme.StudioPureBlack
import com.example.ui.theme.StudioPureWhite
import com.example.ui.theme.StudioSecondaryPanelDark
import com.example.ui.theme.StudioSelectedOnWhite
import com.example.ui.theme.StudioSelectedTintFill
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurfaceElevatedDark
import com.example.ui.theme.StudioSurfaceNearBlack
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondaryBalanced
import com.example.ui.theme.StudioViewportBg
import com.example.ui.theme.StudioWarning
import com.example.ui.theme.StudioWorkspaceBackdrop
import com.example.ui.viewmodel.Workspace3DUiState
import com.example.ui.viewmodel.WorkspaceShellState
import com.example.ui.viewmodel.WorkspaceViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun Workspace3DScreen(
    shellState: WorkspaceShellState,
    ui3D: Workspace3DUiState,
    settings: AppSettings,
    renderTick: Long,
    viewModel: WorkspaceViewModel,
    onRequestHome: () -> Unit,
    onOpenToolSearch: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onLeaveConfirmed: () -> Unit
) {
    val doc = shellState.project ?: return
    val scene = doc.state3D
    val selectedObjects = scene.objects.filter { it.id in ui3D.selectedObjectIds }
    val primarySelected = selectedObjects.firstOrNull()

    val worldTelemetry by viewModel.worldTelemetry.collectAsState()
    val manualRebaseNonce by viewModel.manualRebaseNonce.collectAsState()
    val adaptiveConfig = remember(
        viewModel.deviceCapabilities,
        settings.viewportQuality,
        scene.largeWorld.customRenderDistanceMeters
    ) {
        viewModel.adaptiveConfigFor(settings, scene)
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
            ui3D.activeSidePanel == SidePanel3D.LEFT && ui3D.leftNavStack.size > 1 -> viewModel.navigateLeftBack3D()
            ui3D.activeSidePanel == SidePanel3D.RIGHT && ui3D.rightNavStack.size > 1 -> viewModel.navigateRightBack3D()
            ui3D.activeSidePanel != SidePanel3D.NONE -> viewModel.close3DPanels()
            else -> handleLeaveRequest()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioWorkspaceBackdrop)
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.ime))
    ) {
        // Clean, Mathematically Centered Top Toolbar
        MinimalTopBar3D(
            projectName = doc.metadata.name,
            saveState = shellState.saveState,
            canUndo = shellState.canUndo,
            canRedo = shellState.canRedo,
            ui3D = ui3D,
            primarySelected = primarySelected,
            showProjectMenu = showProjectMenu,
            onToggleProjectMenu = { showProjectMenu = it },
            onHomeBack = handleLeaveRequest,
            onSaveNow = { viewModel.saveNow() },
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            onToggleLeftPanel = { viewModel.toggle3DLeftPanel() },
            onToggleRightPanel = { viewModel.toggle3DRightPanel() },
            onOpenRename = { nameDialogError = null; showRenameDialog = true },
            onOpenSaveAs = { nameDialogError = null; showSaveAsDialog = true },
            onOpenDetails = { showProjectInfoDialog = true },
            onOpenExport = onOpenExport,
            onOpenToolSearch = onOpenToolSearch,
            onOpenSettings = onOpenSettings,
            onOpenHelp = onOpenHelp
        )

        // Main Body: Smooth Fixed-Width Reveal Panels + Centered 16:9 Viewport
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(StudioWorkspaceBackdrop)
        ) {
            val panelWidth = (maxWidth * 0.27f).coerceIn(196.dp, 240.dp)
            val showLeft = ui3D.activeSidePanel == SidePanel3D.LEFT
            val showRight = ui3D.activeSidePanel == SidePanel3D.RIGHT

            val widthSpec = if (settings.reducedMotion) {
                snap<Dp>()
            } else {
                tween<Dp>(durationMillis = 220, easing = FastOutSlowInEasing)
            }
            val alphaSpec = if (settings.reducedMotion) {
                snap<Float>()
            } else {
                tween<Float>(durationMillis = 170, easing = FastOutSlowInEasing)
            }

            val animatedLeftWidth by animateDpAsState(
                targetValue = if (showLeft) panelWidth else 0.dp,
                animationSpec = widthSpec,
                label = "leftPanelW"
            )
            val animatedRightWidth by animateDpAsState(
                targetValue = if (showRight) panelWidth else 0.dp,
                animationSpec = widthSpec,
                label = "rightPanelW"
            )
            val leftAlpha by animateFloatAsState(
                targetValue = if (showLeft) 1f else 0f,
                animationSpec = alphaSpec,
                label = "leftPanelAlpha"
            )
            val rightAlpha by animateFloatAsState(
                targetValue = if (showRight) 1f else 0f,
                animationSpec = alphaSpec,
                label = "rightPanelAlpha"
            )

            Row(modifier = Modifier.fillMaxSize()) {
                if (animatedLeftWidth > 0.5.dp) {
                    Box(
                        modifier = Modifier
                            .width(animatedLeftWidth)
                            .fillMaxHeight()
                            .clipToBounds()
                            .graphicsLayer { alpha = leftAlpha },
                        contentAlignment = Alignment.CenterEnd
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
                    }
                }

                // Centered 16:9 3D Preview Viewport
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val targetAspect = 16f / 9f
                    val widthFromHeight = maxHeight * targetAspect
                    val (vpWidth, vpHeight) = if (widthFromHeight <= maxWidth) {
                        widthFromHeight to maxHeight
                    } else {
                        maxWidth to (maxWidth / targetAspect)
                    }

                    Box(
                        modifier = Modifier
                            .size(width = vpWidth.coerceAtLeast(1.dp), height = vpHeight.coerceAtLeast(1.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(scene.environment.backgroundArgb))
                            .border(1.dp, StudioBorderBalancedDark, RoundedCornerShape(8.dp))
                            .testTag("viewport_3d_frame")
                    ) {
                        val resScale = if (settings.adaptiveResolution) settings.viewportQuality.resolutionScale else 1.0f
                        Viewport3DView(
                            renderState = Viewport3DRenderState(
                                scene = scene,
                                selectedObjectIds = ui3D.selectedObjectIds,
                                activeMode = ui3D.mode,
                                editSelectionMode = ui3D.editSelectionMode,
                                selectedEditIndex = ui3D.selectedEditIndex,
                                maxSegmentsCap = settings.viewportQuality.maxSegments,
                                resolutionScale = resScale,
                                adaptiveConfig = adaptiveConfig,
                                manualOriginRebaseNonce = manualRebaseNonce,
                                renderTick = renderTick
                            ),
                            onOrbitDelta = { dx, dy -> viewModel.orbitCamera3D(dx, dy, settings.touchSensitivity, settings.invertOrbitY) },
                            onPanDelta = { dx, dy -> viewModel.panCamera3D(dx, dy) },
                            onZoomFactor = { z -> viewModel.zoomCamera3D(z) },
                            onTapViewport = { x, y, w, h -> viewModel.selectObjectAtTap3D(x, y, w, h) },
                            onDoubleTapViewport = { viewModel.focusSelected3D() },
                            onTelemetryUpdate = { viewModel.updateWorldTelemetry(it) },
                            modifier = Modifier.fillMaxSize().testTag("viewport_3d_surface")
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

                if (animatedRightWidth > 0.5.dp) {
                    Box(
                        modifier = Modifier
                            .width(animatedRightWidth)
                            .fillMaxHeight()
                            .clipToBounds()
                            .graphicsLayer { alpha = rightAlpha },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        RightPanelContainer3D(
                            width = panelWidth,
                            ui3D = ui3D,
                            scene = scene,
                            primarySelected = primarySelected,
                            adaptiveConfig = adaptiveConfig,
                            worldTelemetry = worldTelemetry,
                            reducedMotion = settings.reducedMotion,
                            viewModel = viewModel,
                            onRequestDeleteConfirm = { showDeleteObjectConfirm = true }
                        )
                    }
                }
            }
        }

        // Compact Docked Bottom Controls (Operation Strip + Icon-First Toolbar)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioWorkspaceBackdrop)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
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
    projectName: String,
    saveState: SaveState,
    canUndo: Boolean,
    canRedo: Boolean,
    ui3D: Workspace3DUiState,
    primarySelected: SceneObject3D?,
    showProjectMenu: Boolean,
    onToggleProjectMenu: (Boolean) -> Unit,
    onHomeBack: () -> Unit,
    onSaveNow: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleLeftPanel: () -> Unit,
    onToggleRightPanel: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenSaveAs: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenToolSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit
) {
    Surface(color = StudioPanelCharcoal) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 8.dp)
        ) {
            // Left cluster: Home + Left Panel Toggle + Project Title + Status Dot
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    label = "Home",
                    testTag = "workspace_home_button",
                    shape = RoundedCornerShape(8.dp),
                    compact = true,
                    onClick = onHomeBack
                )
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.ViewSidebar,
                    label = "Tools Panel",
                    testTag = "left_panel_toggle",
                    selected = ui3D.activeSidePanel == SidePanel3D.LEFT,
                    shape = RoundedCornerShape(8.dp),
                    compact = true,
                    onClick = onToggleLeftPanel
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(StudioHairlineBorder)
                )
                Row(
                    modifier = Modifier
                        .widthIn(max = 156.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onSaveNow)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("save_status_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SaveStatusDot3D(state = saveState)
                }
            }

            // Center: Geometrically Centered Mode & Selection Pill
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = StudioButtonIdleFill,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioButtonIdleBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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

            // Right cluster: Undo, Redo | Right Panel Toggle, Menu
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    label = "Undo",
                    testTag = "workspace_undo_button",
                    enabled = canUndo,
                    shape = RoundedCornerShape(8.dp),
                    compact = true,
                    onClick = onUndo
                )
                StudioIconButton(
                    icon = Icons.AutoMirrored.Outlined.Redo,
                    label = "Redo",
                    testTag = "workspace_redo_button",
                    enabled = canRedo,
                    shape = RoundedCornerShape(8.dp),
                    compact = true,
                    onClick = onRedo
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(StudioBorderBalancedDark)
                )
                StudioIconButton(
                    icon = Icons.Outlined.Tune,
                    label = "Properties Panel",
                    testTag = "right_panel_toggle",
                    selected = ui3D.activeSidePanel == SidePanel3D.RIGHT,
                    shape = RoundedCornerShape(8.dp),
                    compact = true,
                    onClick = onToggleRightPanel
                )
                Box {
                    StudioIconButton(
                        icon = Icons.Outlined.MoreVert,
                        label = "Project Menu",
                        testTag = "workspace_project_menu_button",
                        shape = RoundedCornerShape(8.dp),
                        compact = true,
                        onClick = { onToggleProjectMenu(true) }
                    )
                    DropdownMenu(
                        expanded = showProjectMenu,
                        onDismissRequest = { onToggleProjectMenu(false) },
                        containerColor = StudioSurfaceElevatedDark
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save Locally", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.Save, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onSaveNow() }
                        )
                        DropdownMenuItem(
                            text = { Text("Save As / Copy…", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.SaveAs, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenSaveAs() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename Project…", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Project Details", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenDetails() }
                        )
                        DropdownMenuItem(
                            text = { Text("Tool Search", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenToolSearch() }
                        )
                        DropdownMenuItem(
                            text = { Text("Export…", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.IosShare, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenExport() }
                        )
                        DropdownMenuItem(
                            text = { Text("Settings", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenSettings() }
                        )
                        DropdownMenuItem(
                            text = { Text("Help & Shortcuts", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = StudioPureWhite) },
                            onClick = { onToggleProjectMenu(false); onOpenHelp() }
                        )
                        HorizontalDivider(color = StudioBorderBalancedDark)
                        DropdownMenuItem(
                            text = { Text("Close Project", color = StudioPureWhite) },
                            leadingIcon = { Icon(Icons.Outlined.Close, null, tint = StudioPureWhite) },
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
private fun SaveStatusDot3D(state: SaveState) {
    val dotColor = when (state) {
        SaveState.NEW -> StudioTextSecondaryBalanced
        SaveState.MODIFIED -> StudioWarning
        SaveState.SAVING -> StudioInfo
        SaveState.SAVED -> StudioSuccess
        SaveState.SAVE_FAILED -> StudioDanger
        SaveState.RECOVERED -> StudioInfo
    }
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(dotColor)
    )
}

// =========================================================================
// LEFT SIDE PANEL — Dynamic In-Panel Navigation (Creation & Scene Structure)
// =========================================================================

@Composable
private fun LeftPanelContainer3D(
    width: Dp,
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    selectedObjects: List<SceneObject3D>,
    primarySelected: SceneObject3D?,
    reducedMotion: Boolean,
    viewModel: WorkspaceViewModel,
    onRequestDeleteConfirm: () -> Unit
) {
    val page = ui3D.currentLeftPage
    val isSubPage = ui3D.leftNavStack.size > 1

    Surface(
        modifier = Modifier
            .requiredWidth(width)
            .fillMaxHeight()
            .testTag("left_panel_container"),
        color = StudioSurfaceNearBlack
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                PanelNavHeader3D(
                    title = if (page == LeftPanelPage3D.PRIMITIVE_SETTINGS) ui3D.pendingPrimitive.label else page.title,
                    showBack = isSubPage,
                    backTestTag = "left_panel_back",
                    onBack = { viewModel.navigateLeftBack3D() }
                )

                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp),
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn(tween(150, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(100, easing = FastOutSlowInEasing))
                        }
                    },
                    label = "leftPanelNav"
                ) { targetPage ->
                    when (targetPage) {
                        LeftPanelPage3D.MAIN_MENU -> LeftMainMenu3D(scene, primarySelected, viewModel)
                        LeftPanelPage3D.OBJECT_CREATION -> LeftObjectCreationPage3D(viewModel)
                        LeftPanelPage3D.PRIMITIVE_SHAPES -> LeftPrimitiveShapesPage3D(viewModel)
                        LeftPanelPage3D.PRIMITIVE_SETTINGS -> LeftPrimitiveSettingsPage3D(ui3D.pendingPrimitive, viewModel)
                        LeftPanelPage3D.SCENE_HIERARCHY -> LeftSceneHierarchyPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.OBJECT_SELECTION -> LeftObjectSelectionPage3D(scene, selectedObjects, viewModel)
                        LeftPanelPage3D.EDIT_MODE -> LeftEditModePage3D(ui3D, scene, primarySelected, viewModel)
                        LeftPanelPage3D.MESH_EDITING -> LeftMeshEditingPage3D(ui3D, primarySelected, viewModel)
                        LeftPanelPage3D.SCULPTING -> LeftSculptingPage3D(ui3D, primarySelected, viewModel)
                        LeftPanelPage3D.MODIFIERS -> LeftModifiersPage3D(primarySelected, viewModel)
                        LeftPanelPage3D.OBJECT_ORGANIZATION -> LeftOrganizationPage3D(selectedObjects, viewModel, onRequestDeleteConfirm)
                    }
                }
            }
            VerticalDivider(color = StudioBorderBalancedDark)
        }
    }
}

@Composable
private fun LeftMainMenu3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    val isMesh = primarySelected?.kind == ObjectKind3D.MESH
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PanelCategoryRow3D(
            icon = Icons.Outlined.AddBox,
            title = "Create",
            testTag = "left_cat_object_creation",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.OBJECT_CREATION) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Category,
            title = "Primitives",
            testTag = "left_cat_primitive_shapes",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PRIMITIVE_SHAPES) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AccountTree,
            title = "Hierarchy",
            trailingCount = if (scene.objects.isNotEmpty()) "${scene.objects.size}" else null,
            testTag = "left_cat_scene_hierarchy",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.SCENE_HIERARCHY) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.SelectAll,
            title = "Selection",
            testTag = "left_cat_object_selection",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.OBJECT_SELECTION) }
        )
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        PanelCategoryRow3D(
            icon = Icons.Outlined.Edit,
            title = "Edit Mode",
            enabled = isMesh,
            testTag = "left_cat_edit_mode",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.EDIT_MODE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Build,
            title = "Mesh Tools",
            enabled = isMesh,
            testTag = "left_cat_mesh_editing",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.MESH_EDITING) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Gesture,
            title = "Sculpting",
            enabled = isMesh,
            testTag = "left_cat_sculpting",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.SCULPTING) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Layers,
            title = "Modifiers",
            trailingCount = if (primarySelected != null && isMesh && primarySelected.modifiers.isNotEmpty()) "${primarySelected.modifiers.size}" else null,
            enabled = isMesh,
            testTag = "left_cat_modifiers",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.MODIFIERS) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.FolderOpen,
            title = "Organize",
            testTag = "left_cat_object_organization",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.OBJECT_ORGANIZATION) }
        )
    }
}

@Composable
private fun LeftObjectCreationPage3D(viewModel: WorkspaceViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PanelCategoryRow3D(
            icon = Icons.Outlined.Category,
            title = "Primitives",
            testTag = "left_sub_primitives",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PRIMITIVE_SHAPES) }
        )
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Lights", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        LightType.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { lt ->
                    PanelActionButton3D(
                        label = lt.label,
                        onClick = { viewModel.addLight3D(lt) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Camera", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        PanelActionButton3D(
            label = "Add Camera",
            icon = Icons.Outlined.Videocam,
            onClick = { viewModel.addCamera3D() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LeftPrimitiveShapesPage3D(viewModel: WorkspaceViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PrimitiveType.entries.forEach { prim ->
            PanelCategoryRow3D(
                icon = Icons.Outlined.ViewInAr,
                title = prim.label,
                testTag = "add_primitive_${prim.name.lowercase()}",
                onClick = { viewModel.openPrimitiveSettings3D(prim) }
            )
        }
    }
}

@Composable
private fun LeftPrimitiveSettingsPage3D(
    primitive: PrimitiveType,
    viewModel: WorkspaceViewModel
) {
    var paramA by remember(primitive) { mutableStateOf(primitive.defaultParamA) }
    var paramB by remember(primitive) { mutableStateOf(primitive.defaultParamB) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = StudioSecondaryPanelDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioBorderBalancedDark)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(primitive.label, style = MaterialTheme.typography.titleSmall, color = StudioPureWhite)
                    Text(primitive.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
                }
            }

            Text("${primitive.paramALabel}: ${String.format("%.2f m", paramA)}", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Slider(value = paramA.coerceIn(0.25f, 50f), onValueChange = { paramA = it }, valueRange = 0.25f..50f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1f to "1m", 5f to "5m", 25f to "25m", 100f to "100m").forEach { (sz, lbl) ->
                    StudioSegmentedTab(
                        label = lbl,
                        selected = abs(paramA - sz) < 0.05f,
                        onClick = { paramA = sz },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text("${primitive.paramBLabel}: $paramB", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Slider(value = paramB.toFloat(), onValueChange = { paramB = it.toInt() }, valueRange = 1f..32f)
        }

        Button(
            onClick = { viewModel.addPrimitive3D(primitive, paramA, paramB) },
            colors = ButtonDefaults.buttonColors(containerColor = StudioPureWhite, contentColor = StudioSelectedOnWhite),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).testTag("confirm_add_primitive")
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add ${primitive.label}", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LeftSceneHierarchyPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    if (scene.objects.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Empty Scene", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                Button(
                    onClick = { viewModel.addPrimitive3D(PrimitiveType.CUBE) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioPureWhite, contentColor = StudioSelectedOnWhite),
                    shape = RoundedCornerShape(8.dp)
                ) { Text("Add Cube") }
            }
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(scene.objects, key = { it.id }) { obj ->
            val isSel = obj.id in ui3D.selectedObjectIds
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.selectObject3D(obj.id, multiSelect = false) }
                    .testTag("outliner_obj_${obj.id}"),
                color = if (isSel) StudioSelectedTintFill else StudioButtonIdleFill,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) StudioTextPrimary else StudioButtonIdleBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = when (obj.kind) {
                            ObjectKind3D.LIGHT -> Icons.Outlined.LightMode
                            ObjectKind3D.CAMERA -> Icons.Outlined.Videocam
                            ObjectKind3D.EMPTY -> Icons.Outlined.FolderOpen
                            ObjectKind3D.MESH -> Icons.Outlined.ViewInAr
                        },
                        contentDescription = obj.kind.label,
                        tint = if (isSel) StudioPureWhite else StudioTextSecondaryBalanced,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            obj.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioPureWhite,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(obj.kind.label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    }
                    IconButton(
                        onClick = { viewModel.updateObjectById3D(obj.id, "Toggled visibility") { it.copy(isVisible = !it.isVisible) } },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            if (obj.isVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            "Toggle Visibility",
                            tint = if (obj.isVisible) StudioPureWhite else StudioDisabledBalanced,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.updateObjectById3D(obj.id, "Toggled lock") { it.copy(isLocked = !it.isLocked) } },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            if (obj.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            "Toggle Lock",
                            tint = if (obj.isLocked) StudioPureWhite else StudioTextSecondaryBalanced,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeftObjectSelectionPage3D(
    scene: Workspace3DDocument,
    selectedObjects: List<SceneObject3D>,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "${selectedObjects.size} of ${scene.objects.size} object(s) selected",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondaryBalanced
        )
        PanelActionButton3D("Select All", Icons.Outlined.SelectAll, { viewModel.selectAll3D() }, Modifier.fillMaxWidth())
        PanelActionButton3D("Clear Selection", Icons.Outlined.Deselect, { viewModel.clearSelection3D() }, Modifier.fillMaxWidth())
        PanelActionButton3D("Invert Selection", Icons.Outlined.Flip, { viewModel.invertSelection3D() }, Modifier.fillMaxWidth())
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Select by Type", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        PanelActionButton3D("Select Meshes", Icons.Outlined.ViewInAr, { viewModel.selectByKind3D(ObjectKind3D.MESH) }, Modifier.fillMaxWidth())
        PanelActionButton3D("Select Lights", Icons.Outlined.LightMode, { viewModel.selectByKind3D(ObjectKind3D.LIGHT) }, Modifier.fillMaxWidth())
        PanelActionButton3D("Select Cameras", Icons.Outlined.Videocam, { viewModel.selectByKind3D(ObjectKind3D.CAMERA) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun LeftEditModePage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    selected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab(
                label = "Object Mode",
                selected = ui3D.mode == Mode3D.OBJECT,
                onClick = { viewModel.set3DMode(Mode3D.OBJECT) },
                modifier = Modifier.weight(1f).testTag("mode3d_object")
            )
            StudioSegmentedTab(
                label = "Edit Mode",
                selected = ui3D.mode == Mode3D.EDIT,
                enabled = selected?.kind == ObjectKind3D.MESH,
                onClick = { viewModel.set3DMode(Mode3D.EDIT) },
                modifier = Modifier.weight(1f).testTag("mode3d_edit")
            )
        }
        Text("Component Selection", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditSelectionMode.entries.forEach { sm ->
                StudioSegmentedTab(
                    label = sm.label,
                    selected = ui3D.editSelectionMode == sm,
                    onClick = { viewModel.setEditSelectionMode(sm) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Symmetry & Precision", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Mirror X", ui3D.mirrorX, { viewModel.setEditSymmetry(x = !ui3D.mirrorX) }, Modifier.weight(1f))
            StudioSegmentedTab("Y", ui3D.mirrorY, { viewModel.setEditSymmetry(y = !ui3D.mirrorY) })
            StudioSegmentedTab("Z", ui3D.mirrorZ, { viewModel.setEditSymmetry(z = !ui3D.mirrorZ) })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Proportional", ui3D.proportionalEditing, { viewModel.setProportionalEditing(!ui3D.proportionalEditing) }, Modifier.weight(1f))
            StudioSegmentedTab("Magnifier", ui3D.selectionMagnifier, { viewModel.toggleSelectionMagnifier() }, Modifier.weight(1f))
        }
        StudioSegmentedTab(
            label = "Display Normals",
            selected = scene.showNormals,
            onClick = { viewModel.update3DScene("Toggled Normals") { it.copy(showNormals = !it.showNormals) } },
            modifier = Modifier.fillMaxWidth()
        )
        if (selected != null) {
            val mesh = remember(selected.id, selected.paramA, selected.paramB, selected.extraSubdivisions, selected.taperFactor, selected.vertexOffsetScale, selected.modifiers) {
                PrimitiveMeshGenerator.generateForObject(selected)
            }
            Surface(
                color = StudioSecondaryPanelDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioBorderBalancedDark)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Mesh Diagnostics", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                    Text("Vertices: ${mesh.vertexCount} • Edges: ${mesh.edgeCount}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Text("Faces: ${mesh.faceCount} • Triangles: ${mesh.triangleCount}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                }
            }
        }
    }
}

@Composable
private fun LeftMeshEditingPage3D(
    ui3D: Workspace3DUiState,
    selected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selected == null || selected.kind != ObjectKind3D.MESH) {
            Text("Select a mesh object to use mesh editing tools.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            return
        }
        if (ui3D.mode != Mode3D.EDIT) {
            PanelActionButton3D("Enter Edit Mode", Icons.Outlined.Edit, { viewModel.set3DMode(Mode3D.EDIT) }, Modifier.fillMaxWidth())
        }
        Text("Modeling Operations", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        EditTool3D.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { tool ->
                    PanelActionButton3D(
                        label = if (tool.isStagedPreview) "${tool.label}*" else tool.label,
                        onClick = { viewModel.triggerEditTool(tool) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text("* Staged topology preview (full engine planned)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
    }
}

@Composable
private fun LeftSculptingPage3D(
    ui3D: Workspace3DUiState,
    selected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sculpt Brushes", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            CapabilityBadge("Prototype", tone = BadgeTone.WARNING)
        }
        if (selected != null && selected.kind == ObjectKind3D.MESH && ui3D.mode != Mode3D.SCULPT) {
            PanelActionButton3D("Switch to Sculpt Mode", Icons.Outlined.Gesture, { viewModel.set3DMode(Mode3D.SCULPT) }, Modifier.fillMaxWidth())
        }
        SculptBrushType.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { brush ->
                    StudioSegmentedTab(
                        label = brush.label,
                        selected = ui3D.activeSculptBrush == brush,
                        onClick = { viewModel.selectSculptBrush(brush) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text("Size: ${String.format("%.2f", ui3D.sculptBrushSize)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
        Slider(value = ui3D.sculptBrushSize, onValueChange = { viewModel.updateSculptSettings(size = it) }, valueRange = 0.1f..1.5f)
        Text("Strength: ${String.format("%.2f", ui3D.sculptBrushStrength)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
        Slider(value = ui3D.sculptBrushStrength, onValueChange = { viewModel.updateSculptSettings(strength = it) }, valueRange = 0.05f..1.0f)
        StudioSegmentedTab(
            label = "Symmetry X",
            selected = ui3D.sculptSymmetryX,
            onClick = { viewModel.updateSculptSettings(symX = !ui3D.sculptSymmetryX) },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { viewModel.applySculptPreviewBump() },
            enabled = selected?.kind == ObjectKind3D.MESH,
            colors = ButtonDefaults.buttonColors(
                containerColor = StudioPureWhite,
                contentColor = StudioSelectedOnWhite,
                disabledContainerColor = StudioPanelCharcoal,
                disabledContentColor = StudioDisabledBalanced
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp)
        ) {
            Text("Apply Preview Stroke")
        }
    }
}

@Composable
private fun LeftModifiersPage3D(
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (primarySelected == null || primarySelected.kind != ObjectKind3D.MESH) {
            Text("Select a mesh object to add modifiers.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            return
        }
        Text("Add Modifier", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        ModifierType.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { mt ->
                    PanelActionButton3D(
                        label = mt.label,
                        onClick = { viewModel.addModifier3D(mt) },
                        modifier = Modifier.weight(1f).testTag("add_mod_${mt.name.lowercase()}")
                    )
                }
            }
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Active Stack (${primarySelected.modifiers.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        ModifierStackList3D(primarySelected, viewModel)
    }
}

@Composable
private fun LeftOrganizationPage3D(
    selectedObjects: List<SceneObject3D>,
    viewModel: WorkspaceViewModel,
    onRequestDeleteConfirm: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selectedObjects.isEmpty()) {
            Text("Select one or more objects to organize.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            return
        }
        PanelActionButton3D("Duplicate Selected", Icons.Outlined.ContentCopy, { viewModel.duplicateSelected3D() }, Modifier.fillMaxWidth())
        PanelActionButton3D("Align to Origin", Icons.Outlined.MyLocation, { viewModel.alignSelectedToOrigin3D() }, Modifier.fillMaxWidth())
        if (selectedObjects.size > 1) {
            PanelActionButton3D("Group Selected (${selectedObjects.size})", Icons.Outlined.FolderOpen, { viewModel.groupSelected3D() }, Modifier.fillMaxWidth())
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        OutlinedButton(
            onClick = onRequestDeleteConfirm,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = StudioSecondaryPanelDark, contentColor = StudioDanger),
            border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp)
        ) {
            Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Delete Selected")
        }
    }
}

// =========================================================================
// RIGHT SIDE PANEL — Dynamic Contextual Properties & Settings
// =========================================================================

@Composable
private fun RightPanelContainer3D(
    width: Dp,
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    adaptiveConfig: AdaptiveScalabilityConfig,
    worldTelemetry: WorldRenderTelemetry,
    reducedMotion: Boolean,
    viewModel: WorkspaceViewModel,
    onRequestDeleteConfirm: () -> Unit
) {
    val page = ui3D.currentRightPage
    val isSubPage = ui3D.rightNavStack.size > 1

    Surface(
        modifier = Modifier
            .requiredWidth(width)
            .fillMaxHeight()
            .testTag("right_panel_container"),
        color = StudioSurfaceNearBlack
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            VerticalDivider(color = StudioBorderBalancedDark)
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                PanelNavHeader3D(
                    title = page.title,
                    showBack = isSubPage,
                    backTestTag = "right_panel_back",
                    onBack = { viewModel.navigateRightBack3D() }
                )

                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp),
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn(tween(150, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(100, easing = FastOutSlowInEasing))
                        }
                    },
                    label = "rightPanelNav"
                ) { targetPage ->
                    when (targetPage) {
                        RightPanelPage3D.MAIN_MENU -> RightMainMenu3D(scene, primarySelected, viewModel)
                        RightPanelPage3D.TRANSFORM -> RightTransformPage3D(primarySelected, viewModel)
                        RightPanelPage3D.PIVOT_SNAPPING -> RightPivotSnappingPage3D(scene, primarySelected, viewModel)
                        RightPanelPage3D.GEOMETRY -> RightGeometryPage3D(primarySelected, viewModel)
                        RightPanelPage3D.MATERIAL -> RightMaterialPage3D(scene, primarySelected, viewModel)
                        RightPanelPage3D.MODIFIER_SETTINGS -> RightModifiersPage3D(primarySelected, viewModel)
                        RightPanelPage3D.VISIBILITY -> RightVisibilityPage3D(primarySelected, viewModel, onRequestDeleteConfirm)
                        RightPanelPage3D.RENDER_VIEWPORT -> RightRenderViewportPage3D(scene, adaptiveConfig, worldTelemetry, viewModel)
                        RightPanelPage3D.ANIMATION -> RightAnimationPage3D(scene, ui3D, primarySelected, viewModel)
                    }
                }
            }
        }
    }
}

@Composable
private fun RightMainMenu3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Minimal single-line context header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = primarySelected?.name ?: "Scene",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = StudioPureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = primarySelected?.kind?.label ?: "${scene.objects.size} obj",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondaryBalanced
            )
        }

        if (primarySelected != null) {
            PanelCategoryRow3D(
                icon = Icons.Outlined.OpenWith,
                title = "Transform",
                testTag = "right_cat_transform",
                onClick = { viewModel.navigateRight3D(RightPanelPage3D.TRANSFORM) }
            )
            PanelCategoryRow3D(
                icon = Icons.Outlined.ViewInAr,
                title = when (primarySelected.kind) {
                    ObjectKind3D.LIGHT -> "Light"
                    ObjectKind3D.CAMERA -> "Camera"
                    else -> "Geometry"
                },
                testTag = "right_cat_geometry",
                onClick = { viewModel.navigateRight3D(RightPanelPage3D.GEOMETRY) }
            )
            if (primarySelected.kind == ObjectKind3D.MESH) {
                PanelCategoryRow3D(
                    icon = Icons.Outlined.Palette,
                    title = "Material",
                    trailingCount = if (scene.materials.isNotEmpty()) "${scene.materials.size}" else null,
                    testTag = "right_cat_material",
                    onClick = { viewModel.navigateRight3D(RightPanelPage3D.MATERIAL) }
                )
                PanelCategoryRow3D(
                    icon = Icons.Outlined.Layers,
                    title = "Modifiers",
                    trailingCount = if (primarySelected.modifiers.isNotEmpty()) "${primarySelected.modifiers.size}" else null,
                    testTag = "right_cat_modifiers",
                    onClick = { viewModel.navigateRight3D(RightPanelPage3D.MODIFIER_SETTINGS) }
                )
            }
            PanelCategoryRow3D(
                icon = Icons.Outlined.Visibility,
                title = "Visibility",
                testTag = "right_cat_visibility",
                onClick = { viewModel.navigateRight3D(RightPanelPage3D.VISIBILITY) }
            )
            HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        }

        PanelCategoryRow3D(
            icon = Icons.Outlined.GridOn,
            title = "Pivot & Snap",
            testTag = "right_cat_pivot_snapping",
            onClick = { viewModel.navigateRight3D(RightPanelPage3D.PIVOT_SNAPPING) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.DisplaySettings,
            title = "Viewport",
            testTag = "right_cat_render_viewport",
            onClick = { viewModel.navigateRight3D(RightPanelPage3D.RENDER_VIEWPORT) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Animation,
            title = "Timeline",
            testTag = "right_cat_animation",
            onClick = { viewModel.navigateRight3D(RightPanelPage3D.ANIMATION) }
        )
    }
}

@Composable
private fun RightTransformPage3D(
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    if (primarySelected == null) {
        Text("No object selected.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
        return
    }
    val t = primarySelected.transform
    val baseDim = (primarySelected.paramA * 2.0)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Position (m)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        DoubleTransformEditor(
            objectId = primarySelected.id,
            prefix = "loc",
            x = t.locX,
            y = t.locY,
            z = t.locZ,
            minVal = Double.NEGATIVE_INFINITY,
            quickSteps = listOf(-100.0 to "-100m", -1.0 to "-1m", 1.0 to "+1m", 100.0 to "+100m")
        ) { nx, ny, nz ->
            viewModel.updateSelectedObjects3D("Transform Location") {
                it.copy(transform = it.transform.copy(locX = nx, locY = ny, locZ = nz))
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Rotation (°)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        RotationAxisSliders(t.rotX, t.rotY, t.rotZ) { rx, ry, rz ->
            viewModel.updateSelectedObjects3D("Transform Rotation") {
                it.copy(transform = it.transform.copy(rotX = rx, rotY = ry, rotZ = rz))
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Scale (×)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        DoubleTransformEditor(
            objectId = primarySelected.id,
            prefix = "scale",
            x = t.scaleX,
            y = t.scaleY,
            z = t.scaleZ,
            minVal = 0.001,
            quickSteps = listOf(-0.5 to "-0.5x", 0.5 to "+0.5x", 1.0 to "+1x", 10.0 to "+10x")
        ) { sx, sy, sz ->
            viewModel.updateSelectedObjects3D("Transform Scale") {
                it.copy(transform = it.transform.copy(scaleX = sx, scaleY = sy, scaleZ = sz))
            }
        }

        Surface(
            color = StudioSecondaryPanelDark,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, StudioBorderBalancedDark)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Dimensions", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                Text(
                    "W ${formatCompactMeters(baseDim * t.scaleX)} × H ${formatCompactMeters(baseDim * t.scaleY)} × D ${formatCompactMeters(baseDim * t.scaleZ)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = StudioTextSecondaryBalanced
                )
            }
        }
    }
}

@Composable
private fun RightPivotSnappingPage3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Pivot Mode", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        PivotMode.entries.forEach { pm ->
            StudioSegmentedTab(
                label = pm.label,
                selected = scene.pivotMode == pm,
                onClick = { viewModel.update3DScene("Pivot: ${pm.label}") { it.copy(pivotMode = pm) } },
                modifier = Modifier.fillMaxWidth()
            )
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Snapping", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        SnapMode.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { sm ->
                    StudioSegmentedTab(
                        label = sm.label,
                        selected = scene.snapMode == sm,
                        onClick = { viewModel.update3DScene("Snap: ${sm.label}") { it.copy(snapMode = sm) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (primarySelected != null) {
            HorizontalDivider(color = StudioBorderBalancedDark)
            PanelActionButton3D(
                label = "Align Selected to Origin",
                icon = Icons.Outlined.MyLocation,
                onClick = { viewModel.alignSelectedToOrigin3D() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RightGeometryPage3D(
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    if (primarySelected == null) {
        Text("Select an object to inspect geometry.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (primarySelected.kind == ObjectKind3D.MESH) {
            Text("Shape Parameters", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Text("Base Size/Radius: ${String.format("%.2f m", primarySelected.paramA)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.paramA.coerceIn(0.25f, 50f),
                onValueChange = { v -> viewModel.updateObjectById3D(primarySelected.id) { it.copy(paramA = v) } },
                valueRange = 0.25f..50f
            )
            Text("Taper: ${String.format("%.2f", primarySelected.taperFactor)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.taperFactor.coerceIn(-0.85f, 1.5f),
                onValueChange = { v -> viewModel.setTaperSelected3D(v) },
                valueRange = -0.85f..1.5f
            )
            Text("Surface Extrude Offset: ${String.format("%.2f", primarySelected.vertexOffsetScale)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.vertexOffsetScale.coerceIn(-0.5f, 1.25f),
                onValueChange = { v -> viewModel.setExtrudeOffsetSelected3D(v) },
                valueRange = -0.5f..1.25f
            )
            HorizontalDivider(color = StudioBorderBalancedDark)
            Text("GPU Instancing & LOD", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Text("Instances: ${primarySelected.instanceCount} • Spacing: ${formatCompactMeters(primarySelected.instanceSpacing)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1, 16, 64, 144, 256).forEach { cnt ->
                    StudioSegmentedTab(
                        label = "x$cnt",
                        selected = primarySelected.instanceCount == cnt,
                        onClick = { viewModel.updateObjectById3D(primarySelected.id, "Instances x$cnt") { it.copy(instanceCount = cnt) } },
                        modifier = Modifier.weight(1f).testTag("instance_preset_$cnt")
                    )
                }
            }
            Slider(
                value = primarySelected.instanceSpacing.toFloat().coerceIn(1f, 500f),
                onValueChange = { sp -> viewModel.updateObjectById3D(primarySelected.id) { it.copy(instanceSpacing = sp.toDouble()) } },
                valueRange = 1f..500f
            )
            Text("LOD Bias: ${String.format("%.2fx", primarySelected.lodBias)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.lodBias.coerceIn(0.25f, 3.0f),
                onValueChange = { bias -> viewModel.updateObjectById3D(primarySelected.id) { it.copy(lodBias = bias) } },
                valueRange = 0.25f..3.0f
            )
        }

        primarySelected.lightProps?.let { lp ->
            Text("Light Settings", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Text("Intensity: ${String.format("%.1f", lp.intensity)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(value = lp.intensity, onValueChange = { v ->
                viewModel.updateObjectById3D(primarySelected.id) { it.copy(lightProps = lp.copy(intensity = v)) }
            }, valueRange = 0.1f..10f)
            StudioSegmentedTab(
                label = "Cast Shadows",
                selected = lp.castShadows,
                onClick = { viewModel.updateObjectById3D(primarySelected.id) { it.copy(lightProps = lp.copy(castShadows = !lp.castShadows)) } },
                modifier = Modifier.fillMaxWidth()
            )
        }

        primarySelected.cameraProps?.let { cp ->
            Text("Camera Lens & Clipping", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Text("Focal Length: ${cp.focalLengthMm.toInt()} mm", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(value = cp.focalLengthMm, onValueChange = { v ->
                viewModel.updateObjectById3D(primarySelected.id) { it.copy(cameraProps = cp.copy(focalLengthMm = v)) }
            }, valueRange = 14f..120f)
            Text("FOV: ${cp.fovDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(value = cp.fovDeg, onValueChange = { v ->
                viewModel.updateObjectById3D(primarySelected.id) { it.copy(cameraProps = cp.copy(fovDeg = v)) }
            }, valueRange = 20f..110f)
        }
    }
}

@Composable
private fun RightMaterialPage3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (scene.materials.isEmpty()) {
            Text("No Material Slots", style = MaterialTheme.typography.titleSmall, color = StudioPureWhite)
            Text("Create a procedural material slot.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            Button(
                onClick = { viewModel.createMaterialAndAssign() },
                colors = ButtonDefaults.buttonColors(containerColor = StudioPureWhite, contentColor = StudioSelectedOnWhite),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("create_material_button")
            ) {
                Text("Create Material")
            }
            return
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Slots", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            OutlinedButton(onClick = { viewModel.createMaterialAndAssign() }, modifier = Modifier.defaultMinSize(minHeight = 34.dp), shape = RoundedCornerShape(8.dp)) {
                Text("+ Slot", style = MaterialTheme.typography.labelSmall)
            }
        }
        val activeMat = scene.materials.firstOrNull { it.id == primarySelected?.materialId } ?: scene.materials.first()
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            scene.materials.forEach { m ->
                StudioSegmentedTab(
                    label = m.name,
                    selected = m.id == activeMat.id,
                    onClick = {
                        primarySelected?.let { obj -> viewModel.updateObjectById3D(obj.id, "Assigned ${m.name}") { it.copy(materialId = m.id) } }
                    }
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
            val baseC = Color(activeMat.baseColorArgb)
            Canvas(modifier = Modifier.size(44.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.75f * activeMat.specular), baseC, Color.Black.copy(alpha = 0.65f)),
                        center = Offset(size.width * 0.35f, size.height * 0.35f),
                        radius = size.width * 0.75f
                    )
                )
            }
        }
        Text("Base Shade / Color", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0xFFFFFFFFL, 0xFFB8B8B8L, 0xFF737373L, 0xFF38BDF8L, 0xFF22C55EL, 0xFFEF4444L).forEach { argb ->
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(if (activeMat.baseColorArgb == argb) 2.5.dp else 1.dp, StudioPureWhite, CircleShape)
                        .clickable { viewModel.updateMaterial(activeMat.id) { it.copy(baseColorArgb = argb) } }
                )
            }
        }
        Text("Metallic: ${String.format("%.2f", activeMat.metallic)}", style = MaterialTheme.typography.labelSmall)
        Slider(value = activeMat.metallic, onValueChange = { v -> viewModel.updateMaterial(activeMat.id) { it.copy(metallic = v) } }, valueRange = 0f..1f)
        Text("Roughness: ${String.format("%.2f", activeMat.roughness)}", style = MaterialTheme.typography.labelSmall)
        Slider(value = activeMat.roughness, onValueChange = { v -> viewModel.updateMaterial(activeMat.id) { it.copy(roughness = v) } }, valueRange = 0f..1f)
        Text("Specular: ${String.format("%.2f", activeMat.specular)}", style = MaterialTheme.typography.labelSmall)
        Slider(value = activeMat.specular, onValueChange = { v -> viewModel.updateMaterial(activeMat.id) { it.copy(specular = v) } }, valueRange = 0f..1f)
        Text("Emission: ${String.format("%.2f", activeMat.emissionStrength)}", style = MaterialTheme.typography.labelSmall)
        Slider(value = activeMat.emissionStrength, onValueChange = { v -> viewModel.updateMaterial(activeMat.id) { it.copy(emissionStrength = v) } }, valueRange = 0f..2f)
    }
}

@Composable
private fun RightModifiersPage3D(
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (primarySelected == null || primarySelected.kind != ObjectKind3D.MESH) {
            Text("Select a mesh to edit modifier settings.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            return
        }
        ModifierStackList3D(primarySelected, viewModel)
    }
}

@Composable
private fun RightVisibilityPage3D(
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel,
    onRequestDeleteConfirm: () -> Unit
) {
    if (primarySelected == null) {
        Text("Select an object.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioSegmentedTab(
            label = if (primarySelected.isVisible) "Visible in Viewport" else "Hidden in Viewport",
            selected = primarySelected.isVisible,
            onClick = { viewModel.updateObjectById3D(primarySelected.id, "Toggled visibility") { it.copy(isVisible = !it.isVisible) } },
            modifier = Modifier.fillMaxWidth()
        )
        StudioSegmentedTab(
            label = if (primarySelected.isLocked) "Transform Locked" else "Transform Unlocked",
            selected = primarySelected.isLocked,
            onClick = { viewModel.updateObjectById3D(primarySelected.id, "Toggled lock") { it.copy(isLocked = !it.isLocked) } },
            modifier = Modifier.fillMaxWidth()
        )
        HorizontalDivider(color = StudioBorderBalancedDark)
        OutlinedButton(
            onClick = onRequestDeleteConfirm,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = StudioSecondaryPanelDark, contentColor = StudioDanger),
            border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp)
        ) {
            Text("Delete ${primarySelected.name}")
        }
    }
}

@Composable
private fun RightRenderViewportPage3D(
    scene: Workspace3DDocument,
    adaptiveConfig: AdaptiveScalabilityConfig,
    worldTelemetry: WorldRenderTelemetry,
    viewModel: WorkspaceViewModel
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Shading Mode", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        ViewportDisplayMode.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { dm ->
                    StudioSegmentedTab(
                        label = dm.label,
                        selected = scene.displayMode == dm,
                        onClick = { viewModel.update3DScene("Display: ${dm.label}") { it.copy(displayMode = dm) } },
                        modifier = Modifier.weight(1f).testTag("display_${dm.name.lowercase()}")
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Camera & View Presets", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ProjectionMode.entries.forEach { pm ->
                StudioSegmentedTab(
                    label = pm.label,
                    selected = scene.camera.projection == pm,
                    onClick = { viewModel.update3DScene("Projection: ${pm.label}") { it.copy(camera = it.camera.copy(projection = pm)) } },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        AxisViewPreset.entries.chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { preset ->
                    PanelActionButton3D(
                        label = preset.label,
                        onClick = { viewModel.setCameraPreset3D(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Guides & Background", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Grid", scene.showGrid, { viewModel.update3DScene { it.copy(showGrid = !it.showGrid) } }, Modifier.weight(1f))
            StudioSegmentedTab("Axes", scene.showAxes, { viewModel.update3DScene { it.copy(showAxes = !it.showAxes) } }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0xFF141414L, 0xFF0A0A0AL, 0xFF1C1C1CL, 0xFF262626L).forEach { bg ->
                val isSel = scene.environment.backgroundArgb == bg
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(bg))
                        .border(if (isSel) 2.dp else 1.dp, if (isSel) StudioPureWhite else StudioButtonIdleBorder, RoundedCornerShape(6.dp))
                        .clickable { viewModel.update3DScene("Updated background") { it.copy(environment = it.environment.copy(backgroundArgb = bg)) } }
                )
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Column(modifier = Modifier.testTag("large_world_settings_section"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Large-World Engine", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                CapabilityBadge(adaptiveConfig.qualityTier.label, tone = BadgeTone.INFO)
            }
            val caps = viewModel.deviceCapabilities
            Text(
                "${caps.totalRamMb} MB RAM • GL ${caps.glEsVersion} • Horizon ${formatCompactMeters(adaptiveConfig.maxRenderDistanceMeters)}",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondaryBalanced
            )
            val lw = scene.largeWorld
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab("Floating Origin", lw.floatingOriginEnabled, {
                    viewModel.update3DScene { it.copy(largeWorld = it.largeWorld.copy(floatingOriginEnabled = !lw.floatingOriginEnabled)) }
                }, Modifier.weight(1f))
                StudioSegmentedTab("Frustum Cull", lw.frustumCullingEnabled, {
                    viewModel.update3DScene { it.copy(largeWorld = it.largeWorld.copy(frustumCullingEnabled = !lw.frustumCullingEnabled)) }
                }, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab("Occlusion", lw.occlusionCullingEnabled, {
                    viewModel.update3DScene { it.copy(largeWorld = it.largeWorld.copy(occlusionCullingEnabled = !lw.occlusionCullingEnabled)) }
                }, Modifier.weight(1f))
                StudioSegmentedTab("Auto LOD", lw.lodEnabled, {
                    viewModel.update3DScene { it.copy(largeWorld = it.largeWorld.copy(lodEnabled = !lw.lodEnabled)) }
                }, Modifier.weight(1f))
            }
            StudioSegmentedTab(
                label = "GPU Instancing",
                selected = lw.gpuInstancingEnabled,
                onClick = { viewModel.update3DScene { it.copy(largeWorld = it.largeWorld.copy(gpuInstancingEnabled = !lw.gpuInstancingEnabled)) } },
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf<Pair<Double?, String>>(
                    null to "Auto",
                    2_500.0 to "2.5km",
                    15_000.0 to "15km",
                    100_000.0 to "100km",
                    500_000.0 to "500km"
                ).forEach { (dist, lbl) ->
                    StudioSegmentedTab(
                        label = lbl,
                        selected = lw.customRenderDistanceMeters == dist,
                        onClick = { viewModel.update3DScene("Horizon: $lbl") { it.copy(largeWorld = it.largeWorld.copy(customRenderDistanceMeters = dist)) } }
                    )
                }
            }
            OutlinedButton(
                onClick = { viewModel.requestManualOriginRebase() },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = StudioButtonIdleFill, contentColor = StudioButtonIdleLabel),
                border = BorderStroke(1.dp, StudioButtonIdleBorder),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 38.dp).testTag("rebase_origin_button")
            ) {
                Icon(Icons.Outlined.MyLocation, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Rebase Origin to Camera", style = MaterialTheme.typography.labelSmall)
            }
            Surface(
                color = StudioButtonIdleFill,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioHairlineBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TelemetryRow("Chunks (Active/Loaded)", "${worldTelemetry.totalActiveChunks} / ${worldTelemetry.loadedChunkCount}")
                    TelemetryRow("Visible / Total Inst.", "${worldTelemetry.visibleInstances} / ${worldTelemetry.totalInstances}", StudioSuccess)
                    TelemetryRow("Culled (Dist/Frustum/Occl)", "${worldTelemetry.culledByDistanceOrChunk}/${worldTelemetry.culledByFrustum}/${worldTelemetry.culledByOcclusion}")
                    TelemetryRow("Batches / Rebases", "${worldTelemetry.instancedBatches} / #${worldTelemetry.rebaseCount}")
                }
            }
        }
    }
}

@Composable
private fun RightAnimationPage3D(
    scene: Workspace3DDocument,
    ui3D: Workspace3DUiState,
    selectedObject: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    var interpolation by remember { mutableStateOf(KeyframeInterpolation.BEZIER) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Frame ${scene.currentFrame} / ${scene.endFrame}", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioIconButton(Icons.Outlined.SkipPrevious, "Start", "tl3d_start", compact = true, onClick = { viewModel.scrubFrame3D(scene.startFrame) })
            StudioIconButton(
                icon = if (ui3D.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                label = if (ui3D.isPlaying) "Pause" else "Play",
                testTag = "tl3d_play",
                selected = ui3D.isPlaying,
                shape = CircleShape,
                compact = true,
                onClick = { viewModel.togglePlayback3D() }
            )
            StudioIconButton(Icons.Outlined.SkipNext, "End", "tl3d_end", compact = true, onClick = { viewModel.scrubFrame3D(scene.endFrame) })
            StudioSegmentedTab("Loop", scene.loopPlayback, { viewModel.update3DScene { it.copy(loopPlayback = !it.loopPlayback) } }, Modifier.weight(1f))
        }
        Slider(
            value = scene.currentFrame.toFloat(),
            onValueChange = { viewModel.scrubFrame3D(it.toInt()) },
            valueRange = scene.startFrame.toFloat()..scene.endFrame.toFloat()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KeyframeInterpolation.entries.forEach { interp ->
                StudioSegmentedTab(interp.label, interpolation == interp, { interpolation = interp }, Modifier.weight(1f))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { viewModel.insertKeyframe3D(interpolation) },
                enabled = selectedObject != null,
                modifier = Modifier.weight(1f).testTag("tl3d_insert_keyframe"),
                shape = RoundedCornerShape(8.dp)
            ) { Text("+ Keyframe", style = MaterialTheme.typography.labelSmall) }
            OutlinedButton(
                onClick = { viewModel.deleteKeyframeAtCurrentFrame3D() },
                enabled = selectedObject != null,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp)
            ) { Text("- Keyframe", style = MaterialTheme.typography.labelSmall) }
        }
        CapabilityBadge("Rigging / IK Planned", tone = BadgeTone.NEUTRAL)
    }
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
                            viewModel.updateSelectedObjects3D("Rotate ${ui3D.axisConstraint.label}") { obj ->
                                val next = when (ui3D.axisConstraint) {
                                    AxisConstraint3D.X -> obj.transform.copy(rotX = deg)
                                    AxisConstraint3D.Z -> obj.transform.copy(rotZ = deg)
                                    else -> obj.transform.copy(rotY = deg)
                                }
                                obj.copy(transform = next)
                            }
                        },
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
                            viewModel.stretchSelected3D(targetAxis, s.toDouble())
                        },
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
                        onValueChange = { v -> viewModel.stretchSelected3D(axis, v.toDouble()) },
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
                        onValueChange = { v -> viewModel.setUniformThickness3D(v.toDouble()) },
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
                        onValueChange = { v -> viewModel.setTaperSelected3D(v) },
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
                        onValueChange = { v -> viewModel.setExtrudeOffsetSelected3D(v) },
                        valueRange = -0.5f..1.25f,
                        modifier = Modifier.weight(1f).height(26.dp).testTag("op_extrude_slider")
                    )
                    Text(String.format("%.2f", curExt), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite)
                    OpStepButton("+0.12", "op_extrude_step") { viewModel.setExtrudeOffsetSelected3D(curExt + 0.12f) }
                    OpStepButton("Reset", "op_extrude_reset") { viewModel.setExtrudeOffsetSelected3D(0f) }
                }
                BottomOp3D.INSET, BottomOp3D.BEVEL -> {
                    CapabilityBadge("Preview", tone = BadgeTone.WARNING)
                    Text(
                        "${op.label} topology preview UI only — full edge-loop engine planned.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondaryBalanced,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                BottomOp3D.PROPORTIONAL -> {
                    Text("Radius ${String.format("%.1fm", ui3D.proportionalRadius)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Slider(
                        value = ui3D.proportionalRadius.coerceIn(0.2f, 5.0f),
                        onValueChange = { r -> viewModel.setProportionalEditing(true, r) },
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
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioHairlineBorder),
        modifier = Modifier.testTag("bottom_context_toolbar")
    ) {
        LazyRow(
            modifier = Modifier
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                        .defaultMinSize(minWidth = 38.dp, minHeight = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .hoverable(interactionSource = interactionSource)
                        .focusable(interactionSource = interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current
                        ) { viewModel.selectBottomOp3D(op) }
                        .testTag("bottom_op_${op.name.lowercase()}"),
                    color = btnBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, btnBorder)
                ) {
                    if (metrics.alwaysShowIconLabels) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                            modifier = Modifier.size(38.dp),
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
    BottomOp3D.PROPORTIONAL -> Icons.Outlined.BlurOn
    BottomOp3D.SYMMETRY_SCALE -> Icons.Outlined.Flip
    BottomOp3D.AXIS_CONSTRAINT -> Icons.Outlined.Straighten
    BottomOp3D.SNAP -> Icons.Outlined.Grid4x4
    BottomOp3D.FOCUS -> Icons.Outlined.FilterCenterFocus
    BottomOp3D.FRAME_ALL -> Icons.Outlined.CropFree
}

// =========================================================================
// SHARED PANEL COMPONENTS & HELPERS
// =========================================================================

@Composable
private fun PanelNavHeader3D(
    title: String,
    showBack: Boolean,
    backTestTag: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(StudioPanelCharcoal)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showBack) {
            val interactionSource = remember { MutableInteractionSource() }
            val isHovered by interactionSource.collectIsHoveredAsState()
            val isFocused by interactionSource.collectIsFocusedAsState()
            val isHoverOrFocus = isHovered || isFocused
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isHoverOrFocus) StudioButtonHoverFill else StudioButtonIdleFill)
                    .border(
                        1.dp,
                        if (isHoverOrFocus) StudioButtonHoverBorder else StudioButtonIdleBorder,
                        RoundedCornerShape(6.dp)
                    )
                    .hoverable(interactionSource = interactionSource)
                    .focusable(interactionSource = interactionSource)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onBack
                    )
                    .testTag(backTestTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = if (isHoverOrFocus) StudioPureWhite else StudioButtonIdleLabel,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = StudioTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
    HorizontalDivider(color = StudioHairlineBorder)
}

@Composable
private fun PanelCategoryRow3D(
    icon: ImageVector,
    title: String,
    testTag: String,
    trailingCount: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHoverOrFocus = enabled && (isHovered || isFocused)

    val rowBg = when {
        !enabled -> StudioPanelCharcoal
        isHoverOrFocus -> StudioButtonHoverFill
        else -> StudioButtonIdleFill
    }
    val rowBorder = when {
        !enabled -> StudioHairlineBorder
        isHoverOrFocus -> StudioButtonHoverBorder
        else -> StudioButtonIdleBorder
    }
    val labelTint = when {
        !enabled -> StudioDisabledBalanced
        isHoverOrFocus -> StudioPureWhite
        else -> StudioTextPrimary
    }
    val iconTint = when {
        !enabled -> StudioDisabledBalanced
        isHoverOrFocus -> StudioPureWhite
        else -> StudioButtonIdleLabel
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick
            )
            .testTag(testTag),
        color = rowBg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, rowBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = labelTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailingCount != null) {
                Text(
                    text = trailingCount,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) StudioTextSecondaryBalanced else StudioDisabledBalanced
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = if (enabled) StudioTextSecondaryBalanced else StudioDisabledBalanced,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun PanelActionButton3D(
    label: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHoverOrFocus = isHovered || isFocused

    OutlinedButton(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isHoverOrFocus) StudioButtonHoverFill else StudioButtonIdleFill,
            contentColor = if (isHoverOrFocus) StudioPureWhite else StudioButtonIdleLabel
        ),
        border = BorderStroke(1.dp, if (isHoverOrFocus) StudioButtonHoverBorder else StudioButtonIdleBorder),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        modifier = modifier.defaultMinSize(minHeight = 38.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ModifierStackList3D(
    primarySelected: SceneObject3D,
    viewModel: WorkspaceViewModel
) {
    if (primarySelected.modifiers.isEmpty()) {
        Text("No modifiers applied.", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        return
    }
    primarySelected.modifiers.forEach { mod ->
        Surface(
            color = StudioSecondaryPanelDark,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, StudioBorderBalancedDark)
        ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(mod.type.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                        if (!mod.type.isPreviewInteractive) CapabilityBadge("Planned", tone = BadgeTone.NEUTRAL)
                    }
                    Row {
                        IconButton(onClick = { viewModel.toggleModifierEnabled3D(mod.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(if (mod.enabled) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, "Toggle Modifier", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { viewModel.moveModifier3D(mod.id, true) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.KeyboardArrowUp, "Move Up", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { viewModel.applyOrRemoveModifier3D(mod.id, apply = false) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Close, "Remove", modifier = Modifier.size(16.dp), tint = StudioDanger)
                        }
                    }
                }
                if (mod.type == ModifierType.MIRROR || mod.type == ModifierType.ARRAY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("X", "Y", "Z").forEach { ax ->
                            StudioSegmentedTab(ax, mod.axis == ax, { viewModel.updateModifier3D(mod.id) { it.copy(axis = ax) } })
                        }
                    }
                }
                if (mod.type == ModifierType.ARRAY) {
                    Text("Count: ${mod.paramInt}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Slider(value = mod.paramInt.toFloat(), onValueChange = { v -> viewModel.updateModifier3D(mod.id) { it.copy(paramInt = v.toInt()) } }, valueRange = 1f..5f)
                }
                OutlinedButton(
                    onClick = { viewModel.applyOrRemoveModifier3D(mod.id, apply = true) },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 34.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Apply", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AxisConstraintPills3D(
    selected: AxisConstraint3D,
    includeAll: Boolean,
    onSelect: (AxisConstraint3D) -> Unit
) {
    val entries = if (includeAll) AxisConstraint3D.entries else listOf(AxisConstraint3D.X, AxisConstraint3D.Y, AxisConstraint3D.Z)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        entries.forEach { ax ->
            val isSel = selected == ax
            val interactionSource = remember { MutableInteractionSource() }
            val isHovered by interactionSource.collectIsHoveredAsState()
            val isFocused by interactionSource.collectIsFocusedAsState()
            val isHoverOrFocus = isHovered || isFocused

            val textColor = when {
                isSel -> StudioSelectedOnWhite
                ax == AxisConstraint3D.X -> AxisXColor
                ax == AxisConstraint3D.Y -> AxisYColor
                ax == AxisConstraint3D.Z -> AxisZColor
                isHoverOrFocus -> StudioPureWhite
                else -> StudioButtonIdleLabel
            }
            val bg = when {
                isSel -> StudioPureWhite
                isHoverOrFocus -> StudioButtonHoverFill
                else -> StudioButtonIdleFill
            }
            val border = when {
                isSel -> StudioPureWhite
                isHoverOrFocus -> StudioButtonHoverBorder
                else -> StudioButtonIdleBorder
            }
            Surface(
                modifier = Modifier
                    .defaultMinSize(minWidth = 30.dp, minHeight = 30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .hoverable(interactionSource = interactionSource)
                    .focusable(interactionSource = interactionSource)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current
                    ) { onSelect(ax) }
                    .testTag("axis_constraint_${ax.name.lowercase()}"),
                color = bg,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, border)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(ax.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = textColor)
                }
            }
        }
    }
}

@Composable
private fun OpStepButton(label: String, testTag: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHoverOrFocus = isHovered || isFocused

    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 30.dp)
            .clip(RoundedCornerShape(6.dp))
            .hoverable(interactionSource = interactionSource)
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .testTag(testTag),
        color = if (isHoverOrFocus) StudioButtonHoverFill else StudioButtonIdleFill,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (isHoverOrFocus) StudioButtonHoverBorder else StudioButtonIdleBorder)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isHoverOrFocus) StudioPureWhite else StudioButtonIdleLabel
            )
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String, valueColor: Color = StudioPureWhite) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = valueColor, maxLines = 1)
    }
}

@Composable
private fun DoubleTransformEditor(
    objectId: String,
    prefix: String,
    x: Double,
    y: Double,
    z: Double,
    minVal: Double,
    quickSteps: List<Pair<Double, String>>,
    onApply: (Double, Double, Double) -> Unit
) {
    var xText by remember(objectId, x) { mutableStateOf(formatEditableDouble(x)) }
    var yText by remember(objectId, y) { mutableStateOf(formatEditableDouble(y)) }
    var zText by remember(objectId, z) { mutableStateOf(formatEditableDouble(z)) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AxisNumericField("X", AxisXColor, xText, "${prefix}_x_input") { raw ->
            xText = raw
            raw.toDoubleOrNull()?.let { parsed ->
                if (parsed.isFinite() && parsed >= minVal) onApply(parsed, y, z)
            }
        }
        AxisNumericField("Y", AxisYColor, yText, "${prefix}_y_input") { raw ->
            yText = raw
            raw.toDoubleOrNull()?.let { parsed ->
                if (parsed.isFinite() && parsed >= minVal) onApply(x, parsed, z)
            }
        }
        AxisNumericField("Z", AxisZColor, zText, "${prefix}_z_input") { raw ->
            zText = raw
            raw.toDoubleOrNull()?.let { parsed ->
                if (parsed.isFinite() && parsed >= minVal) onApply(x, y, parsed)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            quickSteps.forEach { (delta, label) ->
                OutlinedButton(
                    onClick = {
                        if (prefix == "scale") {
                            onApply((x + delta).coerceAtLeast(minVal), (y + delta).coerceAtLeast(minVal), (z + delta).coerceAtLeast(minVal))
                        } else {
                            onApply(x + delta, y, z)
                        }
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 28.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = StudioButtonIdleFill, contentColor = StudioButtonIdleLabel),
                    border = BorderStroke(1.dp, StudioButtonIdleBorder),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
                ) {
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AxisNumericField(
    axisLabel: String,
    axisColor: Color,
    text: String,
    testTag: String,
    onTextChange: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(axisLabel, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = axisColor, modifier = Modifier.width(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, color = StudioPureWhite),
            modifier = Modifier.weight(1f).testTag(testTag)
        )
    }
}

@Composable
private fun RotationAxisSliders(
    x: Float,
    y: Float,
    z: Float,
    onChange: (Float, Float, Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AxisSingleSlider("Rot X", AxisXColor, x, -180f..180f) { onChange(it, y, z) }
        AxisSingleSlider("Rot Y", AxisYColor, y, -180f..180f) { onChange(x, it, z) }
        AxisSingleSlider("Rot Z", AxisZColor, z, -180f..180f) { onChange(x, y, it) }
    }
}

@Composable
private fun AxisSingleSlider(label: String, color: Color, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.width(42.dp))
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f).height(26.dp))
        Text("${value.roundToInt()}°", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite, modifier = Modifier.width(38.dp))
    }
}

private fun axisUnitVector(axis: AxisConstraint3D): Triple<Double, Double, Double> = when (axis) {
    AxisConstraint3D.X -> Triple(1.0, 0.0, 0.0)
    AxisConstraint3D.Y -> Triple(0.0, 1.0, 0.0)
    AxisConstraint3D.Z -> Triple(0.0, 0.0, 1.0)
    AxisConstraint3D.ALL -> Triple(1.0, 1.0, 1.0)
}

private fun nudgeAxisTransform(
    vm: WorkspaceViewModel,
    tool: TransformTool3D,
    dx: Double,
    dy: Double,
    dz: Double,
    moveStepMeters: Double
) {
    vm.updateSelectedObjects3D("${tool.label} Nudge") { obj ->
        val t = obj.transform
        val next = when (tool) {
            TransformTool3D.MOVE -> t.copy(
                locX = t.locX + dx * moveStepMeters,
                locY = t.locY + dy * moveStepMeters,
                locZ = t.locZ + dz * moveStepMeters
            )
            TransformTool3D.ROTATE -> t.copy(
                rotX = t.rotX + (dx * 15.0).toFloat(),
                rotY = t.rotY + (dy * 15.0).toFloat(),
                rotZ = t.rotZ + (dz * 15.0).toFloat()
            )
            TransformTool3D.SCALE -> t.copy(
                scaleX = (t.scaleX + dx * 0.1).coerceAtLeast(0.001),
                scaleY = (t.scaleY + dy * 0.1).coerceAtLeast(0.001),
                scaleZ = (t.scaleZ + dz * 0.1).coerceAtLeast(0.001)
            )
            TransformTool3D.SELECT -> t
        }
        obj.copy(transform = next)
    }
}

private fun formatCompactMeters(meters: Double): String {
    val absM = abs(meters)
    val sign = if (meters < 0) "-" else ""
    return when {
        absM >= 1_000.0 -> "${sign}${String.format("%.1fkm", absM / 1_000.0)}"
        absM >= 10.0 -> "${sign}${String.format("%.0fm", absM)}"
        else -> "${sign}${String.format("%.1fm", absM)}"
    }
}

private fun formatEditableDouble(value: Double): String {
    if (!value.isFinite()) return "0"
    val rounded = kotlin.math.round(value * 1000.0) / 1000.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}
