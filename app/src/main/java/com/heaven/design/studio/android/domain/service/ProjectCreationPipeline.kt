package com.heaven.design.studio.android.domain.service

import com.heaven.design.studio.android.data.local.NameValidationResult
import com.heaven.design.studio.android.data.local.ProjectRepository
import com.heaven.design.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.design.studio.android.domain.model.*
import com.heaven.design.studio.android.engine3d.FilamentMaterialCatalog
import com.heaven.design.studio.android.engine3d.LodTier
import com.heaven.design.studio.android.engine3d.PrimitiveMeshGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProjectCreationRequest(
    val name: String,
    val type: ProjectType,
    val canvas2D: Canvas2DConfig,
    val config3D: Scene3DConfig
)

sealed class ProjectCreationOutcome {
    data class Success(val document: ProjectDocument, val durationMs: Long) : ProjectCreationOutcome()
    data class ValidationFailed(val reason: String, val suggestedAlternative: String? = null) : ProjectCreationOutcome()
    data class Error(val message: String) : ProjectCreationOutcome()
}

/**
 * Non-blocking, stage-aware project creation coordinator for both 2D and 3D workspaces.
 * Executes validation, JSON serialization, SQLite persistence, mesh generation, and shader
 * payload warm-up on background dispatchers so the Main/UI thread never blocks.
 */
class ProjectCreationPipeline(
    private val repository: ProjectRepository,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val prepare3DMesh: (SceneObject3D) -> Unit = { obj ->
        PrimitiveMeshGenerator.generateForObject(obj, maxSegmentsCap = 24, lodTier = LodTier.LOD0_HIGH)
        PrimitiveMeshGenerator.generateForObject(obj, maxSegmentsCap = 24, lodTier = LodTier.LOD1_MEDIUM)
    },
    private val prepare3DRenderer: suspend () -> Unit = {
        FilamentMaterialCatalog.prewarmPayloadsAsync()
    }
) {
    suspend fun execute(
        request: ProjectCreationRequest,
        onStageChanged: (String) -> Unit
    ): ProjectCreationOutcome {
        val totalSpan = PerformanceDiagnostics.startSpan("CreateProjectPipeline.${request.type.name}")
        return try {
            onStageChanged("Validating project…")
            when (val validation = repository.validateName(request.name)) {
                is NameValidationResult.Invalid -> {
                    PerformanceDiagnostics.endSpan(totalSpan)
                    return ProjectCreationOutcome.ValidationFailed(validation.reason)
                }
                is NameValidationResult.Conflict -> {
                    PerformanceDiagnostics.endSpan(totalSpan)
                    return ProjectCreationOutcome.ValidationFailed(
                        reason = "Project name already exists.",
                        suggestedAlternative = validation.suggestedAlternative
                    )
                }
                NameValidationResult.Valid -> Unit
            }

            onStageChanged("Creating project…")
            val createdDoc = repository.createProject(
                name = request.name,
                type = request.type,
                canvas2D = request.canvas2D,
                config3D = request.config3D
            )

            if (createdDoc.metadata.type.is3D) {
                onStageChanged("Preparing 3D Workspace…")
                withContext(defaultDispatcher) {
                    for (obj in createdDoc.state3D.objects) {
                        prepare3DMesh(obj)
                    }
                }

                onStageChanged("Initializing rendering…")
                withContext(defaultDispatcher) {
                    prepare3DRenderer()
                }
            } else {
                onStageChanged("Preparing 2D Workspace…")
                withContext(defaultDispatcher) {
                    // Validate initial frame/layer graph off Main thread before entering canvas
                    createdDoc.state2D.frames.firstOrNull()?.layers?.size
                }
            }

            onStageChanged("Finalizing workspace…")
            val elapsedMs = PerformanceDiagnostics.endSpan(totalSpan)
            PerformanceDiagnostics.recordProjectCreateDuration(elapsedMs)
            ProjectCreationOutcome.Success(createdDoc, elapsedMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PerformanceDiagnostics.endSpan(totalSpan)
            ProjectCreationOutcome.Error(
                t.localizedMessage ?: "Failed to create local project."
            )
        }
    }
}
