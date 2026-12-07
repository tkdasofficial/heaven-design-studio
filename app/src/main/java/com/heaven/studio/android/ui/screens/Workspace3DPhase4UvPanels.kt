package com.heaven.studio.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.EditableMesh
import com.heaven.studio.android.engine3d.uv.TexelDensityManager
import com.heaven.studio.android.engine3d.uv.UVMappingEngine
import com.heaven.studio.android.engine3d.uv.UVSelectionSystem
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.theme.*
import com.heaven.studio.android.ui.viewmodel.Workspace3DUvController
import com.heaven.studio.android.ui.viewmodel.Workspace3DUiState
import com.heaven.studio.android.ui.viewmodel.WorkspaceViewModel
import kotlin.math.roundToInt

/**
 * Phase 4: Professional UV Mapping, Unwrapping & Editing Studio Panels.
 * Matches HEAVEN STUDIO's monochrome charcoal & soft-grey landscape panel language.
 */

@Composable
internal fun LeftUvUnwrapStudioPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val activeObj = remember(scene.objects, ui3D.selectedObjectIds) {
        Workspace3DUvController.resolveTargetMeshObject(scene, ui3D)
    }
    var selectedPresetCat by remember { mutableStateOf(UvSpecializedCategory.CHARACTER) }
    var renameMapId by remember { mutableStateOf<String?>(null) }
    var renameBuffer by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("panel_uv_unwrap_studio"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Editor Layout Mode (Split / Full UV / Full 3D)
        UvSectionLabel("UV VIEWPORT LAYOUT")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvEditorLayoutMode.entries.forEach { lm ->
                StudioSegmentedTab(
                    label = when (lm) {
                        UvEditorLayoutMode.SPLIT -> "Split"
                        UvEditorLayoutMode.UV_ONLY -> "Full UV"
                        UvEditorLayoutMode.VIEWPORT_ONLY -> "Full 3D"
                    },
                    selected = ui3D.uvEditorLayoutMode == lm,
                    onClick = { viewModel.setUvEditorLayoutMode(lm) },
                    modifier = Modifier.weight(1f).testTag("uv_layout_mode_${lm.name.lowercase()}")
                )
            }
        }

        // Workflow Toggle: Automatic vs Manual
        UvSectionLabel("WORKFLOW MODE")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvWorkflowMode.entries.forEach { wf ->
                StudioSegmentedTab(
                    label = wf.label,
                    selected = ui3D.uvWorkflowMode == wf,
                    onClick = { viewModel.setUvWorkflowMode(wf) },
                    modifier = Modifier.weight(1f).testTag("uv_workflow_${wf.name.lowercase()}")
                )
            }
        }

        if (activeObj == null) {
            UvInfoCard("No 3D mesh selected. Create or select a mesh object to generate and edit UV maps.")
            return@Column
        }

        val uvData = activeObj.uvData
        val maps = uvData?.maps.orEmpty()
        val activeMap = uvData?.activeMap

        if (uvData?.needsReunwrapWarning == true) {
            Surface(
                color = StudioWarning.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, StudioWarning)
            ) {
                Text(
                    text = uvData.invalidationReason.ifBlank { "Mesh topology changed — consider re-unwrapping." },
                    color = StudioPureWhite,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(6.dp)
                )
            }
        }

        // Active UV Job Progress Banner
        if (ui3D.uvJobActive) {
            Surface(
                color = StudioSecondaryPanelDark,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, StudioInfo)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(ui3D.uvJobMessage.ifBlank { "Processing UVs…" }, fontSize = 10.sp, color = StudioPureWhite)
                        UvCompactBtn("Cancel", "uv_job_cancel_btn") { viewModel.cancelActiveUvJob() }
                    }
                    LinearProgressIndicator(
                        progress = { ui3D.uvJobProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = StudioInfo
                    )
                }
            }
        }

        // Pending Preview Banner
        val preview = ui3D.pendingUvPreview
        if (preview != null) {
            Surface(
                color = StudioInfo.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioInfo),
                modifier = Modifier.testTag("uv_preview_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Preview: ${preview.label}", color = StudioPureWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${preview.islandCount} islands · ${"%.1f".format(preview.coveragePercent)}% cov · ${"%.2f".format(preview.averageStretch)}x stretch",
                        color = StudioTextSecondaryBalanced, fontSize = 10.sp, fontFamily = FontFamily.Monospace
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UvCompactBtn("Discard", "uv_panel_preview_discard_btn", Modifier.weight(1f)) { viewModel.discardUvPreview() }
                        UvPrimaryBtn("Apply Preview", "uv_panel_preview_apply_btn", Modifier.weight(1f), accent = StudioSuccess) { viewModel.confirmUvPreview() }
                    }
                }
            }
        }

        // Multiple UV Maps CRUD
        HorizontalDivider(color = StudioBorderBalancedDark)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            UvSectionLabel("UV MAPS (${maps.size}) · ${activeObj.name}")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                UvCompactBtn("+ Map", "uv_add_map_btn") { viewModel.createUvMap() }
                UvCompactBtn("+ LM", "uv_add_lightmap_btn") { viewModel.createUvMap(name = "LightmapUV", purpose = UvMapPurpose.LIGHTMAP, resolution = 512) }
            }
        }
        maps.forEach { m ->
            val isAct = m.id == activeMap?.id
            Surface(
                color = if (isAct) StudioSelectedTintFill else StudioSecondaryPanelDark,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isAct) StudioPureWhite else StudioBorderBalancedDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setActiveUvMap(m.id) }
                    .testTag("uv_map_row_${m.channelIndex}")
            ) {
                Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${m.name} [UV${m.channelIndex}]",
                                color = StudioPureWhite,
                                fontSize = 11.sp,
                                fontWeight = if (isAct) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${m.purpose.label} · ${m.islands.size} isl · ${m.textureWidth}px",
                                color = StudioTextSecondaryBalanced,
                                fontSize = 9.5.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = { viewModel.toggleUvMapVisibility(m.id) },
                                modifier = Modifier.size(28.dp).testTag("uv_map_vis_${m.channelIndex}")
                            ) {
                                Icon(
                                    if (m.isVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    contentDescription = "Toggle UV map visibility",
                                    tint = if (m.isVisible) StudioPureWhite else StudioTextMutedDark,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { renameMapId = m.id; renameBuffer = m.name },
                                modifier = Modifier.size(28.dp).testTag("uv_map_rename_${m.channelIndex}")
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Rename UV map", tint = StudioTextSecondaryBalanced, modifier = Modifier.size(14.dp))
                            }
                            IconButton(
                                onClick = { viewModel.duplicateUvMap(m.id) },
                                modifier = Modifier.size(28.dp).testTag("uv_map_dup_${m.channelIndex}")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate UV map", tint = StudioTextSecondaryBalanced, modifier = Modifier.size(14.dp))
                            }
                            if (maps.size > 1) {
                                IconButton(
                                    onClick = { viewModel.deleteUvMap(m.id) },
                                    modifier = Modifier.size(28.dp).testTag("uv_map_del_${m.channelIndex}")
                                ) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete UV map", tint = StudioDanger, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    if (renameMapId == m.id) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(
                                value = renameBuffer,
                                onValueChange = { renameBuffer = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("uv_map_rename_input"),
                                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = StudioPureWhite)
                            )
                            UvCompactBtn("OK", "uv_map_rename_save_btn") {
                                viewModel.renameUvMap(m.id, renameBuffer)
                                renameMapId = null
                            }
                        }
                    }
                }
            }
        }

        // Unwrapping Methods
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel(if (ui3D.uvWorkflowMode == UvWorkflowMode.AUTOMATIC) "AUTOMATIC UNWRAP METHOD" else "MANUAL / SEAM UNWRAP METHOD")
        UvUnwrapMethod.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { method ->
                    StudioSegmentedTab(
                        label = method.shortLabel,
                        selected = ui3D.uvUnwrapMethod == method,
                        onClick = { viewModel.setUvUnwrapMethod(method) },
                        modifier = Modifier.weight(1f).testTag("uv_method_${method.name.lowercase()}")
                    )
                }
            }
        }
        Text(ui3D.uvUnwrapMethod.description, fontSize = 9.5.sp, color = StudioTextSecondaryBalanced)

        // Preview-before-Apply switch
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Preview before applying", fontSize = 11.sp, color = StudioTextPrimary)
            Switch(
                checked = ui3D.uvPreviewBeforeApply,
                onCheckedChange = { viewModel.setUvPreviewBeforeApply(it) },
                modifier = Modifier.testTag("uv_preview_toggle")
            )
        }

        // Primary Unwrap Action Buttons
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UvPrimaryBtn(
                label = if (ui3D.uvPreviewBeforeApply) "Preview Unwrap" else "Unwrap Mesh",
                tag = "uv_run_unwrap_btn",
                modifier = Modifier.weight(1f)
            ) { viewModel.runUvUnwrap(selectedFacesOnly = false) }
            UvCompactBtn(
                label = "Sel. Faces",
                tag = "uv_unwrap_selected_btn"
            ) { viewModel.runUvUnwrap(selectedFacesOnly = true) }
        }

        // Method-specific parameter controls
        if (ui3D.uvUnwrapMethod == UvUnwrapMethod.SMART_UV_PROJECT ||
            ui3D.uvUnwrapMethod == UvUnwrapMethod.LSCM ||
            ui3D.uvUnwrapMethod == UvUnwrapMethod.ANGLE_BASED ||
            ui3D.uvUnwrapMethod == UvUnwrapMethod.CONFORMAL
        ) {
            val s = ui3D.smartUvSettings
            UvSliderRow("Angle Threshold", "${s.angleThresholdDeg.roundToInt()}°", s.angleThresholdDeg, 15f..89f, "uv_smart_angle_slider") { v ->
                viewModel.updateSmartUvSettings { it.copy(angleThresholdDeg = v) }
            }
            UvSliderRow("Island Margin", "${"%.3f".format(s.islandMargin)}", s.islandMargin, 0f..0.08f, "uv_smart_margin_slider") { v ->
                viewModel.updateSmartUvSettings { it.copy(islandMargin = v) }
            }
            UvSliderRow("Seam Sensitivity", "${(s.seamSensitivity * 100).roundToInt()}%", s.seamSensitivity, 0f..1f, "uv_smart_sens_slider") { v ->
                viewModel.updateSmartUvSettings { it.copy(seamSensitivity = v) }
            }
            UvSliderRow("Stretch Tolerance", "${(s.stretchingTolerance * 100).roundToInt()}%", s.stretchingTolerance, 0.05f..1.5f, "uv_smart_stretch_slider") { v ->
                viewModel.updateSmartUvSettings { it.copy(stretchingTolerance = v) }
            }
            UvSliderRow("Island Separation", "${"%.2f".format(s.islandSeparation)}x", s.islandSeparation, 0.5f..2.5f, "uv_smart_sep_slider") { v ->
                viewModel.updateSmartUvSettings { it.copy(islandSeparation = v) }
            }
        } else {
            val p = ui3D.uvProjectionSettings
            UvSectionLabel("PROJECTION ORIENTATION")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(UvProjectionAxis.AUTO, UvProjectionAxis.X, UvProjectionAxis.Y, UvProjectionAxis.Z).forEach { ax ->
                    StudioSegmentedTab(
                        label = ax.name,
                        selected = p.axis == ax,
                        onClick = { viewModel.updateUvProjectionSettings { it.copy(axis = ax) } },
                        modifier = Modifier.weight(1f).testTag("uv_proj_axis_${ax.name.lowercase()}")
                    )
                }
            }
            UvSliderRow("Rotation", "${p.rotationDeg.roundToInt()}°", p.rotationDeg, -180f..180f, "uv_proj_rot_slider") { v ->
                viewModel.updateUvProjectionSettings { it.copy(rotationDeg = v) }
            }
            UvSliderRow("Scale U", "${"%.2f".format(p.scaleU)}", p.scaleU, 0.1f..4f, "uv_proj_su_slider") { v ->
                viewModel.updateUvProjectionSettings { it.copy(scaleU = v) }
            }
            UvSliderRow("Scale V", "${"%.2f".format(p.scaleV)}", p.scaleV, 0.1f..4f, "uv_proj_sv_slider") { v ->
                viewModel.updateUvProjectionSettings { it.copy(scaleV = v) }
            }
            if (ui3D.uvUnwrapMethod == UvUnwrapMethod.CUSTOM_DIRECTION) {
                UvSliderRow("Dir X", "${"%.2f".format(p.customDirX)}", p.customDirX, -1f..1f, "uv_proj_dx") { v ->
                    viewModel.updateUvProjectionSettings { it.copy(customDirX = v, axis = UvProjectionAxis.CUSTOM) }
                }
                UvSliderRow("Dir Y", "${"%.2f".format(p.customDirY)}", p.customDirY, -1f..1f, "uv_proj_dy") { v ->
                    viewModel.updateUvProjectionSettings { it.copy(customDirY = v, axis = UvProjectionAxis.CUSTOM) }
                }
                UvSliderRow("Dir Z", "${"%.2f".format(p.customDirZ)}", p.customDirZ, -1f..1f, "uv_proj_dz") { v ->
                    viewModel.updateUvProjectionSettings { it.copy(customDirZ = v, axis = UvProjectionAxis.CUSTOM) }
                }
            }
        }

        // Specialized Workflows (26 Presets)
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("SPECIALIZED UV PRESETS")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            UvSpecializedCategory.entries.forEach { cat ->
                StudioSegmentedTab(
                    label = when (cat) {
                        UvSpecializedCategory.CHARACTER -> "Char"
                        UvSpecializedCategory.VEHICLE -> "Veh"
                        UvSpecializedCategory.ENVIRONMENT -> "Env"
                        UvSpecializedCategory.GAME_ASSET -> "Game"
                    },
                    selected = selectedPresetCat == cat,
                    onClick = { selectedPresetCat = cat },
                    modifier = Modifier.weight(1f).testTag("uv_preset_cat_${cat.name.lowercase()}")
                )
            }
        }
        UvSpecializedPreset.entries.filter { it.category == selectedPresetCat }.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { preset ->
                    UvCompactBtn(
                        label = preset.label,
                        tag = "uv_preset_${preset.name.lowercase()}",
                        modifier = Modifier.weight(1f)
                    ) { viewModel.applyUvSpecializedPreset(preset) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun LeftUvSeamsIslandsPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val activeObj = remember(scene.objects, ui3D.selectedObjectIds) {
        Workspace3DUvController.resolveTargetMeshObject(scene, ui3D)
    }
    var renameIslId by remember { mutableStateOf<String?>(null) }
    var renameIslBuf by remember { mutableStateOf("") }
    var groupNameBuf by remember { mutableStateOf("Group A") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("panel_uv_seams_islands"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (activeObj == null) {
            UvInfoCard("Select a 3D mesh to mark seams and edit UV islands.")
            return@Column
        }
        val uvData = activeObj.uvData
        val activeMap = uvData?.activeMap
        val seamCount = uvData?.seamEdges?.size ?: 0

        // 3D Seam Tools
        UvSectionLabel("3D UV SEAMS ($seamCount marked)")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Mark Seam", "uv_mark_seam_btn", Modifier.weight(1f)) { viewModel.markSelectedEdgesAsSeams() }
            UvCompactBtn("Clear Seam", "uv_clear_seam_btn", Modifier.weight(1f)) { viewModel.clearSelectedEdgeSeams() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Select Seams", "uv_select_seams_btn", Modifier.weight(1f)) { viewModel.selectAllUvSeamsIn3D() }
            UvCompactBtn("Seam Loop", "uv_select_seam_loop_btn", Modifier.weight(1f)) { viewModel.selectUvSeamLoopsIn3D() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvPrimaryBtn("Auto Seams", "uv_auto_seams_btn", Modifier.weight(1f)) { viewModel.autoSuggestUvSeams() }
            UvCompactBtn("Clear All", "uv_clear_all_seams_btn", Modifier.weight(1f)) { viewModel.clearAllUvSeams() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Unwrap LSCM", "uv_manual_lscm_btn", Modifier.weight(1f)) {
                viewModel.runUvUnwrap(UvUnwrapMethod.LSCM, selectedFacesOnly = false, asPreview = false)
            }
            UvCompactBtn("Unwrap ABF", "uv_manual_abf_btn", Modifier.weight(1f)) {
                viewModel.runUvUnwrap(UvUnwrapMethod.ANGLE_BASED, selectedFacesOnly = false, asPreview = false)
            }
        }

        // Smart UV Selection
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("UV SMART SELECTION")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("All", "uv_sel_all_btn", Modifier.weight(1f)) { viewModel.selectAllUvs() }
            UvCompactBtn("None", "uv_sel_none_btn", Modifier.weight(1f)) { viewModel.clearUvSelection() }
            UvCompactBtn("Invert", "uv_sel_invert_btn", Modifier.weight(1f)) { viewModel.invertUvSelection() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Linked", "uv_sel_linked_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("linked") }
            UvCompactBtn("Overlap", "uv_sel_overlap_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("overlapping") }
            UvCompactBtn("Pinned", "uv_sel_pinned_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("pinned") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Distorted", "uv_sel_distorted_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("distorted") }
            UvCompactBtn("Bounds", "uv_sel_bounds_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("boundaries") }
            UvCompactBtn("Out 0..1", "uv_sel_oob_btn", Modifier.weight(1f)) { viewModel.selectUvSmart("oob") }
        }

        // Pinning, Relax, Optimize, Mirror, Flip, Straighten
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("MANUAL EDIT & OPTIMIZE")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Pin", "uv_pin_btn", Modifier.weight(1f)) { viewModel.pinOrUnpinSelectedUvs(true) }
            UvCompactBtn("Unpin", "uv_unpin_btn", Modifier.weight(1f)) { viewModel.pinOrUnpinSelectedUvs(false) }
            UvCompactBtn("Relax", "uv_relax_btn", Modifier.weight(1f)) { viewModel.relaxSelectedUvs() }
            UvCompactBtn("Optimize", "uv_optimize_btn", Modifier.weight(1f)) { viewModel.optimizeSelectedUvs() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Mirror H", "uv_mirror_h_btn", Modifier.weight(1f)) { viewModel.mirrorSelectedUvs(true) }
            UvCompactBtn("Mirror V", "uv_mirror_v_btn", Modifier.weight(1f)) { viewModel.mirrorSelectedUvs(false) }
            UvCompactBtn("Flip Isl", "uv_flip_isl_btn", Modifier.weight(1f)) { viewModel.flipSelectedUvIslands(true) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Straight Edge", "uv_straight_edge_btn", Modifier.weight(1f)) { viewModel.straightenSelectedUvs(false) }
            UvCompactBtn("Straight Bound", "uv_straight_bound_btn", Modifier.weight(1f)) { viewModel.straightenSelectedUvs(true) }
        }

        // Symmetry Tools
        HorizontalDivider(color = StudioBorderBalancedDark)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            UvSectionLabel("SYMMETRY (${ui3D.uvSymmetryAxis.name})")
            Switch(
                checked = ui3D.uvSymmetryEnabled,
                onCheckedChange = { viewModel.setUvSymmetry(it) },
                modifier = Modifier.testTag("uv_sym_toggle")
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvSymmetryAxis.entries.forEach { ax ->
                StudioSegmentedTab(
                    label = ax.name,
                    selected = ui3D.uvSymmetryAxis == ax,
                    onClick = { viewModel.setUvSymmetry(ui3D.uvSymmetryEnabled, ax) },
                    modifier = Modifier.weight(1f).testTag("uv_sym_axis_${ax.name.lowercase()}")
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Match L/R", "uv_sym_match_btn", Modifier.weight(1f)) { viewModel.applySymmetryMatchUvs(overlapMirrored = false) }
            UvCompactBtn("Mirror Stack", "uv_sym_stack_btn", Modifier.weight(1f)) { viewModel.applySymmetryMatchUvs(overlapMirrored = true) }
        }

        // Island Operations
        HorizontalDivider(color = StudioBorderBalancedDark)
        val islands = activeMap?.islands.orEmpty()
        UvSectionLabel("UV ISLANDS (${islands.size})")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Split", "uv_isl_split_btn", Modifier.weight(1f)) { viewModel.splitSelectedUvIsland() }
            UvCompactBtn("Merge", "uv_isl_merge_btn", Modifier.weight(1f)) { viewModel.mergeSelectedUvIslands() }
            UvCompactBtn("Detach", "uv_isl_dup_btn", Modifier.weight(1f)) { viewModel.duplicateSelectedUvIsland() }
            UvCompactBtn("Del UV", "uv_isl_del_btn", Modifier.weight(1f)) { viewModel.deleteSelectedFaceUvs() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = groupNameBuf,
                onValueChange = { groupNameBuf = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = LocalTextStyle.current.copy(fontSize = 10.sp, color = StudioPureWhite),
                label = { Text("Group", fontSize = 9.sp) }
            )
            UvCompactBtn("Assign", "uv_isl_group_btn") { viewModel.groupSelectedUvIslands(groupNameBuf) }
            UvCompactBtn("1001", "uv_isl_udim_1001") { viewModel.moveSelectedUvIslandsToUdim(1001) }
            UvCompactBtn("1002", "uv_isl_udim_1002") { viewModel.moveSelectedUvIslandsToUdim(1002) }
        }

        islands.take(40).forEach { isl ->
            val isSel = isl.id in ui3D.uvSelection.selectedIslandIds
            val isMirrorIntent = activeMap?.intentionalOverlapIslandIds?.contains(isl.id) == true
            Surface(
                color = if (isSel) StudioSelectedTintFill else StudioSecondaryPanelDark,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isSel) StudioWarning else StudioBorderBalancedDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.selectUvIslandById(isl.id, additive = false) }
                    .testTag("uv_island_row_${isl.id}")
            ) {
                Column(Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${isl.name}${if (isMirrorIntent) " [Mir]" else ""}",
                                color = StudioPureWhite, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, maxLines = 1
                            )
                            Text(
                                "${isl.groupName} · ${isl.faceIndices.size}f · ${isl.texelDensity.roundToInt()} px/m · ${isl.udimTile}",
                                color = StudioTextSecondaryBalanced, fontSize = 9.sp, fontFamily = FontFamily.Monospace
                            )
                        }
                        IconButton(
                            onClick = { renameIslId = isl.id; renameIslBuf = isl.name },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Rename island", tint = StudioTextSecondaryBalanced, modifier = Modifier.size(13.dp))
                        }
                    }
                    if (renameIslId == isl.id) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = renameIslBuf,
                                onValueChange = { renameIslBuf = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                textStyle = LocalTextStyle.current.copy(fontSize = 10.sp, color = StudioPureWhite)
                            )
                            UvCompactBtn("OK", "uv_isl_rename_ok") {
                                viewModel.renameUvIsland(isl.id, renameIslBuf)
                                renameIslId = null
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LeftUvPackDensityPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val activeObj = remember(scene.objects, ui3D.selectedObjectIds) {
        Workspace3DUvController.resolveTargetMeshObject(scene, ui3D)
    }
    val pack = ui3D.uvPackingSettings
    var targetTd by remember(activeObj?.id, activeObj?.uvData?.targetTexelDensity) {
        mutableFloatStateOf(activeObj?.uvData?.targetTexelDensity ?: 512f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("panel_uv_pack_density"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (activeObj == null) {
            UvInfoCard("Select a 3D mesh to pack UV islands and manage texel density.")
            return@Column
        }

        val tdSummary = remember(activeObj.id, activeObj.uvData?.activeMap?.revision, ui3D.uvRevision) {
            val map = activeObj.uvData?.activeMap ?: return@remember null
            TexelDensityManager.calculateSummary(EditableMesh.fromSceneObject(activeObj), map)
        }

        UvSectionLabel("AUTOMATIC UV PACKING")
        // Texture Resolution
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(256, 512, 1024, 2048, 4096).forEach { res ->
                StudioSegmentedTab(
                    label = if (res >= 1024) "${res / 1024}K" else "$res",
                    selected = pack.textureResolution == res,
                    onClick = {
                        viewModel.updateUvPackingSettings { it.copy(textureResolution = res) }
                        viewModel.setActiveUvMapResolution(res)
                    },
                    modifier = Modifier.weight(1f).testTag("uv_pack_res_$res")
                )
            }
        }
        // Efficiency
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvPackingEfficiency.entries.forEach { eff ->
                StudioSegmentedTab(
                    label = eff.label,
                    selected = pack.efficiency == eff,
                    onClick = { viewModel.updateUvPackingSettings { it.copy(efficiency = eff) } },
                    modifier = Modifier.weight(1f).testTag("uv_pack_eff_${eff.name.lowercase()}")
                )
            }
        }

        UvSliderRow("Island Margin", "${"%.3f".format(pack.islandMargin)}", pack.islandMargin, 0f..0.08f, "uv_pack_margin_slider") { v ->
            viewModel.updateUvPackingSettings { it.copy(islandMargin = v) }
        }
        UvSliderRow("Pixel Padding", "${pack.pixelPadding} px", pack.pixelPadding.toFloat(), 0f..32f, "uv_pack_pad_slider") { v ->
            viewModel.updateUvPackingSettings { it.copy(pixelPadding = v.roundToInt()) }
        }

        UvToggleRow("Allow Island Rotation", pack.allowRotation, "uv_pack_rot_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(allowRotation = v) }
        }
        UvToggleRow("Allow Scaling to Fit", pack.allowScaling, "uv_pack_scale_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(allowScaling = v) }
        }
        UvToggleRow("Preserve Island Scale", pack.preserveIslandScale, "uv_pack_preserve_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(preserveIslandScale = v) }
        }
        UvToggleRow("Relative 3D Proportions", pack.preserveRelativeProportions, "uv_pack_rel_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(preserveRelativeProportions = v) }
        }
        UvToggleRow("Multi-Tile UDIM Overflow", pack.allowMultiTileOverflow, "uv_pack_udim_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(allowMultiTileOverflow = v) }
        }
        UvToggleRow("Pack Selected Islands Only", pack.packSelectedOnly, "uv_pack_sel_toggle") { v ->
            viewModel.updateUvPackingSettings { it.copy(packSelectedOnly = v) }
        }

        UvPrimaryBtn("Pack UV Islands", "uv_run_pack_btn", Modifier.fillMaxWidth()) {
            viewModel.packActiveUvIslands()
        }

        // Multi-Object Workflows
        HorizontalDivider(color = StudioBorderBalancedDark)
        val meshCount = scene.objects.count { it.kind == ObjectKind3D.MESH && it.isVisible }
        UvSectionLabel("MULTI-OBJECT UV ($meshCount visible meshes)")
        UvCompactBtn("Batch Unwrap Selected", "uv_batch_unwrap_btn", Modifier.fillMaxWidth()) {
            viewModel.batchUnwrapSelectedObjects()
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Shared Atlas Pack", "uv_shared_atlas_btn", Modifier.weight(1f)) {
                viewModel.packSharedAtlasAcrossSelectedObjects()
            }
            UvCompactBtn("Match Multi TD", "uv_match_multi_td_btn", Modifier.weight(1f)) {
                viewModel.matchTexelDensityAcrossSelectedObjects()
            }
        }

        // Manual Align & Distribute
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("ALIGN & DISTRIBUTE ISLANDS")
        UvAlignMode.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { mode ->
                    UvCompactBtn(mode.label.replace("Align ", "").replace("Distribute ", "Dist "), "uv_align_${mode.name.lowercase()}", Modifier.weight(1f)) {
                        viewModel.alignUvIslands(mode)
                    }
                }
            }
        }

        // Texel Density Manager
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("TEXEL DENSITY (px / meter)")
        if (tdSummary != null) {
            UvInfoCard(
                "Avg: ${tdSummary.averageDensity.roundToInt()} px/m · Min: ${tdSummary.minDensity.roundToInt()} · Max: ${tdSummary.maxDensity.roundToInt()}\n" +
                    "Ratio: ${"%.2f".format(tdSummary.varianceRatio)}x · Area UV: ${"%.1f".format(tdSummary.totalAreaUv * 100f)}%"
            )
        }
        UvSliderRow("Target Density", "${targetTd.roundToInt()} px/m", targetTd, 64f..2048f, "uv_td_target_slider") { targetTd = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Apply Target", "uv_td_apply_btn", Modifier.weight(1f)) {
                viewModel.applyTargetTexelDensity(targetTd, preserveRelative = false)
            }
            UvCompactBtn("Match Islands", "uv_td_match_btn", Modifier.weight(1f)) {
                viewModel.matchIslandTexelDensity()
            }
        }
    }
}

@Composable
internal fun LeftUvValidationPrepPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val activeObj = remember(scene.objects, ui3D.selectedObjectIds) {
        Workspace3DUvController.resolveTargetMeshObject(scene, ui3D)
    }
    var allowRemoveIntentional by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("panel_uv_validation_prep"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (activeObj == null) {
            UvInfoCard("Select a 3D mesh to validate UVs and inspect distortion.")
            return@Column
        }

        // Diagnostic Overlay Picker
        UvSectionLabel("LIVE VISUALIZATION OVERLAY")
        UvOverlayMode.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { om ->
                    StudioSegmentedTab(
                        label = om.label,
                        selected = ui3D.uvOverlayMode == om,
                        onClick = { viewModel.setUvOverlayMode(om) },
                        modifier = Modifier.weight(1f).testTag("uv_overlay_chip_${om.name.lowercase()}")
                    )
                }
            }
        }

        // Validation Trigger + Auto-Fix
        HorizontalDivider(color = StudioBorderBalancedDark)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UvPrimaryBtn("Validate UVs", "uv_run_validate_btn", Modifier.weight(1f)) { viewModel.runUvValidation() }
            UvCompactBtn("Safe Auto-Fix", "uv_run_autofix_btn", Modifier.weight(1f)) {
                viewModel.runUvAutoFix(allowRemoveIntentionalOverlaps = allowRemoveIntentional)
            }
        }
        UvToggleRow("Allow separating mirrored overlaps", allowRemoveIntentional, "uv_autofix_mirror_confirm") {
            allowRemoveIntentional = it
        }

        val report = ui3D.lastUvValidationReport?.takeIf { it.objectId == activeObj.id }
        if (report != null) {
            val scoreColor = when {
                report.score >= 85 -> StudioSuccess
                report.score >= 60 -> StudioWarning
                else -> StudioDanger
            }
            Surface(
                color = StudioSecondaryPanelDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, scoreColor),
                modifier = Modifier.fillMaxWidth().testTag("uv_validation_report_card")
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${report.mapName} Score", color = StudioPureWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("${report.score} / 100", color = scoreColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Text(report.summary, color = StudioTextSecondaryBalanced, fontSize = 10.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UvStatusPill("Bake", report.isBakeReady)
                        UvStatusPill("Lightmap", report.isLightmapReady)
                        UvStatusPill("Valid", report.isValid)
                    }
                    Text(
                        "Stretch: avg ${"%.2f".format(report.metrics.averageStretch)}x / max ${"%.2f".format(report.metrics.maxStretch)}x · " +
                            "Angle: ${(report.metrics.averageAngleDistortion * 100).roundToInt()}% · " +
                            "Cov: ${"%.1f".format(report.metrics.uvCoveragePercent)}%",
                        color = StudioTextSecondaryBalanced, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (report.issues.isEmpty()) {
                UvInfoCard("No UV validation issues detected.")
            } else {
                report.issues.forEach { issue ->
                    val col = when (issue.severity) {
                        UvValidationSeverity.ERROR -> StudioDanger
                        UvValidationSeverity.WARNING -> StudioWarning
                        UvValidationSeverity.INFO -> StudioInfo
                    }
                    Surface(
                        color = StudioSecondaryPanelDark,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.8.dp, col.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectUvValidationIssue(issue) }
                            .testTag("uv_issue_${issue.id}")
                    ) {
                        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${issue.severity.label.uppercase()} · ${issue.title}", color = col, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            Text(issue.detail, color = StudioTextSecondaryBalanced, fontSize = 9.5.sp)
                        }
                    }
                }
            }
        }

        // Phase 5 Material & Texture Compatibility Preparation Card (Boundary-Compliant)
        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("TEXTURE & BAKE PREP (PHASE 5 READY)")
        val prep = remember(activeObj.id, activeObj.uvData, ui3D.uvRevision) {
            val mesh = EditableMesh.fromSceneObject(activeObj)
            val data = UVMappingEngine.ensureUvData(mesh, activeObj.uvData)
            UVMappingEngine.bakePhase5PrepInfo(mesh, data)
        }
        Surface(
            color = StudioSecondaryPanelDark,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, StudioBorderBalancedDark),
            modifier = Modifier.fillMaxWidth().testTag("uv_phase5_prep_card")
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Active Channel: ${prep.activeMapName} (UV${prep.activeChannelIndex})", color = StudioPureWhite, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                Text("Lightmap Channel: ${prep.lightmapMapName ?: "Not created yet"}", color = StudioTextSecondaryBalanced, fontSize = 10.sp)
                Text("Target Texture: ${prep.textureWidth} × ${prep.textureHeight} · Margin ${prep.bakeMarginPx}px", color = StudioTextSecondaryBalanced, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    UvStatusPill("Paint", prep.readyForTexturePainting)
                    UvStatusPill("Normal Bake", prep.readyForNormalBaking)
                    UvStatusPill("LM Bake", prep.readyForLightmapBaking)
                }
            }
        }
        val curMargin = activeObj.uvData?.bakeMarginPx ?: 8
        UvSliderRow("Bake Padding Margin", "$curMargin px", curMargin.toFloat(), 0f..32f, "uv_bake_margin_slider") { v ->
            viewModel.updateUvBakePrepSettings(bakeMarginPx = v.roundToInt())
        }
        if (prep.lightmapMapName == null) {
            UvCompactBtn("Generate Separate Lightmap UV1", "uv_prep_gen_lm_btn", Modifier.fillMaxWidth()) {
                viewModel.applyUvSpecializedPreset(UvSpecializedPreset.GAME_LIGHTMAP)
            }
        }
    }
}

@Composable
internal fun RightUvPropertiesPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val activeObj = remember(scene.objects, ui3D.selectedObjectIds) {
        Workspace3DUvController.resolveTargetMeshObject(scene, ui3D)
    }
    var txU by remember { mutableStateOf("0.0") }
    var txV by remember { mutableStateOf("0.0") }
    var rotDeg by remember { mutableStateOf("0.0") }
    var scU by remember { mutableStateOf("1.0") }
    var scV by remember { mutableStateOf("1.0") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("panel_right_uv_properties"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (activeObj == null) {
            UvInfoCard("Select a mesh object to inspect UV properties.")
            return@Column
        }
        val uvData = activeObj.uvData
        val activeMap = uvData?.activeMap
        val selVerts = remember(activeMap?.revision, ui3D.uvSelection) {
            activeMap?.let { UVSelectionSystem.resolveSelectedUvVertices(it, ui3D.uvSelection).size } ?: 0
        }

        UvSectionLabel("UV INSPECTOR · ${activeObj.name}")
        UvInfoCard(
            "Map: ${activeMap?.name ?: "None"} (UV${activeMap?.channelIndex ?: 0})\n" +
                "Islands: ${activeMap?.islands?.size ?: 0} · UV Verts: ${activeMap?.uvVertexCount ?: 0}\n" +
                "Seams: ${uvData?.seamEdges?.size ?: 0} · Pinned: ${activeMap?.pinnedUvVertices?.size ?: 0}\n" +
                "Selected: $selVerts UV verts (${ui3D.uvSelection.mode.label})"
        )

        UvToggleRow("Show 3D Seam Overlay", ui3D.showSeamsIn3D, "uv_prop_show_seams") {
            viewModel.setShowSeamsIn3D(it)
        }
        UvToggleRow("Snap to UV Grid", ui3D.uvSnapToGrid, "uv_prop_snap_grid") {
            viewModel.setUvSnapToGrid(it)
        }
        UvSliderRow("Grid Subdivisions", "${ui3D.uvGridSubdivisions}", ui3D.uvGridSubdivisions.toFloat(), 4f..32f, "uv_prop_grid_sub") {
            viewModel.setUvGridSubdivisions(it.roundToInt())
        }
        UvToggleRow("Snap to Pixels", ui3D.uvSnapToPixels, "uv_prop_snap_px") {
            viewModel.setUvSnapToPixels(it)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvCompactBtn("Snap Grid Now", "uv_snap_grid_now_btn", Modifier.weight(1f)) { viewModel.snapSelectedUvsNow(false) }
            UvCompactBtn("Snap Px Now", "uv_snap_px_now_btn", Modifier.weight(1f)) { viewModel.snapSelectedUvsNow(true) }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        UvSectionLabel("NUMERIC UV TRANSFORM")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvNumField("Move U", txU, Modifier.weight(1f), "uv_num_u") { txU = it }
            UvNumField("Move V", txV, Modifier.weight(1f), "uv_num_v") { txV = it }
        }
        UvNumField("Rotate (°)", rotDeg, Modifier.fillMaxWidth(), "uv_num_rot") { rotDeg = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UvNumField("Scale U", scU, Modifier.weight(1f), "uv_num_su") { scU = it }
            UvNumField("Scale V", scV, Modifier.weight(1f), "uv_num_sv") { scV = it }
        }
        UvPrimaryBtn("Apply Transform", "uv_num_apply_btn", Modifier.fillMaxWidth()) {
            viewModel.applyUvNumericTransform(
                UvNumericTransform(
                    translateU = txU.toFloatOrNull() ?: 0f,
                    translateV = txV.toFloatOrNull() ?: 0f,
                    rotationDeg = rotDeg.toFloatOrNull() ?: 0f,
                    scaleU = (scU.toFloatOrNull() ?: 1f).coerceIn(-10f, 10f),
                    scaleV = (scV.toFloatOrNull() ?: 1f).coerceIn(-10f, 10f)
                )
            )
        }
    }
}

// ==================== Reusable Compact Studio Helpers ====================

@Composable
private fun UvSectionLabel(text: String) {
    Text(
        text = text,
        color = StudioTextSecondaryBalanced,
        fontSize = 9.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp
    )
}

@Composable
private fun UvInfoCard(text: String) {
    Surface(
        color = StudioSecondaryPanelDark,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, StudioBorderBalancedDark),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = StudioTextSecondaryBalanced,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(8.dp)
        )
    }
}

@Composable
private fun UvCompactBtn(
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioButtonIdleFill)
            .border(1.dp, StudioButtonIdleBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = StudioButtonIdleLabel, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun UvPrimaryBtn(
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    accent: Color = StudioPureWhite,
    onClick: () -> Unit
) {
    val content = if (accent == StudioPureWhite) StudioSelectedOnWhite else StudioPureWhite
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = content, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun UvSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = StudioTextPrimary, fontSize = 10.sp)
            Text(valueLabel, color = StudioTextSecondaryBalanced, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().height(26.dp).testTag(tag)
        )
    }
}

@Composable
private fun UvToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = StudioTextPrimary, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun UvStatusPill(label: String, ok: Boolean) {
    val c = if (ok) StudioSuccess else StudioWarning
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(c.copy(alpha = 0.16f))
            .border(0.6.dp, c, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text("${if (ok) "✓" else "!"} $label", color = c, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun UvNumField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tag: String,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = StudioPureWhite, fontFamily = FontFamily.Monospace),
        modifier = modifier.testTag(tag)
    )
}
