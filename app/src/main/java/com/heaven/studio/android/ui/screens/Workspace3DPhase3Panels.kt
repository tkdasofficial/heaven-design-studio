package com.heaven.studio.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.Vec3
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.theme.*
import com.heaven.studio.android.ui.viewmodel.Workspace3DUiState
import com.heaven.studio.android.ui.viewmodel.WorkspaceViewModel
import kotlin.math.roundToInt

@Composable
internal fun LeftSkeletonStudioPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val armObj = remember(scene.objects, ui3D.selectedObjectIds) {
        viewModel.resolveTargetArmatureFromList(scene.objects)
    }
    val arm = armObj?.armatureData
    val activeBone = arm?.bones?.firstOrNull { it.id == arm.activeBoneId }

    var selectedProfile by remember(arm?.profile) { mutableStateOf(arm?.profile ?: SkeletonProfile.HUMAN) }
    var includeFingers by remember { mutableStateOf(true) }
    var includeFacial by remember { mutableStateOf(true) }
    var includeTwist by remember { mutableStateOf(true) }
    var generateIk by remember { mutableStateOf(true) }
    var templateNameInput by remember { mutableStateOf("Custom Hero Rig") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Workflow Switch (Automatic vs Manual vs Hybrid) — seamless non-destructive switching
        Text("Skeleton Workflow", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RigWorkflowMode.entries.forEach { wf ->
                StudioSegmentedTab(
                    label = when (wf) {
                        RigWorkflowMode.AUTOMATIC -> "Auto"
                        RigWorkflowMode.MANUAL -> "Manual"
                        RigWorkflowMode.HYBRID -> "Hybrid"
                    },
                    selected = ui3D.activeRigWorkflow == wf,
                    onClick = { viewModel.switchRigWorkflowMode(wf) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("skel_wf_${wf.name.lowercase()}")
                )
            }
        }

        // Sub-Mode Switch: Edit Skeleton vs Pose Test
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab(
                label = "Edit Bones",
                selected = ui3D.skeletonSubMode == "EDIT",
                onClick = {
                    viewModel.set3DMode(Mode3D.SKELETON)
                    viewModel.setSkeletonSubMode("EDIT")
                },
                modifier = Modifier.weight(1f).testTag("skel_sub_edit")
            )
            StudioSegmentedTab(
                label = "Pose Test",
                selected = ui3D.skeletonSubMode == "POSE",
                onClick = {
                    viewModel.set3DMode(Mode3D.SKELETON)
                    viewModel.setSkeletonSubMode("POSE")
                },
                modifier = Modifier.weight(1f).testTag("skel_sub_pose")
            )
        }

        HorizontalDivider(color = StudioBorderBalancedDark)

        // AUTOMATIC SKELETON GENERATOR SECTION
        if (ui3D.activeRigWorkflow != RigWorkflowMode.MANUAL) {
            Text("Automatic Skeleton Generator", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SkeletonProfile.entries.filter { it != SkeletonProfile.CUSTOM }.forEach { prof ->
                    FilterChip(
                        selected = selectedProfile == prof,
                        onClick = { selectedProfile = prof },
                        label = { Text(prof.label) },
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp).testTag("skel_prof_${prof.name.lowercase()}")
                    )
                }
            }

            if (selectedProfile == SkeletonProfile.HUMAN || selectedProfile == SkeletonProfile.HUMANOID || selectedProfile == SkeletonProfile.STYLIZED) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioSegmentedTab("Fingers", includeFingers, { includeFingers = !includeFingers }, Modifier.weight(1f))
                    StudioSegmentedTab("Face", includeFacial, { includeFacial = !includeFacial }, Modifier.weight(1f))
                    StudioSegmentedTab("Twist", includeTwist, { includeTwist = !includeTwist }, Modifier.weight(1f))
                }
            }
            StudioSegmentedTab(
                label = if (generateIk) "IK Control Rig: ON" else "IK Control Rig: OFF",
                selected = generateIk,
                onClick = { generateIk = !generateIk },
                modifier = Modifier.fillMaxWidth()
            )

            PanelActionButton3D(
                title = if (arm == null) "Analyze & Auto-Generate Skeleton" else "Regenerate ${selectedProfile.label} Skeleton",
                icon = Icons.Outlined.AutoFixHigh,
                onClick = {
                    viewModel.generateAutomaticSkeleton(
                        profile = selectedProfile,
                        includeFingers = includeFingers,
                        includeFacial = includeFacial,
                        includeTwistBones = includeTwist,
                        generateIkControls = generateIk
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("auto_generate_skeleton_button")
            )

            val report = arm?.generationReport ?: ui3D.lastRigAnalysisReport
            if (report != null) {
                Surface(
                    color = StudioPanelCharcoal,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    modifier = Modifier.fillMaxWidth().testTag("skeleton_generation_report_card")
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryRow(
                            label = "Confidence (${report.profile.label})",
                            value = "${(report.confidence * 100f).roundToInt()}%",
                            valueColor = if (report.confidence >= 0.72f) StudioSuccess else StudioWarning
                        )
                        TelemetryRow(
                            label = "Symmetry",
                            value = "${(report.symmetryScore * 100f).roundToInt()}%",
                            valueColor = if (report.symmetryScore >= 0.7f) StudioSuccess else StudioWarning
                        )
                        if (report.detectedLandmarks.isNotEmpty()) {
                            Text(
                                "Landmarks: ${report.detectedLandmarks.joinToString()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondaryBalanced
                            )
                        }
                        report.warnings.forEach { warn ->
                            Text("• $warn", style = MaterialTheme.typography.labelSmall, color = StudioWarning)
                        }
                        if (report.flaggedBoneIds.isNotEmpty()) {
                            Text(
                                "Flagged bones highlighted red (${report.flaggedBoneIds.size}) — adjust in viewport or edit bones below.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioDanger
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = StudioBorderBalancedDark)
        }

        // MANUAL BONE CREATION & EDITING TOOLS
        Text("Manual Bone Tools", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("New Armature", Icons.Outlined.AccessibilityNew, { viewModel.createEmptyArmature() }, Modifier.weight(1f).testTag("create_empty_armature_button"))
            PanelActionButton3D("+ Bone", Icons.Outlined.Add, { viewModel.addManualBone() }, Modifier.weight(1f).testTag("add_manual_bone_button"))
        }
        if (arm != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelActionButton3D("Extrude", Icons.Outlined.UnfoldMore, { viewModel.extrudeActiveBone() }, Modifier.weight(1f).testTag("extrude_bone_button"))
                PanelActionButton3D("Subdivide", Icons.Outlined.CallSplit, { viewModel.subdivideActiveBone(2) }, Modifier.weight(1f).testTag("subdivide_bone_button"))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelActionButton3D("Mirror X", Icons.Outlined.Flip, { viewModel.mirrorSelectedBonesX() }, Modifier.weight(1f).testTag("mirror_bone_button"))
                PanelActionButton3D("Connect", Icons.Outlined.Link, { viewModel.connectOrDisconnectActiveBone() }, Modifier.weight(1f).testTag("connect_bone_button"))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelActionButton3D("Duplicate", Icons.Outlined.ContentCopy, { viewModel.duplicateSelectedBones() }, Modifier.weight(1f).testTag("duplicate_bone_button"))
                PanelActionButton3D("Delete", Icons.Outlined.DeleteOutline, { viewModel.deleteSelectedBones() }, Modifier.weight(1f).testTag("delete_bone_button"))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab("Align X", false, { viewModel.alignActiveBoneToAxis(AxisConstraint3D.X) }, Modifier.weight(1f))
                StudioSegmentedTab("Align Y", false, { viewModel.alignActiveBoneToAxis(AxisConstraint3D.Y) }, Modifier.weight(1f))
                StudioSegmentedTab("Align Z", false, { viewModel.alignActiveBoneToAxis(AxisConstraint3D.Z) }, Modifier.weight(1f))
            }

            if (activeBone != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioSegmentedTab(
                        label = if (activeBone.isLocked) "Unlock Bone" else "Lock Bone",
                        selected = activeBone.isLocked,
                        onClick = { viewModel.toggleActiveBoneLock() },
                        modifier = Modifier.weight(1f).testTag("toggle_bone_lock_button")
                    )
                    StudioSegmentedTab(
                        label = if (activeBone.isIsolated) "Unisolate" else "Isolate",
                        selected = activeBone.isIsolated,
                        onClick = { viewModel.toggleIsolateSelectedBones() },
                        modifier = Modifier.weight(1f).testTag("toggle_bone_isolate_button")
                    )
                }
            }

            HorizontalDivider(color = StudioBorderBalancedDark)
            Text("Display & Hierarchy (${arm.bones.size} bones)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BoneDisplayStyle.entries.forEach { st ->
                    StudioSegmentedTab(
                        label = st.label,
                        selected = arm.displayStyle == st,
                        onClick = { viewModel.updateArmatureDisplaySettings { it.copy(displayStyle = st) } },
                        modifier = Modifier.testTag("bone_style_${st.name.lowercase()}")
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab("X-Ray", arm.xRayBones, { viewModel.updateArmatureDisplaySettings { it.copy(xRayBones = !it.xRayBones) } }, Modifier.weight(1f))
                StudioSegmentedTab("Names", arm.showBoneNames, { viewModel.updateArmatureDisplaySettings { it.copy(showBoneNames = !it.showBoneNames) } }, Modifier.weight(1f))
                StudioSegmentedTab("Sym X", arm.mirrorEditX, { viewModel.updateArmatureDisplaySettings { it.copy(mirrorEditX = !it.mirrorEditX) } }, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab("Axes", arm.showBoneAxes, { viewModel.updateArmatureDisplaySettings { it.copy(showBoneAxes = !it.showBoneAxes) } }, Modifier.weight(1f))
                StudioSegmentedTab("Links", arm.showRelationshipLines, { viewModel.updateArmatureDisplaySettings { it.copy(showRelationshipLines = !it.showRelationshipLines) } }, Modifier.weight(1f))
            }

            // Bone Collections visibility toggles
            val collectionsInUse = arm.bones.map { it.collection }.distinct()
            if (collectionsInUse.isNotEmpty()) {
                Text("Bone Collections", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    collectionsInUse.forEach { col ->
                        val vis = arm.bones.filter { it.collection == col }.any { it.isVisible }
                        StudioSegmentedTab(
                            label = if (vis) col else "$col (Hidden)",
                            selected = vis,
                            onClick = { viewModel.toggleBoneCollectionVisibility(col) }
                        )
                    }
                }
            }

            // Quick Bone Selector List
            Text("Bones (Tap to Select)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            arm.bones.take(40).forEach { b ->
                val isAct = b.id == arm.activeBoneId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isAct) StudioSelectedTintFill else StudioPanelCharcoal)
                        .border(1.dp, if (isAct) StudioPureWhite else StudioHairlineBorder, RoundedCornerShape(6.dp))
                        .clickable { viewModel.selectBoneInArmature(armObj.id, b.id) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (b.parentId != null) "↳ ${b.name}" else b.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isAct) FontWeight.Bold else FontWeight.Normal),
                        color = if (isAct) StudioPureWhite else StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = b.collection,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondaryBalanced
                    )
                }
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        // Editable Skeleton Template Library
        Text("Skeleton Templates", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        if (arm != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = templateNameInput,
                    onValueChange = { templateNameInput = it },
                    singleLine = true,
                    label = { Text("Template Name") },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { viewModel.saveCurrentArmatureAsTemplate(templateNameInput) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("save_skeleton_template_button")
                ) {
                    Text("Save")
                }
            }
        }
        ui3D.savedSkeletonTemplates.forEach { tpl ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioPanelCharcoal)
                    .border(1.dp, StudioHairlineBorder, RoundedCornerShape(6.dp))
                    .clickable { viewModel.applySkeletonTemplate(tpl) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tpl.name, style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                    Text("${tpl.profile.label} · ${tpl.bones.size} bones", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                }
                Text("Apply", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun LeftRiggingStudioPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val armObj = remember(scene.objects, ui3D.selectedObjectIds) { viewModel.resolveTargetArmatureFromList(scene.objects) }
    val arm = armObj?.armatureData
    val targetMesh = remember(scene.objects, ui3D.selectedObjectIds) { viewModel.resolvePrimaryRiggedMesh(scene.objects) }
    val binding = targetMesh?.rigBinding
    val activeBone = arm?.bones?.firstOrNull { it.id == arm.activeBoneId }
    var skinMethod by remember(binding?.skinningMethod) { mutableStateOf(binding?.skinningMethod ?: SkinningMethod.LINEAR_BLEND) }
    var numericWeight by remember { mutableStateOf(1.0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Rigging Workflow", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RigWorkflowMode.entries.forEach { wf ->
                StudioSegmentedTab(
                    label = when (wf) {
                        RigWorkflowMode.AUTOMATIC -> "Auto Rig"
                        RigWorkflowMode.MANUAL -> "Manual Rig"
                        RigWorkflowMode.HYBRID -> "Hybrid"
                    },
                    selected = ui3D.activeRigWorkflow == wf,
                    onClick = { viewModel.switchRigWorkflowMode(wf) },
                    modifier = Modifier.weight(1f).testTag("rig_wf_${wf.name.lowercase()}")
                )
            }
        }

        // Skinning Method Selector
        Text("Deformation Method", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SkinningMethod.entries.forEach { m ->
                StudioSegmentedTab(
                    label = m.label,
                    selected = (binding?.skinningMethod ?: skinMethod) == m,
                    onClick = {
                        skinMethod = m
                        viewModel.setMeshSkinningMethod(m)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("skin_method_${m.name.lowercase()}")
                )
            }
        }

        // Auto vs Manual Binding Controls
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D(
                title = if (binding == null) "Auto Skin Bind" else "Recalc Weights",
                icon = Icons.Outlined.AutoAwesome,
                onClick = { viewModel.runAutomaticSkinning(skinMethod) },
                modifier = Modifier.weight(1f).testTag("auto_skin_bind_button")
            )
            PanelActionButton3D(
                title = "Empty Bind",
                icon = Icons.Outlined.Edit,
                onClick = { viewModel.bindManualEmptyRig(skinMethod) },
                modifier = Modifier.weight(1f).testTag("manual_empty_bind_button")
            )
        }

        // Heatmap & Live Paint Controls
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab(
                label = if (ui3D.weightHeatmapEnabled) "Heatmap: ON" else "Heatmap: OFF",
                selected = ui3D.weightHeatmapEnabled,
                onClick = { viewModel.toggleWeightHeatmap() },
                modifier = Modifier.weight(1f).testTag("toggle_weight_heatmap_button")
            )
            StudioSegmentedTab(
                label = if (ui3D.weightPaintMode) "Paint: ON" else "Paint: OFF",
                selected = ui3D.weightPaintMode,
                onClick = { viewModel.toggleWeightPaintMode() },
                modifier = Modifier.weight(1f).testTag("toggle_weight_paint_button")
            )
        }

        if (ui3D.weightPaintMode || ui3D.activeRigWorkflow != RigWorkflowMode.AUTOMATIC) {
            Surface(
                color = StudioPanelCharcoal,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Weight Paint (${activeBone?.name ?: "Select a Bone"})",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioPureWhite
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WeightPaintTool.entries.forEach { t ->
                            StudioSegmentedTab(
                                label = t.label,
                                selected = ui3D.weightPaintTool == t,
                                onClick = { viewModel.updateWeightPaintSettings(tool = t) },
                                modifier = Modifier.testTag("weight_tool_${t.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        "Weight: ${String.format("%.2f", ui3D.weightPaintValue)} · Radius: ${String.format("%.2fm", ui3D.weightPaintRadius)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondaryBalanced
                    )
                    Slider(
                        value = ui3D.weightPaintValue,
                        onValueChange = { viewModel.updateWeightPaintSettings(value = it) },
                        valueRange = 0f..1f
                    )
                    Slider(
                        value = ui3D.weightPaintRadius,
                        onValueChange = { viewModel.updateWeightPaintSettings(radius = it) },
                        valueRange = 0.04f..1.2f
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Slider(
                            value = numericWeight,
                            onValueChange = { numericWeight = it },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { viewModel.applyBatchWeightOperation("ASSIGN_SELECTED", numericWeight) },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp).testTag("assign_numeric_weight_button")
                        ) {
                            Text("Set ${String.format("%.2f", numericWeight)}")
                        }
                    }
                }
            }
        }

        // Batch Weight Cleanup & Transfer Tools
        Text("Weight Processing & Cleanup", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Smooth", Icons.Outlined.BlurOn, { viewModel.applyBatchWeightOperation("SMOOTH") }, Modifier.weight(1f).testTag("weights_smooth_button"))
            PanelActionButton3D("Normalize", Icons.Outlined.Equalizer, { viewModel.applyBatchWeightOperation("NORMALIZE") }, Modifier.weight(1f).testTag("weights_normalize_button"))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Limit 4", Icons.Outlined.Filter4, { viewModel.applyBatchWeightOperation("LIMIT4") }, Modifier.weight(1f).testTag("weights_limit_button"))
            PanelActionButton3D("Clean", Icons.Outlined.CleaningServices, { viewModel.applyBatchWeightOperation("CLEAN") }, Modifier.weight(1f).testTag("weights_clean_button"))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PanelActionButton3D("Mirror X", Icons.Outlined.Flip, { viewModel.applyBatchWeightOperation("MIRROR_X") }, Modifier.weight(1f).testTag("weights_mirror_button"))
            PanelActionButton3D("Transfer", Icons.Outlined.SwapHoriz, { viewModel.applyBatchWeightOperation("TRANSFER_SOURCE") }, Modifier.weight(1f).testTag("weights_transfer_button"))
        }

        // Rigid Mechanical Attachment & Vertex Groups
        if (binding != null && arm != null) {
            if (binding.skinningMethod == SkinningMethod.RIGID_ATTACHMENT) {
                Text("Rigid Attached Bone", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    arm.bones.forEach { b ->
                        StudioSegmentedTab(
                            label = b.name,
                            selected = binding.rigidAttachedBoneId == b.id,
                            onClick = { viewModel.setRigidBoneAttachment(b.id) }
                        )
                    }
                }
            }
            Text("Vertex Groups (${binding.vertexGroups.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            binding.vertexGroups.take(24).forEach { vg ->
                val isAct = vg.boneId == arm.activeBoneId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isAct) StudioSelectedTintFill else StudioPanelCharcoal)
                        .border(1.dp, if (isAct) StudioPureWhite else StudioHairlineBorder, RoundedCornerShape(6.dp))
                        .clickable {
                            armObj.let { viewModel.selectBoneInArmature(it.id, vg.boneId) }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vg.boneName, style = MaterialTheme.typography.labelSmall, color = StudioPureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${vg.weights.size} verts weighted", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    }
                    IconButton(
                        onClick = { viewModel.toggleVertexGroupLock(vg.boneId) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (vg.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            contentDescription = "Toggle vertex group lock",
                            tint = if (vg.locked) StudioWarning else StudioTextSecondaryBalanced
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LeftIkConstraintsStudioPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val armObj = remember(scene.objects, ui3D.selectedObjectIds) { viewModel.resolveTargetArmatureFromList(scene.objects) }
    val arm = armObj?.armatureData
    val bone = arm?.bones?.firstOrNull { it.id == arm.activeBoneId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (arm == null || bone == null) {
            Text("Create or select an Armature & Bone to configure IK/FK, Limits & Constraints.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
            return
        }

        Text("Active Bone: ${bone.name}", style = MaterialTheme.typography.titleSmall, color = StudioPureWhite)

        // Bone Role & Custom Control Shape
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Deform", bone.isDeformBone, { viewModel.updateActiveBoneLimits(isDeform = !bone.isDeformBone) }, Modifier.weight(1f))
            StudioSegmentedTab("Control", bone.isControlBone, { viewModel.updateActiveBoneLimits(isControl = !bone.isControlBone) }, Modifier.weight(1f))
        }
        Text("Control Handle Shape", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ControlShapeType.entries.forEach { sh ->
                StudioSegmentedTab(
                    label = sh.label,
                    selected = bone.controlShape == sh,
                    onClick = { viewModel.updateActiveBoneLimits(controlShape = sh) },
                    modifier = Modifier.testTag("ctrl_shape_${sh.name.lowercase()}")
                )
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)

        // IK / FK Solver Settings
        Text("Inverse / Forward Kinematics", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        StudioSegmentedTab(
            label = if (bone.useIk) "IK Solver: ENABLED" else "IK Solver: DISABLED",
            selected = bone.useIk,
            onClick = { viewModel.configureActiveBoneIk(useIk = !bone.useIk) },
            modifier = Modifier.fillMaxWidth().testTag("toggle_bone_ik_button")
        )
        if (bone.useIk) {
            Text("IK ↔ FK Blend: ${(bone.ikFkBlend * 100f).roundToInt()}% IK", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Slider(
                value = bone.ikFkBlend,
                onValueChange = { viewModel.configureActiveBoneIk(ikFkBlend = it, isContinuous = true) },
                onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                valueRange = 0f..1f
            )
            Text("Chain Length: ${bone.ikChainLength}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..5).forEach { cl ->
                    StudioSegmentedTab(
                        label = "$cl",
                        selected = bone.ikChainLength == cl,
                        onClick = { viewModel.configureActiveBoneIk(chainLength = cl) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text("IK Target Bone", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                arm.bones.filter { it.id != bone.id }.forEach { candidate ->
                    StudioSegmentedTab(
                        label = candidate.name,
                        selected = bone.ikTargetBoneId == candidate.id,
                        onClick = { viewModel.configureActiveBoneIk(targetBoneId = candidate.id) }
                    )
                }
            }
            Text("Pole Target Bone", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                arm.bones.filter { it.id != bone.id }.forEach { candidate ->
                    StudioSegmentedTab(
                        label = candidate.name,
                        selected = bone.ikPoleBoneId == candidate.id,
                        onClick = { viewModel.configureActiveBoneIk(poleBoneId = candidate.id) }
                    )
                }
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)

        // Mechanical Joint Type & Angle Rotation Limits
        Text("Mechanical Joint & Limits", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MechanicalJointType.entries.forEach { mj ->
                StudioSegmentedTab(
                    label = mj.label,
                    selected = bone.mechanicalJoint == mj,
                    onClick = { viewModel.updateActiveBoneLimits(mechJoint = mj) }
                )
            }
        }
        val lim = bone.rotationLimits
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("Limit X", lim.enabledX, { viewModel.updateActiveBoneLimits(limits = lim.copy(enabledX = !lim.enabledX)) }, Modifier.weight(1f))
            StudioSegmentedTab("Limit Y", lim.enabledY, { viewModel.updateActiveBoneLimits(limits = lim.copy(enabledY = !lim.enabledY)) }, Modifier.weight(1f))
            StudioSegmentedTab("Limit Z", lim.enabledZ, { viewModel.updateActiveBoneLimits(limits = lim.copy(enabledZ = !lim.enabledZ)) }, Modifier.weight(1f))
        }

        HorizontalDivider(color = StudioBorderBalancedDark)

        // Bone Constraints Stack
        Text("Bone Constraints (${bone.constraints.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BoneConstraintType.entries.forEach { ct ->
                OutlinedButton(
                    onClick = { viewModel.addConstraintToActiveBone(ct) },
                    modifier = Modifier.defaultMinSize(minHeight = 40.dp).testTag("add_constraint_${ct.name.lowercase()}")
                ) {
                    Text("+ ${ct.label}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        bone.constraints.forEach { c ->
            Surface(
                color = StudioPanelCharcoal,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.type.label, style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
                        val tName = arm.bones.firstOrNull { it.id == c.targetBoneId }?.name ?: "None"
                        Text("Target: $tName · Inf ${String.format("%.2f", c.influence)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                    }
                    IconButton(onClick = { viewModel.toggleConstraintOnActiveBone(c.id) }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            if (c.enabled) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = "Toggle constraint",
                            tint = if (c.enabled) StudioSuccess else StudioDisabledBalanced
                        )
                    }
                    IconButton(onClick = { viewModel.removeConstraintFromActiveBone(c.id) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove constraint", tint = StudioDanger)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LeftRigValidationPosePage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val arm = remember(scene.objects, ui3D.selectedObjectIds) {
        viewModel.resolveTargetArmatureFromList(scene.objects)?.armatureData
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PanelActionButton3D(
            title = "Run Comprehensive Rig Validation",
            icon = Icons.Outlined.VerifiedUser,
            onClick = { viewModel.runRigValidation() },
            modifier = Modifier.fillMaxWidth().testTag("run_rig_validation_button")
        )

        val report = ui3D.lastRigValidationReport
        if (report != null) {
            Surface(
                color = StudioPanelCharcoal,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (report.isRigReady) StudioSuccess else StudioWarning),
                modifier = Modifier.fillMaxWidth().testTag("rig_validation_report_card")
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TelemetryRow(
                        label = "Rig Readiness",
                        value = if (report.isRigReady) "READY" else "${report.errorCount} ERR / ${report.warningCount} WARN",
                        valueColor = if (report.isRigReady) StudioSuccess else StudioWarning
                    )
                    TelemetryRow("Weight Coverage", "${report.weightCoveragePercent.roundToInt()}%")
                    report.passedChecks.forEach { ok ->
                        Text("✓ $ok", style = MaterialTheme.typography.labelSmall, color = StudioSuccess)
                    }
                    report.issues.forEach { issue ->
                        Surface(
                            color = StudioSecondaryPanelDark,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                        ) {
                            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "[${issue.severity.label}] ${issue.message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (issue.severity == RigIssueSeverity.ERROR) StudioDanger else StudioWarning
                                )
                                if (issue.suggestedFix.isNotBlank()) {
                                    Text(issue.suggestedFix, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
                                }
                                issue.autoFixActionId?.let { fixId ->
                                    OutlinedButton(
                                        onClick = { viewModel.applyRigValidationFix(fixId) },
                                        modifier = Modifier.defaultMinSize(minHeight = 40.dp).testTag("autofix_$fixId")
                                    ) {
                                        Text("Auto-Fix")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)

        // Non-Destructive Rig Pose Testing (Phase 3 verification ONLY, not Phase 6 animation)
        Text("Non-Destructive Pose Testing", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Text(
            "Verify joint bending, limits, IK targets, and skinning quality without modifying rest geometry.",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondaryBalanced
        )
        PanelActionButton3D(
            title = "Reset All Bones to Rest Pose",
            icon = Icons.Outlined.RestartAlt,
            onClick = { viewModel.resetPoseToRest() },
            modifier = Modifier.fillMaxWidth().testTag("reset_rest_pose_button")
        )
        PoseTestPreset.entries.filter { it != PoseTestPreset.REST_POSE }.forEach { preset ->
            val active = ui3D.lastActivePreset == preset && (arm?.isPoseTesting == true)
            StudioSegmentedTab(
                label = "${preset.category}: ${preset.label}",
                selected = active,
                onClick = { viewModel.applyPoseTestPreset(preset) },
                modifier = Modifier.fillMaxWidth().testTag("pose_preset_${preset.name.lowercase()}")
            )
        }
    }
}

@Composable
internal fun RightBoneRigPropertiesPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel
) {
    val armObj = remember(scene.objects, ui3D.selectedObjectIds) { viewModel.resolveTargetArmatureFromList(scene.objects) }
    val arm = armObj?.armatureData
    val bone = arm?.bones?.firstOrNull { it.id == arm.activeBoneId }

    if (arm == null || bone == null) {
        Text("Select an Armature bone in the 3D viewport or Skeleton Studio to inspect & edit coordinates.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondaryBalanced)
        return
    }

    var renameInput by remember(bone.id, bone.name) { mutableStateOf(bone.name) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = renameInput,
                onValueChange = { renameInput = it },
                label = { Text("Bone Name") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("bone_name_input")
            )
            OutlinedButton(
                onClick = { viewModel.renameActiveBone(renameInput) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Set")
            }
        }

        // Parent Bone Selector
        Text("Parent Bone", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab("None", bone.parentId == null, { viewModel.reparentActiveBone(null) })
            arm.bones.filter { it.id != bone.id }.take(20).forEach { candidate ->
                StudioSegmentedTab(
                    label = candidate.name,
                    selected = bone.parentId == candidate.id,
                    onClick = { viewModel.reparentActiveBone(candidate.id) }
                )
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Rest Head (Local)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        DoubleTransformEditor(
            objectId = "${bone.id}_head",
            prefix = "bone_head",
            x = bone.headX.toDouble(),
            y = bone.headY.toDouble(),
            z = bone.headZ.toDouble(),
            minVal = -1000.0,
            quickSteps = listOf(-0.1 to "-0.1", 0.1 to "+0.1", 0.25 to "+0.25"),
            onApply = { nx, ny, nz ->
                viewModel.editActiveBoneTransform(newHead = Vec3(nx.toFloat(), ny.toFloat(), nz.toFloat()))
            }
        )

        Text("Rest Tail (Local)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        DoubleTransformEditor(
            objectId = "${bone.id}_tail",
            prefix = "bone_tail",
            x = bone.tailX.toDouble(),
            y = bone.tailY.toDouble(),
            z = bone.tailZ.toDouble(),
            minVal = -1000.0,
            quickSteps = listOf(-0.1 to "-0.1", 0.1 to "+0.1", 0.25 to "+0.25"),
            onApply = { nx, ny, nz ->
                viewModel.editActiveBoneTransform(newTail = Vec3(nx.toFloat(), ny.toFloat(), nz.toFloat()))
            }
        )

        Text("Bone Roll: ${bone.rollDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        Slider(
            value = bone.rollDeg.coerceIn(-180f, 180f),
            onValueChange = { viewModel.editActiveBoneTransform(rollDeg = it) },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = -180f..180f
        )

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Live Pose Offset Rotation (Testing)", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        RotationAxisSliders(
            x = bone.poseRotX,
            y = bone.poseRotY,
            z = bone.poseRotZ,
            onChangeFinished = { viewModel.finishInteractiveEdit3D() },
            onChange = { rx, ry, rz ->
                viewModel.setActiveBonePoseTransform(rotX = rx, rotY = ry, rotZ = rz, isContinuous = true)
            }
        )

        PanelActionButton3D(
            title = "Reset Pose",
            icon = Icons.Outlined.RestartAlt,
            onClick = { viewModel.resetPoseToRest() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
