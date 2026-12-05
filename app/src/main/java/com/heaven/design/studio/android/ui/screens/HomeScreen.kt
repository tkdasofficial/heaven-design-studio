package com.heaven.design.studio.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.ui.components.*
import com.heaven.design.studio.android.ui.theme.StudioDanger
import com.heaven.design.studio.android.ui.theme.StudioInfo
import com.heaven.design.studio.android.ui.viewmodel.HomeUiState

@Composable
fun HomeScreen(
    state: HomeUiState,
    recentSearches: List<String>,
    onFilterChange: (ProjectFilter) -> Unit,
    onSortChange: (ProjectSort) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCommitSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onToggleGridMode: () -> Unit,
    onToggleSelectProject: (String) -> Unit,
    onEnterMultiSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onOpenProject: (String) -> Unit,
    onCreateNewProject: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onRenameProject: (String, String, (String?) -> Unit) -> Unit,
    onDuplicateProject: (String, String, (String?) -> Unit) -> Unit,
    onArchiveProjects: (Set<String>) -> Unit,
    onRestoreProject: (String) -> Unit,
    onDeleteProjects: (Set<String>) -> Unit,
    onExportProject: (ProjectDocument) -> Unit,
    onRecoverProject: (String) -> Unit,
    onDiscardRecovery: (String) -> Unit
) {
    var showSearchOverlay by remember { mutableStateOf(false) }
    var showArchiveModal by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectDocument?>(null) }
    var duplicateTarget by remember { mutableStateOf<ProjectDocument?>(null) }
    var detailsTarget by remember { mutableStateOf<ProjectDocument?>(null) }
    var deleteConfirmIds by remember { mutableStateOf<Set<String>?>(null) }
    var dialogNameError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // 4.1 Header: HEAVEN DESIGN STUDIO logo+wordmark (top-left), Search + Settings ONLY (top-right)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HeavenStudioBrandLogo()

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioIconButton(
                        icon = Icons.Outlined.Search,
                        label = "Search Projects",
                        testTag = "home_search_button",
                        selected = showSearchOverlay || state.searchQuery.isNotEmpty(),
                        shape = CircleShape,
                        compact = true,
                        onClick = { showSearchOverlay = !showSearchOverlay }
                    )
                    StudioIconButton(
                        icon = Icons.Outlined.Settings,
                        label = "Settings",
                        testTag = "home_settings_button",
                        shape = CircleShape,
                        compact = true,
                        onClick = onOpenSettings
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Local crash-recovery banner (17.2) using Semantic Blue (Info/Guidance)
        if (state.recoveryCandidates.isNotEmpty()) {
            val rec = state.recoveryCandidates.first()
            Surface(
                color = StudioInfo.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, StudioInfo.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, tint = StudioInfo, modifier = Modifier.size(18.dp))
                        Text(
                            "Unsaved local recovery snapshot found for '${rec.metadata.name}'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { onDiscardRecovery(rec.metadata.id) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text("Discard")
                        }
                        Button(
                            onClick = { onRecoverProject(rec.metadata.id) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp).testTag("recover_project_button")
                        ) {
                            Text("Recover")
                        }
                    }
                }
            }
        }

        // Inline / Expandable Search Bar (S-14)
        if (showSearchOverlay) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search local projects by name or type…") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("home_search_input")
                        )
                        Button(
                            onClick = { onCommitSearch(state.searchQuery) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Filter")
                        }
                        StudioIconButton(
                            icon = Icons.Outlined.Close,
                            label = "Close Search",
                            testTag = "home_search_close",
                            shape = CircleShape,
                            onClick = {
                                onSearchQueryChange("")
                                showSearchOverlay = false
                            }
                        )
                    }
                    if (recentSearches.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            Text("Recent:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            recentSearches.forEach { term ->
                                AssistChip(
                                    onClick = { onSearchQueryChange(term) },
                                    label = { Text(term) }
                                )
                            }
                            TextButton(onClick = onClearRecentSearches) { Text("Clear") }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // Landscape Main Split: Large Project Browser (Left) + Narrower Workspace Action Panel (Right)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // LEFT / MAIN: Project Browser (4.2)
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "My Projects",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            OutlinedButton(
                                onClick = { showSortMenu = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp).testTag("home_sort_button")
                            ) {
                                Icon(Icons.Outlined.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(state.sort.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                ProjectSort.entries.forEach { sortOpt ->
                                    DropdownMenuItem(
                                        text = { Text(sortOpt.label) },
                                        leadingIcon = {
                                            if (state.sort == sortOpt) Icon(Icons.Outlined.Check, contentDescription = null)
                                        },
                                        onClick = {
                                            onSortChange(sortOpt)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        StudioIconButton(
                            icon = if (state.isGridMode) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                            label = if (state.isGridMode) "Switch to List View" else "Switch to Grid View",
                            testTag = "home_view_toggle_button",
                            compact = true,
                            onClick = onToggleGridMode
                        )
                    }
                }

                // Filter Tabs + Multi-select Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())
                    ) {
                        ProjectFilter.entries.forEach { f ->
                            StudioSegmentedTab(
                                label = f.label,
                                selected = state.filter == f,
                                onClick = { onFilterChange(f) },
                                modifier = Modifier.testTag("filter_${f.name.lowercase()}")
                            )
                        }
                    }

                    if (state.selectedProjectIds.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "${state.selectedProjectIds.size} selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.selectedProjectIds.size == 1) {
                                    val selDoc = state.projects.firstOrNull { it.metadata.id in state.selectedProjectIds }
                                    if (selDoc != null) {
                                        TextButton(onClick = { onOpenProject(selDoc.metadata.id) }) { Text("Open") }
                                        TextButton(onClick = { onExportProject(selDoc) }) { Text("Export") }
                                    }
                                }
                                TextButton(onClick = { onArchiveProjects(state.selectedProjectIds) }) { Text("Archive") }
                                TextButton(
                                    onClick = { deleteConfirmIds = state.selectedProjectIds },
                                    colors = ButtonDefaults.textButtonColors(contentColor = StudioDanger)
                                ) { Text("Delete") }
                                IconButton(onClick = onClearSelection, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear selection", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                // Project Browser Content or Empty States (S-18)
                if (state.projects.isEmpty()) {
                    val hasFilters = state.filter != ProjectFilter.ALL || state.searchQuery.isNotBlank()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.widthIn(max = 440.dp)
                        ) {
                            Icon(
                                imageVector = if (hasFilters) Icons.Outlined.SearchOff else Icons.Outlined.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = if (hasFilters) "No matching projects found" else "Your local project library is empty",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (hasFilters) "Adjust your search query or project type filter to see local projects."
                                else "Create a new 2D or 3D project to begin modeling or illustrating offline, or open the import flow.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (hasFilters) {
                                    Button(
                                        onClick = {
                                            onSearchQueryChange("")
                                            onFilterChange(ProjectFilter.ALL)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 46.dp).testTag("empty_clear_filters_button")
                                    ) {
                                        Text("Clear Search & Filters")
                                    }
                                } else {
                                    Button(
                                        onClick = onCreateNewProject,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 46.dp)
                                    ) {
                                        Text("Create New Project")
                                    }
                                    OutlinedButton(
                                        onClick = onOpenImport,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.background,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 46.dp)
                                    ) {
                                        Text("Import Project")
                                    }
                                }
                            }
                        }
                    }
                } else if (state.isGridMode) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 196.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.projects, key = { it.metadata.id }) { doc ->
                            ProjectGridCard(
                                doc = doc,
                                selected = doc.metadata.id in state.selectedProjectIds,
                                onTap = {
                                    if (state.multiSelectMode) onToggleSelectProject(doc.metadata.id)
                                    else onOpenProject(doc.metadata.id)
                                },
                                onLongPress = { onEnterMultiSelect(doc.metadata.id) },
                                onOpen = { onOpenProject(doc.metadata.id) },
                                onRename = { dialogNameError = null; renameTarget = doc },
                                onDuplicate = { dialogNameError = null; duplicateTarget = doc },
                                onArchive = { onArchiveProjects(setOf(doc.metadata.id)) },
                                onExport = { onExportProject(doc) },
                                onDetails = { detailsTarget = doc },
                                onDelete = { deleteConfirmIds = setOf(doc.metadata.id) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.projects, key = { it.metadata.id }) { doc ->
                            ProjectListRow(
                                doc = doc,
                                selected = doc.metadata.id in state.selectedProjectIds,
                                onTap = {
                                    if (state.multiSelectMode) onToggleSelectProject(doc.metadata.id)
                                    else onOpenProject(doc.metadata.id)
                                },
                                onLongPress = { onEnterMultiSelect(doc.metadata.id) },
                                onOpen = { onOpenProject(doc.metadata.id) },
                                onRename = { dialogNameError = null; renameTarget = doc },
                                onDuplicate = { dialogNameError = null; duplicateTarget = doc },
                                onArchive = { onArchiveProjects(setOf(doc.metadata.id)) },
                                onExport = { onExportProject(doc) },
                                onDetails = { detailsTarget = doc },
                                onDelete = { deleteConfirmIds = setOf(doc.metadata.id) }
                            )
                        }
                    }
                }
            }

            // RIGHT: Narrower Workspace Action Panel (4.3)
            Surface(
                modifier = Modifier.width(226.dp).fillMaxHeight(),
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Workspace",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = onCreateNewProject,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("home_create_project_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create New Project", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onOpenImport,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("home_import_project_button")
                        ) {
                            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Import Project", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(2.dp))
                        TextButton(
                            onClick = { showArchiveModal = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp).testTag("home_archive_button")
                        ) {
                            Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Archive Projects (${state.archivedProjects.size})", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(
                            onClick = onOpenHelp,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp).testTag("home_help_button")
                        ) {
                            Icon(Icons.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Help & Shortcuts", modifier = Modifier.weight(1f), maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showArchiveModal) {
        ArchiveProjectsDialog(
            archivedProjects = state.archivedProjects,
            onRestore = onRestoreProject,
            onDelete = { id -> deleteConfirmIds = setOf(id) },
            onDismiss = { showArchiveModal = false }
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "Rename Project",
            initialValue = target.metadata.name,
            confirmLabel = "Rename",
            errorText = dialogNameError,
            onConfirm = { nextName ->
                onRenameProject(target.metadata.id, nextName) { err ->
                    if (err != null) dialogNameError = err else renameTarget = null
                }
            },
            onDismiss = { renameTarget = null }
        )
    }

    duplicateTarget?.let { target ->
        NameInputDialog(
            title = "Duplicate Project",
            initialValue = "${target.metadata.name} Copy",
            confirmLabel = "Duplicate",
            errorText = dialogNameError,
            onConfirm = { nextName ->
                onDuplicateProject(target.metadata.id, nextName) { err ->
                    if (err != null) dialogNameError = err else duplicateTarget = null
                }
            },
            onDismiss = { duplicateTarget = null }
        )
    }

    detailsTarget?.let { target ->
        ProjectDetailsDialog(project = target, onDismiss = { detailsTarget = null })
    }

    deleteConfirmIds?.let { ids ->
        ConfirmationDialog(
            title = if (ids.size > 1) "Delete ${ids.size} Projects?" else "Delete Project?",
            message = "This permanently removes the selected project(s) from local device storage. This action cannot be undone.",
            confirmLabel = "Delete Permanently",
            isDestructive = true,
            onConfirm = {
                onDeleteProjects(ids)
                deleteConfirmIds = null
            },
            onDismiss = { deleteConfirmIds = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectGridCard(
    doc: ProjectDocument,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val bg = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .testTag("project_card_${doc.metadata.id}"),
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(if (selected) 2.5.dp else 1.dp, border)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProjectContentThumbnail(doc = doc, modifier = Modifier.fillMaxWidth().height(92.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = doc.metadata.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CapabilityBadge(doc.metadata.type.badge)
                        Text(
                            text = formatRelativeTimestamp(doc.metadata.modifiedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp).testTag("project_menu_${doc.metadata.id}")
                    ) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Project Actions", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    ProjectContextMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onOpen = onOpen,
                        onRename = onRename,
                        onDuplicate = onDuplicate,
                        onArchive = onArchive,
                        onExport = onExport,
                        onDetails = onDetails,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectListRow(
    doc: ProjectDocument,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val bg = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onTap, onLongClick = onLongPress),
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(if (selected) 2.5.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProjectContentThumbnail(doc = doc, modifier = Modifier.size(64.dp, 46.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    doc.metadata.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${doc.metadata.type.label} • ${doc.metadata.summaryDims}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            CapabilityBadge(doc.metadata.type.badge)
            Text(
                formatRelativeTimestamp(doc.metadata.modifiedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Project Actions", tint = MaterialTheme.colorScheme.onSurface)
                }
                ProjectContextMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onOpen = onOpen,
                    onRename = onRename,
                    onDuplicate = onDuplicate,
                    onArchive = onArchive,
                    onExport = onExport,
                    onDetails = onDetails,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun ProjectContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Open") }, leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { onDismiss(); onRename() })
        DropdownMenuItem(text = { Text("Duplicate") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { onDismiss(); onDuplicate() })
        DropdownMenuItem(text = { Text("Archive") }, leadingIcon = { Icon(Icons.Outlined.Archive, null) }, onClick = { onDismiss(); onArchive() })
        DropdownMenuItem(text = { Text("Export") }, leadingIcon = { Icon(Icons.Outlined.IosShare, null) }, onClick = { onDismiss(); onExport() })
        DropdownMenuItem(text = { Text("Project Details") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { onDismiss(); onDetails() })
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Delete", color = StudioDanger) },
            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = StudioDanger) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun ArchiveProjectsDialog(
    archivedProjects: List<ProjectDocument>,
    onRestore: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.75f).fillMaxHeight(0.78f),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        Text("Archived Projects", style = MaterialTheme.typography.titleLarge)
                    }
                    StudioIconButton(Icons.Outlined.Close, "Close Archive", "archive_close_button", onDismiss, shape = CircleShape, compact = true)
                }

                if (archivedProjects.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Inbox, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("No archived projects", style = MaterialTheme.typography.titleSmall)
                            Text("Projects you archive stay locally on your device and can be restored anytime.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(archivedProjects, key = { it.metadata.id }) { doc ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                                        ProjectContentThumbnail(doc = doc, modifier = Modifier.size(52.dp, 40.dp))
                                        Column {
                                            Text(doc.metadata.name, style = MaterialTheme.typography.titleSmall)
                                            Text("${doc.metadata.type.label} • ${formatRelativeTimestamp(doc.metadata.modifiedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onRestore(doc.metadata.id) },
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                                        ) {
                                            Text("Restore")
                                        }
                                        TextButton(
                                            onClick = { onDelete(doc.metadata.id) },
                                            colors = ButtonDefaults.textButtonColors(contentColor = StudioDanger),
                                            modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                                        ) {
                                            Text("Delete")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
