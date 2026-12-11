package com.heaven.design.studio.android.domain.model

enum class ProjectType(val label: String, val badge: String, val is3D: Boolean, val isAnimated: Boolean) {
    DESIGN_2D("2D Design", "2D", is3D = false, isAnimated = false),
    MODELING_3D("3D Modeling", "3D", is3D = true, isAnimated = false),
    ANIMATION_2D("2D Animation", "Animation", is3D = false, isAnimated = true),
    ANIMATION_3D("3D Animation", "Animation", is3D = true, isAnimated = true)
}

enum class CreateChoice(val title: String, val description: String) {
    DESIGN_2D("2D Design", "Canvas-based illustration, graphic design, sprites, and 2D assets."),
    MODELING_3D("3D Modeling", "Object, mesh, scene, and 3D asset creation."),
    ANIMATION_2D("2D Animation", "Frame-based or timeline-based 2D animation."),
    ANIMATION_3D("3D Animation", "3D scene and object timeline animation workflow."),
    BLANK_PROJECT("Blank Project", "Create an empty project and choose type and settings in the next step.")
}

enum class ProjectFilter(val label: String) {
    ALL("All Projects"),
    FILTER_2D("2D"),
    FILTER_3D("3D"),
    ANIMATION("Animation")
}

enum class ProjectSort(val label: String) {
    RECENTLY_MODIFIED("Recently Modified"),
    RECENTLY_OPENED("Recently Opened"),
    NAME_ASC("Name A–Z"),
    NAME_DESC("Name Z–A"),
    CREATED_DATE("Created Date"),
    PROJECT_TYPE("Project Type")
}

enum class SaveState(val label: String) {
    NEW("New"),
    MODIFIED("Unsaved Changes"),
    SAVING("Saving…"),
    SAVED("Saved"),
    SAVE_FAILED("Save Error"),
    RECOVERED("Recovered")
}

enum class CanvasOrientation(val label: String) {
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait"),
    SQUARE("Square"),
    CUSTOM("Custom")
}

enum class CanvasBackgroundMode(val label: String) {
    TRANSPARENT_CHECKER("Transparent Checker"),
    SOLID_WHITE("Solid White"),
    SOLID_DARK("Solid Dark"),
    GRID_PREVIEW("Grid + Checker")
}

enum class SceneUnits(val label: String, val shortSuffix: String) {
    METRIC("Metric (m)", "m"),
    IMPERIAL("Imperial (ft)", "ft"),
    GENERIC("Generic Units", "u")
}

enum class SceneTemplate3D(val label: String) {
    EMPTY("Empty Scene"),
    PRIMITIVE_STARTER("Primitive Starter Scene")
}

data class Canvas2DConfig(
    val widthPx: Int = 1920,
    val heightPx: Int = 1080,
    val orientation: CanvasOrientation = CanvasOrientation.LANDSCAPE,
    val dpi: Int = 300,
    val backgroundMode: CanvasBackgroundMode = CanvasBackgroundMode.TRANSPARENT_CHECKER,
    val backgroundColorHex: Long = 0xFFFFFFFF,
    val colorMode: String = "RGB (8-bit)"
)

data class Scene3DConfig(
    val units: SceneUnits = SceneUnits.METRIC,
    val showGrid: Boolean = true,
    val showAxes: Boolean = true,
    val gridSpacing: Float = 1.0f,
    val startupViewportMode: ProjectionMode = ProjectionMode.PERSPECTIVE,
    val starterPrimitive: PrimitiveType? = null
)

data class ProjectMetadata(
    val id: String,
    val name: String,
    val type: ProjectType,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long,
    val isArchived: Boolean = false,
    val hasRecoverySnapshot: Boolean = false,
    val estimatedBytes: Long = 0L,
    val summaryDims: String = "",
    val itemCount: Int = 0
)

data class ProjectDocument(
    val metadata: ProjectMetadata,
    val canvas2D: Canvas2DConfig = Canvas2DConfig(),
    val state2D: Workspace2DDocument = Workspace2DDocument(),
    val config3D: Scene3DConfig = Scene3DConfig(),
    val state3D: Workspace3DDocument = Workspace3DDocument()
)

// Export & Import Models
enum class ExportCategory(val label: String) {
    MODEL_3D("3D Model"),
    IMAGE_2D("2D Image"),
    ANIMATION_MOTION("Animation / Motion"),
    NATIVE_PROJECT("Project")
}

data class ExportFormatSpec(
    val id: String,
    val label: String,
    val extension: String,
    val category: ExportCategory,
    val supportsTextures: Boolean,
    val supportsMaterials: Boolean,
    val supportsRigging: Boolean,
    val supportsAnimation: Boolean,
    val supportsCamerasAndLights: Boolean,
    val supportsAxisScale: Boolean,
    val isImplementedNow: Boolean,
    val compatibilityNote: String,
    val supportsGeometry: Boolean = (category == ExportCategory.MODEL_3D),
    val supportsHierarchy: Boolean = false,
    val supportsUvs: Boolean = false,
    val supportsSkeletons: Boolean = supportsRigging,
    val supportsSkinning: Boolean = supportsRigging,
    val supportsMorphTargets: Boolean = false
)

enum class ExportContentScope(val label: String) {
    SELECTED_OBJECTS("Selected Object(s)"),
    CURRENT_SCENE("Current Scene"),
    FULL_PROJECT("Full Project"),
    ACTIVE_LAYER_FRAME("Active Layer / Frame"),
    IMAGE_SEQUENCE("Image Sequence")
}

enum class ImportCategory(val label: String) {
    PROJECT_FILE("HEAVEN DESIGN STUDIO Project (.hstudio)"),
    MODEL_OR_IMAGE("Supported 3D Model / 2D Image / Motion")
}

enum class ImportUiState {
    NO_FILE_SELECTED,
    UNSUPPORTED_FORMAT,
    COMPATIBILITY_WARNING,
    READY,
    IMPORTING,
    COMPLETED,
    FAILED
}

data class ImportFileCandidate(
    val uriString: String,
    val fileName: String,
    val extension: String,
    val fileSizeBytes: Long?,
    val detectedContentType: String,
    val rawContentIfReadable: String? = null
)
