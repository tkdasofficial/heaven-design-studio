package com.heaven.design.studio.android.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.engine3d.MeshFileImporter
import com.heaven.design.studio.android.engine3d.MeshImportResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

sealed interface PendingImportPayload {
    data class NativeProject(val document: ProjectDocument) : PendingImportPayload
    data class RasterImage(val uriString: String, val widthPx: Int, val heightPx: Int) : PendingImportPayload
    data class Mesh3D(val parsed: MeshImportResult) : PendingImportPayload
}

data class ImportInspectionOutcome(
    val candidate: ImportFileCandidate,
    val uiState: ImportUiState,
    val compatibilitySummary: String,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
    val conflictProjectId: String? = null,
    val payload: PendingImportPayload? = null
)

object FileImportEngine {

    private const val MAX_JSON_BYTES = 24 * 1024 * 1024
    private const val MAX_MESH_BYTES = 32 * 1024 * 1024
    private const val MAX_IMAGE_IMPORT_DIM = 2048

    suspend fun inspectUri(
        context: Context,
        uri: Uri,
        findConflictIdByName: suspend (String) -> String?
    ): ImportInspectionOutcome {
        val resolver = context.contentResolver
        var resolvedName = ""
        var fileSize: Long? = null

        runCatching {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) resolvedName = cursor.getString(nameIdx)?.trim().orEmpty()
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val sz = cursor.getLong(sizeIdx)
                        if (sz >= 0L) fileSize = sz
                    }
                }
            }
        }

        if (resolvedName.isBlank()) {
            resolvedName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.trim()
                .orEmpty()
        }

        val mime = resolver.getType(uri)?.lowercase()?.trim() ?: "application/octet-stream"
        var ext = extractExtension(resolvedName)
        if (ext.isEmpty()) {
            val mimeExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()?.trim().orEmpty()
            if (mimeExt.isNotEmpty()) {
                ext = mimeExt
                if (resolvedName.isNotBlank() && '.' !in resolvedName) {
                    resolvedName = "$resolvedName.$ext"
                }
            }
        }

        if (resolvedName.isBlank()) {
            resolvedName = if (ext.isNotEmpty()) "imported_file.$ext" else "imported_file"
        }

        // Sniff content when extension is missing or ambiguous (e.g., SAF Providers / .hstudio.json / no extension)
        var sniffedJsonBytes: ByteArray? = null
        if (ext.isEmpty() || ext in ExportFormatsCatalog.supportedProjectExtensions || mime.contains("json") || mime == "text/plain") {
            sniffedJsonBytes = readBoundedBytes(context, uri, MAX_JSON_BYTES)
            if (fileSize == null && sniffedJsonBytes != null) {
                fileSize = sniffedJsonBytes.size.toLong()
            }
            if (ext.isEmpty() && sniffedJsonBytes != null && looksLikeHeavenProjectJson(sniffedJsonBytes)) {
                ext = "hstudio"
            } else if (ext.isEmpty() && mime.startsWith("image/")) {
                ext = mime.substringAfter("image/").substringBefore('+').let {
                    if (it == "jpeg") "jpg" else it
                }
            }
        }

        val baseCandidate = ImportFileCandidate(
            uriString = uri.toString(),
            fileName = resolvedName,
            extension = ext,
            fileSizeBytes = fileSize,
            detectedContentType = mime,
            rawContentIfReadable = null
        )

        return when {
            ext in ExportFormatsCatalog.supportedProjectExtensions -> {
                val bytes = sniffedJsonBytes ?: readBoundedBytes(context, uri, MAX_JSON_BYTES)
                if (bytes == null) {
                    return ImportInspectionOutcome(
                        candidate = baseCandidate,
                        uiState = ImportUiState.FAILED,
                        compatibilitySummary = "",
                        errorMessage = "Unable to read the selected project file (it may be empty or exceed the 24 MB safety limit)."
                    )
                }
                val text = decodeUtf8StrippingBom(bytes)
                val decoded = runCatching { ProjectJsonCodec.decode(text) }.getOrNull()
                if (decoded == null) {
                    return ImportInspectionOutcome(
                        candidate = baseCandidate.copy(fileSizeBytes = fileSize ?: bytes.size.toLong()),
                        uiState = ImportUiState.FAILED,
                        compatibilitySummary = "",
                        errorMessage = "File '$resolvedName' is not a valid HEAVEN DESIGN STUDIO project archive."
                    )
                }
                val conflictId = findConflictIdByName(decoded.metadata.name)
                val warnings = mutableListOf<String>()
                if (conflictId != null) {
                    warnings += "A local project named '${decoded.metadata.name}' already exists. Choose Replace or Keep Both."
                }
                val itemSummary = if (decoded.metadata.type.is3D) {
                    "${decoded.state3D.objects.size} 3D object(s)"
                } else {
                    "${decoded.canvas2D.widthPx}×${decoded.canvas2D.heightPx} px, ${decoded.state2D.frames.size} frame(s)"
                }
                ImportInspectionOutcome(
                    candidate = baseCandidate.copy(
                        fileSizeBytes = fileSize ?: bytes.size.toLong(),
                        rawContentIfReadable = text
                    ),
                    uiState = if (warnings.isEmpty()) ImportUiState.READY else ImportUiState.COMPATIBILITY_WARNING,
                    compatibilitySummary = "Valid ${decoded.metadata.type.label} project '${decoded.metadata.name}' ($itemSummary). Ready to import.",
                    warnings = warnings,
                    conflictProjectId = conflictId,
                    payload = PendingImportPayload.NativeProject(decoded)
                )
            }

            ext in ExportFormatsCatalog.supported2DImportExtensions -> {
                val bounds = runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { opts ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }
                }.getOrNull()

                if (bounds == null || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return ImportInspectionOutcome(
                        candidate = baseCandidate,
                        uiState = ImportUiState.FAILED,
                        compatibilitySummary = "",
                        errorMessage = "Could not decode image dimensions from '$resolvedName'. The file may be corrupted or an unsupported sub-encoding."
                    )
                }

                val derivedName = deriveCleanProjectName(resolvedName, "Imported Image")
                val conflictId = findConflictIdByName(derivedName)
                val warnings = mutableListOf<String>()
                if (maxOf(bounds.outWidth, bounds.outHeight) > MAX_IMAGE_IMPORT_DIM) {
                    warnings += "Large image (${bounds.outWidth}×${bounds.outHeight} px) will be fitted to ≤$MAX_IMAGE_IMPORT_DIM px for smooth mobile canvas performance."
                }
                if (ext == "gif") {
                    warnings += "GIF imports as the first frame raster layer inside a 2D Design project."
                }
                if (conflictId != null) {
                    warnings += "A local project named '$derivedName' already exists. Choose Replace or Keep Both."
                }

                ImportInspectionOutcome(
                    candidate = baseCandidate,
                    uiState = if (warnings.isEmpty()) ImportUiState.READY else ImportUiState.COMPATIBILITY_WARNING,
                    compatibilitySummary = "Valid ${ext.uppercase()} image (${bounds.outWidth}×${bounds.outHeight} px). Creates an editable 2D Design project with this image on Layer 1.",
                    warnings = warnings,
                    conflictProjectId = conflictId,
                    payload = PendingImportPayload.RasterImage(uri.toString(), bounds.outWidth, bounds.outHeight)
                )
            }

            ext in ExportFormatsCatalog.supported3DImportExtensions -> {
                val bytes = readBoundedBytes(context, uri, MAX_MESH_BYTES)
                if (bytes == null) {
                    return ImportInspectionOutcome(
                        candidate = baseCandidate,
                        uiState = ImportUiState.FAILED,
                        compatibilitySummary = "",
                        errorMessage = "Unable to read '$resolvedName' (file unreadable or exceeds 32 MB safety limit)."
                    )
                }
                val parsed = runCatching {
                    MeshFileImporter.parseMesh(bytes, ext, resolvedName)
                }
                val meshResult = parsed.getOrElse { err ->
                    return ImportInspectionOutcome(
                        candidate = baseCandidate.copy(fileSizeBytes = fileSize ?: bytes.size.toLong()),
                        uiState = ImportUiState.FAILED,
                        compatibilitySummary = "",
                        errorMessage = err.localizedMessage ?: "Failed to parse ${ext.uppercase()} 3D geometry."
                    )
                }

                val derivedName = deriveCleanProjectName(resolvedName, meshResult.suggestedName ?: "Imported Mesh")
                val conflictId = findConflictIdByName(derivedName)
                val warnings = meshResult.warnings.toMutableList()
                if (conflictId != null) {
                    warnings += "A local project named '$derivedName' already exists. Choose Replace or Keep Both."
                }

                ImportInspectionOutcome(
                    candidate = baseCandidate.copy(fileSizeBytes = fileSize ?: bytes.size.toLong()),
                    uiState = if (warnings.isEmpty()) ImportUiState.READY else ImportUiState.COMPATIBILITY_WARNING,
                    compatibilitySummary = "Valid ${ext.uppercase()} 3D mesh (${meshResult.mesh.vertexCount} vertices, ${meshResult.mesh.triangleCount} triangles). Creates a 3D Modeling project ready for viewport editing.",
                    warnings = warnings,
                    conflictProjectId = conflictId,
                    payload = PendingImportPayload.Mesh3D(meshResult)
                )
            }

            ext in ExportFormatsCatalog.planned3DImportExtensions -> {
                ImportInspectionOutcome(
                    candidate = baseCandidate,
                    uiState = ImportUiState.UNSUPPORTED_FORMAT,
                    compatibilitySummary = "Detected ${ext.uppercase()} 3D container.",
                    errorMessage = ".${ext.uppercase()} binary parsing is planned for a future update. Supported 3D formats now: OBJ, STL, PLY (ASCII), GLB, and embedded GLTF."
                )
            }

            ext in ExportFormatsCatalog.planned2DImportExtensions -> {
                ImportInspectionOutcome(
                    candidate = baseCandidate,
                    uiState = ImportUiState.UNSUPPORTED_FORMAT,
                    compatibilitySummary = "Detected ${ext.uppercase()} 2D/vector container.",
                    errorMessage = ".${ext.uppercase()} decoding is planned for a future update. Supported 2D formats now: PNG, JPG/JPEG, WebP, BMP, and GIF."
                )
            }

            ext in ExportFormatsCatalog.plannedAnimImportExtensions -> {
                ImportInspectionOutcome(
                    candidate = baseCandidate,
                    uiState = ImportUiState.UNSUPPORTED_FORMAT,
                    compatibilitySummary = "Detected ${ext.uppercase()} motion/video file.",
                    errorMessage = ".${ext.uppercase()} motion/video import is planned for a future update. Supported formats now: .hstudio, OBJ/STL/PLY/GLB/GLTF, and PNG/JPG/WebP/BMP."
                )
            }

            else -> {
                ImportInspectionOutcome(
                    candidate = baseCandidate,
                    uiState = ImportUiState.UNSUPPORTED_FORMAT,
                    compatibilitySummary = "",
                    errorMessage = "Unsupported format '.${ext.ifEmpty { "unknown" }}'. Supported now: .hstudio/.json projects, OBJ/STL/PLY/GLB/GLTF 3D meshes, and PNG/JPG/WebP/BMP/GIF images."
                )
            }
        }
    }

    suspend fun importIntoRepository(
        context: Context,
        candidate: ImportFileCandidate,
        payload: PendingImportPayload?,
        replaceExistingId: String?,
        repository: ProjectRepository
    ): ProjectDocument {
        return when (payload) {
            is PendingImportPayload.NativeProject -> {
                repository.importNativeProject(payload.document, replaceExistingId)
            }

            is PendingImportPayload.RasterImage -> {
                val targetId = replaceExistingId ?: UUID.randomUUID().toString()
                val safeDirId = targetId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val (relPath, outW, outH) = copyAndNormalizeBitmapAsset(
                    context = context,
                    uri = Uri.parse(payload.uriString),
                    safeDirId = safeDirId
                )
                val now = System.currentTimeMillis()
                val projectName = deriveCleanProjectName(candidate.fileName, "Imported Image")
                val orientation = when {
                    outW > outH -> CanvasOrientation.LANDSCAPE
                    outH > outW -> CanvasOrientation.PORTRAIT
                    else -> CanvasOrientation.SQUARE
                }
                val imgElem = RasterImageElement2D(
                    id = "img_${UUID.randomUUID().toString().take(8)}",
                    label = projectName,
                    filePath = relPath,
                    x = 0f,
                    y = 0f,
                    width = outW.toFloat(),
                    height = outH.toFloat(),
                    opacity = 1f
                )
                val doc = ProjectDocument(
                    metadata = ProjectMetadata(
                        id = targetId,
                        name = projectName,
                        type = ProjectType.DESIGN_2D,
                        createdAt = now,
                        modifiedAt = now,
                        lastOpenedAt = now,
                        summaryDims = "${outW}×${outH}",
                        itemCount = 1
                    ),
                    canvas2D = Canvas2DConfig(
                        widthPx = outW,
                        heightPx = outH,
                        orientation = orientation,
                        dpi = 300,
                        backgroundMode = CanvasBackgroundMode.TRANSPARENT_CHECKER
                    ),
                    state2D = Workspace2DDocument(
                        frames = listOf(
                            Frame2D(
                                id = "frame_1",
                                name = "Frame 1",
                                durationMs = 100,
                                layers = listOf(
                                    Layer2D(
                                        id = "layer_1",
                                        name = "Imported Image",
                                        images = listOf(imgElem)
                                    )
                                )
                            )
                        ),
                        activeLayerId = "layer_1",
                        showGrid = false
                    )
                )
                repository.importNativeProject(
                    doc = doc,
                    replaceExistingId = replaceExistingId,
                    forcedTargetId = targetId
                )
            }

            is PendingImportPayload.Mesh3D -> {
                val now = System.currentTimeMillis()
                val projectName = deriveCleanProjectName(candidate.fileName, payload.parsed.suggestedName ?: "Imported Model")
                val mesh = payload.parsed.mesh
                val matId = "mat_import_1"
                val mat = MaterialSlot3D(
                    id = matId,
                    name = "Imported Surface",
                    baseColorArgb = if (mesh.vertexColors != null) 0xFFF4F5F7L else 0xFFC2C8D0L,
                    metallic = 0.08f,
                    roughness = 0.55f,
                    specular = 0.5f
                )
                val obj = SceneObject3D(
                    id = "obj_import_1",
                    name = payload.parsed.suggestedName?.takeIf { it.isNotBlank() } ?: projectName,
                    kind = ObjectKind3D.MESH,
                    primitiveType = null,
                    paramA = payload.parsed.boundingRadius.coerceAtLeast(0.5f),
                    materialId = matId,
                    customMesh = mesh,
                    transform = Transform3D(locX = 0.0, locY = 0.0, locZ = 0.0)
                )
                val fitDist = (payload.parsed.boundingRadius * 2.8).coerceIn(3.5, 42.0)
                val doc = ProjectDocument(
                    metadata = ProjectMetadata(
                        id = replaceExistingId ?: UUID.randomUUID().toString(),
                        name = projectName,
                        type = ProjectType.MODELING_3D,
                        createdAt = now,
                        modifiedAt = now,
                        lastOpenedAt = now,
                        summaryDims = "${mesh.vertexCount}v / ${mesh.triangleCount}t",
                        itemCount = 1
                    ),
                    config3D = Scene3DConfig(
                        units = SceneUnits.METRIC,
                        showGrid = true,
                        showAxes = true
                    ),
                    state3D = Workspace3DDocument(
                        objects = listOf(obj),
                        materials = listOf(mat),
                        camera = Camera3DState(
                            targetX = 0.0,
                            targetY = 0.0,
                            targetZ = 0.0,
                            yawDeg = 38f,
                            pitchDeg = 24f,
                            distance = fitDist
                        )
                    )
                )
                repository.importNativeProject(doc, replaceExistingId)
            }

            null -> {
                // Fallback: attempt re-reading native JSON if candidate retained text
                val raw = candidate.rawContentIfReadable
                    ?: throw IllegalStateException("Import payload missing. Please browse and select the file again.")
                val doc = ProjectJsonCodec.decode(raw)
                repository.importNativeProject(doc, replaceExistingId)
            }
        }
    }

    private fun copyAndNormalizeBitmapAsset(
        context: Context,
        uri: Uri,
        safeDirId: String
    ): Triple<String, Int, Int> {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: throw IllegalStateException("Unable to open image stream.")

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) throw IllegalStateException("Image has invalid dimensions.")

        var sample = 1
        val longest = maxOf(rawW, rawH)
        while (longest / (sample * 2) >= MAX_IMAGE_IMPORT_DIM) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Could not decode bitmap pixels.")

            val curW = decoded.width
            val curH = decoded.height
            val factor = MAX_IMAGE_IMPORT_DIM.toFloat() / maxOf(curW, curH).coerceAtLeast(1)
            val targetBmp = if (factor < 0.99f) {
                val tw = (curW * factor).roundToInt().coerceAtLeast(16)
                val th = (curH * factor).roundToInt().coerceAtLeast(16)
                Bitmap.createScaledBitmap(decoded, tw, th, true).also { scaled = it }
            } else {
                decoded
            }

            val dir = File(context.filesDir, "studio_assets/$safeDirId")
            if (!dir.exists()) dir.mkdirs()
            val relPath = "studio_assets/$safeDirId/imported_${System.currentTimeMillis()}.png"
            val outFile = File(context.filesDir, relPath)
            outFile.outputStream().use { out ->
                if (!targetBmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("Failed to encode imported PNG asset.")
                }
            }
            Triple(relPath, targetBmp.width.coerceAtLeast(16), targetBmp.height.coerceAtLeast(16))
        } finally {
            scaled?.let { if (!it.isRecycled) it.recycle() }
            decoded?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    internal fun extractExtension(fileName: String): String {
        val lower = fileName.trim().lowercase()
        if (lower.endsWith(".hstudio.json")) return "hstudio"
        val lastDot = lower.lastIndexOf('.')
        if (lastDot < 0 || lastDot == lower.length - 1) return ""
        return lower.substring(lastDot + 1)
    }

    internal fun deriveCleanProjectName(fileName: String, fallback: String): String {
        val withoutExt = fileName
            .removeSuffix(".json")
            .let { if (it.endsWith(".hstudio", ignoreCase = true)) it.dropLast(8) else it.substringBeforeLast('.', it) }
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .trim()
        val chosen = withoutExt.ifBlank { fallback }
        return if (chosen.length > 64) chosen.take(64).trim() else chosen
    }

    private fun looksLikeHeavenProjectJson(bytes: ByteArray): Boolean {
        val sample = decodeUtf8StrippingBom(bytes.copyOfRange(0, minOf(bytes.size, 2048))).trimStart()
        if (!sample.startsWith("{")) return false
        return sample.contains("\"heaven_studio_project\"") ||
            (sample.contains("\"metadata\"") && sample.contains("\"schemaVersion\""))
    }

    private fun decodeUtf8StrippingBom(bytes: ByteArray): String {
        val text = String(bytes, Charsets.UTF_8)
        return if (text.startsWith("\uFEFF")) text.substring(1) else text
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                readStreamBounded(input, maxBytes)
            }
        }.getOrNull()
    }

    private fun readStreamBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
