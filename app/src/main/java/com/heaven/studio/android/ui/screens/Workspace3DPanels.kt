package com.heaven.studio.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.AdaptiveScalabilityConfig
import com.heaven.studio.android.engine3d.PrimitiveMeshGenerator
import com.heaven.studio.android.engine3d.WorldRenderTelemetry
import com.heaven.studio.android.ui.components.BadgeTone
import com.heaven.studio.android.ui.components.CapabilityBadge
import com.heaven.studio.android.ui.components.StudioIconButton
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.theme.AxisXColor
import com.heaven.studio.android.ui.theme.AxisYColor
import com.heaven.studio.android.ui.theme.AxisZColor
import com.heaven.studio.android.ui.theme.StudioBorderBalancedDark
import com.heaven.studio.android.ui.theme.StudioButtonHoverBorder
import com.heaven.studio.android.ui.theme.StudioButtonHoverFill
import com.heaven.studio.android.ui.theme.StudioButtonIdleBorder
import com.heaven.studio.android.ui.theme.StudioButtonIdleFill
import com.heaven.studio.android.ui.theme.StudioButtonIdleLabel
import com.heaven.studio.android.ui.theme.StudioDanger
import com.heaven.studio.android.ui.theme.StudioDisabledBalanced
import com.heaven.studio.android.ui.theme.StudioHairlineBorder
import com.heaven.studio.android.ui.theme.StudioPanelCharcoal
import com.heaven.studio.android.ui.theme.StudioPureWhite
import com.heaven.studio.android.ui.theme.StudioSecondaryPanelDark
import com.heaven.studio.android.ui.theme.StudioSelectedOnWhite
import com.heaven.studio.android.ui.theme.StudioSelectedTintFill
import com.heaven.studio.android.ui.theme.StudioSuccess
import com.heaven.studio.android.ui.theme.StudioSurfaceNearBlack
import com.heaven.studio.android.ui.theme.StudioTextPrimary
import com.heaven.studio.android.ui.theme.StudioTextSecondaryBalanced
import com.heaven.studio.android.ui.viewmodel.Workspace3DUiState
import com.heaven.studio.android.ui.viewmodel.WorkspaceViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

// =========================================================================
// LEFT SIDE PANEL — Dynamic In-Panel Navigation (Creation & Scene Structure)
// =========================================================================

@Composable
internal fun LeftPanelContainer3D(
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
                        LeftPanelPage3D.PROCEDURAL_CREATE -> LeftProceduralCreatePage3D(primarySelected, viewModel)
                        LeftPanelPage3D.CURVE_SPLINE -> LeftCurveSplinePage3D(primarySelected, viewModel)
                        LeftPanelPage3D.CHARACTER_STUDIO -> LeftCharacterStudioPage3D(viewModel)
                        LeftPanelPage3D.VEHICLE_STUDIO -> LeftVehicleStudioPage3D(viewModel)
                        LeftPanelPage3D.ENVIRONMENT_STUDIO -> LeftEnvironmentStudioPage3D(viewModel)
                        LeftPanelPage3D.SCENE_HIERARCHY -> LeftSceneHierarchyPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.OBJECT_SELECTION -> LeftObjectSelectionPage3D(scene, selectedObjects, viewModel)
                        LeftPanelPage3D.EDIT_MODE -> LeftEditModePage3D(ui3D, scene, primarySelected, viewModel)
                        LeftPanelPage3D.MESH_EDITING -> LeftMeshEditingPage3D(ui3D, primarySelected, viewModel)
                        LeftPanelPage3D.BOOLEAN_HARD_SURFACE -> LeftBooleanHardSurfacePage3D(ui3D, scene, primarySelected, viewModel)
                        LeftPanelPage3D.SCULPTING -> LeftSculptingPage3D(ui3D, primarySelected, viewModel)
                        LeftPanelPage3D.MODIFIERS -> LeftModifiersPage3D(primarySelected, viewModel)
                        LeftPanelPage3D.RETOPOLOGY_CLEANUP -> LeftRetopologyCleanupPage3D(primarySelected, viewModel)
                        LeftPanelPage3D.SKELETON_STUDIO -> LeftSkeletonStudioPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.RIGGING_STUDIO -> LeftRiggingStudioPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.IK_CONSTRAINTS_STUDIO -> LeftIkConstraintsStudioPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.RIG_VALIDATION_POSE -> LeftRigValidationPosePage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.UV_UNWRAP_STUDIO -> LeftUvUnwrapStudioPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.UV_SEAMS_ISLANDS -> LeftUvSeamsIslandsPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.UV_PACK_DENSITY -> LeftUvPackDensityPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.UV_VALIDATION_PREP -> LeftUvValidationPrepPage3D(ui3D, scene, viewModel)
                        LeftPanelPage3D.OBJECT_ORGANIZATION -> LeftOrganizationPage3D(ui3D, selectedObjects, viewModel, onRequestDeleteConfirm)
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
            title = "Primitives (14)",
            testTag = "left_cat_primitive_shapes",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PRIMITIVE_SHAPES) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AutoFixHigh,
            title = "Procedural & Array",
            testTag = "left_cat_procedural_create",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PROCEDURAL_CREATE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Timeline,
            title = "Curves & Splines",
            testTag = "left_cat_curve_spline",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.CURVE_SPLINE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AccessibilityNew,
            title = "Character Studio",
            testTag = "left_cat_character_studio",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.CHARACTER_STUDIO) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.DirectionsCar,
            title = "Vehicle Studio",
            testTag = "left_cat_vehicle_studio",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.VEHICLE_STUDIO) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Park,
            title = "Environment Studio",
            testTag = "left_cat_environment_studio",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.ENVIRONMENT_STUDIO) }
        )
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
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
            icon = Icons.Outlined.JoinInner,
            title = "Boolean & Hard Surface",
            enabled = isMesh,
            testTag = "left_cat_boolean_hs",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.BOOLEAN_HARD_SURFACE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Gesture,
            title = "Sculpting (19)",
            enabled = isMesh,
            testTag = "left_cat_sculpting",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.SCULPTING) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Layers,
            title = "Modifiers (15)",
            trailingCount = if (primarySelected != null && isMesh && primarySelected.modifiers.isNotEmpty()) "${primarySelected.modifiers.size}" else null,
            enabled = isMesh,
            testTag = "left_cat_modifiers",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.MODIFIERS) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AutoAwesomeMosaic,
            title = "Retopo & Cleanup",
            enabled = isMesh,
            testTag = "left_cat_retopology",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.RETOPOLOGY_CLEANUP) }
        )
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        val boneTotal = scene.objects.firstOrNull { it.kind == ObjectKind3D.ARMATURE }?.armatureData?.bones?.size
        PanelCategoryRow3D(
            icon = Icons.Outlined.Accessibility,
            title = "Skeleton & Bones",
            trailingCount = boneTotal?.let { "$it" },
            testTag = "left_cat_skeleton_studio",
            onClick = {
                viewModel.set3DMode(Mode3D.SKELETON)
                viewModel.navigateLeft3D(LeftPanelPage3D.SKELETON_STUDIO)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Brush,
            title = "Rigging & Weights",
            testTag = "left_cat_rigging_studio",
            onClick = {
                viewModel.set3DMode(Mode3D.RIGGING)
                viewModel.navigateLeft3D(LeftPanelPage3D.RIGGING_STUDIO)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Hub,
            title = "IK / FK & Constraints",
            testTag = "left_cat_ik_constraints",
            onClick = {
                viewModel.set3DMode(Mode3D.SKELETON)
                viewModel.navigateLeft3D(LeftPanelPage3D.IK_CONSTRAINTS_STUDIO)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.VerifiedUser,
            title = "Validation & Pose Test",
            testTag = "left_cat_rig_validation",
            onClick = {
                viewModel.set3DMode(Mode3D.RIGGING)
                viewModel.navigateLeft3D(LeftPanelPage3D.RIG_VALIDATION_POSE)
            }
        )
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        Text("UV MAPPING", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced, modifier = Modifier.padding(horizontal = 4.dp))
        PanelCategoryRow3D(
            icon = Icons.Outlined.Texture,
            title = "UV Unwrap Studio",
            testTag = "left_cat_uv_unwrap_studio",
            onClick = {
                viewModel.set3DMode(Mode3D.UV_EDIT)
                viewModel.navigateLeft3D(LeftPanelPage3D.UV_UNWRAP_STUDIO)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.ContentCut,
            title = "Seams & Islands",
            testTag = "left_cat_uv_seams_islands",
            onClick = {
                viewModel.set3DMode(Mode3D.UV_EDIT)
                viewModel.navigateLeft3D(LeftPanelPage3D.UV_SEAMS_ISLANDS)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.GridView,
            title = "UV Pack & Density",
            testTag = "left_cat_uv_pack_density",
            onClick = {
                viewModel.set3DMode(Mode3D.UV_EDIT)
                viewModel.navigateLeft3D(LeftPanelPage3D.UV_PACK_DENSITY)
            }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.FactCheck,
            title = "UV Validation & Prep",
            testTag = "left_cat_uv_validation_prep",
            onClick = {
                viewModel.set3DMode(Mode3D.UV_EDIT)
                viewModel.navigateLeft3D(LeftPanelPage3D.UV_VALIDATION_PREP)
            }
        )
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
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
            title = "Primitives (14 Shapes)",
            testTag = "left_sub_primitives",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PRIMITIVE_SHAPES) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AutoFixHigh,
            title = "Procedural, Lathe & Array",
            testTag = "left_sub_procedural",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.PROCEDURAL_CREATE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Timeline,
            title = "Curves & Splines",
            testTag = "left_sub_curves",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.CURVE_SPLINE) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.AccessibilityNew,
            title = "Human Character Studio",
            testTag = "left_sub_character",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.CHARACTER_STUDIO) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.DirectionsCar,
            title = "Sports Hypercar Studio",
            testTag = "left_sub_vehicle",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.VEHICLE_STUDIO) }
        )
        PanelCategoryRow3D(
            icon = Icons.Outlined.Park,
            title = "Environment Studio",
            testTag = "left_sub_environment",
            onClick = { viewModel.navigateLeft3D(LeftPanelPage3D.ENVIRONMENT_STUDIO) }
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
    var width by remember(primitive) { mutableStateOf(primitive.defaultParamA) }
    var height by remember(primitive) { mutableStateOf(primitive.defaultParamA) }
    var depth by remember(primitive) { mutableStateOf(primitive.defaultParamA) }
    var innerRadius by remember(primitive) { mutableStateOf(primitive.defaultParamA * 0.55f) }
    var rings by remember(primitive) { mutableStateOf(12) }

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
            Slider(
                value = paramA.coerceIn(0.25f, 50f),
                onValueChange = {
                    paramA = it
                    width = it; height = it; depth = it
                    innerRadius = (it * 0.55f).coerceAtMost(it - 0.05f)
                },
                valueRange = 0.25f..50f
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1f to "1m", 5f to "5m", 25f to "25m", 100f to "100m").forEach { (sz, lbl) ->
                    StudioSegmentedTab(
                        label = lbl,
                        selected = abs(paramA - sz) < 0.05f,
                        onClick = {
                            paramA = sz; width = sz; height = sz; depth = sz
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text("${primitive.paramBLabel}: $paramB", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Slider(value = paramB.toFloat(), onValueChange = { paramB = it.toInt() }, valueRange = 1f..32f)

            if (primitive == PrimitiveType.CUBE || primitive == PrimitiveType.PLANE || primitive == PrimitiveType.GRID) {
                Text("Width / Height / Depth", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                Text("W: ${String.format("%.2fm", width)}  H: ${String.format("%.2fm", height)}  D: ${String.format("%.2fm", depth)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
                Slider(value = width.coerceIn(0.2f, 20f), onValueChange = { width = it }, valueRange = 0.2f..20f)
                Slider(value = height.coerceIn(0.2f, 20f), onValueChange = { height = it }, valueRange = 0.2f..20f)
                Slider(value = depth.coerceIn(0.2f, 20f), onValueChange = { depth = it }, valueRange = 0.2f..20f)
            }
            if (primitive == PrimitiveType.TUBE || primitive == PrimitiveType.TORUS) {
                Text("Inner / Minor Radius: ${String.format("%.2fm", innerRadius)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
                Slider(value = innerRadius.coerceIn(0.05f, 10f), onValueChange = { innerRadius = it }, valueRange = 0.05f..10f)
            }
            if (primitive == PrimitiveType.UV_SPHERE || primitive == PrimitiveType.TORUS) {
                Text("Rings: $rings", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
                Slider(value = rings.toFloat(), onValueChange = { rings = it.toInt() }, valueRange = 4f..32f)
            }
        }

        Button(
            onClick = {
                val params = PrimitiveParams(
                    width = width,
                    height = height,
                    depth = depth,
                    radius = paramA,
                    innerRadius = innerRadius,
                    segments = paramB,
                    rings = rings,
                    resolution = paramB,
                    subdivisions = paramB,
                    sides = paramB.coerceAtLeast(3)
                )
                viewModel.addPrimitive3D(primitive, paramA, paramB, params)
            },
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
                            ObjectKind3D.CURVE -> Icons.Outlined.Timeline
                            ObjectKind3D.MESH -> Icons.Outlined.ViewInAr
                            ObjectKind3D.ARMATURE -> Icons.Outlined.AccessibilityNew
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
                        val parentTag = if (obj.parentId != null) " · Child" else ""
                        Text("${obj.kind.label}$parentTag", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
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
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab(
                label = if (ui3D.boxSelectMode) "Box Select: ON" else "Box Select: OFF",
                selected = ui3D.boxSelectMode,
                onClick = { viewModel.toggleBoxSelectMode3D() },
                modifier = Modifier.weight(1f).testTag("edit_box_select_toggle")
            )
            StudioSegmentedTab(
                label = "Select All",
                selected = false,
                onClick = { viewModel.selectAllComponents3D() },
                modifier = Modifier.weight(1f)
            )
        }
        Text("Topology Selection", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Edge Loop", onClick = { viewModel.selectEdgeLoop3D() }, modifier = Modifier.weight(1f))
            PanelActionButton3D("Edge Ring", onClick = { viewModel.selectEdgeRing3D() }, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Linked", onClick = { viewModel.selectLinked3D() }, modifier = Modifier.weight(1f))
            PanelActionButton3D("Grow", onClick = { viewModel.growSelection3D() }, modifier = Modifier.weight(1f))
            PanelActionButton3D("Shrink", onClick = { viewModel.shrinkSelection3D() }, modifier = Modifier.weight(1f))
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
            val diag = remember(selected) { viewModel.inspectMeshDiagnostics3D(selected) }
            if (diag != null) {
                Surface(
                    color = StudioSecondaryPanelDark,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderBalancedDark)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Mesh Diagnostics", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                        Text("Selected: ${ui3D.selectedVertices.size}v / ${ui3D.selectedEdges.size}e / ${ui3D.selectedFaces.size}f", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
                        Text("Verts: ${diag.vertices} • Edges: ${diag.edges} • Faces: ${diag.faces}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                        Text("Non-Manifold: ${diag.nonManifoldEdges} • Holes: ${diag.holeBoundaryEdges}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    }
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
        Text("Tool Amount: ${String.format("%.2f", ui3D.editAmount)} · Cuts: ${ui3D.editSegments}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
        Slider(value = ui3D.editAmount.coerceIn(-1f, 1.5f), onValueChange = { viewModel.updateEditToolParams(amount = it) }, valueRange = -1f..1.5f)
        Slider(value = ui3D.editSegments.toFloat(), onValueChange = { viewModel.updateEditToolParams(segments = it.toInt()) }, valueRange = 1f..6f)

        Text("Mesh & Topology Operations", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        EditTool3D.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { tool ->
                    PanelActionButton3D(
                        label = tool.label,
                        onClick = { viewModel.triggerEditTool(tool) },
                        modifier = Modifier.weight(1f).testTag("edit_tool_${tool.name.lowercase()}")
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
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
            Text("Sculpt Brushes (${SculptBrushType.entries.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            CapabilityBadge("Live", tone = BadgeTone.SUCCESS)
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
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Brush Radius: ${String.format("%.2f", ui3D.sculptBrushSize)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
        Slider(value = ui3D.sculptBrushSize, onValueChange = { viewModel.updateSculptSettings(size = it) }, valueRange = 0.1f..1.5f)
        Text("Strength: ${String.format("%.2f", ui3D.sculptBrushStrength)}", style = MaterialTheme.typography.labelSmall, color = StudioPureWhite)
        Slider(value = ui3D.sculptBrushStrength, onValueChange = { viewModel.updateSculptSettings(strength = it) }, valueRange = 0.05f..1.0f)

        Text("Falloff Curve", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SculptFalloffType.entries.forEach { fo ->
                StudioSegmentedTab(
                    label = fo.label,
                    selected = ui3D.sculptFalloff == fo,
                    onClick = { viewModel.updateSculptSettings(falloff = fo) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text("Symmetry Axes", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Sym X", ui3D.sculptSymmetryX, { viewModel.updateSculptSettings(symX = !ui3D.sculptSymmetryX) }, Modifier.weight(1f))
            StudioSegmentedTab("Sym Y", ui3D.sculptSymmetryY, { viewModel.updateSculptSettings(symY = !ui3D.sculptSymmetryY) }, Modifier.weight(1f))
            StudioSegmentedTab("Sym Z", ui3D.sculptSymmetryZ, { viewModel.updateSculptSettings(symZ = !ui3D.sculptSymmetryZ) }, Modifier.weight(1f))
        }

        StudioSegmentedTab(
            label = if (ui3D.sculptDyntopo) "Dyntopo Dynamic Subdiv: ON" else "Dyntopo Dynamic Subdiv: OFF",
            selected = ui3D.sculptDyntopo,
            onClick = { viewModel.updateSculptSettings(dyntopo = !ui3D.sculptDyntopo) },
            modifier = Modifier.fillMaxWidth()
        )
        if (ui3D.sculptDyntopo) {
            Text("Dyntopo Detail Size: ${String.format("%.2f", ui3D.sculptDyntopoDetail)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(value = ui3D.sculptDyntopoDetail, onValueChange = { viewModel.updateSculptSettings(dyntopoDetail = it) }, valueRange = 0.05f..0.4f)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Invert Mask", onClick = { viewModel.applySculptMaskAction("INVERT") }, modifier = Modifier.weight(1f))
            PanelActionButton3D("Smooth Mask", onClick = { viewModel.applySculptMaskAction("SMOOTH") }, modifier = Modifier.weight(1f))
            PanelActionButton3D("Clear", onClick = { viewModel.applySculptMaskAction("CLEAR") }, modifier = Modifier.weight(1f))
        }

        Text("Voxel Remesh Resolution: ${ui3D.sculptVoxelResolution}^3", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        Slider(value = ui3D.sculptVoxelResolution.toFloat(), onValueChange = { viewModel.updateSculptSettings(voxelRes = it.toInt()) }, valueRange = 8f..24f)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelActionButton3D("Voxel Remesh", onClick = { viewModel.applySculptVoxelRemesh3D() }, modifier = Modifier.weight(1f))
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
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 38.dp)
            ) {
                Text("Stroke", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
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
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Active Stack (${primarySelected.modifiers.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        ModifierStackList3D(primarySelected, viewModel)
    }
}

@Composable
private fun LeftOrganizationPage3D(
    ui3D: Workspace3DUiState,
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
        PanelActionButton3D("Origin to Geometry", Icons.Outlined.CenterFocusWeak, { viewModel.setOriginToGeometry3D() }, Modifier.fillMaxWidth())
        PanelActionButton3D(
            label = if (ui3D.isolatedObjectIds.isNotEmpty()) "Exit Isolate View" else "Isolate Selected",
            icon = Icons.Outlined.Visibility,
            onClick = { viewModel.toggleIsolateSelected3D() },
            modifier = Modifier.fillMaxWidth()
        )
        PanelActionButton3D("Separate Loose Parts", Icons.Outlined.CallSplit, { viewModel.separateLooseParts3D() }, Modifier.fillMaxWidth())

        if (selectedObjects.size > 1) {
            HorizontalDivider(color = StudioBorderBalancedDark)
            Text("Multi-Object Hierarchy & Join", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            PanelActionButton3D("Group (${selectedObjects.size})", Icons.Outlined.FolderOpen, { viewModel.groupSelected3D() }, Modifier.fillMaxWidth())
            PanelActionButton3D("Parent to Active", Icons.Outlined.AccountTree, { viewModel.parentSelectedToActive3D() }, Modifier.fillMaxWidth())
            PanelActionButton3D("Join (Preserve Parts)", Icons.Outlined.MergeType, { viewModel.joinSelected3D(preserveCompound = true) }, Modifier.fillMaxWidth())
            PanelActionButton3D("Merge Meshes", Icons.Outlined.Layers, { viewModel.joinSelected3D(preserveCompound = false) }, Modifier.fillMaxWidth())
        }
        PanelActionButton3D("Ungroup / Unjoin Compound", Icons.Outlined.FolderOff, { viewModel.ungroupSelected3D() }, Modifier.fillMaxWidth())
        PanelActionButton3D("Clear Parent", Icons.Outlined.LinkOff, { viewModel.unparentSelected3D() }, Modifier.fillMaxWidth())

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
internal fun RightPanelContainer3D(
    width: Dp,
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    settings: AppSettings,
    primarySelected: SceneObject3D?,
    adaptiveConfig: AdaptiveScalabilityConfig,
    reducedMotion: Boolean,
    viewModel: WorkspaceViewModel,
    onUpdateSetting: ((AppSettings) -> AppSettings) -> Unit,
    onRequestDeleteConfirm: () -> Unit
) {
    val page = ui3D.currentRightPage
    val isSubPage = ui3D.rightNavStack.size > 1
    val context = androidx.compose.ui.platform.LocalContext.current
    val aiState by viewModel.aiCreate.collectAsStateWithLifecycle()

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
                        RightPanelPage3D.BONE_RIG_PROPERTIES -> RightBoneRigPropertiesPage3D(ui3D, scene, viewModel)
                        RightPanelPage3D.UV_PROPERTIES -> RightUvPropertiesPage3D(ui3D, scene, viewModel)
                        RightPanelPage3D.VISIBILITY -> RightVisibilityPage3D(primarySelected, viewModel, onRequestDeleteConfirm)
                        RightPanelPage3D.RENDER_VIEWPORT -> RightRenderViewportPage3D(
                            scene = scene,
                            settings = settings,
                            adaptiveConfig = adaptiveConfig,
                            viewModel = viewModel,
                            onUpdateSetting = onUpdateSetting
                        )
                        RightPanelPage3D.ANIMATION -> RightAnimationPage3D(scene, ui3D, primarySelected, viewModel)
                        RightPanelPage3D.AI_CREATE -> com.heaven.studio.android.ui.components.AiCreatePanel(
                            is3D = true,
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
                            onInsertPrimary = { viewModel.applyGeneratedAiAssetToWorkspace(is3D = true) }
                        )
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
            if (primarySelected.kind == ObjectKind3D.MESH || primarySelected.kind == ObjectKind3D.CURVE) {
                PanelCategoryRow3D(
                    icon = Icons.Outlined.Palette,
                    title = "Material",
                    trailingCount = if (scene.materials.isNotEmpty()) "${scene.materials.size}" else null,
                    testTag = "right_cat_material",
                    onClick = { viewModel.navigateRight3D(RightPanelPage3D.MATERIAL) }
                )
                if (primarySelected.kind == ObjectKind3D.MESH) {
                    PanelCategoryRow3D(
                        icon = Icons.Outlined.Layers,
                        title = "Modifiers",
                        trailingCount = if (primarySelected.modifiers.isNotEmpty()) "${primarySelected.modifiers.size}" else null,
                        testTag = "right_cat_modifiers",
                        onClick = { viewModel.navigateRight3D(RightPanelPage3D.MODIFIER_SETTINGS) }
                    )
                }
            }
            PanelCategoryRow3D(
                icon = Icons.Outlined.Visibility,
                title = "Visibility",
                testTag = "right_cat_visibility",
                onClick = { viewModel.navigateRight3D(RightPanelPage3D.VISIBILITY) }
            )
            HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        }

        if (scene.objects.any { it.kind == ObjectKind3D.ARMATURE }) {
            PanelCategoryRow3D(
                icon = Icons.Outlined.Accessibility,
                title = "Bone & Rig Props",
                testTag = "right_cat_bone_rig_props",
                onClick = { viewModel.navigateRight3D(RightPanelPage3D.BONE_RIG_PROPERTIES) }
            )
        }
        PanelCategoryRow3D(
            icon = Icons.Outlined.Texture,
            title = "UV Properties",
            testTag = "right_cat_uv_properties",
            onClick = {
                viewModel.ensureActiveMeshHasUvData()
                viewModel.navigateRight3D(RightPanelPage3D.UV_PROPERTIES)
            }
        )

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
        HorizontalDivider(color = StudioBorderBalancedDark, modifier = Modifier.padding(vertical = 2.dp))
        PanelCategoryRow3D(
            icon = Icons.Outlined.AutoAwesome,
            title = "AI Create",
            trailingCount = "Offline",
            testTag = "right_cat_ai_create",
            onClick = { viewModel.navigateRight3D(RightPanelPage3D.AI_CREATE) }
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
        RotationAxisSliders(
            x = t.rotX,
            y = t.rotY,
            z = t.rotZ,
            onChangeFinished = { viewModel.finishInteractiveEdit3D() }
        ) { rx, ry, rz ->
            viewModel.updateSelectedObjects3D("Transform Rotation", isContinuous = true) {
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
            val cm = primarySelected.customMesh
            if (cm != null) {
                Surface(
                    color = StudioSecondaryPanelDark,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioBorderBalancedDark)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Custom Reconstructed Mesh", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                        Text("${cm.vertexCount} verts • ${cm.triangleCount} tris", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                        if (cm.sourceSummary.isNotBlank()) {
                            Text(cm.sourceSummary, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                        }
                    }
                }
            } else {
                Text("Shape Parameters", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                Text("Base Size/Radius: ${String.format("%.2f m", primarySelected.paramA)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                Slider(
                    value = primarySelected.paramA.coerceIn(0.25f, 50f),
                    onValueChange = { v -> viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(paramA = v) } },
                    onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                    valueRange = 0.25f..50f
                )
            }
            Text("Taper: ${String.format("%.2f", primarySelected.taperFactor)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.taperFactor.coerceIn(-0.85f, 1.5f),
                onValueChange = { v -> viewModel.setTaperSelected3D(v, isContinuous = true) },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = -0.85f..1.5f
            )
            Text("Surface Extrude Offset: ${String.format("%.2f", primarySelected.vertexOffsetScale)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.vertexOffsetScale.coerceIn(-0.5f, 1.25f),
                onValueChange = { v -> viewModel.setExtrudeOffsetSelected3D(v, isContinuous = true) },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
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
                onValueChange = { sp -> viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(instanceSpacing = sp.toDouble()) } },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 1f..500f
            )
            Text("LOD Bias: ${String.format("%.2fx", primarySelected.lodBias)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = primarySelected.lodBias.coerceIn(0.25f, 3.0f),
                onValueChange = { bias -> viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(lodBias = bias) } },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 0.25f..3.0f
            )
        }

        primarySelected.lightProps?.let { lp ->
            Text("Light Settings", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Text("Intensity: ${String.format("%.1f", lp.intensity)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = lp.intensity,
                onValueChange = { v ->
                    viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(lightProps = lp.copy(intensity = v)) }
                },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 0.1f..10f
            )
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
            Slider(
                value = cp.focalLengthMm,
                onValueChange = { v ->
                    viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(cameraProps = cp.copy(focalLengthMm = v)) }
                },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 14f..120f
            )
            Text("FOV: ${cp.fovDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = cp.fovDeg,
                onValueChange = { v ->
                    viewModel.updateObjectById3D(primarySelected.id, isContinuous = true) { it.copy(cameraProps = cp.copy(fovDeg = v)) }
                },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 20f..110f
            )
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
        Slider(
            value = activeMat.metallic,
            onValueChange = { v -> viewModel.updateMaterial(activeMat.id, isContinuous = true) { it.copy(metallic = v) } },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = 0f..1f
        )
        Text("Roughness: ${String.format("%.2f", activeMat.roughness)}", style = MaterialTheme.typography.labelSmall)
        Slider(
            value = activeMat.roughness,
            onValueChange = { v -> viewModel.updateMaterial(activeMat.id, isContinuous = true) { it.copy(roughness = v) } },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = 0f..1f
        )
        Text("Specular: ${String.format("%.2f", activeMat.specular)}", style = MaterialTheme.typography.labelSmall)
        Slider(
            value = activeMat.specular,
            onValueChange = { v -> viewModel.updateMaterial(activeMat.id, isContinuous = true) { it.copy(specular = v) } },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = 0f..1f
        )
        Text("Emission: ${String.format("%.2f", activeMat.emissionStrength)}", style = MaterialTheme.typography.labelSmall)
        Slider(
            value = activeMat.emissionStrength,
            onValueChange = { v -> viewModel.updateMaterial(activeMat.id, isContinuous = true) { it.copy(emissionStrength = v) } },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = 0f..2f
        )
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
    settings: AppSettings,
    adaptiveConfig: AdaptiveScalabilityConfig,
    viewModel: WorkspaceViewModel,
    onUpdateSetting: ((AppSettings) -> AppSettings) -> Unit
) {
    val worldTelemetry by viewModel.worldTelemetry.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Viewport Layout", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ViewportLayoutMode.entries.forEach { layoutMode ->
                StudioSegmentedTab(
                    label = layoutMode.label,
                    selected = settings.viewportLayoutMode == layoutMode,
                    onClick = { onUpdateSetting { it.copy(viewportLayoutMode = layoutMode) } },
                    modifier = Modifier.weight(1f).testTag("viewport_layout_${layoutMode.name.lowercase()}")
                )
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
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
            listOf(0xFF303030L, 0xFF141414L, 0xFF0A0A0AL, 0xFF1C1C1CL, 0xFF262626L).forEach { bg ->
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
                "${caps.tier.label} · ${caps.totalRamMb} MB · GL ${caps.glEsVersion} · Horizon ${formatCompactMeters(adaptiveConfig.maxRenderDistanceMeters)}",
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
            onValueChange = {
                viewModel.notifyInteraction3D()
                viewModel.scrubFrame3D(it.toInt())
            },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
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
        Text(
            "Supports Keyframe Location, Rotation & Scale across Hierarchy Parts",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondaryBalanced
        )
    }
}

// =========================================================================
// SHARED PANEL COMPONENTS & HELPERS
// =========================================================================

@Composable
internal fun PanelNavHeader3D(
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
internal fun PanelCategoryRow3D(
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
internal fun PanelActionButton3D(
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
internal fun ModifierStackList3D(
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
                    Text(mod.type.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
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
                if (mod.type == ModifierType.MIRROR || mod.type == ModifierType.ARRAY || mod.type == ModifierType.SIMPLE_DEFORM || mod.type == ModifierType.DISPLACE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("X", "Y", "Z").forEach { ax ->
                            StudioSegmentedTab(ax, mod.axis == ax, { viewModel.updateModifier3D(mod.id) { it.copy(axis = ax) } })
                        }
                    }
                }
                if (mod.type == ModifierType.ARRAY || mod.type == ModifierType.SUBDIVISION || mod.type == ModifierType.BEVEL || mod.type == ModifierType.SMOOTH) {
                    val maxInt = if (mod.type == ModifierType.SUBDIVISION) 3f else 10f
                    Text("Iterations / Count: ${mod.paramInt}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Slider(value = mod.paramInt.toFloat().coerceIn(1f, maxInt), onValueChange = { v -> viewModel.updateModifier3D(mod.id) { it.copy(paramInt = v.toInt()) } }, valueRange = 1f..maxInt)
                }
                if (mod.type == ModifierType.SOLIDIFY || mod.type == ModifierType.BEVEL || mod.type == ModifierType.DECIMATE || mod.type == ModifierType.DISPLACE || mod.type == ModifierType.WIREFRAME || mod.type == ModifierType.SIMPLE_DEFORM || mod.type == ModifierType.LATTICE_DEFORM) {
                    val range = if (mod.type == ModifierType.DECIMATE) 0.1f..0.95f else 0.02f..1.5f
                    Text("Strength / Factor: ${String.format("%.2f", mod.paramFloat)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    Slider(value = mod.paramFloat.coerceIn(range.start, range.endInclusive), onValueChange = { v -> viewModel.updateModifier3D(mod.id) { it.copy(paramFloat = v) } }, valueRange = range)
                }
                if (mod.type == ModifierType.BOOLEAN) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BooleanOperation.entries.forEach { op ->
                            StudioSegmentedTab(
                                label = op.label.take(4),
                                selected = mod.mode.uppercase() == op.name,
                                onClick = { viewModel.updateModifier3D(mod.id) { it.copy(mode = op.name) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (mod.type == ModifierType.SIMPLE_DEFORM) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("TWIST", "BEND", "TAPER", "STRETCH").forEach { m ->
                            StudioSegmentedTab(
                                label = m.lowercase().replaceFirstChar { it.uppercase() },
                                selected = mod.mode.ifBlank { "TWIST" }.uppercase() == m,
                                onClick = { viewModel.updateModifier3D(mod.id) { it.copy(mode = m) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { viewModel.applyOrRemoveModifier3D(mod.id, apply = true) },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 34.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Apply to Mesh", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun AxisConstraintPills3D(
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
internal fun OpStepButton(label: String, testTag: String, onClick: () -> Unit) {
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
internal fun TelemetryRow(label: String, value: String, valueColor: Color = StudioPureWhite) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = valueColor, maxLines = 1)
    }
}

@Composable
internal fun DoubleTransformEditor(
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
internal fun RotationAxisSliders(
    x: Float,
    y: Float,
    z: Float,
    onChangeFinished: () -> Unit = {},
    onChange: (Float, Float, Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AxisSingleSlider("Rot X", AxisXColor, x, -180f..180f, onChangeFinished) { onChange(it, y, z) }
        AxisSingleSlider("Rot Y", AxisYColor, y, -180f..180f, onChangeFinished) { onChange(x, it, z) }
        AxisSingleSlider("Rot Z", AxisZColor, z, -180f..180f, onChangeFinished) { onChange(x, y, it) }
    }
}

@Composable
private fun AxisSingleSlider(
    label: String,
    color: Color,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChangeFinished: () -> Unit = {},
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.width(42.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onChangeFinished,
            valueRange = range,
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text("${value.roundToInt()}°", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = StudioPureWhite, modifier = Modifier.width(38.dp))
    }
}

internal fun axisUnitVector(axis: AxisConstraint3D): Triple<Double, Double, Double> = when (axis) {
    AxisConstraint3D.X -> Triple(1.0, 0.0, 0.0)
    AxisConstraint3D.Y -> Triple(0.0, 1.0, 0.0)
    AxisConstraint3D.Z -> Triple(0.0, 0.0, 1.0)
    AxisConstraint3D.ALL -> Triple(1.0, 1.0, 1.0)
}

internal fun nudgeAxisTransform(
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

internal fun formatCompactMeters(meters: Double): String {
    val absM = abs(meters)
    val sign = if (meters < 0) "-" else ""
    return when {
        absM >= 1_000.0 -> "${sign}${String.format("%.1fkm", absM / 1_000.0)}"
        absM >= 10.0 -> "${sign}${String.format("%.0fm", absM)}"
        else -> "${sign}${String.format("%.1fm", absM)}"
    }
}

internal fun formatEditableDouble(value: Double): String {
    if (!value.isFinite()) return "0"
    val rounded = kotlin.math.round(value * 1000.0) / 1000.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}
