package com.heaven.design.studio.android.data.local

import com.heaven.design.studio.android.diagnostics.PerformanceDiagnostics
import com.heaven.design.studio.android.domain.model.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

sealed class NameValidationResult {
    data object Valid : NameValidationResult()
    data class Invalid(val reason: String) : NameValidationResult()
    data class Conflict(val suggestedAlternative: String) : NameValidationResult()
}

class ProjectRepository(
    private val dao: ProjectDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val encodeJson: (ProjectDocument) -> String = ProjectJsonCodec::encode,
    private val decodeJson: (String) -> ProjectDocument = ProjectJsonCodec::decode
) {

    private val mutationMutex = Mutex()

    private data class CachedDecodedDoc(
        val jsonLength: Int,
        val jsonHash: Int,
        val document: ProjectDocument
    )

    private val decodedDocCache = object : LinkedHashMap<String, CachedDecodedDoc>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedDecodedDoc>?): Boolean {
            return size > 96
        }
    }

    private fun decodeEntityCached(entity: ProjectEntity, archivedOverride: Boolean? = null): ProjectDocument? {
        val raw = entity.documentJson
        val hash = raw.hashCode()
        val len = raw.length
        val baseDoc = synchronized(decodedDocCache) {
            val cached = decodedDocCache[entity.id]
            if (cached != null && cached.jsonLength == len && cached.jsonHash == hash) {
                cached.document
            } else null
        } ?: runCatching {
            decodeJson(raw).also { parsed ->
                synchronized(decodedDocCache) {
                    decodedDocCache[entity.id] = CachedDecodedDoc(len, hash, parsed)
                }
            }
        }.getOrNull() ?: return null

        val effectiveLastOpened = maxOf(baseDoc.metadata.lastOpenedAt, entity.lastOpenedAt)
        return baseDoc.copy(
            metadata = baseDoc.metadata.copy(
                isArchived = archivedOverride ?: entity.isArchived,
                lastOpenedAt = effectiveLastOpened,
                hasRecoverySnapshot = entity.recoveryJson != null,
                estimatedBytes = len.toLong()
            )
        )
    }

    private fun cacheEncodedDocument(id: String, json: String, doc: ProjectDocument) {
        synchronized(decodedDocCache) {
            decodedDocCache[id] = CachedDecodedDoc(json.length, json.hashCode(), doc)
        }
    }

    val activeProjectsFlow: Flow<List<ProjectDocument>> = dao.observeActiveProjects().map { list ->
        list.mapNotNull { entity -> decodeEntityCached(entity) }
    }.flowOn(defaultDispatcher)

    val archivedProjectsFlow: Flow<List<ProjectDocument>> = dao.observeArchivedProjects().map { list ->
        list.mapNotNull { entity -> decodeEntityCached(entity, archivedOverride = true) }
    }.flowOn(defaultDispatcher)

    suspend fun validateName(name: String, excludeProjectId: String? = null): NameValidationResult =
        withContext(ioDispatcher) {
            PerformanceDiagnostics.noteSlowCallIfMainThread("ProjectRepository.validateName")
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@withContext NameValidationResult.Invalid("Project name cannot be empty.")
            if (trimmed.length > 64) return@withContext NameValidationResult.Invalid("Project name must be 64 characters or fewer.")
            val forbiddenChars = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
            if (trimmed.any { it in forbiddenChars }) {
                return@withContext NameValidationResult.Invalid("Name cannot contain / \\ : * ? \" < > | characters.")
            }
            val existingId = dao.findIdByName(trimmed)
            if (existingId != null && existingId != excludeProjectId) {
                var counter = 2
                var candidate = "$trimmed ($counter)"
                while (dao.findIdByName(candidate) != null) {
                    counter++
                    candidate = "$trimmed ($counter)"
                }
                return@withContext NameValidationResult.Conflict(candidate)
            }
            NameValidationResult.Valid
        }

    suspend fun createProject(
        name: String,
        type: ProjectType,
        canvas2D: Canvas2DConfig,
        config3D: Scene3DConfig
    ): ProjectDocument = withContext(defaultDispatcher) {
        PerformanceDiagnostics.noteSlowCallIfMainThread("ProjectRepository.createProject")
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()

        val initial3DState = if (type.is3D) {
            val starterObjects = if (config3D.starterPrimitive != null) {
                listOf(
                    SceneObject3D(
                        id = "obj_starter_1",
                        name = config3D.starterPrimitive.label,
                        kind = ObjectKind3D.MESH,
                        primitiveType = config3D.starterPrimitive,
                        paramA = config3D.starterPrimitive.defaultParamA,
                        paramB = config3D.starterPrimitive.defaultParamB
                    )
                )
            } else {
                emptyList()
            }
            Workspace3DDocument(
                objects = starterObjects,
                showGrid = config3D.showGrid,
                showAxes = config3D.showAxes,
                camera = Camera3DState(projection = config3D.startupViewportMode)
            )
        } else {
            Workspace3DDocument()
        }

        val initial2DState = if (!type.is3D) {
            Workspace2DDocument(
                showGrid = canvas2D.backgroundMode == CanvasBackgroundMode.GRID_PREVIEW || canvas2D.backgroundMode == CanvasBackgroundMode.TRANSPARENT_CHECKER
            )
        } else {
            Workspace2DDocument()
        }

        val summaryDims = if (type.is3D) {
            config3D.units.label
        } else {
            "${canvas2D.widthPx}×${canvas2D.heightPx}"
        }
        val itemCount = if (type.is3D) initial3DState.objects.size else initial2DState.frames.firstOrNull()?.layers?.size ?: 1

        val doc = ProjectDocument(
            metadata = ProjectMetadata(
                id = id,
                name = name.trim(),
                type = type,
                createdAt = now,
                modifiedAt = now,
                lastOpenedAt = now,
                isArchived = false,
                summaryDims = summaryDims,
                itemCount = itemCount
            ),
            canvas2D = canvas2D,
            state2D = initial2DState,
            config3D = config3D,
            state3D = initial3DState
        )
        val json = encodeJson(doc)
        val enrichedDoc = doc.copy(metadata = doc.metadata.copy(estimatedBytes = json.length.toLong()))
        cacheEncodedDocument(id, json, enrichedDoc)

        withContext(ioDispatcher) {
            mutationMutex.withLock {
                dao.upsert(
                    ProjectEntity(
                        id = id,
                        name = enrichedDoc.metadata.name,
                        typeName = type.name,
                        createdAt = now,
                        modifiedAt = now,
                        lastOpenedAt = now,
                        isArchived = false,
                        summaryDims = summaryDims,
                        itemCount = itemCount,
                        documentJson = json
                    )
                )
            }
        }
        enrichedDoc
    }

    suspend fun getProjectById(id: String): ProjectDocument? = withContext(ioDispatcher) {
        PerformanceDiagnostics.noteSlowCallIfMainThread("ProjectRepository.getProjectById")
        val entity = dao.getById(id) ?: return@withContext null
        withContext(defaultDispatcher) {
            decodeEntityCached(entity)
        }
    }

    suspend fun markOpened(id: String) = withContext(ioDispatcher) {
        PerformanceDiagnostics.noteSlowCallIfMainThread("ProjectRepository.markOpened")
        dao.updateLastOpenedAt(id, System.currentTimeMillis())
    }

    suspend fun saveProject(doc: ProjectDocument): ProjectDocument = withContext(defaultDispatcher) {
        PerformanceDiagnostics.noteSlowCallIfMainThread("ProjectRepository.saveProject")
        val now = System.currentTimeMillis()
        val itemCount = if (doc.metadata.type.is3D) {
            doc.state3D.objects.size
        } else {
            doc.state2D.frames.firstOrNull()?.layers?.size ?: 1
        }
        val summaryDims = if (doc.metadata.type.is3D) {
            doc.config3D.units.label
        } else {
            "${doc.canvas2D.widthPx}×${doc.canvas2D.heightPx}"
        }
        val updated = doc.copy(
            metadata = doc.metadata.copy(
                modifiedAt = now,
                summaryDims = summaryDims,
                itemCount = itemCount,
                hasRecoverySnapshot = false
            )
        )
        val json = encodeJson(updated)
        val enriched = updated.copy(metadata = updated.metadata.copy(estimatedBytes = json.length.toLong()))
        cacheEncodedDocument(enriched.metadata.id, json, enriched)

        withContext(ioDispatcher) {
            mutationMutex.withLock {
                dao.upsert(
                    ProjectEntity(
                        id = enriched.metadata.id,
                        name = enriched.metadata.name,
                        typeName = enriched.metadata.type.name,
                        createdAt = enriched.metadata.createdAt,
                        modifiedAt = now,
                        lastOpenedAt = enriched.metadata.lastOpenedAt,
                        isArchived = enriched.metadata.isArchived,
                        summaryDims = summaryDims,
                        itemCount = itemCount,
                        documentJson = json,
                        recoveryJson = null,
                        recoveryTimestamp = null
                    )
                )
            }
        }
        enriched
    }

    suspend fun saveRecoverySnapshot(doc: ProjectDocument) = withContext(defaultDispatcher) {
        val json = encodeJson(doc)
        withContext(ioDispatcher) {
            dao.updateRecovery(doc.metadata.id, json, System.currentTimeMillis())
        }
    }

    suspend fun getRecoveryCandidates(): List<ProjectDocument> = withContext(ioDispatcher) {
        val entities = dao.getProjectsWithRecovery()
        withContext(defaultDispatcher) {
            entities.mapNotNull { entity ->
                val recJson = entity.recoveryJson ?: return@mapNotNull null
                runCatching {
                    decodeJson(recJson).let { doc ->
                        doc.copy(metadata = doc.metadata.copy(hasRecoverySnapshot = true))
                    }
                }.getOrNull()
            }
        }
    }

    suspend fun discardRecoverySnapshot(id: String) = withContext(ioDispatcher) {
        dao.updateRecovery(id, null, null)
    }

    suspend fun renameProject(id: String, newName: String) = withContext(ioDispatcher) {
        mutationMutex.withLock {
            val entity = dao.getById(id) ?: return@withLock
            val now = System.currentTimeMillis()
            val trimmed = newName.trim()
            val encoded = withContext(defaultDispatcher) {
                val doc = decodeJson(entity.documentJson)
                val updatedDoc = doc.copy(metadata = doc.metadata.copy(name = trimmed, modifiedAt = now))
                encodeJson(updatedDoc).also { json ->
                    cacheEncodedDocument(id, json, updatedDoc)
                }
            }
            dao.upsert(
                entity.copy(
                    name = trimmed,
                    modifiedAt = now,
                    documentJson = encoded
                )
            )
        }
    }

    suspend fun duplicateProject(sourceId: String, newName: String): ProjectDocument? = withContext(ioDispatcher) {
        mutationMutex.withLock {
            val entity = dao.getById(sourceId) ?: return@withLock null
            val (copyDoc, json, now) = withContext(defaultDispatcher) {
                val sourceDoc = decodeJson(entity.documentJson)
                val ts = System.currentTimeMillis()
                val newId = UUID.randomUUID().toString()
                val doc = sourceDoc.copy(
                    metadata = sourceDoc.metadata.copy(
                        id = newId,
                        name = newName.trim(),
                        createdAt = ts,
                        modifiedAt = ts,
                        lastOpenedAt = ts,
                        isArchived = false,
                        hasRecoverySnapshot = false
                    )
                )
                Triple(doc, encodeJson(doc), ts)
            }
            val enriched = copyDoc.copy(metadata = copyDoc.metadata.copy(estimatedBytes = json.length.toLong()))
            cacheEncodedDocument(enriched.metadata.id, json, enriched)
            dao.upsert(
                ProjectEntity(
                    id = enriched.metadata.id,
                    name = enriched.metadata.name,
                    typeName = enriched.metadata.type.name,
                    createdAt = now,
                    modifiedAt = now,
                    lastOpenedAt = now,
                    isArchived = false,
                    summaryDims = enriched.metadata.summaryDims,
                    itemCount = enriched.metadata.itemCount,
                    documentJson = json
                )
            )
            enriched
        }
    }

    suspend fun archiveProject(id: String, archived: Boolean) = withContext(ioDispatcher) {
        mutationMutex.withLock {
            dao.setArchived(id, archived, System.currentTimeMillis())
        }
    }

    suspend fun deleteProject(id: String) = withContext(ioDispatcher) {
        mutationMutex.withLock {
            synchronized(decodedDocCache) {
                decodedDocCache.remove(id)
            }
            dao.deleteById(id)
        }
    }

    suspend fun findProjectIdByName(name: String): String? = withContext(ioDispatcher) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) null else dao.findIdByName(trimmed)
    }

    suspend fun importNativeProject(
        doc: ProjectDocument,
        replaceExistingId: String?,
        forcedTargetId: String? = null
    ): ProjectDocument =
        withContext(defaultDispatcher) {
            val now = System.currentTimeMillis()
            val targetId = replaceExistingId ?: forcedTargetId ?: UUID.randomUUID().toString()
            val finalName = if (replaceExistingId != null) doc.metadata.name else {
                when (val res = validateName(doc.metadata.name)) {
                    is NameValidationResult.Conflict -> res.suggestedAlternative
                    else -> doc.metadata.name
                }
            }
            val imported = doc.copy(
                metadata = doc.metadata.copy(
                    id = targetId,
                    name = finalName,
                    modifiedAt = now,
                    lastOpenedAt = now,
                    isArchived = false,
                    hasRecoverySnapshot = false
                )
            )
            val json = encodeJson(imported)
            val enriched = imported.copy(metadata = imported.metadata.copy(estimatedBytes = json.length.toLong()))
            cacheEncodedDocument(targetId, json, enriched)
            withContext(ioDispatcher) {
                mutationMutex.withLock {
                    dao.upsert(
                        ProjectEntity(
                            id = targetId,
                            name = enriched.metadata.name,
                            typeName = enriched.metadata.type.name,
                            createdAt = enriched.metadata.createdAt,
                            modifiedAt = now,
                            lastOpenedAt = now,
                            isArchived = false,
                            summaryDims = enriched.metadata.summaryDims,
                            itemCount = enriched.metadata.itemCount,
                            documentJson = json
                        )
                    )
                }
            }
            enriched
        }
}
