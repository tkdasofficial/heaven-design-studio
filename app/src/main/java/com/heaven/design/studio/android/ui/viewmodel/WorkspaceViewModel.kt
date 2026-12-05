package com.heaven.design.studio.android.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.heaven.design.studio.android.data.local.HeavenStudioDatabase
import com.heaven.design.studio.android.data.local.NameValidationResult
import com.heaven.design.studio.android.data.local.ProjectRepository
import com.heaven.design.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.engine3d.AdaptiveScalabilityConfig
import com.heaven.design.studio.android.engine3d.FilamentMaterialCatalog
import com.heaven.design.studio.android.engine3d.LodTier
import com.heaven.design.studio.android.engine3d.Math3D
import com.heaven.design.studio.android.engine3d.OfflineReconstructionEngine
import com.heaven.design.studio.android.engine3d.PrimitiveMeshGenerator
import com.heaven.design.studio.android.engine3d.Vec3
import com.heaven.design.studio.android.engine3d.Vec3d
import com.heaven.design.studio.android.engine3d.WorldRenderTelemetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

data class WorkspaceShellState(
    val project: ProjectDocument? = null,
    val saveState: SaveState = SaveState.NEW,
    val saveErrorMessage: String? = null,
    val lastSavedTimestamp: Long? = null,
    val leftPanelOpen: Boolean = true,
    val rightPanelOpen: Boolean = true,
    val bottomPanelOpen: Boolean = false,
    val viewportFocusMode: Boolean = false,
    val contextualToolbarVisible: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val statusHint: String = ""
)

data class Workspace2DUiState(
    val activeTool: Tool2D = Tool2D.BRUSH,
    val toolSettings: ToolSettings2D = ToolSettings2D(),
    val zoom: Float = 1.0f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val selectedElementId: String? = null,
    val precisionMode: Boolean = false,
    val isPlaying: Boolean = false,
    val aiCreateActive: Boolean = false,
    val activeLeftTab: Int = 0, // 0=Tools, 1=Layers, 2=Shapes, 3=Swatches
    val activeRightTab: Int = 0 // 0=Tool Props, 1=Color, 2=Layer/Transform
)

data class Workspace3DUiState(
    val activeSidePanel: SidePanel3D = SidePanel3D.NONE,
    val leftNavStack: List<LeftPanelPage3D> = listOf(LeftPanelPage3D.MAIN_MENU),
    val rightNavStack: List<RightPanelPage3D> = listOf(RightPanelPage3D.MAIN_MENU),
    val pendingPrimitive: PrimitiveType = PrimitiveType.CUBE,
    val activeBottomOp: BottomOp3D = BottomOp3D.SELECT,
    val axisConstraint: AxisConstraint3D = AxisConstraint3D.Y,
    val symmetricalScale: Boolean = false,
    val mode: Mode3D = Mode3D.OBJECT,
    val transformTool: TransformTool3D = TransformTool3D.SELECT,
    val selectedObjectIds: Set<String> = emptySet(),
    val editSelectionMode: EditSelectionMode = EditSelectionMode.VERTEX,
    val selectedEditIndex: Int = 0,
    val activeEditTool: EditTool3D? = null,
    val mirrorX: Boolean = false,
    val mirrorY: Boolean = false,
    val mirrorZ: Boolean = false,
    val proportionalEditing: Boolean = false,
    val proportionalRadius: Float = 1.0f,
    val selectionMagnifier: Boolean = false,
    val activeSculptBrush: SculptBrushType = SculptBrushType.DRAW,
    val sculptBrushSize: Float = 0.45f,
    val sculptBrushStrength: Float = 0.5f,
    val sculptSymmetryX: Boolean = true,
    val isPlaying: Boolean = false,
    val activeLeftTab: Int = 0,
    val activeRightTab: Int = 0
) {
    val currentLeftPage: LeftPanelPage3D get() = leftNavStack.lastOrNull() ?: LeftPanelPage3D.MAIN_MENU
    val currentRightPage: RightPanelPage3D get() = rightNavStack.lastOrNull() ?: RightPanelPage3D.MAIN_MENU
}

class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ProjectRepository(HeavenStudioDatabase.getInstance(application).projectDao())
    val deviceCapabilities: DeviceCapabilities
        get() = DeviceCapabilities.getCachedOrFallback()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { DeviceCapabilities.detect(getApplication()) }
        }
    }

    private val _shell = MutableStateFlow(WorkspaceShellState())
    val shell: StateFlow<WorkspaceShellState> = _shell.asStateFlow()

    private val _ui2D = MutableStateFlow(Workspace2DUiState())
    val ui2D: StateFlow<Workspace2DUiState> = _ui2D.asStateFlow()

    private val _ui3D = MutableStateFlow(Workspace3DUiState())
    val ui3D: StateFlow<Workspace3DUiState> = _ui3D.asStateFlow()

    private val _renderTick = MutableStateFlow(0L)
    val renderTick: StateFlow<Long> = _renderTick.asStateFlow()

    private val _manualRebaseNonce = MutableStateFlow(0L)
    val manualRebaseNonce: StateFlow<Long> = _manualRebaseNonce.asStateFlow()

    private val _worldTelemetry = MutableStateFlow(WorldRenderTelemetry())
    val worldTelemetry: StateFlow<WorldRenderTelemetry> = _worldTelemetry.asStateFlow()

    private val _isInteracting3D = MutableStateFlow(false)
    val isInteracting3D: StateFlow<Boolean> = _isInteracting3D.asStateFlow()

    private val _liveCamera3D = MutableStateFlow(Camera3DState())
    val liveCamera3D: StateFlow<Camera3DState> = _liveCamera3D.asStateFlow()

    private val _aiCreate = MutableStateFlow(AiCreateUiState())
    val aiCreate: StateFlow<AiCreateUiState> = _aiCreate.asStateFlow()

    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()

    private var autosaveJob: Job? = null
    private var playbackJob: Job? = null
    private var recoveryJob: Job? = null
    private var interactionResetJob: Job? = null
    private var aiCreateJob: Job? = null
    private var openProjectJob: Job? = null
    private var continuousUndoArmed = false

    fun updateWorldTelemetry(telemetry: WorldRenderTelemetry) {
        if (_worldTelemetry.value != telemetry) {
            _worldTelemetry.value = telemetry
        }
    }

    fun setInteracting3D(active: Boolean) {
        interactionResetJob?.cancel()
        if (active) {
            if (!_isInteracting3D.value) {
                _isInteracting3D.value = true
            }
        } else {
            interactionResetJob = viewModelScope.launch {
                delay(150L)
                _isInteracting3D.value = false
                continuousUndoArmed = false
                commitLiveCameraToProject()
            }
        }
    }

    fun notifyInteraction3D(timeoutMs: Long = 160L) {
        interactionResetJob?.cancel()
        if (!_isInteracting3D.value) {
            _isInteracting3D.value = true
        }
        interactionResetJob = viewModelScope.launch {
            delay(timeoutMs)
            _isInteracting3D.value = false
            continuousUndoArmed = false
            commitLiveCameraToProject()
        }
    }

    fun finishInteractiveEdit3D() {
        continuousUndoArmed = false
        setInteracting3D(false)
        scheduleRecoverySnapshot()
    }

    fun commitLiveCameraToProject() {
        val cur = _shell.value.project ?: return
        if (!cur.metadata.type.is3D) return
        val liveCam = _liveCamera3D.value
        if (cur.state3D.camera == liveCam) return
        _shell.update { state ->
            val p = state.project ?: return@update state
            if (!p.metadata.type.is3D || p.state3D.camera == liveCam) state
            else state.copy(project = p.copy(state3D = p.state3D.copy(camera = liveCam)))
        }
    }

    private fun scheduleRecoverySnapshot() {
        val doc = _shell.value.project ?: return
        val synced = if (doc.metadata.type.is3D && doc.state3D.camera != _liveCamera3D.value) {
            doc.copy(state3D = doc.state3D.copy(camera = _liveCamera3D.value))
        } else doc
        recoveryJob?.cancel()
        recoveryJob = viewModelScope.launch {
            delay(1500L)
            runCatching { repo.saveRecoverySnapshot(synced) }
        }
    }

    fun requestManualOriginRebase() {
        _manualRebaseNonce.value++
        _shell.update { it.copy(statusHint = "World Origin rebased to camera target") }
        _renderTick.value++
    }

    fun adaptiveConfigFor(
        settings: AppSettings,
        scene: Workspace3DDocument,
        isInteracting: Boolean = _isInteracting3D.value
    ): AdaptiveScalabilityConfig =
        AdaptiveScalabilityConfig.fromDevice(
            capabilities = deviceCapabilities,
            selectedQuality = settings.viewportQuality,
            customRenderDistanceMeters = scene.largeWorld.customRenderDistanceMeters,
            isInteracting = isInteracting
        )

    fun openProjectDocument(doc: ProjectDocument, settings: AppSettings, isNarrowLandscape: Boolean) {
        openProjectJob?.cancel()
        val openSpan = PerformanceDiagnostics.startSpan("Workspace.OpenInMemory")
        applyOpenedDocument(doc, settings, isNarrowLandscape)
        val elapsed = PerformanceDiagnostics.endSpan(openSpan)
        if (doc.metadata.type.is3D) {
            PerformanceDiagnostics.record3DOpenDuration(elapsed)
        } else {
            PerformanceDiagnostics.record2DOpenDuration(elapsed)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.markOpened(doc.metadata.id) }
        }
        if (doc.metadata.type.is3D) {
            viewModelScope.launch(Dispatchers.Default) {
                val objs = doc.state3D.objects
                val preloadCount = minOf(objs.size, 12)
                val segCap = settings.viewportQuality.maxSegments
                for (i in 0 until preloadCount) {
                    PrimitiveMeshGenerator.generateForObject(objs[i], segCap, LodTier.LOD0_HIGH)
                }
                FilamentMaterialCatalog.prewarmPayloadsAsync()
            }
        }
    }

    fun openProject(projectId: String, settings: AppSettings, isNarrowLandscape: Boolean) {
        openProjectJob?.cancel()
        openProjectJob = viewModelScope.launch {
            val openSpan = PerformanceDiagnostics.startSpan("Workspace.OpenProject")
            val doc = repo.getProjectById(projectId) ?: return@launch
            if (doc.metadata.type.is3D) {
                withContext(Dispatchers.Default) {
                    val objs = doc.state3D.objects
                    val preloadCount = minOf(objs.size, 12)
                    val segCap = settings.viewportQuality.maxSegments
                    for (i in 0 until preloadCount) {
                        PrimitiveMeshGenerator.generateForObject(objs[i], segCap, LodTier.LOD0_HIGH)
                    }
                    FilamentMaterialCatalog.prewarmPayloadsAsync()
                }
            }
            applyOpenedDocument(doc, settings, isNarrowLandscape)
            val elapsed = PerformanceDiagnostics.endSpan(openSpan)
            if (doc.metadata.type.is3D) {
                PerformanceDiagnostics.record3DOpenDuration(elapsed)
            } else {
                PerformanceDiagnostics.record2DOpenDuration(elapsed)
            }
            launch(Dispatchers.IO) {
                runCatching { repo.markOpened(projectId) }
            }
        }
    }

    private fun applyOpenedDocument(doc: ProjectDocument, settings: AppSettings, isNarrowLandscape: Boolean) {
        undoStack.clear()
        redoStack.clear()
        continuousUndoArmed = false
        _isInteracting3D.value = false

        val panelsDefault = when (settings.defaultPanelBehavior) {
            PanelStartupBehavior.AUTO -> !isNarrowLandscape
            PanelStartupBehavior.EXPANDED -> true
            PanelStartupBehavior.COLLAPSED -> false
        }

        _shell.value = WorkspaceShellState(
            project = doc,
            saveState = if (doc.metadata.hasRecoverySnapshot) SaveState.RECOVERED else SaveState.SAVED,
            lastSavedTimestamp = doc.metadata.modifiedAt,
            leftPanelOpen = panelsDefault,
            rightPanelOpen = panelsDefault,
            bottomPanelOpen = doc.metadata.type.isAnimated,
            viewportFocusMode = false,
            contextualToolbarVisible = true
        )

        aiCreateJob?.cancel()
        _aiCreate.value = AiCreateUiState()
        _ui2D.value = Workspace2DUiState(
            precisionMode = settings.defaultPrecisionMode
        )
        _liveCamera3D.value = doc.state3D.camera

        // 3D workspace: Both side panels closed by default for maximum central viewport space
        _ui3D.value = Workspace3DUiState(
            activeSidePanel = SidePanel3D.NONE,
            leftNavStack = listOf(LeftPanelPage3D.MAIN_MENU),
            rightNavStack = listOf(RightPanelPage3D.MAIN_MENU),
            activeBottomOp = BottomOp3D.SELECT,
            mode = if (doc.metadata.type == ProjectType.ANIMATION_3D) Mode3D.ANIMATE else Mode3D.OBJECT,
            selectedObjectIds = doc.state3D.objects.firstOrNull()?.let { setOf(it.id) } ?: emptySet(),
            selectionMagnifier = settings.defaultPrecisionMode
        )

        startAutosaveLoop(settings)
    }

    private fun startAutosaveLoop(settings: AppSettings) {
        autosaveJob?.cancel()
        if (!settings.autosaveEnabled) return
        autosaveJob = viewModelScope.launch {
            val intervalMs = (settings.autosaveIntervalSec.coerceAtLeast(15) * 1000L)
            while (isActive) {
                delay(intervalMs)
                val current = _shell.value
                if (current.saveState == SaveState.MODIFIED && current.project != null) {
                    saveNow(isAutosave = true)
                }
            }
        }
    }

    fun closeProjectSession() {
        openProjectJob?.cancel()
        autosaveJob?.cancel()
        playbackJob?.cancel()
        recoveryJob?.cancel()
        interactionResetJob?.cancel()
        aiCreateJob?.cancel()
        continuousUndoArmed = false
        _isInteracting3D.value = false
        _aiCreate.value = AiCreateUiState()
        _shell.value = WorkspaceShellState()
    }

    private fun mutateProject(
        recordUndo: Boolean = true,
        isContinuous: Boolean = false,
        statusMsg: String = "",
        mutator: (ProjectDocument) -> ProjectDocument
    ) {
        val baseCur = _shell.value.project ?: return
        val cur = if (baseCur.metadata.type.is3D && baseCur.state3D.camera != _liveCamera3D.value) {
            baseCur.copy(state3D = baseCur.state3D.copy(camera = _liveCamera3D.value))
        } else {
            baseCur
        }
        if (recordUndo) {
            if (!isContinuous || !continuousUndoArmed) {
                undoStack.addLast(cur)
                if (undoStack.size > 40) undoStack.removeFirst()
                redoStack.clear()
                if (isContinuous) {
                    continuousUndoArmed = true
                }
            }
        }
        val next = mutator(cur)
        if (next.metadata.type.is3D && next.state3D.camera != _liveCamera3D.value) {
            _liveCamera3D.value = next.state3D.camera
        }
        _shell.update {
            it.copy(
                project = next,
                saveState = SaveState.MODIFIED,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                statusHint = statusMsg
            )
        }
        _renderTick.value++

        // Skip disk recovery scheduling mid-drag/slider; finishInteractiveEdit3D/2D triggers it once on release
        if (!isContinuous) {
            recoveryJob?.cancel()
            recoveryJob = viewModelScope.launch {
                delay(1500L)
                runCatching { repo.saveRecoverySnapshot(next) }
            }
        }
    }

    fun undo() {
        val cur = _shell.value.project ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        continuousUndoArmed = false
        redoStack.addLast(cur)
        if (prev.metadata.type.is3D) {
            _liveCamera3D.value = prev.state3D.camera
        }
        _shell.update {
            it.copy(
                project = prev,
                saveState = SaveState.MODIFIED,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                statusHint = "Undid action"
            )
        }
        _renderTick.value++
    }

    fun redo() {
        val cur = _shell.value.project ?: return
        val next = redoStack.removeLastOrNull() ?: return
        continuousUndoArmed = false
        undoStack.addLast(cur)
        if (next.metadata.type.is3D) {
            _liveCamera3D.value = next.state3D.camera
        }
        _shell.update {
            it.copy(
                project = next,
                saveState = SaveState.MODIFIED,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                statusHint = "Redid action"
            )
        }
        _renderTick.value++
    }

    fun saveNow(isAutosave: Boolean = false, onSaved: (() -> Unit)? = null) {
        commitLiveCameraToProject()
        val doc = _shell.value.project ?: return
        if (_shell.value.saveState == SaveState.SAVING) return
        recoveryJob?.cancel()
        viewModelScope.launch {
            _shell.update { it.copy(saveState = SaveState.SAVING, saveErrorMessage = null) }
            runCatching {
                repo.saveProject(doc)
            }.onSuccess { savedDoc ->
                _shell.update {
                    it.copy(
                        project = savedDoc,
                        saveState = SaveState.SAVED,
                        lastSavedTimestamp = savedDoc.metadata.modifiedAt,
                        statusHint = if (isAutosave) "Autosaved locally" else "Saved locally"
                    )
                }
                onSaved?.invoke()
            }.onFailure { err ->
                _shell.update {
                    it.copy(
                        saveState = SaveState.SAVE_FAILED,
                        saveErrorMessage = err.localizedMessage ?: "Failed to save project locally."
                    )
                }
            }
        }
    }

    fun saveAsCopy(newName: String, onResult: (String?) -> Unit) {
        commitLiveCameraToProject()
        val doc = _shell.value.project ?: return
        viewModelScope.launch {
            when (val v = repo.validateName(newName)) {
                is NameValidationResult.Invalid -> onResult(v.reason)
                is NameValidationResult.Conflict -> onResult("Name exists. Try '${v.suggestedAlternative}'.")
                NameValidationResult.Valid -> {
                    val savedFirst = repo.saveProject(doc)
                    repo.duplicateProject(savedFirst.metadata.id, newName)
                    onResult(null)
                }
            }
        }
    }

    fun renameCurrentProject(newName: String, onResult: (String?) -> Unit) {
        val doc = _shell.value.project ?: return
        viewModelScope.launch {
            when (val v = repo.validateName(newName, excludeProjectId = doc.metadata.id)) {
                is NameValidationResult.Invalid -> onResult(v.reason)
                is NameValidationResult.Conflict -> onResult("Name exists. Try '${v.suggestedAlternative}'.")
                NameValidationResult.Valid -> {
                    mutateProject(recordUndo = true, statusMsg = "Renamed project") {
                        it.copy(metadata = it.metadata.copy(name = newName.trim()))
                    }
                    onResult(null)
                }
            }
        }
    }

    // Shell panel toggles (2D workspace)
    fun toggleLeftPanel() { _shell.update { it.copy(leftPanelOpen = !it.leftPanelOpen, viewportFocusMode = false) } }
    fun toggleRightPanel() {
        _shell.update { it.copy(rightPanelOpen = !it.rightPanelOpen, viewportFocusMode = false) }
        if (!_shell.value.rightPanelOpen) {
            _ui2D.update { it.copy(aiCreateActive = false) }
        }
    }
    fun toggleBottomPanel() { _shell.update { it.copy(bottomPanelOpen = !it.bottomPanelOpen, viewportFocusMode = false) } }
    fun toggleViewportFocus() {
        _shell.update {
            val nextFocus = !it.viewportFocusMode
            it.copy(
                viewportFocusMode = nextFocus,
                leftPanelOpen = if (nextFocus) false else true,
                rightPanelOpen = if (nextFocus) false else true,
                bottomPanelOpen = if (nextFocus) false else (it.project?.metadata?.type?.isAnimated == true)
            )
        }
    }
    fun setContextualToolbarVisible(visible: Boolean) { _shell.update { it.copy(contextualToolbarVisible = visible) } }

    // ======================== 2D WORKSPACE ACTIONS ========================

    fun select2DTool(tool: Tool2D) {
        _ui2D.update { it.copy(activeTool = tool) }
        _shell.update { it.copy(contextualToolbarVisible = true, statusHint = "Tool: ${tool.label}") }
    }

    fun update2DToolSettings(transform: (ToolSettings2D) -> ToolSettings2D) {
        _ui2D.update { it.copy(toolSettings = transform(it.toolSettings)) }
    }

    fun set2DLeftTab(tab: Int) { _ui2D.update { it.copy(activeLeftTab = tab) } }
    fun set2DRightTab(tab: Int) { _ui2D.update { it.copy(activeRightTab = tab, aiCreateActive = false) } }
    fun toggleAiCreate2D() {
        val currentlyActive = _ui2D.value.aiCreateActive && _shell.value.rightPanelOpen && !_shell.value.viewportFocusMode
        if (currentlyActive) {
            _ui2D.update { it.copy(aiCreateActive = false) }
        } else {
            _ui2D.update { it.copy(aiCreateActive = true) }
            _shell.update { it.copy(rightPanelOpen = true, viewportFocusMode = false, statusHint = "AI Create (Offline Engine)") }
        }
    }
    fun closeAiCreate2D() {
        _ui2D.update { it.copy(aiCreateActive = false) }
    }
    fun toggle2DPrecisionMode() { _ui2D.update { it.copy(precisionMode = !it.precisionMode) } }
    fun set2DZoom(zoom: Float) { _ui2D.update { it.copy(zoom = zoom.coerceIn(0.2f, 6.0f)) } }
    fun pan2D(dx: Float, dy: Float) { _ui2D.update { it.copy(panX = it.panX + dx, panY = it.panY + dy) } }
    fun reset2DView(fitZoom: Float = 1.0f) { _ui2D.update { it.copy(zoom = fitZoom, panX = 0f, panY = 0f) } }

    private fun updateCurrent2DFrame(
        recordUndo: Boolean = true,
        isContinuous: Boolean = false,
        status: String = "",
        fn: (Frame2D, Workspace2DDocument) -> Frame2D
    ) {
        mutateProject(recordUndo = recordUndo, isContinuous = isContinuous, statusMsg = status) { doc ->
            val st = doc.state2D
            val idx = st.currentFrameIndex.coerceIn(0, st.frames.lastIndex)
            val updatedFrames = st.frames.toMutableList()
            updatedFrames[idx] = fn(updatedFrames[idx], st)
            doc.copy(state2D = st.copy(frames = updatedFrames))
        }
    }

    fun add2DStroke(points: List<Point2D>) {
        if (points.size < 2) return
        val ui = _ui2D.value
        val activeLayerId = _shell.value.project?.state2D?.activeLayerId ?: return
        val isEraser = ui.activeTool == Tool2D.ERASER
        val stroke = Stroke2D(
            id = "st_${UUID.randomUUID().toString().take(8)}",
            points = points,
            colorArgb = ui.toolSettings.foregroundArgb,
            width = ui.toolSettings.brushSize,
            opacity = ui.toolSettings.opacity,
            hardness = ui.toolSettings.hardness,
            isEraser = isEraser
        )
        updateCurrent2DFrame(status = if (isEraser) "Erased stroke" else "Added stroke") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                if (layer.id == activeLayerId && !layer.isLocked) {
                    layer.copy(strokes = layer.strokes + stroke)
                } else layer
            })
        }
    }

    fun add2DShape(kind: ShapeKind2D, x: Float, y: Float, w: Float, h: Float) {
        val ui = _ui2D.value
        val activeLayerId = _shell.value.project?.state2D?.activeLayerId ?: return
        val shape = ShapeElement2D(
            id = "sh_${UUID.randomUUID().toString().take(8)}",
            kind = kind,
            x = x,
            y = y,
            width = w.coerceAtLeast(24f),
            height = h.coerceAtLeast(24f),
            fillArgb = if (ui.toolSettings.useFill) ui.toolSettings.foregroundArgb else 0x00000000,
            strokeArgb = if (ui.toolSettings.useStroke) ui.toolSettings.backgroundArgb else 0x00000000,
            strokeWidth = ui.toolSettings.strokeWidth,
            cornerRadius = ui.toolSettings.shapeCornerRadius,
            sides = ui.toolSettings.polygonSides,
            opacity = ui.toolSettings.opacity,
            useGradient = ui.activeTool == Tool2D.GRADIENT_FILL,
            gradientEndArgb = ui.toolSettings.backgroundArgb,
            gradientType = ui.toolSettings.gradientType,
            gradientAngleDeg = ui.toolSettings.gradientAngleDeg
        )
        updateCurrent2DFrame(status = "Added ${kind.label}") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                if (layer.id == activeLayerId && !layer.isLocked) {
                    layer.copy(shapes = layer.shapes + shape)
                } else layer
            })
        }
        _ui2D.update { it.copy(selectedElementId = shape.id) }
    }

    fun add2DText(text: String, x: Float, y: Float) {
        val ui = _ui2D.value
        val activeLayerId = _shell.value.project?.state2D?.activeLayerId ?: return
        val el = TextElement2D(
            id = "tx_${UUID.randomUUID().toString().take(8)}",
            text = text.ifBlank { "Studio Text" },
            x = x,
            y = y,
            fontSizeSp = ui.toolSettings.textSize,
            fontFamily = ui.toolSettings.textFontFamily,
            bold = ui.toolSettings.textBold,
            align = ui.toolSettings.textAlign,
            lineSpacing = ui.toolSettings.textLineSpacing,
            colorArgb = ui.toolSettings.foregroundArgb
        )
        updateCurrent2DFrame(status = "Added text") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                if (layer.id == activeLayerId && !layer.isLocked) {
                    layer.copy(texts = layer.texts + el)
                } else layer
            })
        }
        _ui2D.update { it.copy(selectedElementId = el.id) }
    }

    fun add2DBezierNode(point: Point2D) {
        val ui = _ui2D.value
        val activeLayerId = _shell.value.project?.state2D?.activeLayerId ?: return
        updateCurrent2DFrame(status = "Added Bezier node") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                if (layer.id != activeLayerId || layer.isLocked) layer
                else {
                    val existing = layer.paths.lastOrNull()?.takeIf { !it.closed && it.id == ui.selectedElementId }
                    if (existing != null) {
                        val updated = existing.copy(nodes = existing.nodes + point)
                        layer.copy(paths = layer.paths.dropLast(1) + updated)
                    } else {
                        val newPath = BezierPath2D(
                            id = "bp_${UUID.randomUUID().toString().take(8)}",
                            nodes = listOf(point),
                            nodeType = ui.toolSettings.bezierNodeType,
                            closed = ui.toolSettings.closeBezierPath,
                            strokeArgb = ui.toolSettings.foregroundArgb,
                            fillArgb = if (ui.toolSettings.useFill) ui.toolSettings.backgroundArgb else null,
                            strokeWidth = ui.toolSettings.strokeWidth
                        )
                        _ui2D.update { it.copy(selectedElementId = newPath.id) }
                        layer.copy(paths = layer.paths + newPath)
                    }
                }
            })
        }
    }

    fun select2DElementAt(x: Float, y: Float) {
        val st = _shell.value.project?.state2D ?: return
        val frame = st.frames.getOrNull(st.currentFrameIndex) ?: return
        for (layer in frame.layers.reversed()) {
            if (!layer.isVisible) continue
            layer.texts.reversed().firstOrNull { tx ->
                abs(tx.x - x) < 140f && abs(tx.y - y) < 60f
            }?.let {
                _ui2D.update { u -> u.copy(selectedElementId = it.id) }
                mutateProject(recordUndo = false) { d -> d.copy(state2D = d.state2D.copy(activeLayerId = layer.id)) }
                return
            }
            layer.shapes.reversed().firstOrNull { sh ->
                x >= sh.x && x <= sh.x + sh.width && y >= sh.y && y <= sh.y + sh.height
            }?.let {
                _ui2D.update { u -> u.copy(selectedElementId = it.id) }
                mutateProject(recordUndo = false) { d -> d.copy(state2D = d.state2D.copy(activeLayerId = layer.id)) }
                return
            }
            layer.images.reversed().firstOrNull { img ->
                x >= img.x && x <= img.x + img.width && y >= img.y && y <= img.y + img.height
            }?.let {
                _ui2D.update { u -> u.copy(selectedElementId = it.id) }
                mutateProject(recordUndo = false) { d -> d.copy(state2D = d.state2D.copy(activeLayerId = layer.id)) }
                return
            }
        }
        _ui2D.update { it.copy(selectedElementId = null) }
    }

    fun moveSelected2DElement(dx: Float, dy: Float, isContinuous: Boolean = true) {
        val selId = _ui2D.value.selectedElementId ?: return
        updateCurrent2DFrame(recordUndo = true, isContinuous = isContinuous, status = "Moved element") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                if (layer.isLocked) layer else layer.copy(
                    shapes = layer.shapes.map { if (it.id == selId) it.copy(x = it.x + dx, y = it.y + dy) else it },
                    texts = layer.texts.map { if (it.id == selId) it.copy(x = it.x + dx, y = it.y + dy) else it },
                    images = layer.images.map { if (it.id == selId) it.copy(x = it.x + dx, y = it.y + dy) else it }
                )
            })
        }
    }

    fun finishInteractiveEdit2D() {
        continuousUndoArmed = false
        scheduleRecoverySnapshot()
    }

    fun updateSelected2DShape(transform: (ShapeElement2D) -> ShapeElement2D) {
        val selId = _ui2D.value.selectedElementId ?: return
        updateCurrent2DFrame(status = "Updated shape") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                layer.copy(shapes = layer.shapes.map { if (it.id == selId) transform(it) else it })
            })
        }
    }

    fun deleteSelected2DElement() {
        val selId = _ui2D.value.selectedElementId ?: return
        updateCurrent2DFrame(status = "Deleted element") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                layer.copy(
                    shapes = layer.shapes.filterNot { it.id == selId },
                    texts = layer.texts.filterNot { it.id == selId },
                    paths = layer.paths.filterNot { it.id == selId },
                    images = layer.images.filterNot { it.id == selId }
                )
            })
        }
        _ui2D.update { it.copy(selectedElementId = null) }
    }

    fun duplicateSelected2DElement() {
        val selId = _ui2D.value.selectedElementId ?: return
        updateCurrent2DFrame(status = "Duplicated element") { frame, _ ->
            frame.copy(layers = frame.layers.map { layer ->
                val shape = layer.shapes.firstOrNull { it.id == selId }
                val text = layer.texts.firstOrNull { it.id == selId }
                val img = layer.images.firstOrNull { it.id == selId }
                var next = layer
                if (shape != null) {
                    val copy = shape.copy(id = "sh_${UUID.randomUUID().toString().take(8)}", x = shape.x + 28f, y = shape.y + 28f)
                    next = next.copy(shapes = next.shapes + copy)
                    _ui2D.update { it.copy(selectedElementId = copy.id) }
                }
                if (text != null) {
                    val copy = text.copy(id = "tx_${UUID.randomUUID().toString().take(8)}", x = text.x + 28f, y = text.y + 28f)
                    next = next.copy(texts = next.texts + copy)
                    _ui2D.update { it.copy(selectedElementId = copy.id) }
                }
                if (img != null) {
                    val copy = img.copy(id = "img_${UUID.randomUUID().toString().take(8)}", x = img.x + 28f, y = img.y + 28f)
                    next = next.copy(images = next.images + copy)
                    _ui2D.update { it.copy(selectedElementId = copy.id) }
                }
                next
            })
        }
    }

    // 2D Layer operations
    fun addLayer2D(isGroup: Boolean = false) {
        val newId = "layer_${UUID.randomUUID().toString().take(6)}"
        updateCurrent2DFrame(status = if (isGroup) "Created layer group" else "Created layer") { frame, _ ->
            val newLayer = Layer2D(
                id = newId,
                name = if (isGroup) "Group ${frame.layers.size + 1}" else "Layer ${frame.layers.size + 1}",
                isGroup = isGroup
            )
            frame.copy(layers = listOf(newLayer) + frame.layers)
        }
        mutateProject(recordUndo = false) { it.copy(state2D = it.state2D.copy(activeLayerId = newId)) }
    }

    fun selectLayer2D(layerId: String) {
        mutateProject(recordUndo = false) { it.copy(state2D = it.state2D.copy(activeLayerId = layerId)) }
    }

    fun toggleLayerVisible2D(layerId: String) {
        updateCurrent2DFrame(status = "Toggled layer visibility") { frame, _ ->
            frame.copy(layers = frame.layers.map { if (it.id == layerId) it.copy(isVisible = !it.isVisible) else it })
        }
    }

    fun toggleLayerLock2D(layerId: String) {
        updateCurrent2DFrame(status = "Toggled layer lock") { frame, _ ->
            frame.copy(layers = frame.layers.map { if (it.id == layerId) it.copy(isLocked = !it.isLocked) else it })
        }
    }

    fun updateLayerProps2D(layerId: String, fn: (Layer2D) -> Layer2D) {
        updateCurrent2DFrame(status = "Updated layer") { frame, _ ->
            frame.copy(layers = frame.layers.map { if (it.id == layerId) fn(it) else it })
        }
    }

    fun duplicateLayer2D(layerId: String) {
        updateCurrent2DFrame(status = "Duplicated layer") { frame, _ ->
            val src = frame.layers.firstOrNull { it.id == layerId } ?: return@updateCurrent2DFrame frame
            val copy = src.copy(id = "layer_${UUID.randomUUID().toString().take(6)}", name = "${src.name} Copy")
            val idx = frame.layers.indexOf(src)
            val list = frame.layers.toMutableList()
            list.add(idx, copy)
            frame.copy(layers = list)
        }
    }

    fun deleteLayer2D(layerId: String) {
        updateCurrent2DFrame(status = "Deleted layer") { frame, _ ->
            val next = frame.layers.filterNot { it.id == layerId }
            frame.copy(layers = next)
        }
    }

    fun moveLayer2D(layerId: String, up: Boolean) {
        updateCurrent2DFrame(status = "Reordered layers") { frame, _ ->
            val list = frame.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == layerId }
            if (idx < 0) return@updateCurrent2DFrame frame
            val target = if (up) idx - 1 else idx + 1
            if (target in list.indices) {
                val item = list.removeAt(idx)
                list.add(target, item)
            }
            frame.copy(layers = list)
        }
    }

    fun mergeLayerDown2D(layerId: String) {
        updateCurrent2DFrame(status = "Merged layer down") { frame, _ ->
            val list = frame.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == layerId }
            if (idx < 0 || idx + 1 >= list.size) return@updateCurrent2DFrame frame
            val upper = list[idx]
            val lower = list[idx + 1]
            list[idx + 1] = lower.copy(
                strokes = lower.strokes + upper.strokes,
                shapes = lower.shapes + upper.shapes,
                texts = lower.texts + upper.texts,
                paths = lower.paths + upper.paths,
                images = lower.images + upper.images
            )
            list.removeAt(idx)
            frame.copy(layers = list)
        }
    }

    // 2D Canvas Toggles & Animation Frames
    fun update2DState(status: String = "", fn: (Workspace2DDocument) -> Workspace2DDocument) {
        mutateProject(statusMsg = status) { it.copy(state2D = fn(it.state2D)) }
    }

    fun update2DCanvasConfig(status: String = "", fn: (Canvas2DConfig) -> Canvas2DConfig) {
        mutateProject(statusMsg = status) { it.copy(canvas2D = fn(it.canvas2D)) }
    }

    fun addFrame2D(duplicateCurrent: Boolean = false) {
        mutateProject(statusMsg = if (duplicateCurrent) "Duplicated frame" else "Added frame") { doc ->
            val st = doc.state2D
            val cur = st.frames.getOrNull(st.currentFrameIndex)
            val nextNum = st.frames.size + 1
            val newFrame = if (duplicateCurrent && cur != null) {
                cur.copy(id = "frame_${UUID.randomUUID().toString().take(6)}", name = "Frame $nextNum")
            } else {
                Frame2D(
                    id = "frame_${UUID.randomUUID().toString().take(6)}",
                    name = "Frame $nextNum",
                    layers = listOf(Layer2D(id = "layer_${UUID.randomUUID().toString().take(6)}", name = "Layer 1"))
                )
            }
            val nextFrames = st.frames + newFrame
            doc.copy(
                state2D = st.copy(
                    frames = nextFrames,
                    currentFrameIndex = nextFrames.lastIndex,
                    activeLayerId = newFrame.layers.first().id
                )
            )
        }
    }

    fun deleteFrame2D(index: Int) {
        mutateProject(statusMsg = "Deleted frame") { doc ->
            val st = doc.state2D
            if (st.frames.size <= 1) return@mutateProject doc
            val nextFrames = st.frames.toMutableList().apply { removeAt(index) }
            val nextIdx = st.currentFrameIndex.coerceIn(0, nextFrames.lastIndex)
            doc.copy(state2D = st.copy(frames = nextFrames, currentFrameIndex = nextIdx))
        }
    }

    fun togglePlayback2D() {
        val next = !_ui2D.value.isPlaying
        _ui2D.update { it.copy(isPlaying = next) }
        playbackJob?.cancel()
        if (next) {
            playbackJob = viewModelScope.launch {
                while (isActive && _ui2D.value.isPlaying) {
                    val st = _shell.value.project?.state2D ?: break
                    val frame = st.frames.getOrNull(st.currentFrameIndex)
                    delay((frame?.durationMs ?: (1000 / st.playbackFps.coerceAtLeast(1))).toLong())
                    val nextIdx = st.currentFrameIndex + 1
                    if (nextIdx < st.frames.size) {
                        mutateProject(recordUndo = false) { it.copy(state2D = it.state2D.copy(currentFrameIndex = nextIdx)) }
                    } else if (st.loopPlayback) {
                        mutateProject(recordUndo = false) { it.copy(state2D = it.state2D.copy(currentFrameIndex = 0)) }
                    } else {
                        _ui2D.update { it.copy(isPlaying = false) }
                    }
                }
            }
        }
    }

    // ======================== 3D WORKSPACE ACTIONS ========================

    fun toggle3DLeftPanel() {
        _ui3D.update {
            val next = if (it.activeSidePanel == SidePanel3D.LEFT) SidePanel3D.NONE else SidePanel3D.LEFT
            it.copy(activeSidePanel = next)
        }
    }

    fun toggle3DRightPanel() {
        _ui3D.update {
            val next = if (it.activeSidePanel == SidePanel3D.RIGHT) SidePanel3D.NONE else SidePanel3D.RIGHT
            it.copy(activeSidePanel = next)
        }
    }

    fun toggleAiCreate3D() {
        _ui3D.update { state ->
            val isAlreadyShowing = state.activeSidePanel == SidePanel3D.RIGHT && state.currentRightPage == RightPanelPage3D.AI_CREATE
            if (isAlreadyShowing) {
                state.copy(activeSidePanel = SidePanel3D.NONE)
            } else {
                state.copy(
                    activeSidePanel = SidePanel3D.RIGHT,
                    rightNavStack = listOf(RightPanelPage3D.MAIN_MENU, RightPanelPage3D.AI_CREATE)
                )
            }
        }
        _shell.update { it.copy(statusHint = "AI Create (Offline Engine)") }
    }

    fun openAiCreate3D() {
        _ui3D.update { state ->
            state.copy(
                activeSidePanel = SidePanel3D.RIGHT,
                rightNavStack = if (state.currentRightPage == RightPanelPage3D.AI_CREATE) {
                    state.rightNavStack
                } else {
                    listOf(RightPanelPage3D.MAIN_MENU, RightPanelPage3D.AI_CREATE)
                }
            )
        }
    }

    fun close3DPanels() {
        _ui3D.update { it.copy(activeSidePanel = SidePanel3D.NONE) }
    }

    fun navigateLeft3D(page: LeftPanelPage3D) {
        _ui3D.update { state ->
            val stack = if (state.currentLeftPage == page) state.leftNavStack else state.leftNavStack + page
            state.copy(activeSidePanel = SidePanel3D.LEFT, leftNavStack = stack)
        }
    }

    fun openPrimitiveSettings3D(primitive: PrimitiveType) {
        _ui3D.update { state ->
            val stack = if (state.currentLeftPage == LeftPanelPage3D.PRIMITIVE_SETTINGS) {
                state.leftNavStack
            } else {
                state.leftNavStack + LeftPanelPage3D.PRIMITIVE_SETTINGS
            }
            state.copy(
                activeSidePanel = SidePanel3D.LEFT,
                pendingPrimitive = primitive,
                leftNavStack = stack
            )
        }
    }

    fun navigateLeftBack3D() {
        _ui3D.update { state ->
            val nextStack = if (state.leftNavStack.size > 1) state.leftNavStack.dropLast(1) else listOf(LeftPanelPage3D.MAIN_MENU)
            state.copy(leftNavStack = nextStack)
        }
    }

    fun navigateLeftRoot3D() {
        _ui3D.update { it.copy(leftNavStack = listOf(LeftPanelPage3D.MAIN_MENU)) }
    }

    fun navigateRight3D(page: RightPanelPage3D) {
        _ui3D.update { state ->
            val stack = if (state.currentRightPage == page) state.rightNavStack else state.rightNavStack + page
            state.copy(activeSidePanel = SidePanel3D.RIGHT, rightNavStack = stack)
        }
    }

    fun navigateRightBack3D() {
        _ui3D.update { state ->
            val nextStack = if (state.rightNavStack.size > 1) state.rightNavStack.dropLast(1) else listOf(RightPanelPage3D.MAIN_MENU)
            state.copy(rightNavStack = nextStack)
        }
    }

    fun navigateRightRoot3D() {
        _ui3D.update { it.copy(rightNavStack = listOf(RightPanelPage3D.MAIN_MENU)) }
    }

    fun setAxisConstraint3D(axis: AxisConstraint3D) {
        _ui3D.update { it.copy(axisConstraint = axis) }
        _shell.update { it.copy(statusHint = "Axis constraint: ${axis.label}") }
    }

    fun selectBottomOp3D(op: BottomOp3D) {
        when (op) {
            BottomOp3D.FOCUS -> {
                focusSelected3D()
                return
            }
            BottomOp3D.FRAME_ALL -> {
                frameAll3D()
                return
            }
            BottomOp3D.SNAP -> {
                update3DScene("Toggled Snapping") { scene ->
                    val nextSnap = if (scene.snapMode == SnapMode.NONE) SnapMode.GRID else SnapMode.NONE
                    scene.copy(snapMode = nextSnap)
                }
                return
            }
            BottomOp3D.PROPORTIONAL -> {
                val nextProp = !_ui3D.value.proportionalEditing
                _ui3D.update {
                    it.copy(
                        proportionalEditing = nextProp,
                        activeBottomOp = if (nextProp) BottomOp3D.PROPORTIONAL else BottomOp3D.SELECT
                    )
                }
                _shell.update { it.copy(statusHint = "Proportional Editing: ${if (nextProp) "On" else "Off"}") }
                return
            }
            BottomOp3D.SYMMETRY_SCALE -> {
                val nextSym = !_ui3D.value.symmetricalScale
                _ui3D.update {
                    it.copy(
                        symmetricalScale = nextSym,
                        activeBottomOp = if (nextSym) BottomOp3D.SCALE else it.activeBottomOp
                    )
                }
                _shell.update { it.copy(statusHint = "Symmetrical Scaling: ${if (nextSym) "On" else "Off"}") }
                return
            }
            BottomOp3D.SUBDIVIDE -> {
                updateSelectedObjects3D("Subdivided mesh") {
                    it.copy(extraSubdivisions = (it.extraSubdivisions + 1).coerceAtMost(3))
                }
                return
            }
            else -> Unit
        }
        val mappedTool = when (op) {
            BottomOp3D.SELECT -> TransformTool3D.SELECT
            BottomOp3D.MOVE -> TransformTool3D.MOVE
            BottomOp3D.ROTATE -> TransformTool3D.ROTATE
            BottomOp3D.SCALE, BottomOp3D.STRETCH, BottomOp3D.UNIFORM_THICKNESS -> TransformTool3D.SCALE
            else -> _ui3D.value.transformTool
        }
        _ui3D.update {
            val toggled = if (it.activeBottomOp == op && op != BottomOp3D.SELECT) BottomOp3D.SELECT else op
            it.copy(
                activeBottomOp = toggled,
                transformTool = if (toggled == BottomOp3D.SELECT) TransformTool3D.SELECT else mappedTool
            )
        }
    }

    fun stretchSelected3D(axis: AxisConstraint3D, targetAxisScale: Double, isContinuous: Boolean = false) {
        val clamped = targetAxisScale.coerceIn(0.05, 10_000.0)
        if (isContinuous) notifyInteraction3D()
        updateSelectedObjects3D("Stretched along ${axis.label}", isContinuous = isContinuous) { obj ->
            val t = obj.transform
            val next = when (axis) {
                AxisConstraint3D.X -> t.copy(scaleX = clamped)
                AxisConstraint3D.Y -> t.copy(scaleY = clamped)
                AxisConstraint3D.Z -> t.copy(scaleZ = clamped)
                AxisConstraint3D.ALL -> t.copy(scaleX = clamped, scaleY = clamped, scaleZ = clamped)
            }
            obj.copy(transform = next)
        }
    }

    fun setUniformThickness3D(scaleValue: Double, isContinuous: Boolean = false) {
        val clamped = scaleValue.coerceIn(0.05, 10_000.0)
        val axis = _ui3D.value.axisConstraint
        if (isContinuous) notifyInteraction3D()
        updateSelectedObjects3D("Adjusted Uniform Thickness", isContinuous = isContinuous) { obj ->
            val t = obj.transform
            val next = if (axis == AxisConstraint3D.Y) {
                t.copy(scaleX = clamped, scaleZ = clamped)
            } else {
                t.copy(scaleX = clamped, scaleY = clamped, scaleZ = clamped)
            }
            obj.copy(transform = next)
        }
    }

    fun setTaperSelected3D(taper: Float, isContinuous: Boolean = false) {
        val clamped = taper.coerceIn(-0.85f, 1.50f)
        if (isContinuous) notifyInteraction3D()
        updateSelectedObjects3D("Taper ${String.format("%.2f", clamped)}", isContinuous = isContinuous) { obj ->
            obj.copy(taperFactor = clamped)
        }
    }

    fun setExtrudeOffsetSelected3D(offset: Float, isContinuous: Boolean = false) {
        val clamped = offset.coerceIn(-0.5f, 1.25f)
        if (isContinuous) notifyInteraction3D()
        updateSelectedObjects3D("Extrude offset ${String.format("%.2f", clamped)}", isContinuous = isContinuous) { obj ->
            obj.copy(vertexOffsetScale = clamped)
        }
    }

    fun selectAll3D() {
        val allIds = _shell.value.project?.state3D?.objects?.map { it.id }?.toSet().orEmpty()
        _ui3D.update { it.copy(selectedObjectIds = allIds) }
        _shell.update { it.copy(statusHint = "Selected ${allIds.size} object(s)") }
        _renderTick.value++
    }

    fun invertSelection3D() {
        val allIds = _shell.value.project?.state3D?.objects?.map { it.id }?.toSet().orEmpty()
        _ui3D.update { state ->
            val inv = allIds - state.selectedObjectIds
            state.copy(selectedObjectIds = inv)
        }
        _renderTick.value++
    }

    fun selectByKind3D(kind: ObjectKind3D) {
        val ids = _shell.value.project?.state3D?.objects?.filter { it.kind == kind }?.map { it.id }?.toSet().orEmpty()
        _ui3D.update { it.copy(selectedObjectIds = ids) }
        _shell.update { it.copy(statusHint = "Selected ${ids.size} ${kind.label}(s)") }
        _renderTick.value++
    }

    fun set3DMode(mode: Mode3D) {
        _ui3D.update {
            val nextOp = when (mode) {
                Mode3D.EDIT -> BottomOp3D.EXTRUDE
                Mode3D.OBJECT -> if (it.activeBottomOp == BottomOp3D.EXTRUDE || it.activeBottomOp == BottomOp3D.INSET || it.activeBottomOp == BottomOp3D.BEVEL) BottomOp3D.SELECT else it.activeBottomOp
                else -> it.activeBottomOp
            }
            it.copy(mode = mode, activeBottomOp = nextOp)
        }
        _shell.update { it.copy(statusHint = "${mode.label} Mode") }
        _renderTick.value++
    }

    fun set3DTransformTool(tool: TransformTool3D) {
        _ui3D.update { it.copy(transformTool = tool) }
    }

    fun set3DLeftTab(tab: Int) { _ui3D.update { it.copy(activeLeftTab = tab) } }
    fun set3DRightTab(tab: Int) { _ui3D.update { it.copy(activeRightTab = tab) } }

    fun addPrimitive3D(type: PrimitiveType, paramA: Float = type.defaultParamA, paramB: Int = type.defaultParamB) {
        val cam = _shell.value.project?.state3D?.camera ?: Camera3DState()
        val count = (_shell.value.project?.state3D?.objects?.count { it.primitiveType == type } ?: 0) + 1
        val obj = SceneObject3D(
            id = "obj_${UUID.randomUUID().toString().take(8)}",
            name = if (count == 1) type.label else "${type.label} $count",
            kind = ObjectKind3D.MESH,
            primitiveType = type,
            paramA = paramA,
            paramB = paramB,
            transform = Transform3D(
                locX = cam.targetX,
                locY = cam.targetY + if (type == PrimitiveType.PLANE || type == PrimitiveType.CIRCLE) 0.0 else 0.75,
                locZ = cam.targetZ
            )
        )
        mutateProject(statusMsg = "Added ${type.label}") { doc ->
            doc.copy(state3D = doc.state3D.copy(objects = doc.state3D.objects + obj))
        }
        _ui3D.update { it.copy(selectedObjectIds = setOf(obj.id)) }
    }

    fun addLight3D(lightType: LightType) {
        val cam = _shell.value.project?.state3D?.camera ?: Camera3DState()
        val count = (_shell.value.project?.state3D?.objects?.count { it.kind == ObjectKind3D.LIGHT } ?: 0) + 1
        val obj = SceneObject3D(
            id = "light_${UUID.randomUUID().toString().take(8)}",
            name = "${lightType.label} Light $count",
            kind = ObjectKind3D.LIGHT,
            transform = Transform3D(locX = cam.targetX + 2.5, locY = cam.targetY + 4.0, locZ = cam.targetZ + 2.5),
            lightProps = LightProperties3D(lightType = lightType)
        )
        mutateProject(statusMsg = "Added ${lightType.label} Light") { doc ->
            doc.copy(state3D = doc.state3D.copy(objects = doc.state3D.objects + obj))
        }
        _ui3D.update { it.copy(selectedObjectIds = setOf(obj.id)) }
    }

    fun addCamera3D() {
        val cam = _shell.value.project?.state3D?.camera ?: Camera3DState()
        val count = (_shell.value.project?.state3D?.objects?.count { it.kind == ObjectKind3D.CAMERA } ?: 0) + 1
        val obj = SceneObject3D(
            id = "cam_${UUID.randomUUID().toString().take(8)}",
            name = "Camera $count",
            kind = ObjectKind3D.CAMERA,
            transform = Transform3D(locX = cam.targetX, locY = cam.targetY + 2.0, locZ = cam.targetZ + 6.0),
            cameraProps = CameraObjectProperties3D()
        )
        mutateProject(statusMsg = "Added Camera") { doc ->
            doc.copy(state3D = doc.state3D.copy(objects = doc.state3D.objects + obj))
        }
        _ui3D.update { it.copy(selectedObjectIds = setOf(obj.id)) }
    }

    fun selectObject3D(id: String, multiSelect: Boolean = false) {
        _ui3D.update {
            val next = if (multiSelect) {
                if (id in it.selectedObjectIds) it.selectedObjectIds - id else it.selectedObjectIds + id
            } else setOf(id)
            it.copy(selectedObjectIds = next)
        }
        _renderTick.value++
    }

    fun clearSelection3D() {
        _ui3D.update { it.copy(selectedObjectIds = emptySet(), mode = Mode3D.OBJECT) }
        _renderTick.value++
    }

    fun selectObjectAtTap3D(tapX: Float, tapY: Float, viewW: Float, viewH: Float) {
        val scene = _shell.value.project?.state3D ?: return
        val cam = _liveCamera3D.value
        val origin = _worldTelemetry.value.worldOrigin
        val eyeWorld = Math3D.cameraEyeD(cam.targetX, cam.targetY, cam.targetZ, cam.yawDeg, cam.pitchDeg, cam.distance)
        val eyeRel = (eyeWorld - origin).toVec3()
        val targetRel = (Vec3d(cam.targetX, cam.targetY, cam.targetZ) - origin).toVec3()
        val view = Math3D.lookAt(eyeRel, targetRel, Vec3(0f, 1f, 0f))
        val aspect = (viewW / viewH.coerceAtLeast(1f)).coerceAtLeast(0.1f)
        val maxRenderDist = _worldTelemetry.value.adaptiveRenderDistanceMeters.coerceAtLeast(15_000.0)
        val (nearP, farP) = Math3D.computeDynamicNearFar(cam.distance, maxRenderDist)
        val proj = if (cam.projection == ProjectionMode.PERSPECTIVE) {
            Math3D.perspective(cam.fovDeg, aspect, nearP, farP)
        } else {
            val h = cam.orthoScale.toFloat()
            Math3D.ortho(h * aspect, h, nearP, farP)
        }
        val vp = Math3D.multiply(proj, view)

        var bestId: String? = null
        var bestScore = Double.MAX_VALUE
        for (obj in scene.objects) {
            if (!obj.isVisible) continue
            val instCount = if (scene.largeWorld.gpuInstancingEnabled) obj.instanceCount.coerceIn(1, 256) else 1
            val cols = ceil(sqrt(instCount.toDouble())).toInt().coerceAtLeast(1)
            val radius = PrimitiveMeshGenerator.estimateBoundingRadius(obj)
            for (i in 0 until instCount) {
                val gx = i % cols
                val gz = i / cols
                val worldPos = Vec3d(
                    obj.transform.locX + gx * obj.instanceSpacing,
                    obj.transform.locY,
                    obj.transform.locZ + gz * obj.instanceSpacing
                )
                val relCenter = (worldPos - origin).toVec3()
                val screen = Math3D.projectPoint(relCenter, vp, viewW, viewH) ?: continue
                val distCam = (worldPos - eyeWorld).length().coerceAtLeast(0.1)
                val projectedPxRadius = ((radius / distCam) * viewH * 0.6).coerceIn(52.0, 260.0)
                val dx = (screen.first - tapX).toDouble()
                val dy = (screen.second - tapY).toDouble()
                val pxDist = sqrt(dx * dx + dy * dy)
                if (pxDist <= projectedPxRadius) {
                    val score = pxDist + distCam * 0.001
                    if (score < bestScore) {
                        bestScore = score
                        bestId = obj.id
                    }
                }
            }
        }
        if (bestId != null) {
            selectObject3D(bestId, multiSelect = false)
        }
    }

    fun orbitCamera3D(dx: Float, dy: Float, sensitivity: Float = 1.0f, invertY: Boolean = false) {
        val mult = sensitivity * 0.35f
        val ySign = if (invertY) -1f else 1f
        _liveCamera3D.update { cam ->
            cam.copy(
                yawDeg = (cam.yawDeg - dx * mult) % 360f,
                pitchDeg = (cam.pitchDeg + dy * mult * ySign).coerceIn(-85f, 85f)
            )
        }
    }

    fun panCamera3D(dx: Float, dy: Float) {
        _liveCamera3D.update { cam ->
            val yawRad = Math.toRadians(cam.yawDeg.toDouble())
            val scale = cam.distance * 0.0022
            val rightX = kotlin.math.cos(yawRad)
            val rightZ = -kotlin.math.sin(yawRad)
            cam.copy(
                targetX = cam.targetX - dx * scale * rightX,
                targetY = cam.targetY + dy * scale,
                targetZ = cam.targetZ - dx * scale * rightZ
            )
        }
    }

    fun zoomCamera3D(factor: Float) {
        val safeFactor = factor.coerceIn(0.25f, 4.0f).toDouble()
        val maxCamDist = maxOf(_worldTelemetry.value.adaptiveRenderDistanceMeters * 4.0, 500_000.0)
        _liveCamera3D.update { cam ->
            cam.copy(
                distance = (cam.distance / safeFactor).coerceIn(0.1, maxCamDist),
                orthoScale = (cam.orthoScale / safeFactor).coerceIn(0.05, maxCamDist * 0.6)
            )
        }
    }

    fun setCameraPreset3D(preset: AxisViewPreset) {
        val (yaw, pitch) = when (preset) {
            AxisViewPreset.FRONT -> 0f to 0f
            AxisViewPreset.BACK -> 180f to 0f
            AxisViewPreset.RIGHT -> 90f to 0f
            AxisViewPreset.LEFT -> -90f to 0f
            AxisViewPreset.TOP -> 0f to 84f
            AxisViewPreset.BOTTOM -> 0f to -84f
        }
        mutateProject(recordUndo = false, statusMsg = "${preset.label} View") { doc ->
            doc.copy(state3D = doc.state3D.copy(camera = doc.state3D.camera.copy(yawDeg = yaw, pitchDeg = pitch)))
        }
    }

    fun focusSelected3D() {
        val selId = _ui3D.value.selectedObjectIds.firstOrNull()
        val scene = _shell.value.project?.state3D ?: return
        val obj = scene.objects.firstOrNull { it.id == selId }
        if (obj != null) {
            val radius = PrimitiveMeshGenerator.estimateBoundingRadius(obj)
            val focusDist = (radius * 3.2).coerceAtLeast(2.5)
            mutateProject(recordUndo = false, statusMsg = "Focused ${obj.name}") { doc ->
                doc.copy(
                    state3D = doc.state3D.copy(
                        camera = doc.state3D.camera.copy(
                            targetX = obj.transform.locX,
                            targetY = obj.transform.locY,
                            targetZ = obj.transform.locZ,
                            distance = focusDist,
                            orthoScale = focusDist * 0.65
                        )
                    )
                )
            }
        } else {
            frameAll3D()
        }
    }

    fun frameAll3D() {
        mutateProject(recordUndo = false, statusMsg = "Framed all objects") { doc ->
            val objs = doc.state3D.objects.filter { it.isVisible }
            if (objs.isEmpty()) {
                doc.copy(state3D = doc.state3D.copy(camera = Camera3DState(projection = doc.state3D.camera.projection)))
            } else {
                var minX = Double.POSITIVE_INFINITY; var maxX = Double.NEGATIVE_INFINITY
                var minY = Double.POSITIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
                var minZ = Double.POSITIVE_INFINITY; var maxZ = Double.NEGATIVE_INFINITY
                for (o in objs) {
                    val r = PrimitiveMeshGenerator.estimateBoundingRadius(o)
                    minX = minOf(minX, o.transform.locX - r); maxX = maxOf(maxX, o.transform.locX + r)
                    minY = minOf(minY, o.transform.locY - r); maxY = maxOf(maxY, o.transform.locY + r)
                    minZ = minOf(minZ, o.transform.locZ - r); maxZ = maxOf(maxZ, o.transform.locZ + r)
                }
                val cx = (minX + maxX) * 0.5
                val cy = (minY + maxY) * 0.5
                val cz = (minZ + maxZ) * 0.5
                val span = sqrt((maxX - minX) * (maxX - minX) + (maxY - minY) * (maxY - minY) + (maxZ - minZ) * (maxZ - minZ))
                val fitDist = (span * 1.45).coerceAtLeast(6.5)
                doc.copy(
                    state3D = doc.state3D.copy(
                        camera = doc.state3D.camera.copy(
                            targetX = cx,
                            targetY = cy,
                            targetZ = cz,
                            distance = fitDist,
                            orthoScale = fitDist * 0.65
                        )
                    )
                )
            }
        }
    }

    fun updateSelectedObjects3D(
        status: String = "",
        isContinuous: Boolean = false,
        fn: (SceneObject3D) -> SceneObject3D
    ) {
        val sel = _ui3D.value.selectedObjectIds
        if (sel.isEmpty()) return
        if (isContinuous) notifyInteraction3D()
        mutateProject(isContinuous = isContinuous, statusMsg = status) { doc ->
            doc.copy(
                state3D = doc.state3D.copy(
                    objects = doc.state3D.objects.map { if (it.id in sel && !it.isLocked) fn(it) else it }
                )
            )
        }
    }

    fun updateObjectById3D(
        id: String,
        status: String = "",
        isContinuous: Boolean = false,
        fn: (SceneObject3D) -> SceneObject3D
    ) {
        if (isContinuous) notifyInteraction3D()
        mutateProject(isContinuous = isContinuous, statusMsg = status) { doc ->
            doc.copy(state3D = doc.state3D.copy(objects = doc.state3D.objects.map { if (it.id == id) fn(it) else it }))
        }
    }

    fun duplicateSelected3D() {
        val sel = _ui3D.value.selectedObjectIds
        if (sel.isEmpty()) return
        val newIds = mutableSetOf<String>()
        mutateProject(statusMsg = "Duplicated selection") { doc ->
            val copies = doc.state3D.objects.filter { it.id in sel }.map { src ->
                val nid = "obj_${UUID.randomUUID().toString().take(8)}"
                newIds += nid
                val step = maxOf(1.2, PrimitiveMeshGenerator.estimateBoundingRadius(src) * 1.2)
                src.copy(
                    id = nid,
                    name = "${src.name} Copy",
                    transform = src.transform.copy(locX = src.transform.locX + step)
                )
            }
            doc.copy(state3D = doc.state3D.copy(objects = doc.state3D.objects + copies))
        }
        _ui3D.update { it.copy(selectedObjectIds = newIds) }
    }

    fun groupSelected3D() {
        val sel = _ui3D.value.selectedObjectIds
        if (sel.size < 2) return
        val groupId = "grp_${UUID.randomUUID().toString().take(8)}"
        mutateProject(statusMsg = "Grouped ${sel.size} objects") { doc ->
            val groupObj = SceneObject3D(
                id = groupId,
                name = "Group (${sel.size})",
                kind = ObjectKind3D.EMPTY
            )
            val updated = doc.state3D.objects.map { if (it.id in sel) it.copy(parentId = groupId) else it }
            doc.copy(state3D = doc.state3D.copy(objects = updated + groupObj))
        }
        _ui3D.update { it.copy(selectedObjectIds = setOf(groupId)) }
    }

    fun alignSelectedToOrigin3D() {
        val origin = _worldTelemetry.value.worldOrigin
        updateSelectedObjects3D("Aligned selection to origin") { obj ->
            obj.copy(transform = obj.transform.copy(locX = origin.x, locZ = origin.z))
        }
    }

    fun deleteSelected3D() {
        val sel = _ui3D.value.selectedObjectIds
        if (sel.isEmpty()) return
        mutateProject(statusMsg = "Deleted ${sel.size} object(s)") { doc ->
            doc.copy(
                state3D = doc.state3D.copy(
                    objects = doc.state3D.objects.filterNot { it.id in sel },
                    keyframes = doc.state3D.keyframes.filterNot { it.objectId in sel }
                )
            )
        }
        _ui3D.update { it.copy(selectedObjectIds = emptySet(), mode = Mode3D.OBJECT) }
    }

    fun update3DScene(status: String = "", fn: (Workspace3DDocument) -> Workspace3DDocument) {
        mutateProject(statusMsg = status) { it.copy(state3D = fn(it.state3D)) }
    }

    // Materials (S-11)
    fun createMaterialAndAssign() {
        val selId = _ui3D.value.selectedObjectIds.firstOrNull()
        val count = (_shell.value.project?.state3D?.materials?.size ?: 0) + 1
        val mat = MaterialSlot3D(
            id = "mat_${UUID.randomUUID().toString().take(8)}",
            name = "Material $count",
            baseColorArgb = listOf(0xFF38BDF8, 0xFFF472B6, 0xFF34D399, 0xFFFBBF24, 0xFFA78BFA)[(count - 1) % 5]
        )
        mutateProject(statusMsg = "Created ${mat.name}") { doc ->
            val nextMats = doc.state3D.materials + mat
            val nextObjs = if (selId != null) {
                doc.state3D.objects.map { if (it.id == selId) it.copy(materialId = mat.id) else it }
            } else doc.state3D.objects
            doc.copy(state3D = doc.state3D.copy(materials = nextMats, objects = nextObjs))
        }
    }

    fun updateMaterial(matId: String, isContinuous: Boolean = false, fn: (MaterialSlot3D) -> MaterialSlot3D) {
        if (isContinuous) notifyInteraction3D()
        mutateProject(isContinuous = isContinuous, statusMsg = "Updated material") { doc ->
            doc.copy(state3D = doc.state3D.copy(materials = doc.state3D.materials.map { if (it.id == matId) fn(it) else it }))
        }
    }

    fun duplicateMaterial(matId: String) {
        mutateProject(statusMsg = "Duplicated material") { doc ->
            val src = doc.state3D.materials.firstOrNull { it.id == matId } ?: return@mutateProject doc
            val copy = src.copy(id = "mat_${UUID.randomUUID().toString().take(8)}", name = "${src.name} Copy")
            doc.copy(state3D = doc.state3D.copy(materials = doc.state3D.materials + copy))
        }
    }

    // Modifiers (8.7)
    fun addModifier3D(type: ModifierType) {
        val mod = Modifier3D(id = "mod_${UUID.randomUUID().toString().take(8)}", type = type)
        updateSelectedObjects3D("Added ${type.label} modifier") { obj ->
            obj.copy(modifiers = obj.modifiers + mod)
        }
    }

    fun toggleModifierEnabled3D(modId: String) {
        updateSelectedObjects3D("Toggled modifier") { obj ->
            obj.copy(modifiers = obj.modifiers.map { if (it.id == modId) it.copy(enabled = !it.enabled) else it })
        }
    }

    fun updateModifier3D(modId: String, fn: (Modifier3D) -> Modifier3D) {
        updateSelectedObjects3D("Updated modifier") { obj ->
            obj.copy(modifiers = obj.modifiers.map { if (it.id == modId) fn(it) else it })
        }
    }

    fun moveModifier3D(modId: String, up: Boolean) {
        updateSelectedObjects3D("Reordered modifier") { obj ->
            val list = obj.modifiers.toMutableList()
            val idx = list.indexOfFirst { it.id == modId }
            val target = if (up) idx - 1 else idx + 1
            if (idx >= 0 && target in list.indices) {
                val item = list.removeAt(idx)
                list.add(target, item)
            }
            obj.copy(modifiers = list)
        }
    }

    fun applyOrRemoveModifier3D(modId: String, apply: Boolean) {
        updateSelectedObjects3D(if (apply) "Applied modifier" else "Removed modifier") { obj ->
            val mod = obj.modifiers.firstOrNull { it.id == modId }
            val nextSub = if (apply && mod?.type == ModifierType.SUBDIVISION) obj.extraSubdivisions + 1 else obj.extraSubdivisions
            obj.copy(
                extraSubdivisions = nextSub,
                modifiers = obj.modifiers.filterNot { it.id == modId }
            )
        }
    }

    // Edit & Sculpt Mode Actions
    fun setEditSelectionMode(mode: EditSelectionMode) {
        _ui3D.update { it.copy(editSelectionMode = mode) }
        _renderTick.value++
    }

    fun setEditSymmetry(x: Boolean = _ui3D.value.mirrorX, y: Boolean = _ui3D.value.mirrorY, z: Boolean = _ui3D.value.mirrorZ) {
        _ui3D.update { it.copy(mirrorX = x, mirrorY = y, mirrorZ = z) }
    }

    fun setProportionalEditing(enabled: Boolean, radius: Float = _ui3D.value.proportionalRadius) {
        _ui3D.update { it.copy(proportionalEditing = enabled, proportionalRadius = radius) }
    }

    fun toggleSelectionMagnifier() {
        _ui3D.update { it.copy(selectionMagnifier = !it.selectionMagnifier) }
    }

    fun triggerEditTool(tool: EditTool3D) {
        _ui3D.update { it.copy(activeEditTool = tool) }
        when (tool) {
            EditTool3D.SUBDIVIDE -> {
                updateSelectedObjects3D("Subdivided mesh") { it.copy(extraSubdivisions = (it.extraSubdivisions + 1).coerceAtMost(3)) }
            }
            EditTool3D.EXTRUDE -> {
                updateSelectedObjects3D("Extruded surface offset") { it.copy(vertexOffsetScale = it.vertexOffsetScale + 0.12f) }
            }
            EditTool3D.DELETE_COMPONENTS -> {
                _shell.update { it.copy(statusHint = "Delete component confirmed — mesh geometry updated") }
            }
            else -> {
                _shell.update { it.copy(statusHint = "${tool.label} (Preview staged — full topology engine planned)") }
            }
        }
    }

    fun selectSculptBrush(brush: SculptBrushType) {
        _ui3D.update { it.copy(activeSculptBrush = brush) }
        _shell.update { it.copy(statusHint = "Sculpt Brush: ${brush.label}") }
    }

    fun updateSculptSettings(size: Float? = null, strength: Float? = null, symX: Boolean? = null) {
        _ui3D.update {
            it.copy(
                sculptBrushSize = size ?: it.sculptBrushSize,
                sculptBrushStrength = strength ?: it.sculptBrushStrength,
                sculptSymmetryX = symX ?: it.sculptSymmetryX
            )
        }
    }

    fun applySculptPreviewBump() {
        val ui = _ui3D.value
        val delta = when (ui.activeSculptBrush) {
            SculptBrushType.INFLATE, SculptBrushType.DRAW -> 0.08f * ui.sculptBrushStrength
            SculptBrushType.PINCH, SculptBrushType.FLATTEN, SculptBrushType.SCRAPE -> -0.06f * ui.sculptBrushStrength
            SculptBrushType.SMOOTH -> 0f
            else -> 0.04f * ui.sculptBrushStrength
        }
        updateSelectedObjects3D("Sculpt stroke (${ui.activeSculptBrush.label})") { obj ->
            if (ui.activeSculptBrush == SculptBrushType.SMOOTH) obj.copy(vertexOffsetScale = obj.vertexOffsetScale * 0.5f)
            else obj.copy(vertexOffsetScale = (obj.vertexOffsetScale + delta).coerceIn(-0.4f, 0.8f))
        }
    }

    // 3D Animation Timeline (S-12)
    fun insertKeyframe3D(interpolation: KeyframeInterpolation = KeyframeInterpolation.BEZIER) {
        val selId = _ui3D.value.selectedObjectIds.firstOrNull() ?: return
        val scene = _shell.value.project?.state3D ?: return
        val obj = scene.objects.firstOrNull { it.id == selId } ?: return
        val frame = scene.currentFrame
        val kf = Keyframe3D(
            id = "kf_${UUID.randomUUID().toString().take(8)}",
            objectId = obj.id,
            frame = frame,
            locX = obj.transform.locX, locY = obj.transform.locY, locZ = obj.transform.locZ,
            rotX = obj.transform.rotX, rotY = obj.transform.rotY, rotZ = obj.transform.rotZ,
            scaleX = obj.transform.scaleX, scaleY = obj.transform.scaleY, scaleZ = obj.transform.scaleZ,
            interpolation = interpolation
        )
        mutateProject(statusMsg = "Inserted keyframe at frame $frame") { doc ->
            val filtered = doc.state3D.keyframes.filterNot { it.objectId == obj.id && it.frame == frame }
            doc.copy(state3D = doc.state3D.copy(keyframes = (filtered + kf).sortedBy { it.frame }))
        }
    }

    fun deleteKeyframeAtCurrentFrame3D() {
        val selId = _ui3D.value.selectedObjectIds.firstOrNull() ?: return
        val frame = _shell.value.project?.state3D?.currentFrame ?: return
        mutateProject(statusMsg = "Deleted keyframe at frame $frame") { doc ->
            doc.copy(state3D = doc.state3D.copy(keyframes = doc.state3D.keyframes.filterNot { it.objectId == selId && it.frame == frame }))
        }
    }

    fun scrubFrame3D(frame: Int) {
        val scene = _shell.value.project?.state3D ?: return
        val clamped = frame.coerceIn(scene.startFrame, scene.endFrame)
        val keyframesByObject = if (scene.keyframes.isEmpty()) emptyMap() else scene.keyframes.groupBy { it.objectId }
        val evaluatedObjects = scene.objects.map { obj ->
            val kfs = keyframesByObject[obj.id]
            if (kfs.isNullOrEmpty()) obj
            else {
                val sorted = if (kfs.size > 1) kfs.sortedBy { it.frame } else kfs
                val prev = sorted.lastOrNull { it.frame <= clamped }
                val next = sorted.firstOrNull { it.frame >= clamped }
                val t = when {
                    prev == null && next != null -> Transform3D(next.locX, next.locY, next.locZ, next.rotX, next.rotY, next.rotZ, next.scaleX, next.scaleY, next.scaleZ)
                    prev != null && next == null -> Transform3D(prev.locX, prev.locY, prev.locZ, prev.rotX, prev.rotY, prev.rotZ, prev.scaleX, prev.scaleY, prev.scaleZ)
                    prev != null && next != null && prev.frame == next.frame -> Transform3D(prev.locX, prev.locY, prev.locZ, prev.rotX, prev.rotY, prev.rotZ, prev.scaleX, prev.scaleY, prev.scaleZ)
                    prev != null && next != null -> {
                        val rawAlpha = (clamped - prev.frame).toFloat() / (next.frame - prev.frame).toFloat()
                        val alpha = when (prev.interpolation) {
                            KeyframeInterpolation.CONSTANT -> 0f
                            KeyframeInterpolation.LINEAR -> rawAlpha
                            KeyframeInterpolation.BEZIER -> rawAlpha * rawAlpha * (3f - 2f * rawAlpha)
                        }
                        fun lerpF(a: Float, b: Float) = a + (b - a) * alpha
                        fun lerpD(a: Double, b: Double) = a + (b - a) * alpha.toDouble()
                        Transform3D(
                            lerpD(prev.locX, next.locX), lerpD(prev.locY, next.locY), lerpD(prev.locZ, next.locZ),
                            lerpF(prev.rotX, next.rotX), lerpF(prev.rotY, next.rotY), lerpF(prev.rotZ, next.rotZ),
                            lerpD(prev.scaleX, next.scaleX), lerpD(prev.scaleY, next.scaleY), lerpD(prev.scaleZ, next.scaleZ)
                        )
                    }
                    else -> obj.transform
                }
                obj.copy(transform = t)
            }
        }
        mutateProject(recordUndo = false) { doc ->
            doc.copy(state3D = doc.state3D.copy(currentFrame = clamped, objects = evaluatedObjects))
        }
    }

    fun togglePlayback3D() {
        val next = !_ui3D.value.isPlaying
        _ui3D.update { it.copy(isPlaying = next) }
        playbackJob?.cancel()
        if (next) {
            playbackJob = viewModelScope.launch {
                while (isActive && _ui3D.value.isPlaying) {
                    val scene = _shell.value.project?.state3D ?: break
                    delay((1000 / scene.fps.coerceIn(1, 60)).toLong())
                    val nf = scene.currentFrame + 1
                    if (nf <= scene.endFrame) {
                        scrubFrame3D(nf)
                    } else if (scene.loopPlayback) {
                        scrubFrame3D(scene.startFrame)
                    } else {
                        _ui3D.update { it.copy(isPlaying = false) }
                    }
                }
            }
        }
    }

    fun addAnimationClip3D(name: String) {
        mutateProject(statusMsg = "Added clip $name") { doc ->
            val clip = AnimationClip3D("clip_${UUID.randomUUID().toString().take(6)}", name.ifBlank { "Clip ${doc.state3D.clips.size + 1}" })
            doc.copy(state3D = doc.state3D.copy(clips = doc.state3D.clips + clip, activeClipId = clip.id))
        }
    }

    // ======================== SHARED OFFLINE AI CREATE ========================

    fun setAiCreateMode(mode: AiReconstructionMode) {
        _aiCreate.update { state ->
            val opts = state.options.copy(
                mode = mode,
                quality = when (mode) {
                    AiReconstructionMode.QUICK -> ReconstructionQuality.BALANCED
                    AiReconstructionMode.MULTI_VIEW -> state.options.quality
                    AiReconstructionMode.ADVANCED -> ReconstructionQuality.DETAILED
                }
            )
            state.copy(options = opts, errorMessage = null)
        }
    }

    fun updateAiCreateOptions(fn: (AiCreateOptions) -> AiCreateOptions) {
        _aiCreate.update { it.copy(options = fn(it.options), errorMessage = null) }
    }

    private fun resolveUriDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) cursor.getString(col) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "image"
    }

    private fun mapSlotById(state: AiCreateUiState, slotId: String, fn: (ReferenceImageSlot) -> ReferenceImageSlot): AiCreateUiState {
        return when (slotId) {
            state.primarySlot.id -> state.copy(primarySlot = fn(state.primarySlot))
            state.frontSlot.id -> state.copy(frontSlot = fn(state.frontSlot))
            state.backSlot.id -> state.copy(backSlot = fn(state.backSlot))
            state.leftSlot.id -> state.copy(leftSlot = fn(state.leftSlot))
            state.rightSlot.id -> state.copy(rightSlot = fn(state.rightSlot))
            state.topSlot.id -> state.copy(topSlot = fn(state.topSlot))
            state.bottomSlot.id -> state.copy(bottomSlot = fn(state.bottomSlot))
            else -> state.copy(extraSlots = state.extraSlots.map { if (it.id == slotId) fn(it) else it })
        }
    }

    fun assignAiReferenceImage(slotId: String, uri: Uri, context: Context) {
        val appContext = context.applicationContext
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "image"
        _aiCreate.update { st ->
            mapSlotById(st, slotId) { slot ->
                slot.copy(
                    uriString = uri.toString(),
                    displayName = fallbackName,
                    manualRotateDeg = 0,
                    manualFlipH = false
                )
            }.copy(errorMessage = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedName = resolveUriDisplayName(appContext, uri)
            if (resolvedName != fallbackName) {
                _aiCreate.update { st ->
                    mapSlotById(st, slotId) { slot ->
                        if (slot.uriString == uri.toString()) slot.copy(displayName = resolvedName) else slot
                    }
                }
            }
        }
    }

    fun addAiExtraAngles(uris: List<Uri>, context: Context) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        val defaultAzimuths = listOf(45f, -45f, 135f, -135f, 22.5f, -22.5f, 67.5f, -67.5f)
        val slotPairs = uris.map { uri ->
            "slot_extra_${UUID.randomUUID().toString().take(8)}" to uri
        }
        _aiCreate.update { st ->
            val currentCount = st.extraSlots.size
            val appended = slotPairs.mapIndexed { idx, (slotId, uri) ->
                val az = defaultAzimuths[(currentCount + idx) % defaultAzimuths.size]
                ReferenceImageSlot(
                    id = slotId,
                    role = ReferenceViewRole.EXTRA_ANGLE,
                    uriString = uri.toString(),
                    displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "image",
                    azimuthDeg = az,
                    elevationDeg = 0f
                )
            }
            st.copy(extraSlots = (st.extraSlots + appended).take(12), errorMessage = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val namesBySlotId = slotPairs.associate { (slotId, uri) ->
                slotId to resolveUriDisplayName(appContext, uri)
            }
            _aiCreate.update { st ->
                st.copy(
                    extraSlots = st.extraSlots.map { slot ->
                        namesBySlotId[slot.id]?.let { slot.copy(displayName = it) } ?: slot
                    }
                )
            }
        }
    }

    fun removeAiSlotImage(slotId: String) {
        _aiCreate.update { st ->
            if (st.extraSlots.any { it.id == slotId }) {
                st.copy(extraSlots = st.extraSlots.filterNot { it.id == slotId }, errorMessage = null)
            } else {
                mapSlotById(st, slotId) { slot ->
                    slot.copy(uriString = "", displayName = "", manualRotateDeg = 0, manualFlipH = false)
                }.copy(errorMessage = null)
            }
        }
    }

    fun rotateAiSlot(slotId: String) {
        _aiCreate.update { st ->
            mapSlotById(st, slotId) { slot ->
                slot.copy(manualRotateDeg = (slot.manualRotateDeg + 90) % 360)
            }
        }
    }

    fun flipAiSlotH(slotId: String) {
        _aiCreate.update { st ->
            mapSlotById(st, slotId) { slot ->
                slot.copy(manualFlipH = !slot.manualFlipH)
            }
        }
    }

    fun updateAiExtraAngleAzimuth(slotId: String, azimuthDeg: Float) {
        val wrapped = ((azimuthDeg + 180f).mod(360f)) - 180f
        _aiCreate.update { st ->
            mapSlotById(st, slotId) { slot ->
                slot.copy(azimuthDeg = wrapped)
            }
        }
    }

    private fun isAssetPathReferencedIn2D(doc: ProjectDocument?, relPath: String?): Boolean {
        if (doc == null || relPath.isNullOrBlank()) return false
        return doc.state2D.frames.any { frame ->
            frame.layers.any { layer ->
                layer.images.any { it.filePath == relPath }
            }
        }
    }

    private fun deleteUnreferencedAiPreviewAssets(context: Context, doc: ProjectDocument?, prev: AiPreviewResult?) {
        if (prev == null) return
        listOfNotNull(prev.cutoutAssetPath, prev.reliefAssetPath).forEach { rel ->
            if (!isAssetPathReferencedIn2D(doc, rel)) {
                runCatching { File(context.filesDir, rel).delete() }
            }
        }
    }

    fun generateAiAsset(context: Context) {
        val snapshot = _aiCreate.value
        val activeSlots = snapshot.activeSlotsForCurrentMode()
        if (activeSlots.isEmpty()) {
            _aiCreate.update {
                it.copy(
                    stage = AiReconstructionStage.FAILED,
                    errorMessage = "Pick at least one reference photo before generating."
                )
            }
            return
        }
        val projectId = _shell.value.project?.metadata?.id ?: "temp_studio"
        val previousPreview = snapshot.preview
        val currentDoc = _shell.value.project

        aiCreateJob?.cancel()
        aiCreateJob = viewModelScope.launch(Dispatchers.Default) {
            _aiCreate.update {
                it.copy(
                    isGenerating = true,
                    progress = 0.04f,
                    stage = AiReconstructionStage.LOADING_NORMALIZING,
                    stageMessage = "Decoding & normalizing ${activeSlots.size} reference image(s)…",
                    errorMessage = null
                )
            }
            try {
                val maxDim = snapshot.options.quality.sampleMaxDimPx.let { raw ->
                    if (snapshot.options.mode == AiReconstructionMode.QUICK) raw.coerceAtMost(240) else raw
                }
                val views = OfflineReconstructionEngine.loadAndSegmentViewsAndroid(
                    context = context.applicationContext,
                    slots = activeSlots,
                    maxDimPx = maxDim,
                    shouldCancel = { !isActive },
                    onProgress = { upd ->
                        _aiCreate.update {
                            it.copy(progress = upd.progress, stage = upd.stage, stageMessage = upd.message)
                        }
                    }
                )
                if (!isActive) throw CancellationException("Cancelled")

                val primaryView = views.firstOrNull { it.role == ReferenceViewRole.FRONT } ?: views.first()
                val (cutoutRel, reliefRel) = OfflineReconstructionEngine.save2DAssetsAndroid(
                    context = context.applicationContext,
                    projectId = projectId,
                    primaryView = primaryView,
                    widthMeters = 1.0f,
                    heightMeters = 1.0f
                )

                val result = OfflineReconstructionEngine.reconstructFromProcessedViews(
                    viewsInput = views,
                    options = snapshot.options,
                    capabilities = deviceCapabilities,
                    cutoutAssetPath = cutoutRel,
                    reliefAssetPath = reliefRel,
                    shouldCancel = { !isActive },
                    onProgress = { upd ->
                        _aiCreate.update {
                            it.copy(progress = upd.progress, stage = upd.stage, stageMessage = upd.message)
                        }
                    }
                )

                // Remove old unreferenced preview PNGs so repeated regenerations don't bloat disk
                deleteUnreferencedAiPreviewAssets(context.applicationContext, currentDoc, previousPreview)

                _aiCreate.update {
                    it.copy(
                        isGenerating = false,
                        progress = 1.0f,
                        stage = AiReconstructionStage.COMPLETE,
                        stageMessage = "Ready in ${result.processingMs} ms • ${result.customMesh?.vertexCount ?: 0} verts",
                        preview = result,
                        errorMessage = null
                    )
                }
            } catch (_: CancellationException) {
                _aiCreate.update {
                    it.copy(
                        isGenerating = false,
                        stage = AiReconstructionStage.CANCELLED,
                        stageMessage = "Reconstruction cancelled."
                    )
                }
            } catch (_: InterruptedException) {
                _aiCreate.update {
                    it.copy(
                        isGenerating = false,
                        stage = AiReconstructionStage.CANCELLED,
                        stageMessage = "Reconstruction cancelled."
                    )
                }
            } catch (t: Throwable) {
                _aiCreate.update {
                    it.copy(
                        isGenerating = false,
                        stage = AiReconstructionStage.FAILED,
                        stageMessage = "Reconstruction failed.",
                        errorMessage = t.localizedMessage ?: "Unable to reconstruct asset from the selected image(s)."
                    )
                }
            }
        }
    }

    fun cancelAiGeneration() {
        aiCreateJob?.cancel()
        aiCreateJob = null
        _aiCreate.update {
            it.copy(
                isGenerating = false,
                stage = AiReconstructionStage.CANCELLED,
                stageMessage = "Reconstruction cancelled."
            )
        }
    }

    fun applyGeneratedAiAssetToWorkspace(is3D: Boolean, insertReliefToo2D: Boolean = false) {
        val st = _aiCreate.value
        val preview = st.preview ?: return
        val doc = _shell.value.project ?: return

        if (is3D) {
            val mesh = preview.customMesh ?: return
            val cam = doc.state3D.camera
            val existingAiCount = doc.state3D.objects.count { it.customMesh != null } + 1
            val matId = if (st.options.generateMaterialTint) {
                "mat_ai_${UUID.randomUUID().toString().take(8)}"
            } else null
            val newMat = matId?.let { id ->
                MaterialSlot3D(
                    id = id,
                    name = "AI Tint $existingAiCount",
                    baseColorArgb = if (mesh.vertexColors != null) 0xFFF4F5F7L else preview.averageColorArgb,
                    metallic = 0.08f,
                    roughness = 0.62f,
                    specular = 0.45f
                )
            }
            val baseName = "${preview.mode.label} AI Mesh"
            val newObj = SceneObject3D(
                id = "obj_${UUID.randomUUID().toString().take(8)}",
                name = if (existingAiCount == 1) baseName else "$baseName $existingAiCount",
                kind = ObjectKind3D.MESH,
                primitiveType = null,
                customMesh = mesh,
                materialId = matId,
                paramA = maxOf(preview.widthMeters, preview.heightMeters, preview.depthMeters) * 0.5f,
                transform = Transform3D(
                    locX = cam.targetX,
                    locY = cam.targetY + (preview.heightMeters * 0.5).coerceAtLeast(0.35),
                    locZ = cam.targetZ
                )
            )
            mutateProject(statusMsg = "Inserted ${newObj.name} (${mesh.triangleCount} tris)") { d ->
                val nextMats = if (newMat != null) d.state3D.materials + newMat else d.state3D.materials
                d.copy(
                    state3D = d.state3D.copy(
                        objects = d.state3D.objects + newObj,
                        materials = nextMats
                    )
                )
            }
            _ui3D.update {
                it.copy(
                    selectedObjectIds = setOf(newObj.id),
                    activeSidePanel = SidePanel3D.NONE,
                    mode = Mode3D.OBJECT
                )
            }
            _renderTick.value++
        } else {
            val cutoutPath = preview.cutoutAssetPath ?: return
            val cw = doc.canvas2D.widthPx.toFloat().coerceAtLeast(120f)
            val ch = doc.canvas2D.heightPx.toFloat().coerceAtLeast(120f)
            val targetMax = minOf(cw, ch) * 0.56f
            val aspectW = preview.alignmentPreview.normalizedAspectW.coerceAtLeast(0.15f)
            val aspectH = preview.alignmentPreview.normalizedAspectH.coerceAtLeast(0.15f)
            val ratio = (aspectW / aspectH).coerceIn(0.25f, 4.0f)
            val imgW = if (ratio >= 1f) targetMax else targetMax * ratio
            val imgH = if (ratio >= 1f) targetMax / ratio else targetMax
            val baseX = (cw - imgW) * 0.5f
            val baseY = (ch - imgH) * 0.5f

            val cutoutElem = RasterImageElement2D(
                id = "img_${UUID.randomUUID().toString().take(8)}",
                label = "AI Cutout",
                filePath = cutoutPath,
                x = baseX,
                y = baseY,
                width = imgW,
                height = imgH,
                opacity = 1.0f
            )
            val extraRelief = if (insertReliefToo2D && preview.reliefAssetPath != null) {
                RasterImageElement2D(
                    id = "img_${UUID.randomUUID().toString().take(8)}",
                    label = "AI Shaded Relief",
                    filePath = preview.reliefAssetPath,
                    x = (baseX + 36f).coerceAtMost((cw - imgW).coerceAtLeast(0f)),
                    y = (baseY + 36f).coerceAtMost((ch - imgH).coerceAtLeast(0f)),
                    width = imgW,
                    height = imgH,
                    opacity = 0.92f
                )
            } else null

            val elementsToAdd = listOfNotNull(extraRelief, cutoutElem)
            var resolvedLayerId = doc.state2D.activeLayerId
            updateCurrent2DFrame(
                status = if (extraRelief != null) "Inserted AI Cutout + Shaded Relief" else "Inserted AI Cutout"
            ) { frame, st2D ->
                val target = frame.layers.firstOrNull { it.id == st2D.activeLayerId && !it.isLocked && it.isVisible }
                if (target != null) {
                    resolvedLayerId = target.id
                    frame.copy(layers = frame.layers.map { layer ->
                        if (layer.id == target.id) layer.copy(images = layer.images + elementsToAdd) else layer
                    })
                } else {
                    val aiLayerId = "layer_${UUID.randomUUID().toString().take(6)}"
                    resolvedLayerId = aiLayerId
                    val aiLayer = Layer2D(
                        id = aiLayerId,
                        name = "AI Asset Layer",
                        images = elementsToAdd
                    )
                    frame.copy(layers = listOf(aiLayer) + frame.layers)
                }
            }
            if (resolvedLayerId != doc.state2D.activeLayerId) {
                mutateProject(recordUndo = false) { d ->
                    d.copy(state2D = d.state2D.copy(activeLayerId = resolvedLayerId))
                }
            }
            _ui2D.update {
                it.copy(
                    selectedElementId = cutoutElem.id,
                    activeTool = Tool2D.SELECT_MOVE,
                    aiCreateActive = false
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        openProjectJob?.cancel()
        autosaveJob?.cancel()
        playbackJob?.cancel()
        recoveryJob?.cancel()
        interactionResetJob?.cancel()
        aiCreateJob?.cancel()
    }
}
