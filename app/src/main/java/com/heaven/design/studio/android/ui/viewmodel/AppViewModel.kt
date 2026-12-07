package com.heaven.design.studio.android.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.heaven.design.studio.android.data.local.*
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.domain.service.ProjectCreationOutcome
import com.heaven.design.studio.android.domain.service.ProjectCreationPipeline
import com.heaven.design.studio.android.domain.service.ProjectCreationRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val projects: List<ProjectDocument> = emptyList(),
    val archivedProjects: List<ProjectDocument> = emptyList(),
    val filter: ProjectFilter = ProjectFilter.ALL,
    val sort: ProjectSort = ProjectSort.RECENTLY_MODIFIED,
    val searchQuery: String = "",
    val isGridMode: Boolean = true,
    val selectedProjectIds: Set<String> = emptySet(),
    val multiSelectMode: Boolean = false,
    val recoveryCandidates: List<ProjectDocument> = emptyList()
)

data class CreateProjectUiState(
    val step: Int = 0, // 0 = Type Selection (S-02), 1 = Setup (S-03)
    val selectedChoice: CreateChoice? = null,
    val targetProjectType: ProjectType = ProjectType.DESIGN_2D,
    val name: String = "Untitled 2D Project",
    val nameError: String? = null,
    val conflictSuggestion: String? = null,
    val isCreating: Boolean = false,
    val creationStageMessage: String = "",
    val creationError: String? = null,
    // 2D setup
    val widthPx: Int = 1920,
    val heightPx: Int = 1080,
    val orientation: CanvasOrientation = CanvasOrientation.LANDSCAPE,
    val dpi: Int = 300,
    val backgroundMode: CanvasBackgroundMode = CanvasBackgroundMode.TRANSPARENT_CHECKER,
    val colorMode: String = "RGB (8-bit)",
    // 3D setup
    val sceneTemplate: SceneTemplate3D = SceneTemplate3D.EMPTY,
    val units: SceneUnits = SceneUnits.METRIC,
    val showGrid: Boolean = true,
    val viewportMode: ProjectionMode = ProjectionMode.PERSPECTIVE,
    val starterPrimitive: PrimitiveType? = null
)

data class ImportFlowUiState(
    val category: ImportCategory = ImportCategory.PROJECT_FILE,
    val uiState: ImportUiState = ImportUiState.NO_FILE_SELECTED,
    val isInspecting: Boolean = false,
    val candidate: ImportFileCandidate? = null,
    val compatibilitySummary: String = "",
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
    val conflictProjectId: String? = null,
    val replaceExisting: Boolean = false,
    val importedProjectId: String? = null,
    val importedProject: ProjectDocument? = null
)

data class ExportFlowUiState(
    val sourceProject: ProjectDocument? = null,
    val selectedFormat: ExportFormatSpec = ExportFormatsCatalog.allFormats.first(),
    val contentScope: ExportContentScope = ExportContentScope.FULL_PROJECT,
    val includeTextures: Boolean = true,
    val includeMaterials: Boolean = true,
    val includeRigging: Boolean = false,
    val includeAnimation: Boolean = true,
    val includeCamerasLights: Boolean = true,
    val includeMetadata: Boolean = true,
    val textureResolution: String = "1K",
    val polygonReductionPct: Int = 0,
    val imageResolutionScale: Int = 100,
    val compressionLevel: Int = 85,
    val samples: Int = 32,
    val scaleFactor: Float = 1.0f,
    val axisConversion: String = "Y-Up / Right-Handed",
    val triangulate: Boolean = false,
    val applyModifiers: Boolean = true,
    val statusMessage: String? = null,
    val isExporting: Boolean = false
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val db = HeavenStudioDatabase.getInstance(application)
    val projectRepository = ProjectRepository(db.projectDao())
    val settingsRepository = SettingsRepository(application)
    private val creationPipeline = ProjectCreationPipeline(projectRepository)

    val deviceCapabilities: DeviceCapabilities
        get() = DeviceCapabilities.getCachedOrFallback()

    private var createProjectJob: Job? = null
    private var importJob: Job? = null
    private var pendingImportPayload: PendingImportPayload? = null

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val recentSearches: StateFlow<List<String>> = settingsRepository.recentSearchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _filter = MutableStateFlow(ProjectFilter.ALL)
    private val _sort = MutableStateFlow(ProjectSort.RECENTLY_MODIFIED)
    private val _searchQuery = MutableStateFlow("")
    private val _isGridMode = MutableStateFlow(true)
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _multiSelectMode = MutableStateFlow(false)
    private val _recoveryCandidates = MutableStateFlow<List<ProjectDocument>>(emptyList())

    val homeState: StateFlow<HomeUiState> = combine(
        projectRepository.activeProjectsFlow,
        projectRepository.archivedProjectsFlow,
        _filter,
        _sort,
        _searchQuery,
        _isGridMode,
        _selectedIds,
        _multiSelectMode,
        _recoveryCandidates
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val active = arr[0] as List<ProjectDocument>
        @Suppress("UNCHECKED_CAST")
        val archived = arr[1] as List<ProjectDocument>
        val filter = arr[2] as ProjectFilter
        val sort = arr[3] as ProjectSort
        val query = arr[4] as String
        val isGrid = arr[5] as Boolean
        @Suppress("UNCHECKED_CAST")
        val selIds = arr[6] as Set<String>
        val multi = arr[7] as Boolean
        @Suppress("UNCHECKED_CAST")
        val recovery = arr[8] as List<ProjectDocument>

        val filtered = active.filter { doc ->
            val matchesFilter = when (filter) {
                ProjectFilter.ALL -> true
                ProjectFilter.FILTER_2D -> doc.metadata.type == ProjectType.DESIGN_2D || doc.metadata.type == ProjectType.ANIMATION_2D
                ProjectFilter.FILTER_3D -> doc.metadata.type == ProjectType.MODELING_3D || doc.metadata.type == ProjectType.ANIMATION_3D
                ProjectFilter.ANIMATION -> doc.metadata.type.isAnimated
            }
            val q = query.trim()
            val matchesQuery = q.isEmpty() ||
                doc.metadata.name.contains(q, ignoreCase = true) ||
                doc.metadata.type.label.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        val sorted = when (sort) {
            ProjectSort.RECENTLY_MODIFIED -> filtered.sortedByDescending { it.metadata.modifiedAt }
            ProjectSort.RECENTLY_OPENED -> filtered.sortedByDescending { it.metadata.lastOpenedAt }
            ProjectSort.NAME_ASC -> filtered.sortedBy { it.metadata.name.lowercase() }
            ProjectSort.NAME_DESC -> filtered.sortedByDescending { it.metadata.name.lowercase() }
            ProjectSort.CREATED_DATE -> filtered.sortedByDescending { it.metadata.createdAt }
            ProjectSort.PROJECT_TYPE -> filtered.sortedBy { it.metadata.type.label }
        }

        HomeUiState(
            projects = sorted,
            archivedProjects = archived,
            filter = filter,
            sort = sort,
            searchQuery = query,
            isGridMode = isGrid,
            selectedProjectIds = selIds,
            multiSelectMode = multi,
            recoveryCandidates = recovery
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    private val _createState = MutableStateFlow(CreateProjectUiState())
    val createState: StateFlow<CreateProjectUiState> = _createState.asStateFlow()

    private val _importState = MutableStateFlow(ImportFlowUiState())
    val importState: StateFlow<ImportFlowUiState> = _importState.asStateFlow()

    private val _exportState = MutableStateFlow(ExportFlowUiState())
    val exportState: StateFlow<ExportFlowUiState> = _exportState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { DeviceCapabilities.detect(getApplication()) }
        }
        refreshRecoveryCandidates()
    }

    fun refreshRecoveryCandidates() {
        viewModelScope.launch {
            if (settings.value.recoveryPromptEnabled) {
                _recoveryCandidates.value = projectRepository.getRecoveryCandidates()
            }
        }
    }

    fun recoverProject(projectId: String, onRecovered: (String) -> Unit) {
        viewModelScope.launch {
            val candidate = _recoveryCandidates.value.firstOrNull { it.metadata.id == projectId } ?: return@launch
            projectRepository.saveProject(candidate)
            _recoveryCandidates.value = _recoveryCandidates.value.filterNot { it.metadata.id == projectId }
            onRecovered(projectId)
        }
    }

    fun discardRecovery(projectId: String) {
        viewModelScope.launch {
            projectRepository.discardRecoverySnapshot(projectId)
            _recoveryCandidates.value = _recoveryCandidates.value.filterNot { it.metadata.id == projectId }
        }
    }

    // Home Browser Actions
    fun setFilter(filter: ProjectFilter) { _filter.value = filter }
    fun setSort(sort: ProjectSort) { _sort.value = sort }
    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun commitSearchToHistory(q: String) {
        viewModelScope.launch { settingsRepository.addRecentSearch(q) }
    }
    fun clearRecentSearches() {
        viewModelScope.launch { settingsRepository.clearRecentSearches() }
    }
    fun toggleGridMode() { _isGridMode.value = !_isGridMode.value }

    fun toggleSelectProject(id: String) {
        val cur = _selectedIds.value
        _selectedIds.value = if (id in cur) cur - id else if (_multiSelectMode.value) cur + id else setOf(id)
    }

    fun enterMultiSelect(initialId: String) {
        _multiSelectMode.value = true
        _selectedIds.value = _selectedIds.value + initialId
    }

    fun clearSelection() {
        _multiSelectMode.value = false
        _selectedIds.value = emptySet()
    }

    fun renameProject(id: String, newName: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            when (val v = projectRepository.validateName(newName, excludeProjectId = id)) {
                is NameValidationResult.Invalid -> onResult(v.reason)
                is NameValidationResult.Conflict -> onResult("A project with that name already exists. Try '${v.suggestedAlternative}'.")
                NameValidationResult.Valid -> {
                    projectRepository.renameProject(id, newName)
                    onResult(null)
                }
            }
        }
    }

    fun duplicateProject(id: String, newName: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            when (val v = projectRepository.validateName(newName)) {
                is NameValidationResult.Invalid -> onResult(v.reason)
                is NameValidationResult.Conflict -> onResult("Name already exists. Suggested: '${v.suggestedAlternative}'.")
                NameValidationResult.Valid -> {
                    projectRepository.duplicateProject(id, newName)
                    clearSelection()
                    onResult(null)
                }
            }
        }
    }

    fun archiveProjects(ids: Set<String>) {
        viewModelScope.launch {
            ids.forEach { projectRepository.archiveProject(it, true) }
            clearSelection()
        }
    }

    fun restoreProject(id: String) {
        viewModelScope.launch { projectRepository.archiveProject(id, false) }
    }

    fun deleteProjects(ids: Set<String>) {
        val appFilesDir = getApplication<Application>().filesDir
        viewModelScope.launch {
            ids.forEach { id ->
                projectRepository.deleteProject(id)
                withContext(Dispatchers.IO) {
                    val safeId = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    val assetDir = java.io.File(appFilesDir, "studio_assets/$safeId")
                    if (assetDir.exists()) {
                        runCatching { assetDir.deleteRecursively() }
                    }
                }
            }
            clearSelection()
        }
    }

    // Create Project Flow (S-02 & S-03)
    fun resetCreateFlow() {
        createProjectJob?.cancel()
        createProjectJob = null
        val s = settings.value
        _createState.value = CreateProjectUiState(
            widthPx = s.default2DWidth,
            heightPx = s.default2DHeight,
            units = s.default3DUnits,
            showGrid = s.defaultGridVisible,
            viewportMode = s.defaultViewportProjection
        )
    }

    fun selectCreateChoice(choice: CreateChoice) {
        if (_createState.value.isCreating) return
        val s = settings.value
        val type = when (choice) {
            CreateChoice.DESIGN_2D -> ProjectType.DESIGN_2D
            CreateChoice.MODELING_3D -> ProjectType.MODELING_3D
            CreateChoice.ANIMATION_2D -> ProjectType.ANIMATION_2D
            CreateChoice.ANIMATION_3D -> ProjectType.ANIMATION_3D
            CreateChoice.BLANK_PROJECT -> ProjectType.DESIGN_2D
        }
        val baseName = "${s.defaultNamingTemplate} ${type.badge} Project"
        _createState.update {
            it.copy(
                selectedChoice = choice,
                targetProjectType = type,
                name = baseName,
                nameError = null,
                conflictSuggestion = null,
                creationError = null
            )
        }
    }

    fun proceedToSetup() {
        if (_createState.value.selectedChoice != null && !_createState.value.isCreating) {
            _createState.update { it.copy(step = 1) }
        }
    }

    fun backToTypeSelection() {
        cancelCreateProject()
        _createState.update { it.copy(step = 0, creationError = null) }
    }

    fun updateCreateState(transform: (CreateProjectUiState) -> CreateProjectUiState) {
        if (_createState.value.isCreating) return
        _createState.update {
            val next = transform(it)
            next.copy(nameError = null, conflictSuggestion = null, creationError = null)
        }
    }

    fun cancelCreateProject() {
        createProjectJob?.cancel()
        createProjectJob = null
        _createState.update {
            it.copy(
                isCreating = false,
                creationStageMessage = "",
                creationError = null
            )
        }
    }

    fun submitCreateProject(onCreated: (ProjectDocument) -> Unit) {
        val cur = _createState.value
        if (cur.isCreating || createProjectJob?.isActive == true) return

        val canvas2D = Canvas2DConfig(
            widthPx = cur.widthPx.coerceIn(16, 8192),
            heightPx = cur.heightPx.coerceIn(16, 8192),
            orientation = cur.orientation,
            dpi = cur.dpi,
            backgroundMode = cur.backgroundMode,
            colorMode = cur.colorMode
        )
        val config3D = Scene3DConfig(
            units = cur.units,
            showGrid = cur.showGrid,
            showAxes = true,
            startupViewportMode = cur.viewportMode,
            starterPrimitive = if (cur.sceneTemplate == SceneTemplate3D.PRIMITIVE_STARTER) {
                cur.starterPrimitive ?: PrimitiveType.CUBE
            } else {
                cur.starterPrimitive
            }
        )
        val request = ProjectCreationRequest(
            name = cur.name,
            type = cur.targetProjectType,
            canvas2D = canvas2D,
            config3D = config3D
        )

        _createState.update {
            it.copy(
                isCreating = true,
                creationStageMessage = "Validating project…",
                nameError = null,
                conflictSuggestion = null,
                creationError = null
            )
        }

        createProjectJob = viewModelScope.launch {
            try {
                when (
                    val outcome = creationPipeline.execute(request) { stageMsg ->
                        _createState.update { it.copy(creationStageMessage = stageMsg) }
                    }
                ) {
                    is ProjectCreationOutcome.ValidationFailed -> {
                        _createState.update {
                            it.copy(
                                isCreating = false,
                                creationStageMessage = "",
                                nameError = outcome.reason,
                                conflictSuggestion = outcome.suggestedAlternative
                            )
                        }
                    }
                    is ProjectCreationOutcome.Error -> {
                        _createState.update {
                            it.copy(
                                isCreating = false,
                                creationStageMessage = "",
                                creationError = outcome.message
                            )
                        }
                    }
                    is ProjectCreationOutcome.Success -> {
                        _createState.update {
                            it.copy(isCreating = false, creationStageMessage = "")
                        }
                        onCreated(outcome.document)
                    }
                }
            } catch (_: CancellationException) {
                _createState.update {
                    it.copy(isCreating = false, creationStageMessage = "")
                }
            }
        }
    }

    fun loadProjectForOpen(projectId: String, onLoaded: (ProjectDocument?) -> Unit) {
        viewModelScope.launch {
            val fastDoc = homeState.value.projects.firstOrNull { it.metadata.id == projectId }
                ?: homeState.value.recoveryCandidates.firstOrNull { it.metadata.id == projectId }
                ?: _importState.value.importedProject?.takeIf { it.metadata.id == projectId }
            if (fastDoc != null) {
                onLoaded(fastDoc)
                return@launch
            }
            onLoaded(projectRepository.getProjectById(projectId))
        }
    }

    // Import Flow (S-04 — Local Offline File Inspection & Real Import)
    fun resetImportFlow() {
        importJob?.cancel()
        importJob = null
        pendingImportPayload = null
        _importState.value = ImportFlowUiState()
    }

    fun setImportCategory(category: ImportCategory) {
        _importState.update { it.copy(category = category) }
    }

    fun inspectPickedUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        importJob?.cancel()
        pendingImportPayload = null
        _importState.update {
            it.copy(
                isInspecting = true,
                errorMessage = null,
                importedProjectId = null,
                importedProject = null
            )
        }
        importJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                FileImportEngine.inspectUri(appContext, uri) { name ->
                    projectRepository.findProjectIdByName(name)
                }
            }
            pendingImportPayload = outcome.payload
            _importState.update {
                it.copy(
                    isInspecting = false,
                    uiState = outcome.uiState,
                    candidate = outcome.candidate,
                    compatibilitySummary = outcome.compatibilitySummary,
                    warnings = outcome.warnings,
                    errorMessage = outcome.errorMessage,
                    conflictProjectId = outcome.conflictProjectId,
                    replaceExisting = false,
                    importedProjectId = null,
                    importedProject = null
                )
            }
        }
    }

    fun setReplaceExistingImport(replace: Boolean) {
        _importState.update { it.copy(replaceExisting = replace) }
    }

    fun executeImport() {
        val cur = _importState.value
        val candidate = cur.candidate ?: return
        if (cur.isInspecting || cur.uiState == ImportUiState.IMPORTING) return
        val canImport = cur.uiState == ImportUiState.READY || cur.uiState == ImportUiState.COMPATIBILITY_WARNING
        if (!canImport) return

        val appContext = getApplication<Application>()
        val payloadSnapshot = pendingImportPayload
        val replaceId = if (cur.replaceExisting) cur.conflictProjectId else null

        importJob?.cancel()
        _importState.update { it.copy(uiState = ImportUiState.IMPORTING, errorMessage = null) }
        importJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    FileImportEngine.importIntoRepository(
                        context = appContext,
                        candidate = candidate,
                        payload = payloadSnapshot,
                        replaceExistingId = replaceId,
                        repository = projectRepository
                    )
                }
            }.onSuccess { imported ->
                pendingImportPayload = null
                _importState.update {
                    it.copy(
                        uiState = ImportUiState.COMPLETED,
                        importedProjectId = imported.metadata.id,
                        importedProject = imported,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _importState.update {
                    it.copy(
                        uiState = ImportUiState.FAILED,
                        errorMessage = err.localizedMessage ?: "Import failed."
                    )
                }
            }
        }
    }

    // Export Flow (S-13)
    fun openExportForProject(doc: ProjectDocument) {
        val s = settings.value
        val defaultFmt = ExportFormatsCatalog.allFormats.firstOrNull { it.id == s.defaultExportFormatId }
            ?: if (doc.metadata.type.is3D) ExportFormatsCatalog.allFormats.first()
            else ExportFormatsCatalog.allFormats.first { it.id == "png" }
        _exportState.value = ExportFlowUiState(
            sourceProject = doc,
            selectedFormat = defaultFmt,
            textureResolution = s.defaultExportTextureSize,
            axisConversion = s.defaultExportAxisPreset
        )
    }

    fun updateExportState(transform: (ExportFlowUiState) -> ExportFlowUiState) {
        _exportState.update { transform(it).copy(statusMessage = null) }
    }

    fun saveExportPresetToSettings() {
        val cur = _exportState.value
        viewModelScope.launch {
            settingsRepository.updateSettings(
                current = settings.value,
                transform = {
                    it.copy(
                        defaultExportFormatId = cur.selectedFormat.id,
                        defaultExportTextureSize = cur.textureResolution,
                        defaultExportAxisPreset = cur.axisConversion
                    )
                }
            )
            _exportState.update { it.copy(statusMessage = "Export preset saved to Settings defaults.") }
        }
    }

    fun performNativeExportToUri(context: Context, uri: Uri) {
        val cur = _exportState.value
        val doc = cur.sourceProject ?: return
        viewModelScope.launch {
            _exportState.update { it.copy(isExporting = true, statusMessage = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        if (cur.selectedFormat.id == "hstudio") {
                            out.write(ProjectJsonCodec.encode(doc).toByteArray(Charsets.UTF_8))
                        } else if (cur.selectedFormat.id == "png") {
                            val srcW = doc.canvas2D.widthPx.coerceAtLeast(1)
                            val srcH = doc.canvas2D.heightPx.coerceAtLeast(1)
                            val outW = ((srcW * (cur.imageResolutionScale / 100f)).toInt()).coerceIn(64, 2048)
                            val outH = ((srcH * (cur.imageResolutionScale / 100f)).toInt()).coerceIn(64, 2048)
                            val bmp = android.graphics.Bitmap.createBitmap(
                                outW,
                                outH,
                                android.graphics.Bitmap.Config.ARGB_8888
                            )
                            try {
                                val canvas = android.graphics.Canvas(bmp)
                                if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_WHITE) {
                                    canvas.drawColor(android.graphics.Color.WHITE)
                                } else if (doc.canvas2D.backgroundMode == CanvasBackgroundMode.SOLID_DARK) {
                                    canvas.drawColor(0xFF1A1A1E.toInt())
                                }
                                canvas.saveLayer(0f, 0f, outW.toFloat(), outH.toFloat(), null)
                                val sx = outW.toFloat() / srcW.toFloat()
                                val sy = outH.toFloat() / srcH.toFloat()
                                canvas.scale(sx, sy)

                                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                                val activeFrame = doc.state2D.frames.getOrNull(doc.state2D.currentFrameIndex)
                                activeFrame?.layers?.asReversed()?.forEach { layer ->
                                    if (!layer.isVisible) return@forEach
                                    val la = (layer.opacity * 255f).toInt().coerceIn(0, 255)
                                    layer.images.forEach { img ->
                                        val imgFile = java.io.File(context.filesDir, img.filePath)
                                        if (imgFile.exists()) {
                                            val imgBmp = android.graphics.BitmapFactory.decodeFile(imgFile.absolutePath)
                                            if (imgBmp != null) {
                                                try {
                                                    paint.style = android.graphics.Paint.Style.FILL
                                                    paint.alpha = (img.opacity * la).toInt().coerceIn(0, 255)
                                                    val dst = android.graphics.RectF(img.x, img.y, img.x + img.width, img.y + img.height)
                                                    canvas.save()
                                                    if (img.rotationDeg != 0f) {
                                                        canvas.rotate(img.rotationDeg, dst.centerX(), dst.centerY())
                                                    }
                                                    canvas.drawBitmap(imgBmp, null, dst, paint)
                                                    canvas.restore()
                                                } finally {
                                                    if (!imgBmp.isRecycled) imgBmp.recycle()
                                                }
                                            }
                                        }
                                    }
                                    layer.shapes.forEach { sh ->
                                        if (sh.fillArgb != 0L) {
                                            paint.style = android.graphics.Paint.Style.FILL
                                            paint.color = sh.fillArgb.toInt()
                                            paint.alpha = (android.graphics.Color.alpha(sh.fillArgb.toInt()) * la / 255)
                                            val rect = android.graphics.RectF(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height)
                                            when (sh.kind) {
                                                ShapeKind2D.RECTANGLE -> canvas.drawRoundRect(rect, sh.cornerRadius, sh.cornerRadius, paint)
                                                ShapeKind2D.ELLIPSE -> canvas.drawOval(rect, paint)
                                                ShapeKind2D.LINE -> canvas.drawLine(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height, paint)
                                                else -> canvas.drawRect(rect, paint)
                                            }
                                        }
                                        if (sh.strokeWidth > 0f && sh.strokeArgb != 0L) {
                                            paint.style = android.graphics.Paint.Style.STROKE
                                            paint.strokeWidth = sh.strokeWidth
                                            paint.color = sh.strokeArgb.toInt()
                                            paint.alpha = (android.graphics.Color.alpha(sh.strokeArgb.toInt()) * la / 255)
                                            val rect = android.graphics.RectF(sh.x, sh.y, sh.x + sh.width, sh.y + sh.height)
                                            if (sh.kind == ShapeKind2D.ELLIPSE) canvas.drawOval(rect, paint)
                                            else canvas.drawRoundRect(rect, sh.cornerRadius, sh.cornerRadius, paint)
                                        }
                                    }
                                    layer.strokes.forEach { st ->
                                        if (st.points.size >= 2) {
                                            paint.style = android.graphics.Paint.Style.STROKE
                                            paint.strokeCap = android.graphics.Paint.Cap.ROUND
                                            paint.strokeJoin = android.graphics.Paint.Join.ROUND
                                            paint.strokeWidth = st.width
                                            if (st.isEraser) {
                                                paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                                                paint.color = android.graphics.Color.TRANSPARENT
                                            } else {
                                                paint.xfermode = null
                                                paint.color = st.colorArgb.toInt()
                                                paint.alpha = (st.opacity * la).toInt().coerceIn(0, 255)
                                            }
                                            val path = android.graphics.Path()
                                            path.moveTo(st.points.first().x, st.points.first().y)
                                            for (pIdx in 1 until st.points.size) {
                                                path.lineTo(st.points[pIdx].x, st.points[pIdx].y)
                                            }
                                            canvas.drawPath(path, paint)
                                            paint.xfermode = null
                                        }
                                    }
                                    layer.texts.forEach { tx ->
                                        paint.style = android.graphics.Paint.Style.FILL
                                        paint.color = tx.colorArgb.toInt()
                                        paint.alpha = la
                                        paint.textSize = tx.fontSizeSp
                                        canvas.drawText(tx.text, tx.x, tx.y + tx.fontSizeSp, paint)
                                    }
                                }
                                canvas.restore()
                                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                            } finally {
                                bmp.recycle()
                            }
                        }
                    } ?: error("Could not open destination stream.")
                }
            }.onSuccess {
                _exportState.update {
                    it.copy(isExporting = false, statusMessage = "Exported ${cur.selectedFormat.extension.uppercase()} file locally.")
                }
            }.onFailure { err ->
                _exportState.update {
                    it.copy(isExporting = false, statusMessage = "Export failed: ${err.localizedMessage ?: "I/O error"}")
                }
            }
        }
    }

    // Settings Mutations (S-15)
    fun updateSetting(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsRepository.updateSettings(transform, settings.value)
        }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsRepository.resetAllSettings()
        }
    }
}
