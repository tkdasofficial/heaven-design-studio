package com.example.domain.model

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ConfigurationInfo

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class DensityMode(val label: String) {
    COMPACT("Compact"),
    COMFORTABLE("Comfortable")
}

enum class PanelStartupBehavior(val label: String) {
    AUTO("Auto (Adaptive)"),
    EXPANDED("Expanded"),
    COLLAPSED("Collapsed")
}

enum class ViewportQuality(val label: String, val resolutionScale: Float, val maxSegments: Int) {
    LOW_BATTERY("Low / Battery", 0.6f, 12),
    BALANCED("Balanced", 0.85f, 20),
    HIGH("High", 1.0f, 32)
}

enum class GestureMapping(val label: String) {
    STANDARD("1-Finger Select/Tool, 2-Finger Pan/Zoom"),
    ORBIT_PRIMARY("1-Finger Orbit, 2-Finger Pan/Zoom"),
    STYLUS_PRIORITY("Stylus Draw, Touch Navigate")
}

enum class LongPressBehavior(val label: String) {
    CONTEXT_MENU("Open Context Menu"),
    FINE_SELECT("Precision Magnifier")
}

data class AppSettings(
    // Appearance
    val themeMode: ThemeMode = ThemeMode.DARK,
    val uiScale: Float = 1.0f,
    val densityMode: DensityMode = DensityMode.COMFORTABLE,
    val showIconLabels: Boolean = false,

    // Workspace
    val defaultPanelBehavior: PanelStartupBehavior = PanelStartupBehavior.AUTO,
    val defaultGridVisible: Boolean = true,
    val defaultViewportProjection: ProjectionMode = ProjectionMode.PERSPECTIVE,

    // Interaction
    val gestureMapping: GestureMapping = GestureMapping.STANDARD,
    val invertOrbitY: Boolean = false,
    val longPressBehavior: LongPressBehavior = LongPressBehavior.CONTEXT_MENU,
    val defaultPrecisionMode: Boolean = false,
    val touchSensitivity: Float = 1.0f,

    // Performance
    val viewportQuality: ViewportQuality = ViewportQuality.BALANCED,
    val adaptiveResolution: Boolean = true,
    val texturePreviewLimit: String = "1K",
    val fpsCap: Int = 60,

    // Autosave & Recovery
    val autosaveEnabled: Boolean = true,
    val autosaveIntervalSec: Int = 60,
    val recoveryPromptEnabled: Boolean = true,
    val localRecoveryHistoryLimit: Int = 5,

    // Project Defaults
    val default2DWidth: Int = 1920,
    val default2DHeight: Int = 1080,
    val default3DUnits: SceneUnits = SceneUnits.METRIC,
    val defaultNamingTemplate: String = "Untitled",

    // Files & Export Defaults
    val defaultExportFormatId: String = "hstudio",
    val defaultExportTextureSize: String = "1K",
    val defaultExportAxisPreset: String = "Y-Up / Right-Handed",

    // Keyboard & Shortcuts
    val externalKeyboardEnabled: Boolean = true,
    val swapUndoShortcuts: Boolean = false,

    // Accessibility
    val highContrast: Boolean = false,
    val largerTouchTargets: Boolean = false,
    val reducedMotion: Boolean = false
)

data class DeviceCapabilities(
    val totalRamMb: Long,
    val isLowRamDevice: Boolean,
    val glEsVersion: String,
    val recommendedQuality: ViewportQuality
) {
    companion object {
        fun detect(context: Context): DeviceCapabilities {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
            val isLowRam = am?.isLowRamDevice ?: (totalMb <= 2048L)
            val configInfo: ConfigurationInfo? = am?.deviceConfigurationInfo
            val glVersion = configInfo?.glEsVersion ?: "2.0"
            val recommended = when {
                isLowRam || totalMb < 2500L -> ViewportQuality.LOW_BATTERY
                totalMb < 4500L -> ViewportQuality.BALANCED
                else -> ViewportQuality.HIGH
            }
            return DeviceCapabilities(
                totalRamMb = totalMb,
                isLowRamDevice = isLowRam,
                glEsVersion = glVersion,
                recommendedQuality = recommended
            )
        }
    }
}

enum class SettingsCategory(val label: String) {
    APPEARANCE("Appearance"),
    WORKSPACE("Workspace"),
    INTERACTION("Interaction"),
    PERFORMANCE("Performance"),
    AUTOSAVE("Autosave & Recovery"),
    PROJECT_DEFAULTS("Project Defaults"),
    EXPORT_DEFAULTS("Files & Export Defaults"),
    KEYBOARD_SHORTCUTS("Keyboard & Shortcuts"),
    ACCESSIBILITY("Accessibility"),
    ABOUT("About"),
    RESET("Reset")
}

data class ToolSearchItem(
    val id: String,
    val name: String,
    val category: String,
    val availabilityLabel: String,
    val availableInCurrentMode: Boolean,
    val onSelect: () -> Unit
)
