package com.heaven.studio.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.ui.components.CapabilityBadge
import com.heaven.studio.android.ui.components.StudioIconButton
import com.heaven.studio.android.ui.viewmodel.CreateProjectUiState

@Composable
fun CreateProjectScreen(
    state: CreateProjectUiState,
    onSelectChoice: (CreateChoice) -> Unit,
    onContinueToSetup: () -> Unit,
    onBackToTypes: () -> Unit,
    onUpdateState: ((CreateProjectUiState) -> CreateProjectUiState) -> Unit,
    onCreateSubmit: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler {
        if (state.step == 1) onBackToTypes() else onCancel()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioIconButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        label = "Back",
                        testTag = "create_back_button",
                        onClick = { if (state.step == 1) onBackToTypes() else onCancel() }
                    )
                    Text(
                        text = if (state.step == 0) "Create New Project — Select Type" else "New ${state.targetProjectType.label} Setup",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                TextButton(
                    onClick = onCancel,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (state.step == 0) {
            // S-02: Project Type Selection
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Text("Choose Project Workflow", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CreateChoice.entries.take(3).forEach { choice ->
                            ChoiceCard(
                                choice = choice,
                                selected = state.selectedChoice == choice,
                                onClick = { onSelectChoice(choice) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CreateChoice.entries.drop(3).forEach { choice ->
                            ChoiceCard(
                                choice = choice,
                                selected = state.selectedChoice == choice,
                                onClick = { onSelectChoice(choice) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onContinueToSetup,
                        enabled = state.selectedChoice != null,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minWidth = 160.dp, minHeight = 48.dp).testTag("create_continue_button")
                    ) {
                        Text("Continue")
                    }
                }
            }
        } else {
            // S-03: New Project Setup
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Left column: Name & Core Choice
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = state.name,
                            onValueChange = { v -> onUpdateState { it.copy(name = v) } },
                            label = { Text("Project Name") },
                            singleLine = true,
                            enabled = !state.isCreating,
                            isError = state.nameError != null,
                            modifier = Modifier.fillMaxWidth().testTag("create_name_input")
                        )
                        state.nameError?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        state.conflictSuggestion?.let { suggestion ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Available suggestion:", style = MaterialTheme.typography.bodySmall)
                                AssistChip(
                                    onClick = { onUpdateState { it.copy(name = suggestion) } },
                                    enabled = !state.isCreating,
                                    shape = CircleShape,
                                    label = { Text("Use '$suggestion'") }
                                )
                            }
                        }

                        if (state.selectedChoice == CreateChoice.BLANK_PROJECT) {
                            Text("Target Workspace Type", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ProjectType.entries.forEach { t ->
                                    FilterChip(
                                        selected = state.targetProjectType == t,
                                        enabled = !state.isCreating,
                                        shape = CircleShape,
                                        onClick = { onUpdateState { it.copy(targetProjectType = t) } },
                                        label = { Text(t.label) }
                                    )
                                }
                            }
                        }

                        state.creationError?.let { err ->
                            Surface(
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                            ) {
                                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = onCreateSubmit) { Text("Retry") }
                                }
                            }
                        }
                    }

                    // Right column: Type-specific setup (2D vs 3D)
                    Surface(
                        modifier = Modifier.weight(1.2f).fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!state.targetProjectType.is3D) {
                                // 5.2: 2D Project Setup
                                Text("Canvas Size Presets", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        "HD 1920×1080" to (1920 to 1080),
                                        "Square 1080" to (1080 to 1080),
                                        "2K 2048" to (2048 to 2048),
                                        "4K Output" to (3840 to 2160)
                                    ).forEach { (label, dims) ->
                                        FilterChip(
                                            selected = state.widthPx == dims.first && state.heightPx == dims.second,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = { onUpdateState { it.copy(widthPx = dims.first, heightPx = dims.second) } },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = state.widthPx.toString(),
                                        onValueChange = { v -> v.toIntOrNull()?.let { w -> onUpdateState { it.copy(widthPx = w, orientation = CanvasOrientation.CUSTOM) } } },
                                        label = { Text("Width (px)") },
                                        singleLine = true,
                                        enabled = !state.isCreating,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = state.heightPx.toString(),
                                        onValueChange = { v -> v.toIntOrNull()?.let { h -> onUpdateState { it.copy(heightPx = h, orientation = CanvasOrientation.CUSTOM) } } },
                                        label = { Text("Height (px)") },
                                        singleLine = true,
                                        enabled = !state.isCreating,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Text("Canvas Orientation", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CanvasOrientation.entries.forEach { ori ->
                                        FilterChip(
                                            selected = state.orientation == ori,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = {
                                                onUpdateState { cur ->
                                                    val (w, h) = when (ori) {
                                                        CanvasOrientation.LANDSCAPE -> maxOf(cur.widthPx, cur.heightPx) to minOf(cur.widthPx, cur.heightPx)
                                                        CanvasOrientation.PORTRAIT -> minOf(cur.widthPx, cur.heightPx) to maxOf(cur.widthPx, cur.heightPx)
                                                        CanvasOrientation.SQUARE -> cur.widthPx to cur.widthPx
                                                        CanvasOrientation.CUSTOM -> cur.widthPx to cur.heightPx
                                                    }
                                                    cur.copy(orientation = ori, widthPx = w, heightPx = h)
                                                }
                                            },
                                            label = { Text(ori.label) }
                                        )
                                    }
                                }

                                Text("Background & Color Mode", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CanvasBackgroundMode.entries.forEach { bg ->
                                        FilterChip(
                                            selected = state.backgroundMode == bg,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = { onUpdateState { it.copy(backgroundMode = bg) } },
                                            label = { Text(bg.label) }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(selected = true, enabled = !state.isCreating, shape = CircleShape, onClick = {}, label = { Text("RGB (8-bit)") })
                                    CapabilityBadge("CMYK / Linear staged for later")
                                }
                            } else {
                                // 5.3: 3D Project Setup (Empty Scene or Basic Primitive Starter ONLY)
                                Text("Scene Template (Asset-Free)", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SceneTemplate3D.entries.forEach { tpl ->
                                        FilterChip(
                                            selected = state.sceneTemplate == tpl,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = {
                                                onUpdateState {
                                                    it.copy(
                                                        sceneTemplate = tpl,
                                                        starterPrimitive = if (tpl == SceneTemplate3D.EMPTY) null else (it.starterPrimitive ?: PrimitiveType.CUBE)
                                                    )
                                                }
                                            },
                                            label = { Text(tpl.label) }
                                        )
                                    }
                                }

                                Text("Scene Units & Viewport Startup", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SceneUnits.entries.forEach { u ->
                                        FilterChip(selected = state.units == u, enabled = !state.isCreating, shape = CircleShape, onClick = { onUpdateState { it.copy(units = u) } }, label = { Text(u.label) })
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(
                                        selected = state.showGrid,
                                        enabled = !state.isCreating,
                                        shape = CircleShape,
                                        onClick = { onUpdateState { it.copy(showGrid = !it.showGrid) } },
                                        label = { Text("Grid Enabled") }
                                    )
                                    ProjectionMode.entries.forEach { pm ->
                                        FilterChip(
                                            selected = state.viewportMode == pm,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = { onUpdateState { it.copy(viewportMode = pm) } },
                                            label = { Text(pm.label) }
                                        )
                                    }
                                }

                                Text("Optional Starter Primitive", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    FilterChip(
                                        selected = state.starterPrimitive == null,
                                        enabled = !state.isCreating,
                                        shape = CircleShape,
                                        onClick = { onUpdateState { it.copy(starterPrimitive = null, sceneTemplate = SceneTemplate3D.EMPTY) } },
                                        label = { Text("None (Empty)") }
                                    )
                                    listOf(PrimitiveType.CUBE, PrimitiveType.UV_SPHERE, PrimitiveType.PLANE, PrimitiveType.CYLINDER).forEach { prim ->
                                        FilterChip(
                                            selected = state.starterPrimitive == prim,
                                            enabled = !state.isCreating,
                                            shape = CircleShape,
                                            onClick = { onUpdateState { it.copy(starterPrimitive = prim) } },
                                            label = { Text(prim.label) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action & Async Creation Progress Area
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.isCreating) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().testTag("create_progress_banner"),
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = state.creationStageMessage.ifEmpty { "Creating project…" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("create_stage_message")
                                    )
                                }
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onBackToTypes,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (state.isCreating) "Cancel Create" else "Back")
                        }
                        Button(
                            onClick = onCreateSubmit,
                            enabled = !state.isCreating,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minWidth = 180.dp, minHeight = 48.dp).testTag("create_submit_button")
                        ) {
                            if (state.isCreating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Creating…")
                            } else {
                                Text("Create Project")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(
    choice: CreateChoice,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (choice) {
        CreateChoice.DESIGN_2D -> Icons.Outlined.Brush
        CreateChoice.MODELING_3D -> Icons.Outlined.ViewInAr
        CreateChoice.ANIMATION_2D -> Icons.Outlined.Animation
        CreateChoice.ANIMATION_3D -> Icons.Outlined.MovieCreation
        CreateChoice.BLANK_PROJECT -> Icons.Outlined.NoteAdd
    }
    Surface(
        modifier = modifier
            .heightIn(min = 128.dp)
            .clickable(onClick = onClick)
            .testTag("choice_${choice.name.lowercase()}"),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = choice.title, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(choice.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Text(choice.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
