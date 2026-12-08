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
    val clips = scene.animationClips.ifEmpty { listOf(Workspace3DPhase6AnimationController.resolveActiveClip(scene)) }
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
                    val c = clips.last()
                    viewModel.updateStateMachine3D { cur ->
                        val nodeId = "st_${cur.states.size + 1}_${System.currentTimeMillis() % 1000}"
                        val newNode = AnimStateNode(nodeId, "State ${cur.states.size + 1}", c.id)
                        cur.copy(
                            entryStateId = cur.entryStateId ?: newNode.id,
                            activeStateId = cur.activeStateId ?: newNode.id,
                            states = cur.states + newNode
                        )
                    }
                },
                modifier = Modifier.weight(1f).testTag("anim_sm_add_state_btn")
            ) { Text("+ State", fontSize = 10.sp) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(
                onClick = {
                    viewModel.updateStateMachine3D { cur ->
                        val pId = "p_trig_${cur.parameters.size + 1}_${System.currentTimeMillis() % 1000}"
                        val newParam = AnimParameter(pId, "Trigger${cur.parameters.size + 1}", AnimParamType.TRIGGER)
                        cur.copy(parameters = cur.parameters + newParam)
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f).testTag("anim_sm_add_param_btn")
            ) { Text("+ Trigger", fontSize = 10.sp) }
            OutlinedButton(
                onClick = {
                    viewModel.updateStateMachine3D { cur ->
                        val pId = "p_flt_${cur.parameters.size + 1}_${System.currentTimeMillis() % 1000}"
                        val newParam = AnimParameter(pId, "Float${cur.parameters.size + 1}", AnimParamType.FLOAT, floatValue = 0f)
                        cur.copy(parameters = cur.parameters + newParam)
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f).testTag("anim_sm_add_float_param_btn")
            ) { Text("+ Float", fontSize = 10.sp) }
            OutlinedButton(
                onClick = {
                    viewModel.updateStateMachine3D { cur ->
                        val pId = "p_bool_${cur.parameters.size + 1}_${System.currentTimeMillis() % 1000}"
                        val newParam = AnimParameter(pId, "Flag${cur.parameters.size + 1}", AnimParamType.BOOL, boolValue = false)
                        cur.copy(parameters = cur.parameters + newParam)
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f).testTag("anim_sm_add_bool_param_btn")
            ) { Text("+ Bool", fontSize = 10.sp) }
        }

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
                        id = "tr_${cur.transitions.size + 1}_${System.currentTimeMillis() % 1000}",
                        fromStateId = fromId,
                        toStateId = toId,
                        blendDurationSec = 0.25f,
                        conditions = conds
                    )
                    cur.copy(transitions = cur.transitions + tr)
                }
            },
            enabled = sm.states.size >= 2,
            modifier = Modifier.fillMaxWidth().testTag("anim_sm_add_transition_btn")
        ) { Text("+ Add Transition", fontSize = 10.sp) }

        Text("Parameters (${sm.parameters.size})", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        sm.parameters.forEach { param ->
            Surface(color = StudioPanelCharcoal, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, StudioBorderBalancedDark)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.width(78.dp)) {
                        Text(param.name, fontSize = 10.sp, color = StudioPureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(param.type.label, fontSize = 8.sp, color = StudioTextSecondaryBalanced)
                    }
                    when (param.type) {
                        AnimParamType.FLOAT -> {
                            Slider(
                                value = param.floatValue.coerceIn(0f, 5f),
                                onValueChange = { v ->
                                    viewModel.updateStateMachine3D { cur ->
                                        cur.copy(parameters = cur.parameters.map { if (it.id == param.id) it.copy(floatValue = v) else it })
                                    }
                                },
                                valueRange = 0f..5f,
                                modifier = Modifier.weight(1f)
                            )
                            Text(String.format(java.util.Locale.US, "%.2f", param.floatValue), fontSize = 10.sp, color = StudioPureWhite)
                        }
                        AnimParamType.BOOL -> {
                            Spacer(Modifier.weight(1f))
                            Switch(checked = param.boolValue, onCheckedChange = { b ->
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(parameters = cur.parameters.map { if (it.id == param.id) it.copy(boolValue = b) else it })
                                }
                            })
                        }
                        AnimParamType.TRIGGER -> {
                            Spacer(Modifier.weight(1f))
                            Button(onClick = { viewModel.triggerStateMachineParameter3D(param.id) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text(if (param.triggerPending) "Armed" else "Fire", fontSize = 10.sp)
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            viewModel.updateStateMachine3D { cur ->
                                cur.copy(
                                    parameters = cur.parameters.filterNot { it.id == param.id },
                                    transitions = cur.transitions.map { tr ->
                                        tr.copy(conditions = tr.conditions.filterNot { c -> c.parameterId == param.id })
                                    }
                                )
                            }
                        },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Outlined.Delete, "Delete Parameter", tint = StudioDanger, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        Text("States (${sm.states.size})", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        sm.states.forEach { st ->
            val isCur = st.id == sm.activeStateId
            val isEntry = st.id == sm.entryStateId
            val clipObj = clips.firstOrNull { it.id == st.clipId }
            Surface(
                color = if (isCur) StudioSelectedTintFill else StudioPanelCharcoal,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isCur) StudioSuccess else StudioBorderBalancedDark)
            ) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${st.name}${if (isEntry) " [Entry]" else ""}",
                                fontSize = 11.sp,
                                color = StudioPureWhite,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("Clip: ${clipObj?.name ?: st.clipId} · ${String.format(java.util.Locale.US, "%.2fx", st.speed)}", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { viewModel.updateStateMachine3D { it.copy(activeStateId = st.id) } },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) { Text(if (isCur) "Active" else "Activate", fontSize = 9.sp) }
                            TextButton(
                                onClick = { viewModel.updateStateMachine3D { it.copy(entryStateId = st.id) } },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) { Text("Entry", fontSize = 9.sp) }
                            if (sm.states.size > 1) {
                                IconButton(
                                    onClick = {
                                        viewModel.updateStateMachine3D { cur ->
                                            val rem = cur.states.filterNot { it.id == st.id }
                                            cur.copy(
                                                states = rem,
                                                activeStateId = if (cur.activeStateId == st.id) rem.firstOrNull()?.id else cur.activeStateId,
                                                entryStateId = if (cur.entryStateId == st.id) rem.firstOrNull()?.id else cur.entryStateId,
                                                transitions = cur.transitions.filterNot { it.fromStateId == st.id || it.toStateId == st.id }
                                            )
                                        }
                                    },
                                    modifier = Modifier.size(22.dp)
                                ) { Icon(Icons.Outlined.Delete, "Delete State", tint = StudioDanger, modifier = Modifier.size(14.dp)) }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val nextClipIdx = (clips.indexOfFirst { it.id == st.clipId } + 1) % clips.size.coerceAtLeast(1)
                                val nextClip = clips[nextClipIdx]
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(states = cur.states.map { if (it.id == st.id) it.copy(clipId = nextClip.id) else it })
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) { Text("Clip: ${clipObj?.name ?: "Cycle"}", fontSize = 9.sp) }
                        StudioSegmentedTab(
                            label = if (st.loop) "Loop" else "Once",
                            selected = st.loop,
                            onClick = {
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(states = cur.states.map { if (it.id == st.id) it.copy(loop = !it.loop) else it })
                                }
                            }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Speed", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        Slider(
                            value = st.speed.coerceIn(0.2f, 2.5f),
                            onValueChange = { sp ->
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(states = cur.states.map { if (it.id == st.id) it.copy(speed = sp) else it })
                                }
                            },
                            valueRange = 0.2f..2.5f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Text("Transitions (${sm.transitions.size})", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondaryBalanced)
        if (sm.transitions.isEmpty()) {
            Text("No transitions yet. Tap + Add Transition above when at least 2 states exist.", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
        }
        sm.transitions.forEach { tr ->
            val fromName = sm.states.firstOrNull { it.id == tr.fromStateId }?.name ?: tr.fromStateId
            val toName = sm.states.firstOrNull { it.id == tr.toStateId }?.name ?: tr.toStateId
            Surface(
                color = StudioPanelCharcoal,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, StudioBorderBalancedDark),
                modifier = Modifier.testTag("anim_sm_transition_card_${tr.id}")
            ) {
                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("$fromName -> $toName", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = StudioPureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(transitions = cur.transitions.filterNot { it.id == tr.id })
                                }
                            },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(Icons.Outlined.Delete, "Delete Transition", tint = StudioDanger, modifier = Modifier.size(14.dp))
                        }
                    }

                    // From / To state cyclers
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (sm.states.isNotEmpty()) {
                                    val idx = (sm.states.indexOfFirst { it.id == tr.fromStateId } + 1) % sm.states.size
                                    val nextId = sm.states[idx].id
                                    viewModel.updateStateMachine3D { cur ->
                                        cur.copy(transitions = cur.transitions.map { if (it.id == tr.id) it.copy(fromStateId = nextId) else it })
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.weight(1f).height(28.dp)
                        ) { Text("From: $fromName", fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = {
                                if (sm.states.isNotEmpty()) {
                                    val idx = (sm.states.indexOfFirst { it.id == tr.toStateId } + 1) % sm.states.size
                                    val nextId = sm.states[idx].id
                                    viewModel.updateStateMachine3D { cur ->
                                        cur.copy(transitions = cur.transitions.map { if (it.id == tr.id) it.copy(toStateId = nextId) else it })
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.weight(1f).height(28.dp)
                        ) { Text("To: $toName", fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }

                    // Blend Duration + Exit Time
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Blend ${String.format(java.util.Locale.US, "%.2fs", tr.blendDurationSec)}", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        Slider(
                            value = tr.blendDurationSec.coerceIn(0.05f, 1.5f),
                            onValueChange = { b ->
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(transitions = cur.transitions.map { if (it.id == tr.id) it.copy(blendDurationSec = b) else it })
                                }
                            },
                            valueRange = 0.05f..1.5f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioSegmentedTab(
                            label = if (tr.hasExitTime) "Exit Time On" else "No Exit Time",
                            selected = tr.hasExitTime,
                            onClick = {
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(transitions = cur.transitions.map { if (it.id == tr.id) it.copy(hasExitTime = !it.hasExitTime) else it })
                                }
                            }
                        )
                        if (tr.hasExitTime) {
                            Slider(
                                value = tr.exitTimeNormalized.coerceIn(0.1f, 1.0f),
                                onValueChange = { ex ->
                                    viewModel.updateStateMachine3D { cur ->
                                        cur.copy(transitions = cur.transitions.map { if (it.id == tr.id) it.copy(exitTimeNormalized = ex) else it })
                                    }
                                },
                                valueRange = 0.1f..1.0f,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${(tr.exitTimeNormalized * 100).roundToInt()}%", fontSize = 9.sp, color = StudioPureWhite)
                        }
                    }

                    // Conditions editor
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Conditions (${tr.conditions.size})", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                        TextButton(
                            enabled = sm.parameters.isNotEmpty(),
                            onClick = {
                                val p = sm.parameters.firstOrNull() ?: return@TextButton
                                val defOp = when (p.type) {
                                    AnimParamType.TRIGGER -> AnimComparisonOp.TRIGGERED
                                    AnimParamType.BOOL -> AnimComparisonOp.TRUE
                                    AnimParamType.FLOAT -> AnimComparisonOp.GREATER
                                }
                                viewModel.updateStateMachine3D { cur ->
                                    cur.copy(transitions = cur.transitions.map {
                                        if (it.id == tr.id) it.copy(conditions = it.conditions + AnimTransitionCondition(p.id, defOp, 0.5f)) else it
                                    })
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(24.dp)
                        ) { Text("+ Condition", fontSize = 9.sp) }
                    }

                    tr.conditions.forEachIndexed { cIdx, cond ->
                        val param = sm.parameters.firstOrNull { it.id == cond.parameterId }
                        val validOps = when (param?.type) {
                            AnimParamType.TRIGGER -> listOf(AnimComparisonOp.TRIGGERED)
                            AnimParamType.BOOL -> listOf(AnimComparisonOp.TRUE, AnimComparisonOp.FALSE)
                            AnimParamType.FLOAT -> listOf(AnimComparisonOp.GREATER, AnimComparisonOp.LESS, AnimComparisonOp.EQUALS)
                            null -> AnimComparisonOp.entries
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (sm.parameters.isNotEmpty()) {
                                            val pIdx = (sm.parameters.indexOfFirst { it.id == cond.parameterId } + 1) % sm.parameters.size
                                            val np = sm.parameters[pIdx]
                                            val nOp = when (np.type) {
                                                AnimParamType.TRIGGER -> AnimComparisonOp.TRIGGERED
                                                AnimParamType.BOOL -> AnimComparisonOp.TRUE
                                                AnimParamType.FLOAT -> AnimComparisonOp.GREATER
                                            }
                                            viewModel.updateStateMachine3D { cur ->
                                                cur.copy(transitions = cur.transitions.map { t ->
                                                    if (t.id != tr.id) t
                                                    else t.copy(conditions = t.conditions.mapIndexed { ci, cc ->
                                                        if (ci == cIdx) cc.copy(parameterId = np.id, op = nOp) else cc
                                                    })
                                                })
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.weight(1f).height(26.dp)
                                ) { Text(param?.name ?: cond.parameterId, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }

                                OutlinedButton(
                                    onClick = {
                                        val nextOp = validOps[(validOps.indexOf(cond.op) + 1) % validOps.size]
                                        viewModel.updateStateMachine3D { cur ->
                                            cur.copy(transitions = cur.transitions.map { t ->
                                                if (t.id != tr.id) t
                                                else t.copy(conditions = t.conditions.mapIndexed { ci, cc ->
                                                    if (ci == cIdx) cc.copy(op = nextOp) else cc
                                                })
                                            })
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) { Text(cond.op.symbol, fontSize = 9.sp) }

                                IconButton(
                                    onClick = {
                                        viewModel.updateStateMachine3D { cur ->
                                            cur.copy(transitions = cur.transitions.map { t ->
                                                if (t.id != tr.id) t
                                                else t.copy(conditions = t.conditions.filterIndexed { ci, _ -> ci != cIdx })
                                            })
                                        }
                                    },
                                    modifier = Modifier.size(22.dp)
                                ) { Icon(Icons.Outlined.Close, "Remove Condition", tint = StudioDanger, modifier = Modifier.size(12.dp)) }
                            }
                            if (cond.op in listOf(AnimComparisonOp.GREATER, AnimComparisonOp.LESS, AnimComparisonOp.EQUALS)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Thresh ${String.format(java.util.Locale.US, "%.2f", cond.threshold)}", fontSize = 9.sp, color = StudioTextSecondaryBalanced)
                                    Slider(
                                        value = cond.threshold.coerceIn(0f, 5f),
                                        onValueChange = { th ->
                                            viewModel.updateStateMachine3D { cur ->
                                                cur.copy(transitions = cur.transitions.map { t ->
                                                    if (t.id != tr.id) t
                                                    else t.copy(conditions = t.conditions.mapIndexed { ci, cc ->
                                                        if (ci == cIdx) cc.copy(threshold = th) else cc
                                                    })
                                                })
                                            }
                                        },
                                        valueRange = 0f..5f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
