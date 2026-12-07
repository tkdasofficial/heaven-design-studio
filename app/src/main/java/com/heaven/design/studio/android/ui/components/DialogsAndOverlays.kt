package com.heaven.design.studio.android.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.heaven.design.studio.android.data.local.ExportFormatsCatalog
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.ui.viewmodel.ExportFlowUiState
import com.heaven.design.studio.android.ui.viewmodel.ImportFlowUiState

// S-17: Unsaved Changes Guard Dialog
@Composable
fun UnsavedChangesDialog(
    projectName: String,
    onSaveAndLeave: () -> Unit,
    onLeaveWithoutSaving: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Unsaved Changes") },
        text = { Text("Save local changes to \"$projectName\" before returning to the Project Dashboard?") },
        confirmButton = {
            Button(
                onClick = onSaveAndLeave,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("unsaved_save_and_leave_button")
            ) {
                Text("Save & Leave")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onLeaveWithoutSaving,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("unsaved_discard_button")
                ) {
                    Text("Leave Without Saving")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("unsaved_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isDestructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                else ButtonDefaults.buttonColors(),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_dialog_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("cancel_dialog_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun NameInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    errorText: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Project Name") },
                    isError = errorText != null,
                    modifier = Modifier.fillMaxWidth().testTag("name_dialog_input")
                )
                if (errorText != null) {
                    Text(errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("name_dialog_confirm")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ProjectDetailsDialog(
    project: ProjectDocument,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Name", project.metadata.name)
                DetailRow("Type", project.metadata.type.label)
                if (project.metadata.type.is3D) {
                    DetailRow("Units", project.config3D.units.label)
                    DetailRow("Objects", "${project.state3D.objects.size} scene objects")
                    DetailRow("Materials", "${project.state3D.materials.size} slots")
                } else {
                    DetailRow("Dimensions", "${project.canvas2D.widthPx} × ${project.canvas2D.heightPx} px")
                    DetailRow("Resolution", "${project.canvas2D.dpi} DPI (${project.canvas2D.colorMode})")
                    DetailRow("Frames / Layers", "${project.state2D.frames.size} frame(s)")
                }
                DetailRow("Created", formatExactTimestamp(project.metadata.createdAt))
                DetailRow("Last Modified", formatExactTimestamp(project.metadata.modifiedAt))
                DetailRow("Last Opened", formatExactTimestamp(project.metadata.lastOpenedAt))
                if (project.metadata.estimatedBytes > 0) {
                    DetailRow("Local Size", "${(project.metadata.estimatedBytes / 1024f).let { String.format("%.1f KB", it) }}")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
    }
}

// S-04: Import Project / File Flow (Local SAF File Inspection & Offline Import)
@Composable
fun ImportFlowDialog(
    state: ImportFlowUiState,
    onCategoryChange: (ImportCategory) -> Unit,
    onFilePicked: (android.net.Uri) -> Unit,
    onReplaceToggle: (Boolean) -> Unit,
    onImportClick: () -> Unit,
    onOpenImported: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onFilePicked(uri)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f).fillMaxHeight(0.86f),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Import Project / File", style = MaterialTheme.typography.titleLarge)
                        CapabilityBadge("Offline Local Import", isWarning = false)
                    }
                    StudioIconButton(Icons.Outlined.Close, "Close Import", "import_close_button", onDismiss)
                }

                // Category tabs
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImportCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = state.category == cat,
                            onClick = { onCategoryChange(cat) },
                            label = { Text(cat.label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Left column: File Selection & Status
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { pickerLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isInspecting && state.uiState != ImportUiState.IMPORTING,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("import_browse_files_button")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Browse Local Files")
                        }

                        if (state.isInspecting) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Inspecting selected file…", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else when (state.uiState) {
                            ImportUiState.NO_FILE_SELECTED -> {
                                Text(
                                    if (state.category == ImportCategory.PROJECT_FILE) {
                                        "Select a local .hstudio or .json project archive to restore all layers, 3D geometry, materials, and keyframes."
                                    } else {
                                        "Select a 3D mesh (.obj, .stl, .ply, .glb, .gltf) or a 2D image (.png, .jpg, .webp, .bmp, .gif) to import directly into a new editable project."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            ImportUiState.IMPORTING -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text("Importing asset into local project library…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            ImportUiState.COMPLETED -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Project Imported Locally", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
                                        Text("File '${state.candidate?.fileName}' was verified and added to your local library.", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            else -> {
                                state.candidate?.let { cand ->
                                    DetailRow("Filename", cand.fileName)
                                    DetailRow("Detected Format", cand.extension.uppercase().ifEmpty { "Unknown" })
                                    DetailRow("Content Type", cand.detectedContentType)
                                    DetailRow("File Size", cand.fileSizeBytes?.let { "${(it / 1024f).let { kb -> String.format("%.1f KB", kb) }}" } ?: "Unknown")
                                }
                                if (state.compatibilitySummary.isNotEmpty()) {
                                    Text(state.compatibilitySummary, style = MaterialTheme.typography.bodySmall)
                                }
                                state.warnings.forEach { warn ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                                    }
                                }
                                if (state.conflictProjectId != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = !state.replaceExisting, onClick = { onReplaceToggle(false) }, label = { Text("Keep Both") })
                                        FilterChip(selected = state.replaceExisting, onClick = { onReplaceToggle(true) }, label = { Text("Replace Existing") })
                                    }
                                }
                                state.errorMessage?.let { err ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                    ) {
                                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Right column: Supported Future Format Reference Matrix (6.3)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Format Compatibility Reference", style = MaterialTheme.typography.titleSmall)
                        FormatRefBlock("Native Projects (Supported)", ".hstudio, .json (HEAVEN DESIGN STUDIO archive)")
                        FormatRefBlock("3D Models (Supported)", "OBJ, STL (ASCII & Binary), PLY (ASCII), GLB, self-contained GLTF")
                        FormatRefBlock("2D Images (Supported)", "PNG, JPG / JPEG, WebP, BMP, GIF (creates an editable 2D canvas project)")
                        FormatRefBlock("Planned (Not Yet Supported)", "FBX, BLEND, USD / USDZ, 3MF, DAE, ABC, SVG, PSD, TIFF, EXR, TGA, BVH, MP4")
                    }
                }

                // Bottom actions
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(if (state.uiState == ImportUiState.COMPLETED) "Close" else "Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    if (state.uiState == ImportUiState.COMPLETED && state.importedProjectId != null) {
                        Button(
                            onClick = { onOpenImported(state.importedProjectId) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("import_open_project_button")
                        ) {
                            Text("Open Imported Project")
                        }
                    } else {
                        Button(
                            onClick = onImportClick,
                            enabled = !state.isInspecting && (state.uiState == ImportUiState.READY || state.uiState == ImportUiState.COMPATIBILITY_WARNING),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("import_execute_button")
                        ) {
                            Text("Import")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatRefBlock(title: String, formats: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(formats, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// S-13: Export & Project Output Dialog
@Composable
fun ExportDialog(
    state: ExportFlowUiState,
    onUpdate: ((ExportFlowUiState) -> ExportFlowUiState) -> Unit,
    onSavePreset: () -> Unit,
    onExportNativeUri: (android.net.Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val doc = state.sourceProject ?: return
    val fmt = state.selectedFormat
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            if (fmt.id == "png") "image/png" else "application/octet-stream"
        )
    ) { uri ->
        if (uri != null) onExportNativeUri(uri)
    }

    var selectedCat by remember(fmt.category) { mutableStateOf(fmt.category) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.9f),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.IosShare, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Export — ${doc.metadata.name}", style = MaterialTheme.typography.titleLarge)
                        CapabilityBadge(if (fmt.isImplementedNow) "Local Export Ready" else "UI Preview / Encoder Planned", isWarning = !fmt.isImplementedNow)
                    }
                    StudioIconButton(Icons.Outlined.Close, "Close Export", "export_close_button", onDismiss)
                }

                // Category tabs
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCat == cat,
                            onClick = {
                                selectedCat = cat
                                val firstInCat = ExportFormatsCatalog.allFormats.firstOrNull { it.category == cat }
                                if (firstInCat != null) onUpdate { it.copy(selectedFormat = firstInCat) }
                            },
                            label = { Text(cat.label) },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        )
                    }
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Format list
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(ExportFormatsCatalog.allFormats.filter { it.category == selectedCat }) { spec ->
                            val isSel = spec.id == fmt.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .background(
                                        if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onUpdate { it.copy(selectedFormat = spec) } }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(spec.label, style = MaterialTheme.typography.bodyMedium)
                                CapabilityBadge(if (spec.isImplementedNow) "Supported" else "Planned", isWarning = !spec.isImplementedNow)
                            }
                        }
                    }

                    // Options & Compatibility Report
                    Column(
                        modifier = Modifier
                            .weight(1.3f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Content Scope", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(ExportContentScope.FULL_PROJECT, ExportContentScope.CURRENT_SCENE, ExportContentScope.SELECTED_OBJECTS).forEach { scope ->
                                FilterChip(
                                    selected = state.contentScope == scope,
                                    onClick = { onUpdate { it.copy(contentScope = scope) } },
                                    label = { Text(scope.label) }
                                )
                            }
                        }

                        Text("Include Options (Filtered by Format)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (fmt.supportsTextures) {
                                FilterChip(selected = state.includeTextures, onClick = { onUpdate { it.copy(includeTextures = !it.includeTextures) } }, label = { Text("Textures") })
                            }
                            if (fmt.supportsMaterials) {
                                FilterChip(selected = state.includeMaterials, onClick = { onUpdate { it.copy(includeMaterials = !it.includeMaterials) } }, label = { Text("Materials") })
                            }
                            if (fmt.supportsAnimation) {
                                FilterChip(selected = state.includeAnimation, onClick = { onUpdate { it.copy(includeAnimation = !it.includeAnimation) } }, label = { Text("Animation") })
                            }
                            if (fmt.supportsRigging) {
                                FilterChip(selected = state.includeRigging, onClick = { onUpdate { it.copy(includeRigging = !it.includeRigging) } }, label = { Text("Rigging") })
                            }
                        }

                        if (fmt.supportsAxisScale) {
                            Text("Conversion & Geometry Options", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = state.triangulate, onClick = { onUpdate { it.copy(triangulate = !it.triangulate) } }, label = { Text("Triangulate") })
                                FilterChip(selected = state.applyModifiers, onClick = { onUpdate { it.copy(applyModifiers = !it.applyModifiers) } }, label = { Text("Apply Modifiers") })
                            }
                        }

                        HorizontalDivider()
                        Text("Validation & Compatibility Report", style = MaterialTheme.typography.titleSmall)
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(fmt.compatibilityNote, style = MaterialTheme.typography.bodySmall)
                                val estKb = (doc.metadata.estimatedBytes.coerceAtLeast(1024L) / 1024f)
                                Text("Estimated project data: ${String.format("%.1f KB", estKb)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (doc.metadata.type.is3D && doc.state3D.objects.isEmpty()) {
                                    Text("Warning: 3D scene currently has 0 objects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        state.statusMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onSavePreset, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text("Save Preset")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                if (fmt.isImplementedNow) {
                                    createDocLauncher.launch("${doc.metadata.name}.${fmt.extension}")
                                } else {
                                    onUpdate {
                                        it.copy(statusMessage = "${fmt.label} encoding engine is planned for a future phase. Use .hstudio or PNG for real local export today.")
                                    }
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("export_confirm_button")
                        ) {
                            Text(if (fmt.isImplementedNow) "Export ${fmt.extension.uppercase()}" else "Preview Export Plan")
                        }
                    }
                }
            }
        }
    }
}

// S-14: Workspace Command & Tool Search Overlay
@Composable
fun ToolCommandSearchDialog(
    items: List<ToolSearchItem>,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, items) {
        val q = query.trim()
        if (q.isEmpty()) items else items.filter {
            it.name.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).heightIn(max = 420.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search tools, primitives, modifiers…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("tool_search_input")
                    )
                    StudioIconButton(Icons.Outlined.Close, "Close", "tool_search_close", onDismiss)
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("No matching tools found", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { query = "" }) { Text("Clear Search") }
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                    .clickable {
                                        item.onSelect()
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(item.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                                    Text(item.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                CapabilityBadge(item.availabilityLabel, isWarning = !item.availableInCurrentMode)
                            }
                        }
                    }
                }
            }
        }
    }
}

// S-16: Offline Help & Shortcuts Modal
@Composable
fun HelpShortcutsDialog(onDismiss: () -> Unit) {
    var selectedSection by remember { mutableStateOf(0) }
    val sections = listOf(
        "Getting Started" to "1. From the Home Page, tap Create New Project to start a blank 2D or 3D document.\n2. Use the collapsible Left Panel to add basic primitives or select 2D tools and layers.\n3. Use the Right Panel to inspect transforms, tool settings, materials, and modifiers.\n4. Save locally anytime via the Top Bar or Project Menu. Autosave keeps a local recovery snapshot automatically.",
        "2D Basics" to "• Select/Move & Transform: Tap shapes or text to select, drag to reposition.\n• Drawing & Shapes: Use Pencil, Brush, Eraser, or Basic Shapes (Circle, Rectangle, Triangle, Polygon, Line, Arrow).\n• Layers & Groups: Toggle visibility/lock, adjust opacity & blend modes, duplicate, merge, or reorder.\n• 2D Navigation: Pinch to zoom, two-finger drag to pan, or use Fit / 100% zoom buttons.",
        "3D Basics" to "• Viewport Navigation: Drag to orbit, two-finger drag to pan, pinch to zoom, double-tap to focus.\n• View Cube / Axis Compass: Tap Front, Back, Left, Right, Top, or Bottom to align camera.\n• Basic Primitives: Add Cube, UV Sphere, Icosphere, Plane, Circle, Cylinder, Cone, Torus, or Capsule.\n• Modes: Switch between Object, Edit, Sculpt, and Animate in the Left Panel or Top Bar.",
        "Touch Gestures" to "• One-Finger Tap: Select object or place active 2D element.\n• One-Finger Drag: Orbit 3D camera (or draw/move in 2D).\n• Two-Finger Drag + Pinch: Pan & zoom viewport/canvas.\n• Precision Mode: Enable Magnifier / Fine-Adjust in the toolbar for small vertices or vector nodes.",
        "Keyboard Shortcuts" to "• Ctrl+Z / Ctrl+Shift+Z: Undo / Redo\n• Ctrl+S: Save Project Locally\n• G / R / S (3D): Move / Rotate / Scale tool\n• Tab (3D): Toggle Object / Edit Mode\n• Space: Play / Pause Animation Timeline\n• Esc: Close active dialog or menu",
        "Feature Availability" to "• Functional Now: Offline project storage, Create/Duplicate/Archive/Delete, 2D Canvas drawing/shapes/layers/frames, OpenGL ES 2.0 VBO 3D Viewport, all 9 procedural primitives, live Mirror/Array/Solidify modifier previews, Material slots, Keyframe interpolation, Native .hstudio & PNG export.\n• Preview / Planned UI: Advanced mesh topology (Bevel/Boolean/Remesh), high-poly Sculpt engine, Texture painting, Rigging/IK, and binary 3D/video encoders."
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.84f).fillMaxHeight(0.82f),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Offline Help & Shortcuts", style = MaterialTheme.typography.titleLarge)
                    }
                    StudioIconButton(Icons.Outlined.Close, "Close Help", "help_close_button", onDismiss)
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier.width(190.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        sections.forEachIndexed { idx, (title, _) ->
                            val sel = idx == selectedSection
                            Surface(
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).clickable { selectedSection = idx },
                                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(title, style = MaterialTheme.typography.labelLarge, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(sections[selectedSection].first, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text(sections[selectedSection].second, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
