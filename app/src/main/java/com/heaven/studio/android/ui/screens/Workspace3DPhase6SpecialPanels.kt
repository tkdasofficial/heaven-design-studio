package com.heaven.studio.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.engine3d.animation.FacialAndLipSyncEngine
import com.heaven.studio.android.ui.components.StudioSegmentedTab
import com.heaven.studio.android.ui.theme.*
import com.heaven.studio.android.ui.viewmodel.*
import kotlin.math.roundToInt

@Composable
internal fun FacialAndLipSyncPanel3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val caps = ui3D.activeFacialCapabilities ?: FacialAndLipSyncEngine.inspectFacialRigCapabilities(
        scene.objects,
        ui3D.selectedObjectIds.firstOrNull()
    )
    val activeClip = Workspace3DPhase6AnimationController.resolveActiveClip(scene)
    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importLipSyncAudioFile3D(uri)
    }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Facial Animation & Lip-Sync", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)

        // Capability Detection Gate
        Surface(
            color = if (caps.supportsFacialAnimation) StudioPanelCharcoal else StudioDanger.copy(alpha = 0.14f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, if (caps.supportsFacialAnimation) StudioSuccess else StudioDanger),
            modifier = Modifier.testTag("facial_capability_banner")
        ) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (caps.supportsFacialAnimation) "Facial Controls Available" else "No Facial Controls Detected",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (caps.supportsFacialAnimation) StudioSuccess else StudioDanger
                )
                Text(caps.capabilityMessage, fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                if (!caps.hasShapeKeys && scene.objects.any { it.kind == ObjectKind3D.MESH }) {
                    Button(
                        onClick = { viewModel.addFacialBlendshapePack3D() },
                        modifier = Modifier.fillMaxWidth().testTag("anim_add_facial_pack_btn")
                    ) { Text("+ Add Standard Facial Blendshape Pack (6 Keys)", fontSize = 10.sp) }
                }
            }
        }

        if (caps.supportsFacialAnimation) {
            Text("Expression Presets", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            val presets = remember { FacialAndLipSyncEngine.standardExpressionPresets() }
            presets.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pair.forEach { preset ->
                        OutlinedButton(
                            onClick = { viewModel.applyExpressionPreset3D(preset, insertKeyAtFrame = true) },
                            modifier = Modifier.weight(1f).testTag("expr_${preset.id}"),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) { Text(preset.name, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }

            HorizontalDivider(color = StudioBorderBalancedDark)
            Text("Offline Audio & Phoneme Visemes", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            OutlinedButton(
                onClick = { audioLauncher.launch(arrayOf("audio/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.AudioFile, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(activeClip.audioTrack?.fileName ?: "Import WAV / MP3 / OGG Audio", fontSize = 10.sp)
            }
            activeClip.audioTrack?.let { aud ->
                Text(
                    "${aud.fileName} · ${aud.formatLabel} · ${aud.sampleRateHz}Hz · ${aud.durationMs}ms",
                    fontSize = 9.sp,
                    color = StudioInfo
                )
            }

            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                VisemeId.entries.forEach { v ->
                    StudioSegmentedTab(v.name, ui3D.selectedVisemeId == v, { viewModel.setSelectedViseme3D(v) })
                }
            }
            Button(
                onClick = { viewModel.addVisemeAtCurrentFrame3D() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("+ Place ${ui3D.selectedVisemeId.label} Key @ F${scene.currentFrame}", fontSize = 10.sp) }

            val allKeys = activeClip.visemeTracks.flatMap { it.keys }
            allKeys.forEach { vk ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("F${vk.frame.roundToInt()} · ${vk.viseme.label}", fontSize = 10.sp, color = StudioPureWhite)
                    TextButton(onClick = { viewModel.deleteVisemeKey3D(vk.id) }) { Text("Rm", fontSize = 10.sp) }
                }
            }
        }
    }
}

@Composable
internal fun ShapeKeysStudioPanel3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val targetMesh = primarySelected?.takeIf { it.kind == ObjectKind3D.MESH }
        ?: scene.objects.firstOrNull { it.kind == ObjectKind3D.MESH }
    var newKeyName by remember { mutableStateOf("") }

    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Morph Targets / Shape Keys", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
        if (targetMesh == null) {
            Text("Select or create a Mesh object to add Shape Keys.", fontSize = 11.sp, color = StudioTextSecondaryBalanced)
            return
        }

        Text("Target: ${targetMesh.name} (${targetMesh.shapeKeys.size} keys)", fontSize = 10.sp, color = StudioTextSecondaryBalanced)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = newKeyName,
                onValueChange = { newKeyName = it },
                placeholder = { Text("Shape key name", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.createShapeKey3D(newKeyName.ifBlank { "Key_${targetMesh.shapeKeys.size + 1}" })
                    newKeyName = ""
                },
                modifier = Modifier.testTag("anim_create_shape_key_btn")
            ) { Text("+ Key", fontSize = 10.sp) }
        }

        OutlinedButton(
            onClick = { viewModel.addFacialBlendshapePack3D() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("+ Add 6 Facial Blendshapes", fontSize = 10.sp) }

        targetMesh.shapeKeys.forEach { sk ->
            Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${sk.name} (${sk.vertexIndices.size} vtx)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            StudioSegmentedTab("Mute", sk.muted, { viewModel.toggleShapeKeyMute3D(targetMesh.id, sk.id) })
                            TextButton(
                                onClick = { viewModel.insertSmartKeyframe3D(specificShapeKeyId = sk.id) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(24.dp)
                            ) { Text("+Key", fontSize = 10.sp) }
                            IconButton(onClick = { viewModel.deleteShapeKey3D(targetMesh.id, sk.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Outlined.Delete, "Delete Shape Key", tint = StudioDanger, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Slider(
                            value = sk.weight.coerceIn(sk.minWeight, sk.maxWeight),
                            onValueChange = { w -> viewModel.setShapeKeyWeight3D(targetMesh.id, sk.id, w, isContinuous = true) },
                            onValueChangeFinished = { viewModel.finishInteractiveEdit3D() },
                            valueRange = sk.minWeight..sk.maxWeight,
                            modifier = Modifier.weight(1f).testTag("sk_slider_${sk.id}")
                        )
                        Text(String.format(java.util.Locale.US, "%.2f", sk.weight), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = StudioPureWhite)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MechanicalDriversPanel3D(
    scene: Workspace3DDocument,
    primarySelected: SceneObject3D?,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Mechanical & Vehicle Drivers", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)

        Button(
            onClick = { viewModel.autoDetectMechanicalDrivers3D() },
            modifier = Modifier.fillMaxWidth().testTag("anim_auto_detect_drivers_btn")
        ) {
            Icon(Icons.Outlined.SettingsSuggest, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Auto-Detect Wheels / Rotors / Hinges", fontSize = 10.sp)
        }

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MechanicalDriverKind.entries.forEach { kind ->
                OutlinedButton(
                    onClick = { viewModel.addCustomMechanicalDriver3D(kind) },
                    enabled = primarySelected != null,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) { Text("+ ${kind.label.substringBefore(' ')}", fontSize = 10.sp) }
            }
        }

        scene.mechanicalDrivers.forEach { drv ->
            Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(drv.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite)
                            Text("${drv.kind.label} · Axis ${drv.axis}", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = drv.enabled, onCheckedChange = { en -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(enabled = en) } })
                            IconButton(onClick = { viewModel.deleteMechanicalDriver3D(drv.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Outlined.Delete, "Delete Driver", tint = StudioDanger, modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("X", "Y", "Z").forEach { ax ->
                            StudioSegmentedTab(ax, drv.axis == ax, { viewModel.updateMechanicalDriver3D(drv.id) { it.copy(axis = ax) } }, Modifier.weight(1f))
                        }
                    }

                    when (drv.kind) {
                        MechanicalDriverKind.WHEEL_SPIN -> {
                            Text("Radius ${String.format(java.util.Locale.US, "%.2fm", drv.wheelRadiusMeters)} · RPM ${drv.rpmOrSpeed.roundToInt()}", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                            Slider(value = drv.wheelRadiusMeters, onValueChange = { r -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(wheelRadiusMeters = r) } }, valueRange = 0.08f..1.5f)
                            Slider(value = drv.rpmOrSpeed, onValueChange = { rpm -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(rpmOrSpeed = rpm) } }, valueRange = -360f..360f)
                        }
                        MechanicalDriverKind.STEERING_PIVOT -> {
                            Text("Steer Angle ${drv.steeringAngleDeg.roundToInt()}° (Limit ${drv.minLimit.roundToInt()}..${drv.maxLimit.roundToInt()}°)", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                            Slider(value = drv.steeringAngleDeg, onValueChange = { a -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(steeringAngleDeg = a) } }, valueRange = drv.minLimit..drv.maxLimit)
                        }
                        MechanicalDriverKind.HINGE_DOOR -> {
                            Text("Angle ${drv.currentValue.roundToInt()}°", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                            Slider(value = drv.currentValue, onValueChange = { a -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(currentValue = a) } }, valueRange = drv.minLimit..drv.maxLimit)
                        }
                        MechanicalDriverKind.ROTOR_BLADE, MechanicalDriverKind.PISTON_STROKE, MechanicalDriverKind.SUSPENSION_BOUNCE -> {
                            Text("Speed ${drv.rpmOrSpeed.roundToInt()} · Travel ${String.format(java.util.Locale.US, "%.2fm", drv.suspensionTravelMeters)}", fontSize = 10.sp, color = StudioTextSecondaryBalanced)
                            Slider(value = drv.rpmOrSpeed, onValueChange = { v -> viewModel.updateMechanicalDriver3D(drv.id) { it.copy(rpmOrSpeed = v) } }, valueRange = 0f..600f)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StateMachinePanel3D(
    ui3D: Workspace3DUiState,
    scene: Workspace3DDocument,
    viewModel: WorkspaceViewModel,
    scrollEnabled: Boolean = true
) {
    val sm = scene.stateMachine
    Column(
        modifier = if (scrollEnabled) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Animation State Machine", style = MaterialTheme.typography.labelMedium, color = StudioPureWhite)
            Switch(
                checked = sm.enabled,
                onCheckedChange = { viewModel.toggleStateMachineEnabled3D() },
                modifier = Modifier.testTag("anim_sm_toggle_btn")
            )
        }

        if (ui3D.stateMachineStatusText.isNotBlank()) {
            Text(
                "Active: ${ui3D.stateMachineStatusText} (Blend ${(ui3D.stateMachineBlendProgress * 100).roundToInt()}%)",
                fontSize = 10.sp,
                color = StudioSuccess
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = {
                    if (!sm.enabled) viewModel.toggleStateMachineEnabled3D()
                    viewModel.stepStateMachinePlayback3D(0.08f)
                },
                modifier = Modifier.weight(1f).testTag("anim_sm_step_btn")
            ) { Text("Step Crossfade", fontSize = 10.sp) }
            OutlinedButton(
                onClick = {
                    val c = scene.animationClips.lastOrNull() ?: Workspace3DPhase6AnimationController.resolveActiveClip(scene)
                    viewModel.updateStateMachine3D { cur ->
                        val nodeId = "st_${cur.states.size + 1}"
                        val newNode = AnimStateNode(nodeId, "State ${cur.states.size + 1}", c.id)
                        cur.copy(states = cur.states + newNode)
                    }
                },
                modifier = Modifier.weight(1f).testTag("anim_sm_add_state_btn")
            ) { Text("+ State", fontSize = 10.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = {
                    viewModel.updateStateMachine3D { cur ->
                        val pId = "p_trig_${cur.parameters.size + 1}"
                        val newParam = AnimParameter(pId, "Trigger${cur.parameters.size + 1}", AnimParamType.TRIGGER)
                        cur.copy(parameters = cur.parameters + newParam)
                    }
                },
                modifier = Modifier.weight(1f).testTag("anim_sm_add_param_btn")
            ) { Text("+ Trigger", fontSize = 10.sp) }
            OutlinedButton(
                onClick = {
                    viewModel.updateStateMachine3D { cur ->
                        if (cur.states.size < 2) return@updateStateMachine3D cur
                        val fromId = cur.activeStateId ?: cur.states.first().id
                        val toId = cur.states.firstOrNull { it.id != fromId }?.id ?: return@updateStateMachine3D cur
                        val conds = cur.parameters.firstOrNull()?.let { p ->
                            val op = when (p.type) {
                                AnimParamType.TRIGGER -> AnimComparisonOp.TRIGGERED
                                AnimParamType.BOOL -> AnimComparisonOp.TRUE
                                AnimParamType.FLOAT -> AnimComparisonOp.GREATER
                            }
                            listOf(AnimTransitionCondition(p.id, op, 0.5f))
                        }.orEmpty()
                        val tr = AnimStateTransition(
                            id = "tr_${cur.transitions.size + 1}",
                            fromStateId = fromId,
                            toStateId = toId,
                            blendDurationSec = 0.25f,
                            conditions = conds
                        )
                        cur.copy(transitions = cur.transitions + tr)
                    }
                },
                enabled = sm.states.size >= 2,
                modifier = Modifier.weight(1f).testTag("anim_sm_add_transition_btn")
            ) { Text("+ Transition", fontSize = 10.sp) }
        }

        Text("Parameters", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        sm.parameters.forEach { param ->
            Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(param.name, fontSize = 10.sp, color = StudioPureWhite, modifier = Modifier.width(74.dp))
                    when (param.type) {
                        AnimParamType.FLOAT -> {
                            Slider(
                                value = param.floatValue.coerceIn(0f, 2f),
                                onValueChange = { v ->
                                    viewModel.updateStateMachine3D { cur ->
                                        cur.copy(parameters = cur.parameters.map { if (it.id == param.id) it.copy(floatValue = v) else it })
                                    }
                                },
                                valueRange = 0f..2f,
                                modifier = Modifier.weight(1f)
                            )
                            Text(String.format(java.util.Locale.US, "%.2f", param.floatValue), fontSize = 10.sp, color = StudioPureWhite)
                        }
                        AnimParamType.BOOL -> {
                            Switch(checked = param.boolValue, onCheckedChange = { b ->
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(parameters = cur.parameters.map { if (it.id == param.id) it.copy(boolValue = b) else it })
                                }
                            })
                        }
                        AnimParamType.TRIGGER -> {
                            Button(onClick = { viewModel.triggerStateMachineParameter3D(param.id) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Fire", fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        Text("States (${sm.states.size}) & Transitions (${sm.transitions.size})", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        sm.states.forEach { st ->
            val isCur = st.id == sm.activeStateId
            Surface(
                color = if (isCur) StudioSelectedTintFill else StudioPanelCharcoal,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isCur) StudioSuccess else StudioBorderBalancedDark)
            ) {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(st.name, fontSize = 11.sp, color = StudioPureWhite, fontWeight = FontWeight.SemiBold)
                        Text("Clip: ${scene.animationClips.firstOrNull { it.id == st.clipId }?.name ?: st.clipId} · ${st.speed}x", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                    }
                    TextButton(onClick = { viewModel.updateStateMachine3D { it.copy(activeStateId = st.id) } }) {
                        Text("Activate", fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
