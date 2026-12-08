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
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.heaven.studio.android.data.local.ExportFormatsCatalog
import com.heaven.studio.android.domain.model.*
import com.heaven.studio.android.ui.components.CapabilityBadge
import com.heaven.studio.android.ui.components.ConfirmationDialog
import com.heaven.studio.android.ui.components.StudioIconButton

@Composable
fun SettingsScreen(
    settings: AppSettings,
    capabilities: DeviceCapabilities,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onResetAll: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedCategory by remember { mutableStateOf(SettingsCategory.APPEARANCE) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back to Home", "settings_back_button", onBack)
                    Text("Settings", style = MaterialTheme.typography.titleLarge)
                    CapabilityBadge("100% Offline Preferences")
                }
                statusNotice?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Category Rail
            Column(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SettingsCategory.entries.forEach { cat ->
                    val sel = cat == selectedCategory
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .clip(CircleShape)
                            .clickable { selectedCategory = cat }
                            .testTag("settings_cat_${cat.name.lowercase()}"),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Right Category Details
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedCategory.label, style = MaterialTheme.typography.headlineMedium)
                    if (selectedCategory != SettingsCategory.ABOUT && selectedCategory != SettingsCategory.RESET) {
                        OutlinedButton(
                            onClick = {
                                val def = AppSettings()
                                onUpdate { cur ->
                                    when (selectedCategory) {
                                        SettingsCategory.APPEARANCE -> cur.copy(themeMode = def.themeMode, uiScale = def.uiScale, densityMode = def.densityMode, showIconLabels = def.showIconLabels)
                                        SettingsCategory.WORKSPACE -> cur.copy(defaultPanelBehavior = def.defaultPanelBehavior, viewportLayoutMode = def.viewportLayoutMode, defaultGridVisible = def.defaultGridVisible, defaultViewportProjection = def.defaultViewportProjection)
                                        SettingsCategory.INTERACTION -> cur.copy(gestureMapping = def.gestureMapping, invertOrbitY = def.invertOrbitY, longPressBehavior = def.longPressBehavior, defaultPrecisionMode = def.defaultPrecisionMode, touchSensitivity = def.touchSensitivity)
                                        SettingsCategory.PERFORMANCE -> cur.copy(viewportQuality = capabilities.recommendedQuality, adaptiveResolution = def.adaptiveResolution, texturePreviewLimit = def.texturePreviewLimit, fpsCap = def.fpsCap)
                                        SettingsCategory.AUTOSAVE -> cur.copy(autosaveEnabled = def.autosaveEnabled, autosaveIntervalSec = def.autosaveIntervalSec, recoveryPromptEnabled = def.recoveryPromptEnabled, localRecoveryHistoryLimit = def.localRecoveryHistoryLimit)
                                        SettingsCategory.PROJECT_DEFAULTS -> cur.copy(default2DWidth = def.default2DWidth, default2DHeight = def.default2DHeight, default3DUnits = def.default3DUnits, defaultNamingTemplate = def.defaultNamingTemplate)
                                        SettingsCategory.EXPORT_DEFAULTS -> cur.copy(
                                            defaultExportFormatId = def.defaultExportFormatId,
                                            defaultExportTextureSize = def.defaultExportTextureSize,
                                            defaultExportAxisPreset = def.defaultExportAxisPreset,
                                            defaultExportIncludeTextures = def.defaultExportIncludeTextures,
                                            defaultExportIncludeMaterials = def.defaultExportIncludeMaterials,
                                            defaultExportIncludeRigging = def.defaultExportIncludeRigging,
                                            defaultExportIncludeAnimation = def.defaultExportIncludeAnimation,
                                            defaultExportPolygonReductionPct = def.defaultExportPolygonReductionPct,
                                            defaultExportScaleFactor = def.defaultExportScaleFactor,
                                            defaultExportTriangulate = def.defaultExportTriangulate
                                        )
                                        SettingsCategory.KEYBOARD_SHORTCUTS -> cur.copy(externalKeyboardEnabled = def.externalKeyboardEnabled, swapUndoShortcuts = def.swapUndoShortcuts)
                                        SettingsCategory.ACCESSIBILITY -> cur.copy(highContrast = def.highContrast, largerTouchTargets = def.largerTouchTargets, reducedMotion = def.reducedMotion)
                                        else -> cur
                                    }
                                }
                                statusNotice = "Restored ${selectedCategory.label} defaults"
                            },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        ) {
                            Text("Restore Defaults")
                        }
                    }
                }

                when (selectedCategory) {
                    SettingsCategory.APPEARANCE -> {
                        SettingSection("Theme") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemeMode.entries.forEach { m ->
                                    FilterChip(
                                        selected = settings.themeMode == m,
                                        shape = CircleShape,
                                        onClick = { onUpdate { it.copy(themeMode = m) }; statusNotice = "Applied ${m.label} theme" },
                                        label = { Text(m.label) }
                                    )
                                }
                            }
                        }
                        SettingSection("UI Scale (${(settings.uiScale * 100).toInt()}%)") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0.85f to "85%", 1.0f to "100%", 1.15f to "115%").forEach { (s, lbl) ->
                                    FilterChip(selected = settings.uiScale == s, shape = CircleShape, onClick = { onUpdate { it.copy(uiScale = s) } }, label = { Text(lbl) })
                                }
                            }
                        }
                        SettingSection("Layout Density") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DensityMode.entries.forEach { d ->
                                    FilterChip(selected = settings.densityMode == d, shape = CircleShape, onClick = { onUpdate { it.copy(densityMode = d) } }, label = { Text(d.label) })
                                }
                            }
                        }
                        SettingToggle("Show Labels Under Icon Buttons", settings.showIconLabels) { v ->
                            onUpdate { it.copy(showIconLabels = v) }
                        }
                    }

                    SettingsCategory.WORKSPACE -> {
                        SettingSection("Default Side Panel Behavior") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PanelStartupBehavior.entries.forEach { b ->
                                    FilterChip(selected = settings.defaultPanelBehavior == b, shape = CircleShape, onClick = { onUpdate { it.copy(defaultPanelBehavior = b) } }, label = { Text(b.label) })
                                }
                            }
                        }
                        SettingSection("3D Viewport Layout") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ViewportLayoutMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = settings.viewportLayoutMode == mode,
                                        shape = CircleShape,
                                        onClick = {
                                            onUpdate { it.copy(viewportLayoutMode = mode) }
                                            statusNotice = "Viewport layout: ${mode.label}"
                                        },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("settings_viewport_layout_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                        SettingToggle("Default Grid Visible in New Projects", settings.defaultGridVisible) { v ->
                            onUpdate { it.copy(defaultGridVisible = v) }
                        }
                        SettingSection("3D Startup Projection") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProjectionMode.entries.forEach { p ->
                                    FilterChip(selected = settings.defaultViewportProjection == p, shape = CircleShape, onClick = { onUpdate { it.copy(defaultViewportProjection = p) } }, label = { Text(p.label) })
                                }
                            }
                        }
                    }

                    SettingsCategory.INTERACTION -> {
                        SettingSection("Touch Gesture Mapping") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                GestureMapping.entries.forEach { gm ->
                                    FilterChip(selected = settings.gestureMapping == gm, shape = CircleShape, onClick = { onUpdate { it.copy(gestureMapping = gm) } }, label = { Text(gm.label) })
                                }
                            }
                        }
                        SettingToggle("Invert Vertical Orbit Axis", settings.invertOrbitY) { v ->
                            onUpdate { it.copy(invertOrbitY = v) }
                        }
                        SettingSection("Long-Press Behavior") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LongPressBehavior.entries.forEach { lp ->
                                    FilterChip(selected = settings.longPressBehavior == lp, shape = CircleShape, onClick = { onUpdate { it.copy(longPressBehavior = lp) } }, label = { Text(lp.label) })
                                }
                            }
                        }
                        SettingToggle("Enable Selection Precision Mode by Default", settings.defaultPrecisionMode) { v ->
                            onUpdate { it.copy(defaultPrecisionMode = v) }
                        }
                        SettingSection("Touch Sensitivity (${String.format(java.util.Locale.US, "%.1fx", settings.touchSensitivity)})") {
                            Slider(
                                value = settings.touchSensitivity,
                                onValueChange = { v -> onUpdate { it.copy(touchSensitivity = v) } },
                                valueRange = 0.5f..2.0f
                            )
                        }
                    }

                    SettingsCategory.PERFORMANCE -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Detected Device Capabilities", style = MaterialTheme.typography.titleSmall)
                                Text("Tier: ${capabilities.tier.label} • ${capabilities.cpuCores} CPU cores • RAM: ${capabilities.totalRamMb} MB • OpenGL ES ${capabilities.glEsVersion}", style = MaterialTheme.typography.bodySmall)
                                Text("Auto-recommended preset: ${capabilities.recommendedQuality.label} • Low-RAM Flag: ${capabilities.isLowRamDevice}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        SettingSection("Viewport Quality") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ViewportQuality.entries.forEach { q ->
                                    FilterChip(selected = settings.viewportQuality == q, shape = CircleShape, onClick = { onUpdate { it.copy(viewportQuality = q) } }, label = { Text(q.label) })
                                }
                            }
                        }
                        SettingToggle("Adaptive Viewport Resolution Scaling", settings.adaptiveResolution) { v ->
                            onUpdate { it.copy(adaptiveResolution = v) }
                        }
                        SettingSection("Texture Preview Limit") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("512", "1K", "2K", "4K").forEach { lim ->
                                    FilterChip(selected = settings.texturePreviewLimit == lim, shape = CircleShape, onClick = { onUpdate { it.copy(texturePreviewLimit = lim) } }, label = { Text(lim) })
                                }
                            }
                        }
                        SettingSection("FPS Cap") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30, 60).forEach { fps ->
                                    FilterChip(selected = settings.fpsCap == fps, shape = CircleShape, onClick = { onUpdate { it.copy(fpsCap = fps) } }, label = { Text("$fps FPS") })
                                }
                            }
                        }
                    }

                    SettingsCategory.AUTOSAVE -> {
                        SettingToggle("Enable Local Autosave", settings.autosaveEnabled) { v ->
                            onUpdate { it.copy(autosaveEnabled = v) }
                        }
                        SettingSection("Autosave Interval") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30 to "30 sec", 60 to "1 min", 180 to "3 min", 300 to "5 min").forEach { (sec, lbl) ->
                                    FilterChip(selected = settings.autosaveIntervalSec == sec, shape = CircleShape, onClick = { onUpdate { it.copy(autosaveIntervalSec = sec) } }, label = { Text(lbl) })
                                }
                            }
                        }
                        SettingToggle("Prompt to Recover Unsaved Snapshots on Relaunch", settings.recoveryPromptEnabled) { v ->
                            onUpdate { it.copy(recoveryPromptEnabled = v) }
                        }
                        SettingSection("Local Recovery History Limit") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(3, 5, 10).forEach { lim ->
                                    FilterChip(selected = settings.localRecoveryHistoryLimit == lim, shape = CircleShape, onClick = { onUpdate { it.copy(localRecoveryHistoryLimit = lim) } }, label = { Text("$lim snapshots") })
                                }
                            }
                        }
                    }

                    SettingsCategory.PROJECT_DEFAULTS -> {
                        SettingSection("Default 2D Canvas Size") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1080 to 1080, 1920 to 1080, 2048 to 2048, 3840 to 2160).forEach { (w, h) ->
                                    FilterChip(selected = settings.default2DWidth == w && settings.default2DHeight == h, shape = CircleShape, onClick = { onUpdate { it.copy(default2DWidth = w, default2DHeight = h) } }, label = { Text("${w}×${h}") })
                                }
                            }
                        }
                        SettingSection("Default 3D Units") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SceneUnits.entries.forEach { u ->
                                    FilterChip(selected = settings.default3DUnits == u, shape = CircleShape, onClick = { onUpdate { it.copy(default3DUnits = u) } }, label = { Text(u.label) })
                                }
                            }
                        }
                        SettingSection("Project Naming Template") {
                            OutlinedTextField(
                                value = settings.defaultNamingTemplate,
                                onValueChange = { v -> onUpdate { it.copy(defaultNamingTemplate = v) } },
                                singleLine = true,
                                label = { Text("Prefix") }
                            )
                        }
                    }

                    SettingsCategory.EXPORT_DEFAULTS -> {
                        SettingSection("Default Export Format") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportFormatsCatalog.allFormats.take(5).forEach { fmt ->
                                    FilterChip(selected = settings.defaultExportFormatId == fmt.id, shape = CircleShape, onClick = { onUpdate { it.copy(defaultExportFormatId = fmt.id) } }, label = { Text(fmt.extension.uppercase()) })
                                }
                            }
                        }
                        SettingSection("Default Texture Size") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("512", "1K", "2K", "4K").forEach { sz ->
                                    FilterChip(selected = settings.defaultExportTextureSize == sz, shape = CircleShape, onClick = { onUpdate { it.copy(defaultExportTextureSize = sz) } }, label = { Text(sz) })
                                }
                            }
                        }
                        SettingSection("Default 3D Axis Preset") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Y-Up / Right-Handed", "Z-Up / Blender-Style", "Y-Up / Left-Handed").forEach { ax ->
                                    FilterChip(selected = settings.defaultExportAxisPreset == ax, shape = CircleShape, onClick = { onUpdate { it.copy(defaultExportAxisPreset = ax) } }, label = { Text(ax) })
                                }
                            }
                        }
                        SettingToggle("Include Rigging / Skin Weights by Default", settings.defaultExportIncludeRigging) { v ->
                            onUpdate { it.copy(defaultExportIncludeRigging = v) }
                        }
                        SettingToggle("Include Animation by Default", settings.defaultExportIncludeAnimation) { v ->
                            onUpdate { it.copy(defaultExportIncludeAnimation = v) }
                        }
                        SettingToggle("Triangulate Geometry by Default", settings.defaultExportTriangulate) { v ->
                            onUpdate { it.copy(defaultExportTriangulate = v) }
                        }
                    }

                    SettingsCategory.KEYBOARD_SHORTCUTS -> {
                        SettingToggle("Enable External Keyboard Shortcuts", settings.externalKeyboardEnabled) { v ->
                            onUpdate { it.copy(externalKeyboardEnabled = v) }
                        }
                        SettingToggle("Swap Ctrl+Y / Ctrl+Shift+Z Redo Mapping", settings.swapUndoShortcuts) { v ->
                            onUpdate { it.copy(swapUndoShortcuts = v) }
                        }
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Shortcut Reference (Offline)", style = MaterialTheme.typography.titleSmall)
                                Text("Ctrl+Z: Undo  •  Ctrl+Shift+Z: Redo  •  Ctrl+S: Save", style = MaterialTheme.typography.bodySmall)
                                Text("3D: G (Move), R (Rotate), S (Scale), Tab (Object/Edit), Space (Play/Pause)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    SettingsCategory.ACCESSIBILITY -> {
                        SettingToggle("High-Contrast Studio Palette", settings.highContrast) { v ->
                            onUpdate { it.copy(highContrast = v) }
                        }
                        SettingToggle("Larger Touch Targets (≥ 52 dp)", settings.largerTouchTargets) { v ->
                            onUpdate { it.copy(largerTouchTargets = v) }
                        }
                        SettingToggle("Reduced Motion (Minimize UI Transitions)", settings.reducedMotion) { v ->
                            onUpdate { it.copy(reducedMotion = v) }
                        }
                    }

                    SettingsCategory.ABOUT -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("HEAVEN STUDIO", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text("Version 1.0.0 (Build 1) • Offline Mobile-First 2D & 3D Workspace", style = MaterialTheme.typography.bodySmall)
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                Text("Architecture & Credits", style = MaterialTheme.typography.titleSmall)
                                Text("• Kotlin + Jetpack Compose Material 3 UI", style = MaterialTheme.typography.bodySmall)
                                Text("• Native C++ OpenGL ES 3.0 Render Engine & Procedural Primitives", style = MaterialTheme.typography.bodySmall)
                                Text("• AndroidX Room & Preferences DataStore (100% Local Persistence)", style = MaterialTheme.typography.bodySmall)
                                Text("• Bundled Fonts: Inter & JetBrains Mono", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    SettingsCategory.RESET -> {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Reset Preferences", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                                Text("Restore all appearance, workspace, performance, and interaction preferences back to factory defaults. Your local projects will NOT be deleted.", style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = { showResetConfirm = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    shape = CircleShape,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_reset_all_button")
                                ) {
                                    Text("Reset All Settings")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        ConfirmationDialog(
            title = "Reset All Settings?",
            message = "All global preferences will return to their default values.",
            confirmLabel = "Reset",
            isDestructive = true,
            onConfirm = {
                onResetAll()
                showResetConfirm = false
                statusNotice = "All settings reset to defaults"
            },
            onDismiss = { showResetConfirm = false }
        )
    }
}

@Composable
private fun SettingSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
