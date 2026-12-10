package com.heaven.studio.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.ui.components.*
import com.heaven.studio.android.ui.theme.LocalStudioColors
import com.heaven.studio.android.ui.viewmodel.WorkspaceShellState

@Composable
fun WorkspaceShell(
    shellState: WorkspaceShellState,
    reducedMotion: Boolean,
    topBarCenterSlot: @Composable RowScope.() -> Unit,
    leftPanelTitle: String,
    leftPanelContent: @Composable ColumnScope.() -> Unit,
    rightPanelTitle: String,
    rightPanelContent: @Composable ColumnScope.() -> Unit,
    bottomPanelTitle: String,
    bottomPanelContent: @Composable ColumnScope.() -> Unit,
    floatingContextContent: (@Composable RowScope.() -> Unit)?,
    viewportContent: @Composable BoxScope.() -> Unit,
    onRequestHome: () -> Unit,
    onSaveNow: () -> Unit,
    onSaveAndLeaveNow: (onSaved: () -> Unit) -> Unit = { cb -> onSaveNow(); cb() },
    onSaveAsCopy: (String, (String?) -> Unit) -> Unit,
    onRenameProject: (String, (String?) -> Unit) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleLeftPanel: () -> Unit,
    onToggleRightPanel: () -> Unit,
    onToggleBottomPanel: () -> Unit,
    onToggleViewportFocus: () -> Unit,
    onDismissContextToolbar: () -> Unit,
    onRestoreContextToolbar: (() -> Unit)? = null,
    onOpenToolSearch: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onLeaveConfirmed: () -> Unit,
    onDiscardAndLeave: (() -> Unit)? = null,
    onToggleAiCreate: (() -> Unit)? = null,
    aiCreateSelected: Boolean = false,
    workspaceOverlay: (@Composable BoxWithConstraintsScope.() -> Unit)? = null
) {
    val doc = shellState.project ?: return

    var showProjectMenu by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var showProjectInfoDialog by remember { mutableStateOf(false) }
    var nameDialogError by remember { mutableStateOf<String?>(null) }

    val handleBack = {
        if (shellState.saveState == SaveState.MODIFIED ||
            shellState.saveState == SaveState.SAVE_FAILED ||
            shellState.saveState == SaveState.SAVING ||
            shellState.saveState == SaveState.RECOVERED
        ) {
            showUnsavedDialog = true
        } else {
            onLeaveConfirmed()
        }
    }

    BackHandler(onBack = handleBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // 7.1 Shared Compact Monochrome Top Bar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Left cluster: Home/Back, Project Title + Badge, Save Status, Undo/Redo
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StudioIconButton(
                        icon = Icons.Outlined.Home,
                        label = "Home",
                        testTag = "workspace_home_button",
                        shape = CircleShape,
                        compact = true,
                        onClick = handleBack
                    )

                    Column(modifier = Modifier.widthIn(min = 72.dp, max = 148.dp).padding(horizontal = 4.dp)) {
                        Text(
                            text = doc.metadata.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = doc.metadata.type.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("•", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SaveStatusIndicator(
                                state = shellState.saveState,
                                onClick = onSaveNow
                            )
                        }
                    }

                    StudioIconButton(
                        icon = Icons.AutoMirrored.Outlined.Undo,
                        label = "Undo",
                        testTag = "workspace_undo_button",
                        enabled = shellState.canUndo,
                        shape = CircleShape,
                        compact = true,
                        onClick = onUndo
                    )
                    StudioIconButton(
                        icon = Icons.AutoMirrored.Outlined.Redo,
                        label = "Redo",
                        testTag = "workspace_redo_button",
                        enabled = shellState.canRedo,
                        shape = CircleShape,
                        compact = true,
                        onClick = onRedo
                    )
                }

                // Center slot (horizontally scrollable so nothing clips on narrower landscape displays)
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        content = topBarCenterSlot
                    )
                }

                // Right cluster: Tool Search, Panel Toggles, Focus, Project Menu, Help
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StudioIconButton(
                        icon = Icons.Outlined.Search,
                        label = "Tool Search",
                        testTag = "workspace_tool_search_button",
                        shape = CircleShape,
                        compact = true,
                        onClick = onOpenToolSearch
                    )
                    StudioIconButton(
                        icon = Icons.Rounded.Menu,
                        label = "Toggle Left Panel",
                        testTag = "workspace_toggle_left_button",
                        selected = shellState.leftPanelOpen && !shellState.viewportFocusMode,
                        shape = CircleShape,
                        compact = true,
                        onClick = onToggleLeftPanel
                    )
                    StudioIconButton(
                        icon = Icons.Outlined.Tune,
                        label = "Toggle Right Panel",
                        testTag = "workspace_toggle_right_button",
                        selected = shellState.rightPanelOpen && !shellState.viewportFocusMode,
                        shape = CircleShape,
                        compact = true,
                        onClick = onToggleRightPanel
                    )
                    StudioIconButton(
                        icon = Icons.Outlined.Fullscreen,
                        label = if (shellState.viewportFocusMode) "Restore Panels" else "Focus Viewport",
                        testTag = "workspace_focus_button",
                        selected = shellState.viewportFocusMode,
                        shape = CircleShape,
                        compact = true,
                        onClick = onToggleViewportFocus
                    )

                    Box {
                        StudioIconButton(
                            icon = Icons.Outlined.MoreVert,
                            label = "Project Menu",
                            testTag = "workspace_project_menu_button",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            outlined = false,
                            shape = CircleShape,
                            compact = true,
                            onClick = { showProjectMenu = true }
                        )
                        DropdownMenu(expanded = showProjectMenu, onDismissRequest = { showProjectMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Save Locally") },
                                leadingIcon = { Icon(Icons.Outlined.Save, null) },
                                onClick = { showProjectMenu = false; onSaveNow() }
                            )
                            DropdownMenuItem(
                                text = { Text("Save As / Copy…") },
                                leadingIcon = { Icon(Icons.Outlined.SaveAs, null) },
                                onClick = { showProjectMenu = false; nameDialogError = null; showSaveAsDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename Project…") },
                                leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                                onClick = { showProjectMenu = false; nameDialogError = null; showRenameDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Project Details") },
                                leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                onClick = { showProjectMenu = false; showProjectInfoDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Export…") },
                                leadingIcon = { Icon(Icons.Outlined.IosShare, null) },
                                onClick = { showProjectMenu = false; onOpenExport() }
                            )
                            DropdownMenuItem(
                                text = { Text("App Settings") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = { showProjectMenu = false; onOpenSettings() }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Close Project") },
                                leadingIcon = { Icon(Icons.Outlined.Close, null) },
                                onClick = { showProjectMenu = false; handleBack() }
                            )
                        }
                    }

                    StudioIconButton(
                        icon = Icons.Outlined.HelpOutline,
                        label = "Help & Shortcuts",
                        testTag = "workspace_help_button",
                        shape = CircleShape,
                        compact = true,
                        onClick = onOpenHelp
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Adaptive Body (19.3: measure actual landscape space; maximize center viewport!)
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isNarrow = maxWidth < 760.dp
            val leftWidth = if (isNarrow) 196.dp else 224.dp
            val rightWidth = if (isNarrow) 206.dp else 242.dp

            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Left Collapsible Panel
                    val showLeft = shellState.leftPanelOpen && !shellState.viewportFocusMode
                    if (reducedMotion) {
                        if (showLeft) {
                            WorkspaceSidePanel(
                                title = leftPanelTitle,
                                width = leftWidth,
                                isRightPanel = false,
                                onCollapse = onToggleLeftPanel,
                                content = leftPanelContent
                            )
                        }
                    } else {
                        AnimatedVisibility(visible = showLeft, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                            WorkspaceSidePanel(
                                title = leftPanelTitle,
                                width = leftWidth,
                                isRightPanel = false,
                                onCollapse = onToggleLeftPanel,
                                content = leftPanelContent
                            )
                        }
                    }

                    // Center Viewport (Receives maximum practical area)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        viewportContent()

                        // Floating Contextual Toolbar (10.3: near edge, never blocks center object, dismissible & restorable)
                        if (floatingContextContent != null && !shellState.viewportFocusMode) {
                            if (shellState.contextualToolbarVisible) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 8.dp)
                                        .testTag("floating_contextual_toolbar"),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        floatingContextContent()
                                        IconButton(
                                            onClick = onDismissContextToolbar,
                                            modifier = Modifier.size(34.dp).clip(CircleShape).testTag("dismiss_context_toolbar")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "Dismiss contextual toolbar",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            } else if (onRestoreContextToolbar != null) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 8.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onRestoreContextToolbar)
                                        .testTag("restore_context_toolbar"),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Tune,
                                            contentDescription = "Show contextual actions",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            "Actions",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right Collapsible Panel
                    val showRight = shellState.rightPanelOpen && !shellState.viewportFocusMode
                    if (reducedMotion) {
                        if (showRight) {
                            WorkspaceSidePanel(
                                title = rightPanelTitle,
                                width = rightWidth,
                                isRightPanel = true,
                                onCollapse = onToggleRightPanel,
                                content = rightPanelContent
                            )
                        }
                    } else {
                        AnimatedVisibility(visible = showRight, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                            WorkspaceSidePanel(
                                title = rightPanelTitle,
                                width = rightWidth,
                                isRightPanel = true,
                                onCollapse = onToggleRightPanel,
                                content = rightPanelContent
                            )
                        }
                    }
                }

                // Bottom Collapsible Panel (Timeline / Animation + Status Strip)
                val showBottom = shellState.bottomPanelOpen && !shellState.viewportFocusMode
                if (reducedMotion) {
                    if (showBottom) {
                        WorkspaceBottomPanel(title = bottomPanelTitle, onCollapse = onToggleBottomPanel, content = bottomPanelContent)
                    }
                } else {
                    AnimatedVisibility(visible = showBottom, enter = expandVertically(), exit = shrinkVertically()) {
                        WorkspaceBottomPanel(title = bottomPanelTitle, onCollapse = onToggleBottomPanel, content = bottomPanelContent)
                    }
                }

                // Compact Bottom Status & Timeline Drawer Trigger Bar
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = shellState.statusHint.ifEmpty { "${doc.metadata.type.label} • Offline" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .clickable(onClick = onToggleBottomPanel)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("workspace_toggle_timeline_bar"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (shellState.bottomPanelOpen) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                                contentDescription = "Toggle Timeline",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = bottomPanelTitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            workspaceOverlay?.invoke(this)
        }
    }

    if (showUnsavedDialog) {
        val isSaving = shellState.saveState == SaveState.SAVING
        UnsavedChangesDialog(
            projectName = doc.metadata.name,
            isSaving = isSaving,
            errorText = shellState.saveErrorMessage,
            onSaveAndLeave = {
                onSaveAndLeaveNow {
                    showUnsavedDialog = false
                    onLeaveConfirmed()
                }
            },
            onLeaveWithoutSaving = {
                showUnsavedDialog = false
                if (onDiscardAndLeave != null) onDiscardAndLeave() else onLeaveConfirmed()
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
                onRenameProject(next) { err ->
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
                onSaveAsCopy(next) { err ->
                    if (err != null) nameDialogError = err else showSaveAsDialog = false
                }
            },
            onDismiss = { showSaveAsDialog = false }
        )
    }

    if (showProjectInfoDialog) {
        ProjectDetailsDialog(project = doc, onDismiss = { showProjectInfoDialog = false })
    }
}

@Composable
private fun SaveStatusIndicator(state: SaveState, onClick: () -> Unit) {
    val sc = LocalStudioColors.current
    val (label, color) = when (state) {
        SaveState.NEW -> "New" to sc.textSecondary
        SaveState.MODIFIED -> "Unsaved*" to sc.warning
        SaveState.SAVING -> "Saving…" to sc.info
        SaveState.SAVED -> "Saved" to sc.success
        SaveState.SAVE_FAILED -> "Save Error (Retry)" to sc.danger
        SaveState.RECOVERED -> "Recovered" to sc.info
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = color,
        maxLines = 1,
        modifier = Modifier.clickable(onClick = onClick).testTag("save_status_pill")
    )
}

@Composable
private fun WorkspaceSidePanel(
    title: String,
    width: Dp,
    isRightPanel: Boolean,
    onCollapse: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.width(width).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (isRightPanel) {
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                        Icon(
                            imageVector = if (isRightPanel) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft,
                            contentDescription = "Collapse $title",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(6.dp),
                    content = content
                )
            }
            if (!isRightPanel) {
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun WorkspaceBottomPanel(
    title: String,
    onCollapse: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(142.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Collapse $title", modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                content = content
            )
        }
    }
}
