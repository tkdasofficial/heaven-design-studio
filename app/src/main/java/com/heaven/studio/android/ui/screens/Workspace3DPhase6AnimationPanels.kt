package com.heaven.studio.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.ui.components.StudioIconButton
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.theme.*
import com.heaven.studio.android.ui.viewmodel.*
import kotlin.math.roundToInt

/**
 * Left Panel Animation Studio Page routing cleanly across all Phase 6 animation tools.
 */
@Composable
fun LeftAnimationStudioPage3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    val studioTabs = remember {
        listOf(
            AnimWorkspaceSubTab.CLIPS,
            AnimWorkspaceSubTab.LAYERS,
            AnimWorkspaceSubTab.POSES,
            AnimWorkspaceSubTab.CHARACTER_RETARGET,
            AnimWorkspaceSubTab.FACIAL_LIPSYNC,
            AnimWorkspaceSubTab.SHAPE_KEYS,
            AnimWorkspaceSubTab.MECHANICAL,
            AnimWorkspaceSubTab.STATE_MACHINE,
            AnimWorkspaceSubTab.BAKE_CLEANUP
        )
    }
    val activeTab = if (ui3D.animRightSubTab in studioTabs) ui3D.animRightSubTab else AnimWorkspaceSubTab.CLIPS

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 130.dp
        val spacing = if (maxHeight < 210.dp) 4.dp else 6.dp
        val pageScrollModifier = if (isCompactHeight) {
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxSize()
        }

        Column(modifier = pageScrollModifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
            // Quick Enter/Exit Animation Dock + Mode strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioSegmentedTab(
                    label = if (ui3D.mode == Mode3D.ANIMATE) "Animate On" else "Enter Animate",
                    selected = ui3D.mode == Mode3D.ANIMATE,
                    onClick = { viewModel.set3DMode(if (ui3D.mode == Mode3D.ANIMATE) Mode3D.OBJECT else Mode3D.ANIMATE) },
                    modifier = Modifier.weight(1f).testTag("anim_mode_toggle_btn")
                )
                StudioSegmentedTab(
                    label = if (ui3D.animDockExpanded) "Hide Dock" else "Timeline",
                    selected = ui3D.animDockExpanded,
                    onClick = { viewModel.setAnimDockExpanded(!ui3D.animDockExpanded) },
                    modifier = Modifier.weight(1f).testTag("anim_dock_toggle")
                )
            }

            // Studio section pill selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                studioTabs.forEach { tab ->
                    StudioSegmentedTab(
                        label = when (tab) {
                            AnimWorkspaceSubTab.CLIPS -> "Clips"
                            AnimWorkspaceSubTab.LAYERS -> "Layers"
                            AnimWorkspaceSubTab.POSES -> "Poses"
                            AnimWorkspaceSubTab.CHARACTER_RETARGET -> "Mocap"
                            AnimWorkspaceSubTab.FACIAL_LIPSYNC -> "Facial"
                            AnimWorkspaceSubTab.SHAPE_KEYS -> "Morphs"
                            AnimWorkspaceSubTab.MECHANICAL -> "Drivers"
                            AnimWorkspaceSubTab.STATE_MACHINE -> "States"
                            AnimWorkspaceSubTab.BAKE_CLEANUP -> "Bake"
                            else -> tab.label
                        },
                        selected = activeTab == tab,
                        onClick = { viewModel.setAnimRightSubTab(tab) },
                        modifier = Modifier.testTag("anim_studio_tab_${tab.name.lowercase()}")
                    )
                }
            }

            HorizontalDivider(color = StudioBorderBalancedDark)

            val contentBoxModifier = if (isCompactHeight) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.weight(1f).fillMaxWidth()
            }
            Box(modifier = contentBoxModifier) {
                val innerScroll = !isCompactHeight
                when (activeTab) {
                    AnimWorkspaceSubTab.CLIPS -> ClipsAndMarkersPanel3D(scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.LAYERS -> LayersAndMasksPanel3D(ui3D, scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.POSES -> PoseLibraryPanel3D(scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.CHARACTER_RETARGET -> CharacterAndRetargetPanel3D(ui3D, scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.FACIAL_LIPSYNC -> FacialAndLipSyncPanel3D(ui3D, scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.SHAPE_KEYS -> ShapeKeysStudioPanel3D(scene, primarySelected, viewModel, innerScroll)
                    AnimWorkspaceSubTab.MECHANICAL -> MechanicalDriversPanel3D(scene, primarySelected, viewModel, innerScroll)
                    AnimWorkspaceSubTab.STATE_MACHINE -> StateMachinePanel3D(ui3D, scene, viewModel, innerScroll)
                    AnimWorkspaceSubTab.BAKE_CLEANUP -> BakeAndCleanupPanel3D(ui3D, viewModel, innerScroll)
                    else -> Unit
                }
            }
        }
    }
}

/**
 * Upgraded Right Animation Page preserving existing testTags (`tl3d_start`, `tl3d_play`,
 * `tl3d_end`, `tl3d_insert_keyframe`) and exposing Phase 6 interpolation & studio shortcuts.
 */
@Composable
fun Workspace3DPhase6RightAnimationPage(
    scene: Workspace3DDocument,
    ui3D: Workspace3DUiState,
    selectedObject: SceneObject3D?,
    viewModel: WorkspaceViewModel
) {
    var interpolation by remember { mutableStateOf(KeyframeInterpolationType.BEZIER) }
    val activeClip = remember(scene.animationClips, scene.activeClipId) {
        Workspace3DPhase6AnimationController.resolveActiveClip(scene)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "${activeClip.name} · Frame ${scene.currentFrame} / ${activeClip.endFrame} (${activeClip.fps} fps)",
            style = MaterialTheme.typography.labelMedium,
            color = StudioPureWhite
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioIconButton(Icons.Outlined.SkipPrevious, "Start", "tl3d_start", compact = true, onClick = { viewModel.scrubFrame3D(activeClip.startFrame) })
            StudioIconButton(
                icon = if (ui3D.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                label = if (ui3D.isPlaying) "Pause" else "Play",
                testTag = "tl3d_play",
                selected = ui3D.isPlaying,
                shape = CircleShape,
                compact = true,
                onClick = { viewModel.togglePlayback3D() }
            )
            StudioIconButton(Icons.Outlined.SkipNext, "End", "tl3d_end", compact = true, onClick = { viewModel.scrubFrame3D(activeClip.endFrame) })
            StudioSegmentedTab("Loop", activeClip.loopEnabled, { viewModel.updateActiveClipTiming3D(loopEnabled = !activeClip.loopEnabled) }, Modifier.weight(1f))
        }
        Slider(
            value = scene.currentFrame.toFloat().coerceIn(activeClip.startFrame.toFloat(), activeClip.endFrame.coerceAtLeast(activeClip.startFrame + 1).toFloat()),
            onValueChange = {
                viewModel.notifyInteraction3D()
                viewModel.scrubFrame3D(it.roundToInt())
            },
            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
            valueRange = activeClip.startFrame.toFloat()..activeClip.endFrame.coerceAtLeast(activeClip.startFrame + 1).toFloat()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(KeyframeInterpolationType.LINEAR, KeyframeInterpolationType.BEZIER, KeyframeInterpolationType.STEPPED).forEach { interp ->
                StudioSegmentedTab(
                    label = when (interp) {
                        KeyframeInterpolationType.STEPPED -> "Step"
                        else -> interp.label
                    },
                    selected = interpolation == interp,
                    onClick = { interpolation = interp },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { viewModel.insertSmartKeyframe3D(interpolation) },
                enabled = selectedObject != null || scene.materials.isNotEmpty(),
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

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioSegmentedTab(
                label = "Auto-Key",
                selected = scene.animPreferences.autoKeyEnabled,
                onClick = { viewModel.toggleAutoKey3D() },
                modifier = Modifier.weight(1f)
            )
            StudioSegmentedTab(
                label = "Open Dock",
                selected = ui3D.animDockExpanded,
                onClick = { viewModel.setAnimDockExpanded(!ui3D.animDockExpanded) },
                modifier = Modifier.weight(1f)
            )
        }

        Button(
            onClick = {
                viewModel.set3DMode(Mode3D.ANIMATE)
                viewModel.navigateLeft3D(LeftPanelPage3D.ANIMATION_STUDIO)
            },
            modifier = Modifier.fillMaxWidth().testTag("right_open_anim_studio_btn"),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(Icons.Outlined.MovieCreation, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Open Full Animation Studio", fontSize = 11.sp)
        }

        Text(
            "Supports Keyframe Transform, Bones, Morph Shape Keys, Lights, Cameras & Materials.",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondaryBalanced
        )
    }
}

@Composable
internal fun ClipsAndMarkersPanel3D(
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val activeClip = Workspace3DPhase6AnimationController.resolveActiveClip(scene)
    var newClipName by remember { mutableStateOf("") }
    var markerName by remember { mutableStateOf("") }
    var eventName by remember { mutableStateOf("") }
    var customFpsText by remember(activeClip.id, activeClip.fps) { mutableStateOf(activeClip.fps.toString()) }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Animation Clips (${scene.animationClips.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = newClipName,
                onValueChange = { newClipName = it },
                placeholder = { Text("Clip name", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.addAnimationClip3D(newClipName.ifBlank { "Clip_${scene.animationClips.size + 1}" })
                    newClipName = ""
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("anim_new_clip_btn")
            ) { Text("+ Clip", fontSize = 11.sp) }
        }

        scene.animationClips.forEach { clip ->
            val isSel = clip.id == activeClip.id
            Surface(
                color = if (isSel) StudioSelectedTintFill else StudioPanelCharcoal,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isSel) StudioPureWhite else StudioBorderBalancedDark),
                modifier = Modifier.fillMaxWidth().clickable { viewModel.selectAnimationClip3D(clip.id) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(clip.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${clip.startFrame}..${clip.endFrame} · ${clip.fps}fps · ${clip.tracks.size} trk", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                    }
                    if (scene.animationClips.size > 1) {
                        IconButton(onClick = { viewModel.deleteAnimationClip3D(clip.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Delete, "Delete Clip", tint = StudioDanger, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { viewModel.duplicateActiveClip3D() }, modifier = Modifier.weight(1f)) {
                Text("Duplicate Clip", fontSize = 10.sp)
            }
            StudioSegmentedTab("Loop", activeClip.loopEnabled, { viewModel.updateActiveClipTiming3D(loopEnabled = !activeClip.loopEnabled) }, Modifier.weight(0.7f))
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Frame Rate (FPS) & Range", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(12, 15, 24, 25, 30, 48, 50, 60).forEach { fpsVal ->
                StudioSegmentedTab(
                    label = "$fpsVal",
                    selected = activeClip.fps == fpsVal,
                    onClick = { viewModel.updateActiveClipTiming3D(fps = fpsVal) },
                    modifier = Modifier.testTag("anim_fps_$fpsVal")
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customFpsText,
                onValueChange = { customFpsText = it },
                label = { Text("FPS", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { customFpsText.toIntOrNull()?.let { viewModel.updateActiveClipTiming3D(fps = it) } }) {
                Text("Set FPS", fontSize = 10.sp)
            }
            OutlinedButton(onClick = { viewModel.updateActiveClipTiming3D(endFrame = (activeClip.endFrame + 30).coerceAtMost(2400)) }) {
                Text("+30f", fontSize = 10.sp)
            }
        }

        HorizontalDivider(color = StudioBorderBalancedDark)
        Text("Markers (${activeClip.markers.size}) & Events (${activeClip.events.size})", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(value = markerName, onValueChange = { markerName = it }, placeholder = { Text("Marker label", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { viewModel.addAnimationMarker3D(markerName); markerName = "" }) { Text("+Mark", fontSize = 10.sp) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(value = eventName, onValueChange = { eventName = it }, placeholder = { Text("Event (e.g. Footstep)", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { viewModel.addAnimationEvent3D(eventName.ifBlank { "Event" }, "Gameplay"); eventName = "" }) { Text("+Ev", fontSize = 10.sp) }
        }
        activeClip.markers.forEach { m ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("F${m.frame.roundToInt()} · ${m.name}", fontSize = 10.sp, color = StudioWarning)
                TextButton(onClick = { viewModel.deleteAnimationMarker3D(m.id) }) { Text("Rm", fontSize = 10.sp) }
            }
        }
        activeClip.events.forEach { ev ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("F${ev.frame.roundToInt()} · ${ev.name} [${ev.category}]", fontSize = 10.sp, color = StudioInfo)
                TextButton(onClick = { viewModel.deleteAnimationEvent3D(ev.id) }) { Text("Rm", fontSize = 10.sp) }
            }
        }
    }
}

@Composable
internal fun LayersAndMasksPanel3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val activeClip = Workspace3DPhase6AnimationController.resolveActiveClip(scene)
    var newLayerName by remember { mutableStateOf("") }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Animation Layers & Bone Masks", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = newLayerName,
                onValueChange = { newLayerName = it },
                placeholder = { Text("Layer name", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.addAnimationLayer3D(newLayerName.ifBlank { "UpperLayer_${activeClip.layers.size + 1}" })
                    newLayerName = ""
                },
                modifier = Modifier.testTag("anim_add_layer_btn")
            ) { Text("+ Layer", fontSize = 10.sp) }
        }

        activeClip.layers.forEach { layer ->
            val isSel = ui3D.selectedLayerId == layer.id
            Surface(
                color = if (isSel) StudioSelectedTintFill else StudioPanelCharcoal,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (isSel) StudioPureWhite else StudioBorderBalancedDark),
                modifier = Modifier.fillMaxWidth().clickable { viewModel.selectAnimationLayer3D(layer.id) }
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${layer.name} (${layer.tracks.size} trk)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioSegmentedTab("Mute", layer.muted, { viewModel.updateAnimationLayer3D(layer.id) { it.copy(muted = !it.muted) } })
                            StudioSegmentedTab("Solo", layer.solo, { viewModel.updateAnimationLayer3D(layer.id) { it.copy(solo = !it.solo) } })
                            if (layer.id != "layer_base") {
                                IconButton(onClick = { viewModel.deleteAnimationLayer3D(layer.id) }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Outlined.Delete, "Delete Layer", tint = StudioDanger, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AnimationBlendMode.entries.forEach { bm ->
                            StudioSegmentedTab(bm.label, layer.blendMode == bm, {
                                viewModel.updateAnimationLayer3D(layer.id) { it.copy(blendMode = bm) }
                            }, Modifier.weight(1f))
                        }
                    }
                    Text("Weight ${(layer.weight * 100).roundToInt()}%", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                    Slider(
                        value = layer.weight,
                        onValueChange = { w -> viewModel.updateAnimationLayer3D(layer.id) { it.copy(weight = w) } },
                        valueRange = 0f..1f
                    )
                    Text("Bone Mask Preset", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BodyRegionMaskPreset.entries.filter { it != BodyRegionMaskPreset.CUSTOM }.forEach { preset ->
                            StudioSegmentedTab(
                                label = preset.label,
                                selected = layer.boneMask?.preset == preset,
                                onClick = {
                                    viewModel.updateAnimationLayer3D(layer.id) {
                                        it.copy(boneMask = BoneMask("mask_${layer.id}", preset.label, preset))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PoseLibraryPanel3D(
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    var poseName by remember { mutableStateOf("") }
    var blendPercent by remember { mutableStateOf(1f) }
    var selectedOnly by remember { mutableStateOf(false) }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Pose Library & Mirroring", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = poseName,
                onValueChange = { poseName = it },
                placeholder = { Text("Pose name", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { viewModel.capturePoseAsset3D(poseName.ifBlank { "Pose_${scene.poseLibrary.size + 1}" }); poseName = "" },
                modifier = Modifier.testTag("anim_capture_pose_btn")
            ) { Text("Capture", fontSize = 10.sp) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { viewModel.mirrorArmaturePose3D() },
                modifier = Modifier.weight(1f).testTag("anim_mirror_pose_btn")
            ) { Text("Mirror Pose L↔R", fontSize = 10.sp) }
            StudioSegmentedTab("Sel Bones", selectedOnly, { selectedOnly = !selectedOnly }, Modifier.weight(0.8f))
        }
        Text("Apply Blend: ${(blendPercent * 100).roundToInt()}%", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
        Slider(value = blendPercent, onValueChange = { blendPercent = it }, valueRange = 0.05f..1f)

        if (scene.poseLibrary.isEmpty()) {
            Text("Pose your skeleton bones and tap Capture to build a reusable pose library.", fontSize = 11.sp, color = StudioTextSecondaryBalanced)
        } else {
            scene.poseLibrary.forEach { pose ->
                Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pose.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                            Text("${pose.bones.size} bones · ${pose.category}", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { viewModel.applyPoseAsset3D(pose.id, blendPercent, selectedOnly) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Apply", fontSize = 10.sp)
                            }
                            IconButton(onClick = { viewModel.deletePoseAsset3D(pose.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Outlined.Delete, "Delete Pose", tint = StudioDanger, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CharacterAndRetargetPanel3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val activeClip = Workspace3DPhase6AnimationController.resolveActiveClip(scene)
    val bvhLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBvhFileToArmature3D(uri)
    }

    val activeArm = scene.objects.firstOrNull { it.kind == ObjectKind3D.ARMATURE }?.armatureData
    var footStart by remember { mutableStateOf(activeClip.startFrame) }
    var footEnd by remember { mutableStateOf(minOf(activeClip.endFrame, activeClip.startFrame + 15)) }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Character Motion & BVH Retargeting", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)

        Button(
            onClick = { bvhLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth().testTag("anim_import_bvh_btn")
        ) {
            Icon(Icons.Outlined.DirectionsRun, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Import & Retarget .BVH Mocap", fontSize = 11.sp)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmentedTab(
                label = "Motion Arcs",
                selected = scene.animPreferences.showMotionArcs,
                onClick = { viewModel.updateAnimPreferences3D { it.copy(showMotionArcs = !it.showMotionArcs) } },
                modifier = Modifier.weight(1f).testTag("anim_motion_arcs_toggle")
            )
            OutlinedButton(
                onClick = { viewModel.makeClipLoopSeamless3D() },
                modifier = Modifier.weight(1f).testTag("anim_loop_seamless_btn")
            ) { Text("Clean Loop", fontSize = 10.sp) }
        }

        // Root Motion Controls
        val rm = activeClip.rootMotionSettings
        Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Root Motion Extraction", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                    Switch(checked = rm.enabled, onCheckedChange = { en -> viewModel.updateRootMotion3D { it.copy(enabled = en) } })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioSegmentedTab("XZ", rm.extractHorizontalTranslation, { viewModel.updateRootMotion3D { it.copy(extractHorizontalTranslation = !it.extractHorizontalTranslation) } }, Modifier.weight(1f))
                    StudioSegmentedTab("Y", rm.extractVerticalTranslation, { viewModel.updateRootMotion3D { it.copy(extractVerticalTranslation = !it.extractVerticalTranslation) } }, Modifier.weight(1f))
                    StudioSegmentedTab("Stride ${rm.strideScale}x", true, {
                        val nextS = if (rm.strideScale > 1.3f) 0.75f else rm.strideScale + 0.25f
                        viewModel.updateRootMotion3D { it.copy(strideScale = nextS) }
                    }, Modifier.weight(1.2f))
                }
            }
        }

        // Foot Contact Stabilization
        if (activeArm != null) {
            val footBone = activeArm.bones.firstOrNull { "foot" in it.name.lowercase() } ?: activeArm.bones.firstOrNull()
            if (footBone != null) {
                Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Foot Lock (${footBone.name})", fontSize = 11.sp, color = StudioPureWhite)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Start:", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                                TextButton(
                                    onClick = { footStart = (footStart - 1).coerceAtLeast(activeClip.startFrame) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp).testTag("foot_start_dec")
                                ) { Text("-", fontSize = 12.sp) }
                                Text("F$footStart", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = StudioPureWhite)
                                TextButton(
                                    onClick = { footStart = (footStart + 1).coerceAtMost(footEnd) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp).testTag("foot_start_inc")
                                ) { Text("+", fontSize = 12.sp) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("End:", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                                TextButton(
                                    onClick = { footEnd = (footEnd - 1).coerceAtLeast(footStart) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp).testTag("foot_end_dec")
                                ) { Text("-", fontSize = 12.sp) }
                                Text("F$footEnd", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = StudioPureWhite)
                                TextButton(
                                    onClick = { footEnd = (footEnd + 1).coerceAtMost(activeClip.endFrame) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp).testTag("foot_end_inc")
                                ) { Text("+", fontSize = 12.sp) }
                            }
                        }
                        Button(
                            onClick = { viewModel.stabilizeFootContact3D(footBone.id, footStart, footEnd) },
                            modifier = Modifier.fillMaxWidth().testTag("anim_pin_foot_btn")
                        ) { Text("Pin Foot Contact F$footStart..F$footEnd", fontSize = 10.sp) }
                    }
                }
            }
        }

        // Retarget Report & Manual Bone Mapping Override Editor
        val activeProfile = scene.retargetProfiles.lastOrNull()
        val report = ui3D.lastRetargetReport
        if (report != null || activeProfile != null) {
            HorizontalDivider(color = StudioBorderBalancedDark)
            Text("Retarget Mapping & Diagnostics", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            if (report != null) {
                Text(
                    "Mapped ${report.mappedCount} bone(s) · Transferred ${report.transferredKeyframes} keys · Scale ${String.format(java.util.Locale.US, "%.2fx", report.profile.hipHeightRatio)}",
                    fontSize = 10.sp,
                    color = StudioSuccess
                )
                report.warnings.forEach { w -> Text("• $w", fontSize = 10.sp, color = StudioWarning) }
            }
            if (activeProfile != null && activeArm != null && activeArm.bones.isNotEmpty()) {
                val targetBones = activeArm.bones
                activeProfile.mappings.take(12).forEach { entry ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.sourceBoneName, fontSize = 10.sp, color = StudioPureWhite, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(
                            onClick = {
                                val curIdx = targetBones.indexOfFirst { it.id == entry.targetBoneId }
                                val nextBone = targetBones[(curIdx + 1) % targetBones.size]
                                viewModel.updateManualBoneMapping3D(activeProfile.id, entry.sourceBoneName, nextBone.id)
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text(entry.targetBoneName ?: "Unmapped", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BakeAndCleanupPanel3D(
    ui3D: Workspace3DUiState,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    var rdpTol by remember { mutableStateOf(0.02f) }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Baking & Curve Cleanup", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        Text("Reduction Tolerance: ${String.format(java.util.Locale.US, "%.3f", rdpTol)}", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
        Slider(value = rdpTol, onValueChange = { rdpTol = it }, valueRange = 0.005f..0.15f)

        val preview = ui3D.pendingBakePreview
        if (preview != null) {
            Surface(
                color = StudioSelectedTintFill,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioPureWhite)
            ) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Preview: ${preview.operation.label}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StudioPureWhite)
                    Text("Tracks: ${preview.affectedTracks} · Keys: ${preview.originalKeyframeCount} → ${preview.resultingKeyframeCount}", fontSize = 10.sp, color = StudioSuccess)
                    Text(preview.notes, fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { viewModel.confirmPendingBakeOperation3D(rdpTol) },
                            modifier = Modifier.weight(1f).testTag("anim_bake_preview_confirm_btn")
                        ) { Text("Apply Bake", fontSize = 10.sp) }
                        OutlinedButton(
                            onClick = { viewModel.discardPendingBakeOperation3D() },
                            modifier = Modifier.weight(1f).testTag("anim_bake_preview_discard_btn")
                        ) { Text("Discard", fontSize = 10.sp) }
                    }
                }
            }
        }

        BakeOperationType.entries.forEach { op ->
            OutlinedButton(
                onClick = { viewModel.previewBakeOperation3D(op, rdpTol) },
                modifier = Modifier.fillMaxWidth().testTag("anim_bake_${op.name.lowercase()}"),
                shape = RoundedCornerShape(8.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(op.label, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Text(op.description, fontSize = 9.sp, color = StudioTextSecondaryBalanced, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
