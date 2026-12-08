# HEAVEN STUDIO — Master Technical Audit & Feature Status Documentation

**Package:** `com.heaven.studio.android`  
**Audit Basis:** Direct inspection of the complete Kotlin (126 main source files, 74,542 lines), C++/CMake NDK (`app/src/main/cpp`, 11 files, 3,264 lines), and test (20 test files, 6,157 lines) codebase, plus executed Gradle unit/Robolectric tests (**117/117 passing**) and full APK/NDK compilation (`compile_applet`).

> **Verification Honesty Notice:** Every classification below is grounded strictly in inspected implementation code and executed CPU/Robolectric tests. Because this environment is a headless Linux container without an attached GPU emulator or `adb`, the **C++ OpenGL ES 3.0 GPU rendering pipeline** (`libheaven_renderer.so`) is verified through NDK CMake compilation and JNI binding inspection, while pixel-accurate GPU output on physical device shaders remains unexecuted visually.

---

## Status Classification Key

| Status | Meaning |
| :--- | :--- |
| **FULLY FUNCTIONAL** | Real end-to-end logic implemented, wired into UI/ViewModels, and verified by tests/inspection. |
| **PARTIALLY FUNCTIONAL** | Core logic exists, but specific formats, sub-features, parity channels, or UI controls have verified gaps. |
| **NON-FUNCTIONAL / BROKEN** | Exists in code/UI but fails, aborts, or produces wrong results at runtime. |
| **UI ONLY / PLACEHOLDER** | Exposed in UI or catalog without backing engine execution. |
| **NOT IMPLEMENTED** | Planned or referenced in catalogs/specs only; no parser/writer/engine exists. |
| **BLOCKED** | Implemented or compiled, but cannot be runtime-executed due to environment constraints (e.g., live device GPU/GLES surface). |

---

## 1. Executive Summary

HEAVEN STUDIO is an ambitious offline-first mobile landscape 2D & 3D creative suite built with **Jetpack Compose**, **Room**, **DataStore**, **Pure-Kotlin 3D Geometry/Rigging/UV/PBR/Animation Engines**, and a **Native C++ OpenGL ES 3.0 Renderer**.

Across the 6 core 3D production phases:
- **Phase 1 (Universal Import/Export Engine):** Strong **GLB / glTF 2.0 / VRM / OBJ / STL / PLY / BVH / .HSTUDIO / 2D Raster (PNG/JPG/BMP/WEBP/TIFF/GIF/EXR/HDR/ICO)** pipelines with cancellation, progress reporting, ZIP bundling, and UV/rig/morph compatibility reports. **COLLADA (`.dae`), FBX (`.fbx`), 3DS (`.3ds`), USDA/USDZ, 3MF, AMF, and X3D** have real geometry parsers/exporters but contain **verified feature omissions** (notably missing materials/textures or animations on export) compared to claims in `ExportFormatsCatalog`. **CAD (`STEP`/`IGES`), `.blend`, `.usdc`, `.abc`, `.tga`, and `.mp4` video export** are inspect-only, stubbed, or unimplemented.
- **Phase 2 (3D Modeling & Mesh Editing):** Highly complete pure-Kotlin half-edge/polygon `EditableMesh` modeling suite supporting primitives, extrude, inset, bevel, loop cut, knife, bridge, Catmull-Clark subdivision (with edge crease remapping **repaired** in this audit), booleans, 8 non-destructive modifiers, 19 sculpt brushes + Dyntopo + voxel remesh, quadrangulation/decimation, splines, and full undo/redo.
- **Phase 3 (Skeleton & Rigging):** **All 4 core workflows** (*Auto+Auto, Auto+Manual, Manual+Auto, Manual+Manual*) are fully functional, alongside 6 skeleton profiles, manual bone editing, 9 constraint types, analytic 2-bone IK + FABRIK N-bone IK + pole targets, LBS + Dual-Quaternion + Rigid skinning, 3D weight brush painting, heatmap visualization, and automated rig validation/auto-fix.
- **Phase 4 (UV Mapping & Unwrapping):** Genuine algorithmic implementations of **Smart UV Project**, **LSCM (PCG solver)**, **Angle-Based Flattening (ABF)**, **Conformal Harmonic Mapping**, 6 projection modes, seam cutting/pinning, 2D UV canvas transform editing, **MaxRects + multi-tile UDIM packing**, texel density equalization, checkerboard/stretch diagnostics, and multi-UV persistence across glTF/GLB/OBJ/FBX/DAE/USD.
- **Phase 5 (Materials & Texturing):** Full Metallic-Roughness & Specular-Glossiness workflows, 22 presets, 25-node Shader DAG evaluator & texture compiler, 12 tileable procedural generators + Sobel normal baking, 13-tool 3D/2D brush painting with undo tile patches, 8-channel raycast texture baking + cage normal baking + border dilation + ORM packing. Texture wrap & filter modes were **repaired** in this audit to flow into native GLES uploads; note that OpenGL shader sampling supports 7 texture channels (no vertex displacement from Height/Displacement maps).
- **Phase 6 (Professional 3D Animation):** Dope sheet, Graph Editor (Stepped/Linear/Ease/Bezier handles + Cyclic/Ping-Pong extrapolation + SLERP/Euler unwrap), multi-layer override/additive blending with bone masks, Pose Library + mirror, Blendshape/Morph targets + Facial capability gate + offline WAV/MP3/OGG lip-sync viseme engine, Mechanical vehicle drivers, Animation State Machine crossfading, BVH mocap retargeting, root motion, foot-contact stabilization, and curve/driver/IK baking (with **`IK_TO_FK` matrix extraction repaired** in this audit).

---

## 2. Application Architecture & Codebase Inventory

| Layer | Location | Scope |
| :--- | :--- | :--- |
| **Application & Entry** | `MainActivity.kt`, `HeavenStudioApp.kt` | Single-activity Edge-to-Edge Compose UI (`AppScreen`: Home, Create, Workspace, Settings), `AppViewModel`. |
| **Domain Models** | `domain/model/*` (9 files) | `ProjectModels`, `Workspace2DModels`, `Workspace3DModels`, `RiggingModels`, `UvModels`, `MaterialAndTextureModels`, `AnimationModels`, `AiCreateModels`, `SettingsModels`. |
| **Data & Persistence** | `data/local/*` (10 files) | Room DB (`HeavenStudioDatabase`, `ProjectDao`, `ProjectEntity`), `ProjectRepository`, `ProjectJsonCodec`, `AnimationJsonCodec`, DataStore `SettingsRepository`, `AndroidIoBridge`, `ExportFormatsCatalog`, `FileImportEngine`. |
| **Universal I/O Codecs** | `io/*` (20+ files) | `UniversalFileEngine`, `FileDetectionEngine`, `FileValidationEngine`, `ImportExportJobManager`, `codecs3d/*`, `codecs2d/*`, `codecsmedia/*`, `codecsdata/*`. |
| **Phase 2–6 3D Engines** | `engine3d/*` (35 files) | Core `EditableMesh`/`Math3D`/modeling/sculpt/booleans/retopo/splines/large-world + subpackages `rigging/`, `uv/`, `materials/`, `textures/`, `animation/`, plus `OfflineReconstructionEngine`. |
| **Native C++ Renderer** | `app/src/main/cpp/*` (11 files) | OpenGL ES 3.0 PBR renderer (`studio_renderer.cpp`), `gl_context.cpp`, `shader_program.cpp`, `mesh_gpu_cache.cpp`, `native_bridge.cpp`. |
| **ViewModels & Controllers** | `ui/viewmodel/*` (9 files) | `AppViewModel`, `WorkspaceViewModel`, `WorkspaceViewModelAnimationExt`, + 6 phase/domain controllers. |
| **UI Screens & Panels** | `ui/screens/*`, `ui/components/*` (23 files) | Landscape studio shell, dual side-panels, bottom dock, Shader Node Editor, 2D canvas, Universal Import/Export dialogs. |
| **Diagnostics** | `diagnostics/PerformanceDiagnostics.kt` | Startup, 3D first-frame latency, and memory/perf counters. |

---

## 3. Navigation, Screens, Dialogs & UI Map

| Screen / Component | File(s) | Status | Notes |
| :--- | :--- | :--- | :--- |
| **App Navigation** | `HeavenStudioApp.kt` | **FULLY FUNCTIONAL** | Sealed screen routing between Home, Create Project, Workspace (2D or 3D), and Settings; preserves state across orientation/screen changes. |
| **Home Screen & Project Browser** | `HomeScreen.kt` | **FULLY FUNCTIONAL** | Grid/list toggle, filter chips, sort, multi-select archive/delete/duplicate, search + recent search history, crash-recovery dialog, import button. |
| **Create Project Screen** | `CreateProjectScreen.kt`, `ProjectCreationPipeline.kt` | **FULLY FUNCTIONAL** | 2D (Drawing/Animation) & 3D (Scene/Modeling/Animation) templates, presets, units, canvas sizes, instant starter templates. |
| **Workspace Shell & Global Search** | `WorkspaceShell.kt` | **FULLY FUNCTIONAL** | Top toolbar (undo/redo, save, export, 6 modes in 3D, search command palette, snap/pivot/symmetry), left & right collapsible panels, bottom toolstrip/timeline. |
| **3D Left Panels (11 Pages)** | `Workspace3DPanels.kt`, `Phase2`, `Phase3`, `Phase4Uv`, `Phase5Material`, `Phase5TexturePaint` | **FULLY FUNCTIONAL** | Outliner, Primitives, Mesh Edit, Sculpt, Rigging (Auto/Manual/Weights/Validate), UV Tools, UV Packing, Material Studio (fixed source selector), Texture Paint, Bake, Retopo. |
| **3D Right Panels (9 Pages)** | `Workspace3DPanels.kt`, `Phase5RightMaterial`, `Phase6AnimationPanels`, `Phase6SpecialPanels` | **FULLY FUNCTIONAL** | Transform, Object/Mesh Data, Modifier Stack, Rig/Bone Constraints, UV Properties, Display/Environment, PBR Material Inspector, Texture Painting Layers, Animation/Retarget/Facial/Drivers/StateMachine (enhanced with Foot Lock steppers & `+ Trigger`/`+ Transition`). |
| **Shader Node Editor Overlay** | `Workspace3DPhase5NodeEditorScreen.kt` | **FULLY FUNCTIONAL** | Pan/zoom DAG canvas, 25 addable nodes, socket wiring with cycle detection, grouping, duplication, live sphere preview, compile to textures. |
| **Bottom Animation Dock** | `Workspace3DPhase6AnimationDock.kt` | **FULLY FUNCTIONAL** | Play/pause/scrub, FPS/range, Layer/Clip selector, Dope Sheet & Graph Editor with tangent handles, Bake modal. |
| **AI Create Panel** | `AiCreatePanel.kt`, `OfflineReconstructionEngine.kt` | **FULLY FUNCTIONAL** | Prompt-to-3D & single/multi-photo offline voxel/marching-cubes/parametric reconstruction (100% deterministic local algorithms; no cloud LLM). |
| **Settings Screen** | `SettingsScreen.kt` | **FULLY FUNCTIONAL** | General, Auto-Save, Viewport quality/LOD, Modeling defaults, Export presets, Reset defaults; persisted via DataStore. |
| **Import / Export Dialogs** | `UniversalImportExportDialogs.kt` | **PARTIALLY FUNCTIONAL** | Batch import inspection, missing companion dependency prompts, format picker, live rig/morph/UV export compatibility warnings, ZIP bundling. Note: `ExportFlowUiState` fields `includeRigging` and `axisConversion` live in Settings/VM state rather than individual toggles in the Export dialog. |

---

## 4. Phase 1 — Universal Import / Export Engine

### 4.1 Pipeline Capabilities

| Capability | Status | Details |
| :--- | :--- | :--- |
| **Format Auto-Detection** | **FULLY FUNCTIONAL** | Magic bytes + container inspection + XML/ASCII heuristics + extension fallback (`FileDetectionEngine.kt`). Detects binary vs ASCII FBX/STL/PLY, GLB vs GLTF, VRM extensions, USDZ vs 3MF/ZIP, WAV/MP3/OGG, PSD/EXR/HDR/SVG/GIF/TIFF/WEBP. |
| **Pre-Import Validation & Conflict Handling** | **FULLY FUNCTIONAL** | `FileValidationEngine` checks truncation, missing `.bin`/textures/`mtl`, project ID collisions (`REPLACE`/`DUPLICATE`), and oversized mesh limits. |
| **Batch Import, Progress & Cancellation** | **FULLY FUNCTIONAL** | `ImportExportJobManager` runs coroutine jobs with cancellation tokens, phase progress updates, and multi-outcome queuing. |
| **UI Export Format Routing** | **FULLY FUNCTIONAL** *(Fixed)* | Added missing `"bvh" -> FileFormatId.BVH` mapping in `AppViewModel.resolveExportFormatId` so BVH export from the UI Export Dialog executes instead of silently aborting. |
| **Native `.hstudio` Save & Reload** | **FULLY FUNCTIONAL** | Full scene, `CustomMeshData`, multi-UV sets, armatures, skin weights, PBR materials, layer textures, shader graphs, morph targets, animation clips, layers, drivers, state machine persisted via `ProjectJsonCodec` + Room `ProjectDao`. |

### 4.2 Complete Format-by-Format Audit Matrix

| Format | Import (Read) | Export (Write) | Geometry / Hierarchy | Materials & Textures | UVs | Skeleton / Skinning | Animation / Morphs | Audit Verdict & Catalog Discrepancy Note |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`.hstudio` / `.json`** | Full | Full | Exact | Exact | Exact | Exact | Exact | **FULLY FUNCTIONAL** |
| **GLB / glTF 2.0 / VRM** | Full | Full | Multi-mesh + Node hierarchy + TRS | PBR MR + PNG textures + KHR/VRM props | Up to 4 UV channels (`UVImportExportAdapter`) | Skins, joint indices & weights | Keyframes, cubic spline/step/linear, Morph targets | **FULLY FUNCTIONAL** (Packages companion `.bin`/textures to ZIP when needed). |
| **BVH** | Full | Full | Joint `HIERARCHY` | N/A | N/A | Full skeleton offsets & channels | `MOTION` channels (`Frames`, `Frame Time`) | **FULLY FUNCTIONAL** *(UI export routing fixed in `AppViewModel`)*. |
| **OBJ + MTL** | Full | Full | Polygons, groups, normals | `map_Kd`/`Kd`/`Ns`/`d` (.mtl + ZIP textures) | `vt` multi-UV | None | None | **FULLY FUNCTIONAL** |
| **STL (Bin & ASCII)** | Full | Full | Triangles + normals | N/A | N/A | None | None | **FULLY FUNCTIONAL** |
| **PLY (Bin LE & ASCII)** | Full | Full | Mesh + vertex colors + normals | Vertex colors | `s`, `t` / `u`, `v` | None | None | **FULLY FUNCTIONAL** |
| **FBX (ASCII 7.x / Bin)** | Partial | Partial | **ASCII**: meshes, nodes, LimbNode/Cluster. **Binary**: Vertices/Polys/Normals/UV | **NOT WRITTEN** on export; **NOT PARSED** on import | Yes (`UV` layer) | ASCII import/export of LimbNode + Cluster weights | Export writes `AnimationStack`/`AnimationCurve`; import skips curves | **PARTIALLY FUNCTIONAL** *(Honest gap: `ExportFormatsCatalog` claims `supportsMaterials=true`, `supportsTextures=true`, which are omitted in `Fbx3dsCodec`)*. |
| **DAE (Collada 1.4)** | Partial | Partial | Geometry, `<visual_scene>` nodes | Import reads `<library_materials>`/`<library_images>`; **export omits `<library_materials>`/`<library_effects>`/`<library_images>`** | Yes | Import reads joints + `<skin>` weights | **NOT IMPORTED** & **NOT EXPORTED** (`<library_animations>` omitted) | **PARTIALLY FUNCTIONAL** *(Catalog claims `supportsMaterials`, `supportsTextures`, `supportsAnimation`, but `ColladaX3dAmf3mfCodec.exportDae` outputs geometry/UVs/nodes only)*. |
| **USDA / USD / USDZ** | Partial | Partial | `Mesh` prims, indices, normals | **NOT PARSED** & **NOT WRITTEN** (no `UsdPreviewSurface` or `Xform` transforms) | `primvars:st*` | `Skeleton`/`SkelRoot`/`jointIndices`/`jointWeights` | **NOT PARSED** & **NOT WRITTEN** (`timeSamples` omitted) | **PARTIALLY FUNCTIONAL** *(Catalog claims materials/textures/animation/Xform; actual `UsdAndCadInspector` handles Mesh + UVs + SkelRoot/Skeleton + USDZ 64-byte ZIP packaging)*. |
| **3DS** | Partial | Partial | Tri-meshes + normals | Import reads `0xAFFF` diffuse colors; **export drops material chunks** | Yes | None | None | **PARTIALLY FUNCTIONAL** |
| **3MF / AMF / X3D** | Full (Static) | Full (Static) | Static mesh + vertex/base colors | Base/color groups | X3D UVs | None | None | **PARTIALLY FUNCTIONAL** (Static manufacturing/interchange meshes work cleanly; no rigging/anim). |
| **PNG / JPG / WEBP / BMP / TIFF / ICO** | Full | Full | 2D Raster / Texture | RGBA | N/A | N/A | Multi-page ICO/TIFF inspect | **FULLY FUNCTIONAL** |
| **GIF** | Full | Full | Multi-frame 2D raster | RGBA | N/A | N/A | Animated GIF89a frames | **FULLY FUNCTIONAL** |
| **EXR / HDR / PSD** | Full | Full | Uncompressed EXR scanline half-float, Radiance RGBE HDR, PSD RGB layer | Flattened RGBA | N/A | N/A | N/A | **FULLY FUNCTIONAL** (`RasterHdrPsdCodec`). |
| **SVG** | Full | Full | Vector paths/shapes -> 2D Project & SVG export | Fill/stroke colors | N/A | N/A | N/A | **FULLY FUNCTIONAL** |
| **Image Seq (PNG ZIP)** | N/A | Full | Numbered PNGs per timeline frame | RGBA | N/A | N/A | Frame timeline | **FULLY FUNCTIONAL** |
| **BLEND / USDC / STEP / IGES / AI** | Partial (Inspect) | No | Metadata / header / proxy summary only | Summary | No | Summary (`BLEND`) | No | **PARTIALLY FUNCTIONAL** (No full DNA/NURBS evaluator; safely warns user). |
| **WAV / MP3 / OGG / MP4 (Import)** | Partial | No | Audio duration / PCM WAV envelope extraction | N/A | N/A | N/A | Used for Lip-Sync track import | **PARTIALLY FUNCTIONAL** (`MediaAndDataCodecs` extracts exact PCM WAV samples; MP3/OGG frame headers/duration). |
| **ABC (Alembic) / TGA / MP4 Export** | No | No | None | None | None | None | None | **NOT IMPLEMENTED** (`isImplementedNow = false` in catalog). |

---

## 5. Phase 2 — 3D Modeling & Mesh Editing Engine

| Feature Area | Implementation Files | Status | Audited Behavior & Verification |
| :--- | :--- | :--- | :--- |
| **Primitives (11 Types)** | `PrimitiveMeshGenerator.kt` | **FULLY FUNCTIONAL** | Cube, UV Sphere, Icosphere, Quad Sphere, Plane, Circle, Cylinder, Cone, Torus, Capsule, Empty + caching & LOD segment scaling. |
| **EditableMesh Representation** | `EditableMesh.kt` | **FULLY FUNCTIONAL** | Polygon n-gon + quad + tri representation, fan/ear-clipping triangulation, flat UVs, vertex colors, sculpt masks, vertex creases, edge creases. |
| **Component Selection** | `MeshSelectionEngine.kt` | **FULLY FUNCTIONAL** | Vertex/Edge/Face picking via raycast, edge loops, edge rings, linked island selection, grow/shrink, invert, select by trait/non-manifold. |
| **Modeling Operations** | `MeshEditingEngine.kt` | **FULLY FUNCTIONAL** | Extrude faces/edges, Inset faces, Bridge edge loops, Spin/Screw, Knife cut, Loop cut, Poke/Triangulate/Quadify faces, Merge vertices (Center/First/Last/Collapse), Dissolve, Rip/Separate by selection/loose parts, Join objects, Proportional editing falloff. |
| **Bevel Edges** | `MeshEditingEngine.kt` (`bevelEdges`) | **PARTIALLY FUNCTIONAL** | Functional topological chamfering verified on multi-segment calls (`Phase2GeometryAndTopologyTest`); `segments > 1` applies iterative chamfer steps rather than arc-profile interpolation across rounded bevel profiles. |
| **Catmull-Clark Subdivision** | `MeshEditingEngine.kt` (`subdivideCatmullClark`) | **FULLY FUNCTIONAL** *(Repaired)* | Boundary-aware Catmull-Clark with vertex & edge crease sharpness decay. **Fixed in this audit:** resolved vertex-index collision where edge points `< cur.vertices.size` were falsely remapped during crease transfer. |
| **Normals & Topology Cleanup** | `MeshTopologyEngine.kt` | **FULLY FUNCTIONAL** | Recompute normals, flip normals, recalculate outside/inside, weld by distance, delete loose geometry, fill holes, mirror/symmetrize across X/Y/Z, mesh integrity diagnostics. |
| **Boolean Operations** | `BooleanEngine.kt` | **FULLY FUNCTIONAL** | Constructive solid BSP/plane-split Union, Difference, Intersection between meshes with face winding repair & clean normals. |
| **Non-Destructive Modifiers (8)** | `ModifierEngine.kt` | **FULLY FUNCTIONAL** | Subdivision, Mirror (with bisect/clipping), Solidify, Bevel, Array (linear/count offset), Displace, Smooth, Decimate; live viewport evaluation + Apply-to-Mesh. |
| **Sculpting Engine (19 Brushes)** | `SculptEngine.kt` | **FULLY FUNCTIONAL** | Draw, Draw Sharp, Clay, Clay Strips, Clay Thumb, Inflate, Deflate, Grab, Move, Smooth, Flatten, Scrape, Pinch, Crease, Blob, Snake Hook, Mask, Paint Mask, Elastic Deform + Symmetry X/Y/Z + Dyntopo adaptive triangle subdivision/collapse + Voxel Remesh (`voxelRemesh` SDF grid + surface extraction). |
| **Retopology & Decimation** | `RetopologyEngine.kt` | **FULLY FUNCTIONAL** | Edge-collapse QEM decimation, triangle-to-quad pairing, planar/curvature-preserving simplify. |
| **Curve & Spline Modeling** | `CurveSplineEngine.kt` | **FULLY FUNCTIONAL** | Bezier, NURBS, Path curves, spline subdivision, bevel-radius/extrusion tube mesh conversion, curve-to-mesh. |
| **Procedural & Domain Generators** | `ProceduralGeometryEngine.kt`, `DomainAssetGenerators.kt` | **FULLY FUNCTIONAL** | Parametric Gear, Pipe, Stairs, Arch, Fence, Tree/Foliage, Stylized Building, Human Character, Vehicle generators. |
| **Undo / Redo** | `WorkspaceViewModel.kt`, `Workspace3DPhase2Controller.kt` | **FULLY FUNCTIONAL** | Snapshot command history with continuous-gesture batching (`finishInteractiveEdit3D`) across transforms, sculpting, modeling, rigging, UVs, materials, and animation. |

---

## 6. Phase 3 — Skeleton Generation, Bone Creation & Rigging

### 6.1 Required Four Skeleton/Rigging Matrix Combinations

| Workflow | Entry Points / Engines | Status | Verified Result |
| :--- | :--- | :--- | :--- |
| **1. Automatic Skeleton + Automatic Rigging** | `SkeletonGenerationEngine.generateAutomaticSkeleton` -> `SkinningAndWeightEngine.bindAutomatic` | **FULLY FUNCTIONAL** | Analyzes mesh bounding landmarks & symmetry, generates profile skeleton, computes heat/geodesic capsule distance weights, smooths, limits to 4 influences, normalizes, and deforms mesh live. |
| **2. Automatic Skeleton + Manual Rigging** | `SkeletonGenerationEngine.generateAutomaticSkeleton` -> `SkinningAndWeightEngine.bindManualEmpty` -> `paintBrushStroke` + `normalizeAllWeights` | **FULLY FUNCTIONAL** | Generates armature automatically while binding an empty `RigWorkflowMode.MANUAL` group table so the user paints/assigns exact per-bone weights manually. |
| **3. Manual Skeleton + Automatic Rigging** | `ManualSkeletonEditor` (`addBone`, `extrudeBoneChain`, `subdivideBone`, etc.) -> `SkinningAndWeightEngine.bindAutomatic` | **FULLY FUNCTIONAL** | Author custom arbitrary skeletons by hand, then automatically compute smooth normalized bone weights onto target mesh vertices. |
| **4. Manual Skeleton + Manual Rigging** | `ManualSkeletonEditor` -> `SkinningAndWeightEngine.bindManualEmpty` -> `paintBrushStroke` / manual vertex assignment | **FULLY FUNCTIONAL** | Full custom bone hierarchy + full manual vertex weight authoring + real LBS/DQS vertex deformation verified end-to-end. |

### 6.2 Detailed Phase 3 Subsystems

| Feature | Implementation | Status | Details |
| :--- | :--- | :--- | :--- |
| **Skeleton Mesh Analysis & Symmetry** | `SkeletonAnalysisEngine.kt` | **FULLY FUNCTIONAL** | PCA orientation, X-symmetry scoring, torso/limb/head/wing/wheel/axle landmark inference. |
| **6 Auto Skeleton Profiles** | `SkeletonGenerationEngine.kt` | **FULLY FUNCTIONAL** | Human, Humanoid, Stylized, Quadruped, Creature (wings/tail), Mechanical + optional Facial, Finger/Thumb (5 digits × 3 phalanges), Twist bones, and IK/Pole controls. |
| **Manual Bone Authoring** | `ManualSkeletonEditor.kt`, `Workspace3DPhase3Panels.kt` | **FULLY FUNCTIONAL** | Add, Extrude chain, Subdivide, Reparent, Connect/Disconnect, Align, Mirror edit across X, Duplicate branch, Delete, Bone Collections & Lock/Deform toggles. |
| **Forward & Inverse Kinematics** | `BoneHierarchySolver.kt` | **FULLY FUNCTIONAL** | Rest/pose matrices, Euler rotation limits, Analytic 2-bone IK + Pole Target plane alignment, FABRIK N-bone solver, IK/FK blend, and **post-IK descendant propagation** (fingers/feet/twist follow solved IK forearm/shin cleanly). |
| **9 Bone Constraint Types** | `BoneHierarchySolver.kt` | **FULLY FUNCTIONAL** | `IK`, `POLE_TARGET`, `COPY_LOCATION`, `COPY_ROTATION`, `COPY_TRANSFORM`, `AIM` / Look-At, `LIMIT_LOCATION`, `LIMIT_ROTATION`, `PARENT` (child-of). |
| **Skinning & Deformation** | `SkinningAndWeightEngine.kt`, `DeformationEngine.kt`, `RigRenderPoseRegistry.kt` | **FULLY FUNCTIONAL** | Linear Blend Skinning (LBS), Dual-Quaternion Skinning (DQS volume-preserving), Rigid Bone Attachment, multi-object hierarchy parented transforms, live `RigRenderPoseRegistry` GPU/viewport sync. |
| **Weight Painting & Batch Tools** | `SkinningAndWeightEngine.kt`, `WeightVisualizationEngine` | **FULLY FUNCTIONAL** | Add, Subtract, Replace, Smooth, Gradient brushes (with Mirror X & vertex group locking), Normalize All, Clean below threshold, Limit max influences, Mirror L↔R, Per-bone & coverage diagnostic heatmaps. |
| **Rig Validation & Auto-Fix** | `RigValidationEngine.kt` | **FULLY FUNCTIONAL** | Detects hierarchy cycles, zero-length bones, missing parents, broken IK targets, unnormalized weights, unweighted vertices; one-click auto-fix actions. |

---

## 7. Phase 4 — UV Mapping & Unwrapping Engine

| Feature Area | Implementation | Status | Details |
| :--- | :--- | :--- | :--- |
| **Multi-UV Channels & Lightmap UV2** | `UVMappingEngine.kt` | **FULLY FUNCTIONAL** | Multiple named UV channels (`MATERIAL`, `LIGHTMAP`, `ATLAS`, `DECAL`), active map switch, copy/delete, automated non-overlapping UV2 generation. |
| **Seam Management** | `SeamManagementSystem.kt` | **FULLY FUNCTIONAL** | Mark/clear seams from edge selection, auto-seams by dihedral angle threshold, island-boundary seams, clear all seams. |
| **Automatic Unwrap Solvers** | `AutomaticUVUnwrapper.kt` | **FULLY FUNCTIONAL** | **Smart UV Project** (chart clustering + stretch split + relaxation), **LSCM** (Levy Cauchy-Riemann normal equations solved with PCG honoring pinned UVs), **Angle-Based Flattening (ABF)**, and **Conformal Harmonic Mapping** (cotangent Laplacian). |
| **Projections (6 Modes)** | `UVProjectionSystem.kt` | **FULLY FUNCTIONAL** | Planar (X/Y/Z), Box/Cubic, Cylindrical, Spherical, Camera-based, Custom direction vector. |
| **UV Island Management & 2D Editing** | `UVIslandManager.kt`, `UVSelectionAndTransform.kt`, `UvEditorCanvas.kt` | **FULLY FUNCTIONAL** | Connected component island detection, island/vertex selection, live 2D canvas overlay, translate/rotate/scale, flip, align, weld stitched UVs, pin/unpin vertices, snap to grid/pixel. |
| **Packing, UDIM & Texel Density** | `UVPackingAndDensity.kt` | **FULLY FUNCTIONAL** | Minimum-area bounding rotation pre-alignment, MaxRects 2D bin packing with binary-search scale optimization, pixel padding, multi-tile UDIM overflow (`1001+`), and texel density averaging/matching (`px/m`). |
| **Distortion & UV Validation** | `UVDistortionAndValidation.kt` | **FULLY FUNCTIONAL** | Checkerboard preview overlay toggle, area & angle distortion metrics, overlapping triangle/island detection, out-of-bounds UVs, unmapped faces check. |
| **UV Serialization & 3D I/O** | `UVImportExportAdapter` via `Universal3DEngine.kt` | **FULLY FUNCTIONAL** | Wired across GLB, GLTF, VRM, OBJ, FBX, DAE, USD/USDA/USDZ, X3D, PLY, 3DS, and `.hstudio` JSON. |

---

## 8. Phase 5 — Materials & Texturing Engine

| Feature Area | Implementation | Status | Details |
| :--- | :--- | :--- | :--- |
| **PBR Material Model & Workflows** | `MaterialPresetsAndWorkflows.kt`, `Workspace3DPhase5RightMaterialPanel.kt` | **FULLY FUNCTIONAL** | Metallic-Roughness & Specular-Glossiness (with mathematical Khronos conversion), IOR, transmission, clearcoat, sheen, emission, alpha cutoff/mask/blend, double-sided, UV transform (offset/scale/rotation/wrap/filter). |
| **22 Built-In Presets + User Library** | `MaterialPresetsAndWorkflows.kt`, `SettingsRepository.kt` | **FULLY FUNCTIONAL** | 22 categorized presets (Metals, Synthetics, Organic, Glass/Liquid, Emissive, Workflows), auto-texture recipe matching, custom user library persisted offline via DataStore. |
| **Multi-Material Face Assignment & Replace** | `Workspace3DPhase5MaterialController.kt`, `Workspace3DPhase5MaterialPanels.kt` | **FULLY FUNCTIONAL** *(Enhanced)* | Per-object + per-face `faceMaterialIndices` assignment; Material Studio now includes source-material selector chips for Replace operations. |
| **Shader Node Graph (25 Node Types)** | `ShaderNodeEngine.kt`, `Workspace3DPhase5NodeEditorScreen.kt` | **FULLY FUNCTIONAL** | DAG editing (cycle check, group, duplicate, auto-layout, search), JSON serialization, live CPU sphere render preview, and **bake-to-PBR-textures compiler**. |
| **Texture Creation & Procedural Library** | `ProceduralTextureGenerator.kt`, `TextureAssetManager` | **FULLY FUNCTIONAL** | Blank canvases, layer stacks/groups/blend modes/masks, 12 tileable procedural patterns (Checker, Bricks, Noise, Perlin FBM, Voronoi, Wood, Marble, Brushed Metal, Fabric, Concrete, Gradient, Edge Wear), Sobel Height-to-Normal conversion, ORM channel packing. |
| **3D Surface & 2D Texture Painting** | `TexturePaintingEngine.kt`, `Workspace3DPhase5TexturePaintPanels.kt` | **FULLY FUNCTIONAL** | All 13 tools (`PAINT_BRUSH`, `ERASER`, `SOFT_BRUSH`, `HARD_BRUSH`, `AIRBRUSH`, `SMUDGE`, `BLUR`, `SHARPEN`, `CLONE_BRUSH`, `FILL_BUCKET`, `GRADIENT_TOOL`, `TEXTURE_STAMP`, `PATTERN_BRUSH`), raycasted barycentric UV hit detection on static & posed rigged meshes, seam bleed, symmetry X/Y/Z, UV island/face masks, tile-based undo patches. |
| **Texture Baking Suite (8 Channels)** | `TextureBakingEngine.kt` | **FULLY FUNCTIONAL** | Base Color, Tangent/Object-space Normal (including high-to-low poly cage raycast), hemisphere raycast Ambient Occlusion, Roughness, Metallic, Emissive, Height, Combined Lit PBR, border dilation padding, and packed ORM output. |
| **Native GLES PBR Texture Channels** | `studio_renderer.cpp`, `NativeViewportHost.kt` | **PARTIALLY FUNCTIONAL** *(Fixed Wrap/Filter)* | Native OpenGL shader supports **7 samplers**: Albedo, Normal, Roughness, Metallic, AO, Emissive, Opacity, and now honors **`TextureWrapMode` & `TextureFilterMode` (`Repeat/Clamp/Mirror`, `Nearest/Linear/Trilinear`)** wired in this audit. **Gap:** `HEIGHT` / `DISPLACEMENT` / `SPECULAR` / `CLEARCOAT` dedicated texture maps are CPU-baked/stored/exported only — `studio_renderer.cpp` does not displace vertices or sample separate Specular/Clearcoat texture units (scalar uniform IOR/clearcoat/sheen/transmission scalars ARE uploaded). |

---

## 9. Phase 6 — Professional 3D Animation Engine

| Feature Area | Implementation | Status | Details |
| :--- | :--- | :--- | :--- |
| **Keyframe Tracks & Timeline** | `AnimationEvaluator.kt`, `Workspace3DPhase6AnimationDock.kt` | **FULLY FUNCTIONAL** | Smart keyframing across Objects, Bones, Cameras, Lights, Materials, and Shape Keys; Dope Sheet shift/scale/duplicate/delete; Timeline markers & Animation Events. |
| **Interpolation, Tangents & Quaternion SLERP** | `InterpolationEngine.kt` | **FULLY FUNCTIONAL** | Stepped, Linear, Ease-In/Out/InOut, Bezier curves with Auto/Aligned/Free/Vector/Broken tangent handles, Constant/Hold/Cyclic/Ping-Pong extrapolation, shortest-path Quaternion SLERP, Euler branch unwrapping. |
| **Animation Layers & Bone Masks** | `AnimationEvaluator.kt`, `PoseAndCharacterEngine.kt` | **FULLY FUNCTIONAL** | Override & Additive layers, layer weights, Solo/Mute, BodyRegion & BoneMask isolation (`UPPER_BODY`, `LOWER_BODY`, `LEFT_ARM`, `RIGHT_ARM`, `HEAD_NECK`, custom bone sets). |
| **Pose Library & Symmetry Mirror** | `PoseAndCharacterEngine.kt`, `Workspace3DPhase6AnimationPanels.kt` | **FULLY FUNCTIONAL** | Capture poses, apply with % blend weight (whole rig or selected bones), delete, mirror Left↔Right bone poses. |
| **Morph Targets / Shape Keys** | `MorphTargetEngine.kt`, `Workspace3DPhase6SpecialPanels.kt` | **FULLY FUNCTIONAL** | Custom & 6-key facial packs, additive displacement applied *before* skeleton skinning, mute toggle, keyframeable weights, full glTF/GLB export & reimport. |
| **Facial Controls & Offline Lip-Sync** | `FacialAndLipSyncEngine.kt`, `Workspace3DPhase6SpecialPanels.kt` | **FULLY FUNCTIONAL** | Strict capability banner (gates presets when mesh lacks shape keys & facial bones), expression presets, offline PCM WAV waveform + MP3/OGG duration extraction, 16-phoneme viseme keyframing & jaw/lip blending. |
| **Mechanical & Vehicle Drivers** | `MechanicalAnimationEngine.kt`, `Workspace3DPhase6SpecialPanels.kt` | **FULLY FUNCTIONAL** | Auto-detect or manually attach Wheel Spin (from circumference & travel/RPM), Steering Pivot (with limits), Rotor Blade, Hinge Door, Piston Stroke, Suspension Bounce. |
| **Animation State Machine** | `AnimationStateMachineEngine.kt`, `Workspace3DPhase6SpecialPanels.kt` | **FULLY FUNCTIONAL** *(Enhanced)* | Float/Bool/Trigger parameters, states, condition-based crossfade transitions + step/live playback evaluation; UI now provides `+ State`, `+ Trigger`, and `+ Transition` authoring. |
| **BVH Mocap, Retargeting, Root Motion & Foot Lock** | `BvhCodec.kt`, `RetargetingEngine.kt`, `PoseAndCharacterEngine.kt` | **FULLY FUNCTIONAL** *(Enhanced)* | Import `.bvh`, auto-map Mixamo/Humanoid/Rigify bone names with hip-height scaling + manual per-bone mapping override UI, Root Motion XZ/Y extraction & stride scaling, Loop seam cleanup, and Foot Contact stabilization (**Start/End frame steppers added to UI in this audit**). |
| **Baking & Curve Cleanup Suite** | `AnimationBakingEngine.kt` | **FULLY FUNCTIONAL** *(Repaired)* | `FLATTEN_LAYERS`, `FK_TO_IK`, `BAKE_MECHANICAL_DRIVERS`, `BAKE_ROOT_MOTION`, `KEYFRAME_REDUCTION` (RDP), `CURVE_SMOOTHING`, `JITTER_REMOVAL`, `EULER_UNWRAP`, plus **`IK_TO_FK` repaired** in this audit to decompose actual solved IK local offset matrices into FK Euler keys (plus location keys when non-zero) and switch `ikFkBlend -> 0`. |

---

## 10. 3D Viewport & Native C++ OpenGL ES 3.0 Renderer

| Component | File(s) | Status | Audited Details |
| :--- | :--- | :--- | :--- |
| **C++ GLES 3.0 Engine (`libheaven_renderer.so`)** | `app/src/main/cpp/*`, `NativeRendererBridge.kt`, `Viewport3DGLView.kt` | **BLOCKED (Compiled, GPU Unexecuted)** | Full C++ PBR fragment/vertex shaders, directional shadow map pass, instanced draw batching (`mesh_gpu_cache.cpp`), procedural grid & axis gizmo, wireframe, vertex point overlay, normal visualizer, weight heatmap coloring, UV checker diagnostic mode, alpha blend/mask transparency sorting, 7-channel texture binding. Compiled cleanly via NDK CMake in `compile_applet`; cannot be visually inspected on an emulator GPU inside this headless container. |
| **Large-World Precision & LOD** | `LargeWorldEngine.kt`, `NativeViewportHost.kt` | **FULLY FUNCTIONAL** | Double-precision (`Vec3d`) floating origin rebasing, frustum culling, distance-based LOD segment scaling, draw-call batching, incremental frame upload queue. |
| **Touch Gestures & Direct Manipulation** | `Workspace3DContent.kt`, `Workspace3DPhase2Controller.kt` | **FULLY FUNCTIONAL** | Orbit/pan/zoom, box/circle/lasso selection, raycast hit-testing, direct sculpt stroke & surface texture paint raycasting, axis-constrained G/R/S gizmo dragging. |

---

## 11. 2D Workspace & Composition Engine

| Feature Area | File(s) | Status | Audited Details |
| :--- | :--- | :--- | :--- |
| **2D Canvas, Layers & Timeline Frames** | `Workspace2DContent.kt`, `Workspace2DModels.kt`, `WorkspaceViewModel.kt` | **FULLY FUNCTIONAL** | Multi-layer compositing, visibility/opacity/lock, multi-frame timeline playback & onion-skinning, vector elements (Rect, Ellipse, Line, Polygon, Star, Text, Path), freehand brush strokes, SVG/PNG import. |
| **Interactive 2D Tools** | `Workspace2DContent.kt` | **PARTIALLY FUNCTIONAL** | Select/Move/Rotate/Scale, Brush, Eraser, Rect/Ellipse/Line/Polygon/Star/Text, Pen/Path work interactively; **Flip/Rotate Canvas** update viewport transform metadata rather than baking element coordinates; **Gradient Fill** applies linear gradient parameters without radial/angle UI controls; **Lasso, Magic Wand, Eyedropper, and Crop** lack full interactive gesture handlers on canvas. |
| **2D Export Renderer Parity** | `AndroidIoBridge.kt` (`renderProjectComposition`) | **PARTIALLY FUNCTIONAL** | Renders background, layers/strokes, Rect, Oval, Line, Text, Path into PNG/JPG/WEBP/BMP/TIFF/GIF/EXR/HDR/PSD; **omits** gradient shader fills, `POLYGON`/`STAR` shapes, layer `blendMode`, and `isClippingMask`. |

---

## 12. Project Persistence, Settings & Search

| System | Files | Status | Details |
| :--- | :--- | :--- | :--- |
| **Room Offline Database** | `HeavenStudioDatabase.kt`, `ProjectDao.kt`, `ProjectRepository.kt` | **FULLY FUNCTIONAL** | Versioned SQLite storage of projects, thumbnails, timestamps, archive/recovery flags, full JSON state payload. |
| **DataStore Preferences** | `SettingsRepository.kt`, `SettingsModels.kt` | **FULLY FUNCTIONAL** | Reactive `Flow<AppSettings>`, recent searches, user Material Library persistence, atomic update/reset. |
| **Auto-Save & Crash Recovery** | `AppViewModel.kt`, `HomeScreen.kt` | **FULLY FUNCTIONAL** | Periodic dirty-state auto-save and launch recovery prompt for unsaved session drafts. |
| **Global Search** | `HomeScreen.kt`, `WorkspaceShell.kt` | **FULLY FUNCTIONAL** | Home search filters projects & stores recent queries; 3D workspace search locates scene objects, materials, bones, and animation clips/tracks. |

---

## 13. Offline Procedural "AI Create" System

`OfflineReconstructionEngine.kt` + `AiCreatePanel.kt`: **FULLY FUNCTIONAL (100% Offline, Deterministic)**  
No external API or LLM is called (`MAJOR_CAPABILITY_*` not invoked at runtime). Uses local heuristic prompt parsing (`parsePrompt`), single-image silhouette luminance/depth-field marching-cubes/grid reconstruction, multi-view silhouette intersection, and parametric procedural assembly builders. `AiCreatePanel.kt` exposes prompt, style, symmetry, poly budget, texture synthesis, and optional photo-reference import inputs via Android Photo Picker.

---

## 14. Code vs. UI Gaps Inventory

| Category | Specific Item | Details |
| :--- | :--- | :--- |
| **In Code, Not Exposed in UI** | `AnimationBakingEngine.BakeOperationType.BAKE_MECHANICAL_DRIVERS` vs custom formula drivers | Standard 6 driver types are exposed; `AnimationJsonCodec.kt` exists alongside `ProjectJsonCodec.kt` as standalone clip JSON helper not bound to a standalone UI "Export Clip JSON" button. |
| **In Code, Partial UI Coverage** | `StateMachinePanel3D` condition editor | Users can now add States, Triggers, and Transitions and edit parameter values, but **editing individual existing transition condition thresholds/exit-time/blend-duration numerically** still requires model/code setup. |
| **In Model State, Not in Export Dialog UI** | `ExportFlowUiState.includeRigging`, `axisConversion`, `polygonReductionPct` | Stored in `ExportFlowUiState` / `Settings` export presets; `UniversalImportExportDialogs.kt` renders `Textures`, `Materials`, `Animation`, `Triangulate`, `Apply Modifiers`, `Binary/ASCII`, while rigging is auto-preserved for skeletal formats (GLB/GLTF/VRM/FBX/BVH/DAE/USDA/USDZ) with live diagnostic preview. |

---

## 15. Repairs & Enhancements Applied During This Audit

1. **Repaired UI BVH Export (`AppViewModel.kt`)**:
   - Added `"bvh" -> FileFormatId.BVH` to `resolveExportFormatId(catalogId)`. Previously `"bvh"` resolved to `null` and silently aborted exports triggered from the Export Dialog.
2. **Repaired `IK_TO_FK` Animation Baking (`AnimationBakingEngine.kt`)**:
   - Replaced the broken `IK_TO_FK` path (which previously read pre-IK `eb.poseRotX/Y/Z`, producing zeroed tracks when driven by IK) with true local-matrix decomposition from `solved.poseWorldMatrices[b.id]` relative to parent pose and `restLocal`, extracting column-normalized column-major `Rz*Ry*Rx` Euler degrees + `InterpolationEngine.unwrapEulerSequence` + non-zero location tracks + `IK_FK_BLEND = 0f`.
3. **Repaired Catmull-Clark Subdivision Edge Crease Remapping (`MeshEditingEngine.kt`)**:
   - Eliminated index collision in `subdivideCatmullClark` where newly created `edgePts` indices `< cur.vertices.size` were falsely overwritten by `vertRemap[ka]`/`vertRemap[kb]`. Edge creases now store `(origVertIdx, edgePtNextIdx, weight)` pairs and remap only `origVertIdx` after `vertRemap` is constructed.
4. **Wired Texture Wrap & Filter Modes to Native GLES (`NativeViewportHost.kt`)**:
   - Replaced hardcoded `wrapCode = 0` (`REPEAT`) and `filterCode = 2` (`TRILINEAR`) in `syncSceneTextures` with actual `MaterialSlot3D.uvTransform.wrapMode` (`REPEAT`/`CLAMP`/`MIRROR`) and `filterMode` (`NEAREST`/`LINEAR`/`TRILINEAR`) matching `studio_renderer.cpp` constants.
5. **Added Missing Interactive UI Controls**:
   - `Workspace3DPhase5MaterialPanels.kt`: Added horizontal source-material selector chips (`mat_replace_src_*`) so `replaceSourceId` in Material Studio Replace can target any material in the scene.
   - `Workspace3DPhase6AnimationPanels.kt`: Added Start/End frame steppers (`foot_start_dec/inc`, `foot_end_dec/inc`) for Foot Contact Pinning in `CharacterAndRetargetPanel3D`.
   - `Workspace3DPhase6SpecialPanels.kt`: Added `+ Trigger` and `+ Transition` buttons in `StateMachinePanel3D`.
6. **Build Configuration Hygiene (`/.env.example`)**:
   - Added empty `/.env.example` required by the project's `secrets-gradle-plugin` configuration so `./gradlew` and `compile_applet` succeed cleanly out-of-the-box.

---

## 16. Remaining Known Bugs, Limitations & Honest Gaps

1. **ExportFormatsCatalog Metadata Over-Claims (`ExportFormatsCatalog.kt`)**:
   - `fbx` / `fbx_anim`: Claim `supportsMaterials = true` and `supportsTextures = true`, whereas `Fbx3dsCodec` only emits/reads geometry, UVs, normals, hierarchy, skin clusters, and FBX ASCII animation curves (no `Material:` nodes).
   - `dae`: Claims `supportsMaterials`, `supportsTextures`, `supportsAnimation`, whereas `ColladaX3dAmf3mfCodec.exportDae` omits `<library_materials>`, `<library_effects>`, `<library_images>`, and `<library_animations>` (import does read materials/textures/skinning, minus animations).
   - `usda` / `usdz`: Claim materials, textures, transforms (`Xform`), and animations, whereas `UsdAndCadInspector` currently supports `Mesh` + `primvars:st*` UVs + `Skeleton`/`SkelRoot` skinning only.
   - `3ds`: Claims `supportsMaterials = true` on export; importer reads `0xAFFF` diffuse colors, exporter writes geometry + UVs only.
2. **Height / Displacement Map Sampling in Native OpenGL ES Renderer**:
   - `TextureBakeSettings` and `TextureMapChannel` support `HEIGHT`, `DISPLACEMENT`, `SPECULAR`, `CLEARCOAT`, and `ShaderNodeEngine` evaluates them on CPU, while `studio_renderer.cpp` binds 7 PBR texture samplers (`Albedo`, `Normal`, `Roughness`, `Metallic`, `AO`, `Emissive`, `Opacity`) without GPU vertex displacement or dedicated Specular/Clearcoat texture units.
3. **2D Composition Exporter Parity (`AndroidIoBridge.kt`)**:
   - `renderProjectComposition` omits `POLYGON` / `STAR` 2D vector elements, multi-stop gradient shader fills, and 2D blend modes / clipping masks during raster export.
4. **2D Canvas Tools Gap**:
   - `SELECT_LASSO`, `SELECT_MAGIC_WAND`, `EYEDROPPER`, `CROP`, and canvas-baking `FLIP_CANVAS`/`ROTATE_CANVAS` are incomplete in `Workspace2DContent.kt`.
5. **Multi-Segment Edge Bevel Profile**:
   - `MeshEditingEngine.bevelEdges` produces valid chamfer geometry for `segments >= 1` via repeated chamfer passes rather than curved quadratic bevel profiles.

---

## 17. Verification Results Executed in This Audit

- **Android Debug APK + C++ NDK Build (`compile_applet`)**: **PASSED** (`app:compileDebugKotlin`, `app:buildCMakeDebug` across `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, APK packaging).
- **Complete JVM + Robolectric Unit Test Suite (`./gradlew :app:testDebugUnitTest`)**: **117 tests across 20 test classes — 117 passed, 0 failed, 0 errors, 0 skipped**:
  - `AsyncCreationAndLatencyTest` (7)
  - `EngineOptimizationBenchmarkTest` (8)
  - `ExampleRobolectricTest` (12)
  - `ExampleUnitTest` (1)
  - `FileImportEngineTest` (5)
  - `FullPipelineAuditAndFixesTest` (**4 new regression & end-to-end tests** covering Catmull-Clark crease fix, `IK_TO_FK` matrix extraction fix, `AppViewModel.resolveExportFormatId("bvh")` fix, and full `Mesh -> All 4 Rigging Workflows -> UV -> Material/Paint/Bake/NodeGraph -> Animation -> .hstudio/GLB/BVH` round-trip)
  - `OfflineReconstructionEngineTest` (6)
  - `Phase2BooleansModifiersSculptTest` (7)
  - `Phase2GeometryAndTopologyTest` (6)
  - `Phase3RiggingUiRobolectricTest` (2)
  - `Phase3SkeletonAndRiggingTest` (9)
  - `Phase4UvEngineTest` (18)
  - `Phase4UvUiAndPersistenceRobolectricTest` (2)
  - `Phase5MaterialAndPbrTest` (4)
  - `Phase5PaintBakeAndIoTest` (3)
  - `Phase5ShaderNodeAndTextureTest` (3)
  - `Phase5UiAndPersistenceRobolectricTest` (3)
  - `Phase6AnimationMathAndEvaluatorTest` (8)
  - `Phase6AnimationUiRobolectricTest` (2)
  - `UniversalIoEngineTest` (7)
- **Physical Device / Emulator GPU Execution**: **NOT EXECUTED** (no Android emulator or `adb` in container; OpenGL ES 3.0 rendering paths verified by NDK C++ compilation and Kotlin-side batch/uniform buffer preparation tests).

---

## 18. Summary Metrics & Engineering Recommendations

| Metric | Count |
| :--- | :--- |
| Main Kotlin Source Files / Lines | 126 files / 74,542 lines |
| Native C++ / CMake Source Files / Lines | 11 files / 3,264 lines |
| Unit & Robolectric Test Files / Lines | 20 files / 6,157 lines |
| Executed Tests Passing | **117 / 117 (100%)** |

**Priority Follow-Up Recommendations:**
1. Synchronize `ExportFormatsCatalog` compatibility flags (`supportsMaterials`, `supportsTextures`, `supportsAnimation`) with actual codec emission for `fbx`, `dae`, `usda`, `usdz`, and `3ds` — or implement `<library_materials>`/`<library_animations>` export in `ColladaX3dAmf3mfCodec`, `Material:` export in `Fbx3dsCodec`, and `UsdPreviewSurface`/`Xform`/`timeSamples` in `UsdAndCadInspector`.
2. Close 2D raster export parity in `AndroidIoBridge.renderProjectComposition` (add `POLYGON`, `STAR`, gradient fills, and layer blend modes) and interactive `Crop`/`Eyedropper`/`Lasso` handlers in `Workspace2DContent.kt`.
3. Add an optional Clearcoat/Height parallax or normal-strength enhancement in `studio_renderer.cpp` and run a visual screenshot verification pass on a live OpenGL ES 3.0 Android emulator/device.
