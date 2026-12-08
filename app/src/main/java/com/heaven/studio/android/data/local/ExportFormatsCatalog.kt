package com.heaven.studio.android.data.local

import com.heaven.studio.android.domain.model.ExportCategory
import com.heaven.studio.android.domain.model.ExportFormatSpec

object ExportFormatsCatalog {
    val allFormats: List<ExportFormatSpec> = listOf(
        // Project
        ExportFormatSpec(
            id = "hstudio",
            label = "HEAVEN STUDIO Project (.hstudio)",
            extension = "hstudio",
            category = ExportCategory.NATIVE_PROJECT,
            supportsTextures = true,
            supportsMaterials = true,
            supportsRigging = true,
            supportsAnimation = true,
            supportsCamerasAndLights = true,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Native offline JSON project archive preserving all 2D layers, 3D meshes, UVs, modifiers, materials, and keyframes."
        ),
        ExportFormatSpec(
            id = "json",
            label = "JSON Project Data (.json)",
            extension = "json",
            category = ExportCategory.NATIVE_PROJECT,
            supportsTextures = false,
            supportsMaterials = true,
            supportsRigging = true,
            supportsAnimation = true,
            supportsCamerasAndLights = true,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Standard UTF-8 JSON export of the full HEAVEN STUDIO project schema."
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
            compatibilityNote = "Lossless 2D RGBA raster image with alpha transparency support."
        ),
        ExportFormatSpec(
            id = "jpg",
            label = "JPG / JPEG",
            extension = "jpg",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Compressed RGB image without alpha channel; respects compression quality slider."
        ),
        ExportFormatSpec(
            id = "webp",
            label = "WebP",
            extension = "webp",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Compressed RGBA WebP raster image preserving transparency."
        ),
        ExportFormatSpec(
            id = "svg",
            label = "SVG (Vector)",
            extension = "svg",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Exports editable vector shapes, paths, strokes, and text layers into scalable SVG groups."
        ),
        ExportFormatSpec(
            id = "gif",
            label = "GIF",
            extension = "gif",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = true,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "256-color GIF89a image (supports multi-frame export when Active Frame Only is off)."
        ),
        ExportFormatSpec(
            id = "bmp",
            label = "BMP",
            extension = "bmp",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Uncompressed 32-bit BGRA Windows bitmap preserving alpha channel."
        ),
        ExportFormatSpec(
            id = "tiff",
            label = "TIFF",
            extension = "tiff",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Uncompressed RGBA TIFF raster image with DPI resolution tags."
        ),
        ExportFormatSpec(
            id = "psd",
            label = "PSD (Layered Photoshop)",
            extension = "psd",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Exports 8-bit RGB/RGBA PSD with individual studio layers, names, opacity, and visibility flags."
        ),
        ExportFormatSpec(
            id = "ico",
            label = "ICO (Windows Icon)",
            extension = "ico",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "PNG-encoded Windows .ico icon container (auto-fitted up to 256×256 px)."
        ),
        ExportFormatSpec(
            id = "exr",
            label = "EXR (OpenEXR)",
            extension = "exr",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "OpenEXR 2.0 RGBA HALF-float linear scanline image."
        ),
        ExportFormatSpec(
            id = "hdr",
            label = "HDR (Radiance RGBE)",
            extension = "hdr",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = true,
            compatibilityNote = "Radiance RGBE high-dynamic-range floating-point raster."
        ),
        ExportFormatSpec(
            id = "tga",
            label = "TGA",
            extension = "tga",
            category = ExportCategory.IMAGE_2D,
            supportsTextures = false,
            supportsMaterials = false,
            supportsRigging = false,
            supportsAnimation = false,
            supportsCamerasAndLights = false,
            supportsAxisScale = false,
            isImplementedNow = false,
            compatibilityNote = "Targa raster format (encoding engine planned; use PNG, BMP, or TIFF now)."
        ),

        // 3D
        ExportFormatSpec("glb", "GLB (Binary glTF 2.0)", "glb", ExportCategory.MODEL_3D, true, true, true, true, false, true, true, "Binary glTF 2.0 scene with meshes, UVs, PBR materials, textures, hierarchy, and animations."),
        ExportFormatSpec("gltf", "GLTF (glTF 2.0 + Bundle)", "gltf", ExportCategory.MODEL_3D, true, true, true, true, false, true, true, "JSON glTF 2.0 scene (packages .bin and textures automatically in a ZIP bundle if companion files are needed)."),
        ExportFormatSpec("vrm", "VRM (Humanoid glTF)", "vrm", ExportCategory.MODEL_3D, true, true, true, true, false, true, true, "VRM 0.x/1.0 glTF container with meshes, UVs, PBR materials, and VRM metadata."),
        ExportFormatSpec("fbx", "FBX (ASCII 7.4)", "fbx", ExportCategory.MODEL_3D, true, true, false, true, false, true, true, "Autodesk ASCII 7.4 FBX scene with geometry, normals, UVs, materials, hierarchy, and keyframe animations."),
        ExportFormatSpec("obj", "OBJ (Wavefront + MTL)", "obj", ExportCategory.MODEL_3D, true, true, false, false, false, true, true, "Wavefront OBJ geometry with UVs and paired .mtl materials (packages ZIP bundle when materials/textures are included)."),
        ExportFormatSpec("stl", "STL (Binary / ASCII)", "stl", ExportCategory.MODEL_3D, false, false, false, false, false, true, true, "3D-print-oriented triangle mesh; toggle Binary/ASCII variant below (format drops materials/UVs)."),
        ExportFormatSpec("ply", "PLY (Polygon File)", "ply", ExportCategory.MODEL_3D, false, false, false, false, false, true, true, "Polygon mesh with vertex normals, UVs, and vertex colors (Binary LE or ASCII)."),
        ExportFormatSpec("dae", "DAE (Collada 1.4)", "dae", ExportCategory.MODEL_3D, true, true, false, true, false, true, true, "Collada XML scene preserving geometry, UVs, materials, and node hierarchy."),
        ExportFormatSpec("3ds", "3DS (3D Studio)", "3ds", ExportCategory.MODEL_3D, false, true, false, false, false, true, true, "Legacy 3DS binary chunks with meshes, UVs, and material diffuse colors."),
        ExportFormatSpec("usda", "USDA (ASCII USD)", "usda", ExportCategory.MODEL_3D, true, true, false, true, false, true, true, "Human-readable USD ASCII scene with Mesh prims, Xform hierarchy, UVs, and PreviewSurface materials."),
        ExportFormatSpec("usdz", "USDZ (AR USD Archive)", "usdz", ExportCategory.MODEL_3D, true, true, false, true, false, true, true, "64-byte aligned uncompressed USDZ archive bundling root.usda and textures."),
        ExportFormatSpec("3mf", "3MF (Manufacturing)", "3mf", ExportCategory.MODEL_3D, false, true, false, false, false, true, true, "OPC ZIP 3MF manufacturing package with 3D/3dmodel.model mesh and base material colors."),
        ExportFormatSpec("amf", "AMF (Additive Mfg)", "amf", ExportCategory.MODEL_3D, false, true, false, false, false, true, true, "Additive Manufacturing XML mesh with vertex colors and material definitions."),
        ExportFormatSpec("x3d", "X3D (Extensible 3D)", "x3d", ExportCategory.MODEL_3D, false, true, false, false, false, true, true, "X3D XML scene with IndexedFaceSet geometry, normals, UVs, and Material nodes."),
        ExportFormatSpec("usd", "USD (ASCII Stage)", "usd", ExportCategory.MODEL_3D, true, true, false, true, false, true, true, "Exports ASCII USD stage (use USDZ for packaged AR assets; binary PXR-USDC write is not emitted)."),
        ExportFormatSpec("abc", "ABC / Alembic", "abc", ExportCategory.MODEL_3D, false, false, false, true, true, true, false, "Alembic Ogawa/HDF5 cache export is not implemented yet."),
        ExportFormatSpec("blend", "BLEND (Blender Native)", "blend", ExportCategory.MODEL_3D, true, true, true, true, true, false, false, "BLEND is import/inspect-only; export GLB, FBX, or OBJ to open directly in Blender."),

        // Animation / Motion
        ExportFormatSpec("fbx_anim", "FBX Scene + Animation", "fbx", ExportCategory.ANIMATION_MOTION, false, true, false, true, false, true, true, "ASCII 7.4 FBX scene containing meshes and keyframed transform animation curves."),
        ExportFormatSpec("gltf_anim", "GLB Scene + Animation", "glb", ExportCategory.ANIMATION_MOTION, true, true, true, true, false, true, true, "Binary glTF 2.0 containing scene hierarchy and keyframe animation tracks."),
        ExportFormatSpec("gif_anim", "Animated GIF Loop", "gif", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, true, "Exports all 2D timeline frames into a looping GIF89a animation with per-frame durations."),
        ExportFormatSpec("img_seq", "Image Sequence (PNG ZIP)", "zip", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, true, "Exports every 2D animation frame as numbered PNGs inside a ZIP package."),
        ExportFormatSpec("bvh", "BVH (Motion Capture)", "bvh", ExportCategory.ANIMATION_MOTION, false, false, true, true, false, true, true, "Biovision Hierarchy (.bvh) skeleton hierarchy and motion curve export."),
        ExportFormatSpec("alembic_anim", "Alembic Motion", "abc", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, true, false, "Baked vertex/transform motion cache export is planned."),
        ExportFormatSpec("mp4", "MP4 Video", "mp4", ExportCategory.ANIMATION_MOTION, false, false, false, true, false, false, false, "H.264 video encoding is planned for a future phase (import inspection is supported now).")
    )

    val supported3DImportExtensions = setOf(
        "glb", "gltf", "fbx", "obj", "stl", "ply", "dae", "3ds",
        "usd", "usda", "usdz", "vrm", "bvh", "3mf", "amf", "x3d"
    )
    val partial3DImportExtensions = setOf("usdc", "step", "stp", "iges", "igs", "blend")
    val planned3DImportExtensions = setOf("abc")
    val supported2DImportExtensions = setOf(
        "png", "jpg", "jpeg", "webp", "bmp", "dib", "tiff", "tif",
        "gif", "svg", "ico", "exr", "hdr", "psd"
    )
    val partial2DImportExtensions = setOf("ai")
    val planned2DImportExtensions = setOf("tga")
    val supportedMediaExtensions = setOf("mp4", "m4v", "webm", "wav", "mp3", "ogg", "oga")
    val supportedDataAndArchiveExtensions = setOf("json", "xml", "txt", "md", "csv", "zip")
    val plannedAnimImportExtensions = emptySet<String>()
    val supportedProjectExtensions = setOf("hstudio", "json")
}
