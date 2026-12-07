package com.heaven.design.studio.android.data.local

import com.heaven.design.studio.android.domain.model.ExportCategory
import com.heaven.design.studio.android.domain.model.ExportFormatSpec

object ExportFormatsCatalog {
    val allFormats: List<ExportFormatSpec> = listOf(
        // Project
        ExportFormatSpec(
            id = "hstudio",
            label = "HEAVEN DESIGN STUDIO Project (.hstudio)",
            extension = "hstudio",
            category = ExportCategory.NATIVE_PROJECT,
            supportsTextures = true,
            supportsMaterials = true,
            supportsRigging = true,
            supportsAnimation = true,
            supportsCamerasAndLights = true,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Native offline JSON project archive preserving all 2D layers, 3D primitives, modifiers, materials, and keyframes."
        ),

        // 2D
        ExportFormatSpec(
            id = "png",
            label = "PNG",
            extension = "png",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Lossless 2D raster snapshot with alpha transparency support."
        ),
        ExportFormatSpec("jpg", "JPG / JPEG", "jpg", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "Lossy 2D image without alpha transparency (encoding engine planned)."),
        ExportFormatSpec("webp", "WebP", "webp", ExportCategory.IMAGE_2D, false, false, false, true, false, false, false, "Compressed raster/animated image (encoding engine planned)."),
        ExportFormatSpec("svg", "SVG", "svg", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "Vector path interchange; raster brush strokes are not exported as vectors (engine planned)."),
        ExportFormatSpec("gif", "GIF", "gif", ExportCategory.IMAGE_2D, false, false, false, true, false, false, false, "Indexed 256-color frame animation (encoding engine planned)."),
        ExportFormatSpec("bmp", "BMP", "bmp", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "Uncompressed raster bitmap (encoding engine planned)."),
        ExportFormatSpec("tiff", "TIFF", "tiff", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "High-bit-depth raster image (encoding engine planned)."),
        ExportFormatSpec("psd", "PSD (Compatibility-dependent)", "psd", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "Layered raster format; blend mode parity varies (engine planned)."),
        ExportFormatSpec("exr", "EXR", "exr", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "HDR floating-point image (encoding engine planned)."),
        ExportFormatSpec("tga", "TGA", "tga", ExportCategory.IMAGE_2D, false, false, false, false, false, false, false, "Targa raster format (encoding engine planned)."),

        // 3D
        ExportFormatSpec("glb", "GLB", "glb", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "Binary glTF 2.0 scene with PBR materials and animations (3D exporter planned)."),
        ExportFormatSpec("gltf", "GLTF", "gltf", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "JSON glTF 2.0 scene with PBR materials and animations (3D exporter planned)."),
        ExportFormatSpec("obj", "OBJ", "obj", ExportCategory.MODEL_3D, true, true, false, false, false, true, false, "Geometry-focused format; does NOT preserve rigging, animation, cameras, or lights (exporter planned)."),
        ExportFormatSpec("fbx", "FBX", "fbx", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "Full interchange format for meshes, rigs, and animation (exporter planned)."),
        ExportFormatSpec("stl", "STL", "stl", ExportCategory.MODEL_3D, false, false, false, false, false, true, false, "3D-print-oriented triangle mesh; drops materials, textures, color, and animation (exporter planned)."),
        ExportFormatSpec("ply", "PLY", "ply", ExportCategory.MODEL_3D, false, false, false, false, false, true, false, "Polygon/point mesh format without rigging or animation (exporter planned)."),
        ExportFormatSpec("usd", "USD", "usd", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "Universal Scene Description interchange (exporter planned)."),
        ExportFormatSpec("usdz", "USDZ", "usdz", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "Packaged USD archive for AR/mobile preview (exporter planned)."),
        ExportFormatSpec("3mf", "3MF", "3mf", ExportCategory.MODEL_3D, false, true, false, false, false, true, false, "3D-print-oriented manufacturing format with basic color/unit metadata; no animation/rigging (exporter planned)."),
        ExportFormatSpec("dae", "DAE (Collada)", "dae", ExportCategory.MODEL_3D, true, true, true, true, true, true, false, "XML 3D interchange format (exporter planned)."),
        ExportFormatSpec("abc", "ABC / Alembic", "abc", ExportCategory.MODEL_3D, false, false, false, true, true, true, false, "Baked geometry/point-cache interchange without rigging skeletons (exporter planned)."),
        ExportFormatSpec("blend", "BLEND (Compatibility-dependent)", "blend", ExportCategory.MODEL_3D, true, true, true, true, true, false, false, "Compatibility-dependent native scene format; planned."),

        // Animation / Motion
        ExportFormatSpec("fbx_anim", "FBX Animation", "fbx", ExportCategory.ANIMATION_MOTION, false, false, true, true, false, true, false, "Keyframed transform/rig motion clip (animation exporter planned)."),
        ExportFormatSpec("gltf_anim", "GLTF Animation", "glb", ExportCategory.ANIMATION_MOTION, false, false, true, true, false, true, false, "glTF motion clip (animation exporter planned)."),
        ExportFormatSpec("bvh", "BVH", "bvh", ExportCategory.ANIMATION_MOTION, false, false, true, true, false, true, false, "Skeleton motion capture hierarchy only; drops meshes and materials (exporter planned)."),
        ExportFormatSpec("alembic_anim", "Alembic Motion", "abc", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, true, false, "Baked vertex/transform motion cache (exporter planned)."),
        ExportFormatSpec("gif_anim", "GIF Loop", "gif", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, false, "2D/viewport frame loop GIF (encoding engine planned)."),
        ExportFormatSpec("mp4", "MP4 Video", "mp4", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, false, "H.264 rendered animation video (video encoder planned)."),
        ExportFormatSpec("img_seq", "Image Sequence (PNG)", "png", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, false, "Per-frame PNG image sequence (batch render engine planned).")
    )

    val supported3DImportExtensions = setOf("obj", "stl", "ply", "glb", "gltf")
    val planned3DImportExtensions = setOf("fbx", "usd", "usdz", "3mf", "dae", "abc", "blend")
    val supported2DImportExtensions = setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
    val planned2DImportExtensions = setOf("svg", "tiff", "tif", "tga", "exr", "psd")
    val plannedAnimImportExtensions = setOf("bvh", "mp4")
    val supportedProjectExtensions = setOf("hstudio", "json")
}
