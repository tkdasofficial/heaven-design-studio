package com.heaven.studio.android.domain.model

enum class Mode3D(val label: String) {
    OBJECT("Object"),
    EDIT("Edit"),
    SCULPT("Sculpt"),
    ANIMATE("Animate")
}

enum class ViewportDisplayMode(val label: String) {
    WIREFRAME("Wireframe"),
    SOLID("Solid"),
    MATERIAL_PREVIEW("Material"),
    RENDERED_PREVIEW("Rendered"),
    X_RAY("X-Ray")
}

enum class ProjectionMode(val label: String) {
    PERSPECTIVE("Perspective"),
    ORTHOGRAPHIC("Orthographic")
}

enum class TransformTool3D(val label: String) {
    SELECT("Select"),
    MOVE("Move"),
    ROTATE("Rotate"),
    SCALE("Scale")
}

enum class SidePanel3D {
    NONE,
    LEFT,
    RIGHT
}

enum class LeftPanelPage3D(val title: String) {
    MAIN_MENU("Tools & Scene"),
    OBJECT_CREATION("Object Creation"),
    PRIMITIVE_SHAPES("Primitive Shapes"),
    PRIMITIVE_SETTINGS("Primitive Settings"),
    SCENE_HIERARCHY("Scene Hierarchy"),
    OBJECT_SELECTION("Object Selection"),
    EDIT_MODE("Edit Mode"),
    MESH_EDITING("Mesh Editing"),
    SCULPTING("Sculpting"),
    MODIFIERS("Modifiers"),
    OBJECT_ORGANIZATION("Organization")
}

enum class RightPanelPage3D(val title: String) {
    MAIN_MENU("Properties"),
    TRANSFORM("Transform"),
    PIVOT_SNAPPING("Pivot & Snapping"),
    GEOMETRY("Geometry Properties"),
    MATERIAL("Material Properties"),
    MODIFIER_SETTINGS("Modifier Settings"),
    VISIBILITY("Visibility & Lock"),
    RENDER_VIEWPORT("Render & Viewport"),
    ANIMATION("Animation Timeline"),
    AI_CREATE("AI Create")
}

enum class AxisConstraint3D(val label: String) {
    X("X"),
    Y("Y"),
    Z("Z"),
    ALL("All")
}

enum class BottomOp3D(val label: String) {
    SELECT("Select"),
    MOVE("Move"),
    ROTATE("Rotate"),
    SCALE("Scale"),
    STRETCH("Stretch"),
    TAPER("Taper"),
    UNIFORM_THICKNESS("Thickness"),
    EXTRUDE("Extrude"),
    INSET("Inset"),
    BEVEL("Bevel"),
    SUBDIVIDE("Subdivide"),
    PROPORTIONAL("Proportional"),
    SYMMETRY_SCALE("Sym Scale"),
    AXIS_CONSTRAINT("Axis"),
    SNAP("Snap"),
    FOCUS("Focus"),
    FRAME_ALL("Frame")
}

enum class PivotMode(val label: String) {
    MEDIAN_POINT("Median Point"),
    INDIVIDUAL_ORIGINS("Individual Origins"),
    CURSOR_3D("3D Cursor"),
    OBJECT_ORIGIN("Object Origin")
}

enum class SnapMode(val label: String) {
    NONE("Off"),
    GRID("Grid"),
    VERTEX("Vertex"),
    EDGE("Edge"),
    FACE("Face"),
    INCREMENT("Increment"),
    ANGLE("Angle"),
    SURFACE("Surface")
}

enum class AxisViewPreset(val label: String) {
    FRONT("Front"),
    BACK("Back"),
    LEFT("Left"),
    RIGHT("Right"),
    TOP("Top"),
    BOTTOM("Bottom")
}

enum class PrimitiveType(
    val label: String,
    val description: String,
    val defaultParamA: Float,
    val paramALabel: String,
    val defaultParamB: Int,
    val paramBLabel: String
) {
    CUBE("Cube", "Basic box geometry", 1.5f, "Size", 1, "Subdivisions"),
    UV_SPHERE("UV Sphere", "Segmented round sphere", 1.0f, "Radius", 16, "Segments"),
    ICOSPHERE("Icosphere", "Triangulated geodesic sphere", 1.0f, "Radius", 2, "Subdivisions"),
    PLANE("Plane", "Flat rectangular mesh", 2.5f, "Size", 2, "Subdivisions"),
    CIRCLE("Circle", "Flat circular geometry", 1.0f, "Radius", 24, "Vertices"),
    CYLINDER("Cylinder", "Circular extruded solid", 0.8f, "Radius", 20, "Segments"),
    CONE("Cone", "Tapered circular solid", 0.9f, "Radius", 20, "Vertices"),
    TORUS("Torus", "Ring primitive", 1.0f, "Major Radius", 24, "Segments"),
    CAPSULE("Capsule", "Rounded cylinder capsule", 0.6f, "Radius", 16, "Segments")
}

enum class ObjectKind3D(val label: String) {
    MESH("Mesh"),
    LIGHT("Light"),
    CAMERA("Camera"),
    EMPTY("Empty / Group")
}

enum class LightType(val label: String) {
    POINT("Point"),
    SPOT("Spot"),
    AREA("Area"),
    DIRECTIONAL("Directional")
}

// Double-precision world location & scale so multi-kilometer+ worlds never lose coordinate precision
data class Transform3D(
    val locX: Double = 0.0,
    val locY: Double = 0.0,
    val locZ: Double = 0.0,
    val rotX: Float = 0f,
    val rotY: Float = 0f,
    val rotZ: Float = 0f,
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val scaleZ: Double = 1.0
)

enum class ModifierType(val label: String, val isPreviewInteractive: Boolean) {
    MIRROR("Mirror", true),
    ARRAY("Array", true),
    BEVEL("Bevel", false),
    SOLIDIFY("Solidify", true),
    SUBDIVISION("Subdivision", true),
    BOOLEAN("Boolean", false),
    REMESH("Remesh", false),
    DECIMATE("Decimate", false)
}

data class Modifier3D(
    val id: String,
    val type: ModifierType,
    val enabled: Boolean = true,
    val paramInt: Int = 2,
    val paramFloat: Float = 0.25f,
    val axis: String = "X"
)

data class TextureSlot3D(
    val channel: String,
    val assignedLabel: String = "None (Unassigned)",
    val resolution: String = "1K",
    val uvChannel: Int = 0
)

data class MaterialSlot3D(
    val id: String,
    val name: String,
    val baseColorArgb: Long = 0xFFB8B8B8,
    val alpha: Float = 1.0f,
    val metallic: Float = 0.1f,
    val roughness: Float = 0.55f,
    val specular: Float = 0.5f,
    val emissionArgb: Long = 0xFF000000,
    val emissionStrength: Float = 0f,
    val normalMapLabel: String = "Planned (No bundled maps)",
    val textureResolution: String = "1K",
    val uvChannel: Int = 0
)

data class LightProperties3D(
    val lightType: LightType = LightType.POINT,
    val colorArgb: Long = 0xFFFFF7ED,
    val intensity: Float = 1.5f,
    val sizeRadius: Float = 0.5f,
    val spotAngleDeg: Float = 45f,
    val castShadows: Boolean = true
)

data class CameraObjectProperties3D(
    val projection: ProjectionMode = ProjectionMode.PERSPECTIVE,
    val focalLengthMm: Float = 35f,
    val fovDeg: Float = 50f,
    val clipNear: Float = 0.1f,
    val clipFar: Float = 50_000f
)

data class CustomMeshData(
    val meshId: String,
    val vertices: FloatArray,
    val normals: FloatArray,
    val triangleIndices: ShortArray,
    val wireIndices: ShortArray,
    val vertexColors: FloatArray? = null,
    val doubleSided: Boolean = false,
    val sourceSummary: String = "",
    val symmetryAxis: String = "X",
    val symmetryScore: Float = 1f,
    val uvs: FloatArray? = null
) {
    val vertexCount: Int get() = vertices.size / 3
    val triangleCount: Int get() = triangleIndices.size / 3
    val edgeCount: Int get() = wireIndices.size / 2

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CustomMeshData) return false
        return meshId == other.meshId &&
            doubleSided == other.doubleSided &&
            sourceSummary == other.sourceSummary &&
            symmetryAxis == other.symmetryAxis &&
            symmetryScore == other.symmetryScore &&
            vertices.contentEquals(other.vertices) &&
            normals.contentEquals(other.normals) &&
            triangleIndices.contentEquals(other.triangleIndices) &&
            wireIndices.contentEquals(other.wireIndices) &&
            (vertexColors?.contentEquals(other.vertexColors) ?: (other.vertexColors == null)) &&
            (uvs?.contentEquals(other.uvs) ?: (other.uvs == null))
    }

    override fun hashCode(): Int {
        var result = meshId.hashCode()
        result = 31 * result + vertices.size
        result = 31 * result + triangleIndices.size
        result = 31 * result + wireIndices.size
        result = 31 * result + doubleSided.hashCode()
        return result
    }
}

data class SceneObject3D(
    val id: String,
    val name: String,
    val kind: ObjectKind3D,
    val primitiveType: PrimitiveType? = null,
    val paramA: Float = 1f,
    val paramB: Int = 16,
    val collection: String = "Scene Collection",
    val parentId: String? = null,
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
    val transform: Transform3D = Transform3D(),
    val materialId: String? = null,
    val modifiers: List<Modifier3D> = emptyList(),
    val lightProps: LightProperties3D? = null,
    val cameraProps: CameraObjectProperties3D? = null,
    val vertexOffsetScale: Float = 0f,
    val taperFactor: Float = 0f,
    val extraSubdivisions: Int = 0,
    val instanceCount: Int = 1,
    val instanceSpacing: Double = 4.0,
    val lodBias: Float = 1.0f,
    val customMesh: CustomMeshData? = null
)

enum class EditSelectionMode(val label: String) {
    VERTEX("Vertex"),
    EDGE("Edge"),
    FACE("Face")
}

enum class EditTool3D(val label: String, val isStagedPreview: Boolean = false) {
    EXTRUDE("Extrude", false),
    INSET("Inset", true),
    BEVEL("Bevel", true),
    LOOP_CUT("Loop Cut", true),
    SUBDIVIDE("Subdivide", false),
    MERGE("Merge", true),
    DISSOLVE("Dissolve", true),
    FILL("Fill", true),
    BRIDGE("Bridge", true),
    DELETE_COMPONENTS("Delete", false)
}

enum class SculptBrushType(val label: String) {
    DRAW("Draw"),
    SMOOTH("Smooth"),
    GRAB("Grab"),
    INFLATE("Inflate"),
    FLATTEN("Flatten"),
    CREASE("Crease"),
    PINCH("Pinch"),
    SCRAPE("Scrape"),
    MASK("Mask")
}

enum class KeyframeInterpolation(val label: String) {
    LINEAR("Linear"),
    BEZIER("Bezier"),
    CONSTANT("Constant")
}

data class Keyframe3D(
    val id: String,
    val objectId: String,
    val frame: Int,
    val locX: Double,
    val locY: Double,
    val locZ: Double,
    val rotX: Float,
    val rotY: Float,
    val rotZ: Float,
    val scaleX: Double,
    val scaleY: Double,
    val scaleZ: Double,
    val interpolation: KeyframeInterpolation = KeyframeInterpolation.BEZIER
)

data class AnimationClip3D(
    val id: String,
    val name: String,
    val startFrame: Int = 1,
    val endFrame: Int = 120
)

data class Environment3DState(
    val backgroundArgb: Long = 0xFF303030,
    val ambientStrength: Float = 0.45f,
    val renderQuality: String = "Preview",
    val renderResolution: String = "1920x1080",
    val renderSamples: Int = 32,
    val transparentBackground: Boolean = false
)

data class Camera3DState(
    val targetX: Double = 0.0,
    val targetY: Double = 0.0,
    val targetZ: Double = 0.0,
    val yawDeg: Float = 38f,
    val pitchDeg: Float = 26f,
    val distance: Double = 7.5,
    val orthoScale: Double = 4.5,
    val fovDeg: Float = 48f,
    val projection: ProjectionMode = ProjectionMode.PERSPECTIVE
)

data class LargeWorldSettings(
    val chunkSizeMeters: Double = 256.0,
    val floatingOriginEnabled: Boolean = true,
    val originRebaseThresholdMeters: Double = 512.0,
    val frustumCullingEnabled: Boolean = true,
    val occlusionCullingEnabled: Boolean = true,
    val lodEnabled: Boolean = true,
    val gpuInstancingEnabled: Boolean = true,
    val customRenderDistanceMeters: Double? = null
)

data class Workspace3DDocument(
    val objects: List<SceneObject3D> = emptyList(),
    val materials: List<MaterialSlot3D> = emptyList(),
    val keyframes: List<Keyframe3D> = emptyList(),
    val clips: List<AnimationClip3D> = listOf(AnimationClip3D("clip_1", "Action_01", 1, 120)),
    val activeClipId: String = "clip_1",
    val currentFrame: Int = 1,
    val startFrame: Int = 1,
    val endFrame: Int = 120,
    val fps: Int = 24,
    val loopPlayback: Boolean = true,
    val displayMode: ViewportDisplayMode = ViewportDisplayMode.SOLID,
    val showGrid: Boolean = true,
    val showAxes: Boolean = true,
    val showNormals: Boolean = false,
    val pivotMode: PivotMode = PivotMode.MEDIAN_POINT,
    val snapMode: SnapMode = SnapMode.NONE,
    val camera: Camera3DState = Camera3DState(),
    val environment: Environment3DState = Environment3DState(),
    val largeWorld: LargeWorldSettings = LargeWorldSettings()
)
