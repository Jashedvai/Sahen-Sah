package com.example.data.repository

import com.example.data.Note
import com.example.data.NoteDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Isolated local storage repository for Quick Notes.
 * Completely independent from customer, medicine, payment, and accounting data.
 * Uses serialized writes with monotonic revision checks and draft-session deduplication
 * so auto-generated Long IDs never duplicate drafts and older async writes cannot
 * overwrite newer note text.
 */
class NotesRepository(
    private val noteDao: NoteDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val writeMutex = Mutex()
    private val latestRevisionByNoteId = ConcurrentHashMap<Long, Long>()
    private val latestRevisionByDraftKey = ConcurrentHashMap<String, Long>()
    private val resolvedIdByDraftKey = ConcurrentHashMap<String, Long>()
    private val deletedNoteIds = ConcurrentHashMap.newKeySet<Long>()
    private val deletedDraftKeys = ConcurrentHashMap.newKeySet<String>()

    /**
     * Application/repository-owned scope so final flushes on editor close or navigation
     * continue safely even if a UI or screen coroutine scope is cancelled.
     */
    val persistenceScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    val notesFlow: Flow<List<Note>> = noteDao.observeAllNotes()

    fun latestRevision(noteId: Long): Long =
        if (noteId > 0L) latestRevisionByNoteId[noteId] ?: 0L else 0L

    suspend fun getNoteById(id: Long): Note? = withContext(ioDispatcher) {
        if (id <= 0L) null else noteDao.getNoteById(id)
    }

    suspend fun getAllNotesSync(): List<Note> = withContext(ioDispatcher) {
        noteDao.getAllNotesSync()
    }

    /**
     * Persists a specific revision of a note.
     * For unsaved drafts (noteId == 0L), resolves or allocates a single auto-generated Room ID
     * mapped to [draftKey] so concurrent/subsequent flushes update the same row.
     */
    suspend fun saveNoteRevision(
        noteId: Long,
        content: String,
        createdAt: Long,
        updatedAt: Long,
        isCompleted: Boolean,
        revision: Long,
        draftKey: String = "note_$noteId"
    ): Result<Note?> = withContext(NonCancellable + ioDispatcher) {
        runCatching {
            writeMutex.withLock {
                if (draftKey in deletedDraftKeys) {
                    return@withLock null
                }
                val resolvedId = when {
                    noteId > 0L -> noteId
                    else -> resolvedIdByDraftKey[draftKey] ?: 0L
                }
                if (resolvedId > 0L && resolvedId in deletedNoteIds) {
                    return@withLock null
                }
                val latestDraftRev = latestRevisionByDraftKey[draftKey] ?: -1L
                val latestIdRev = if (resolvedId > 0L) (latestRevisionByNoteId[resolvedId] ?: -1L) else -1L
                if (revision < maxOf(latestDraftRev, latestIdRev)) {
                    return@withLock null
                }

                val existing = if (resolvedId > 0L) noteDao.getNoteById(resolvedId) else null
                val resolvedCreatedAt = existing?.createdAt ?: createdAt
                val resolvedUpdatedAt = maxOf(updatedAt, existing?.updatedAt ?: 0L)

                val persistedEntity = if (resolvedId > 0L && existing != null) {
                    val updated = Note(
                        id = resolvedId,
                        content = content,
                        createdAt = resolvedCreatedAt,
                        updatedAt = resolvedUpdatedAt,
                        isCompleted = isCompleted
                    )
                    noteDao.update(updated)
                    updated
                } else {
                    val toInsert = Note(
                        id = resolvedId,
                        content = content,
                        createdAt = resolvedCreatedAt,
                        updatedAt = resolvedUpdatedAt,
                        isCompleted = isCompleted
                    )
                    val generatedId = noteDao.insert(toInsert)
                    val finalId = if (resolvedId > 0L) resolvedId else generatedId
                    toInsert.copy(id = finalId)
                }

                if (draftKey.isNotBlank()) {
                    resolvedIdByDraftKey[draftKey] = persistedEntity.id
                    latestRevisionByDraftKey[draftKey] = revision
                }
                latestRevisionByNoteId[persistedEntity.id] = revision
                persistedEntity
            }
        }
    }

    suspend fun deleteDraftIfEmpty(
        noteId: Long,
        revision: Long,
        draftKey: String = "note_$noteId"
    ): Result<Boolean> = withContext(NonCancellable + ioDispatcher) {
        runCatching {
            writeMutex.withLock {
                val resolvedId = if (noteId > 0L) noteId else (resolvedIdByDraftKey[draftKey] ?: 0L)
                val latestDraftRev = latestRevisionByDraftKey[draftKey] ?: -1L
                val latestIdRev = if (resolvedId > 0L) (latestRevisionByNoteId[resolvedId] ?: -1L) else -1L
                if (revision < maxOf(latestDraftRev, latestIdRev)) {
                    return@withLock false
                }
                deletedDraftKeys.add(draftKey)
                if (resolvedId <= 0L) {
                    return@withLock false
                }
                val existing = noteDao.getNoteById(resolvedId)
                if (existing != null) {
                    noteDao.deleteById(resolvedId)
                    deletedNoteIds.add(resolvedId)
                    latestRevisionByNoteId[resolvedId] = Long.MAX_VALUE
                    true
                } else {
                    false
                }
            }
        }
    }

    suspend fun deleteNoteById(noteId: Long, draftKey: String? = null): Result<Unit> =
        withContext(NonCancellable + ioDispatcher) {
            runCatching {
                writeMutex.withLock {
                    if (draftKey != null) {
                        deletedDraftKeys.add(draftKey)
                    }
                    val resolvedId = when {
                        noteId > 0L -> noteId
                        draftKey != null -> resolvedIdByDraftKey[draftKey] ?: 0L
                        else -> 0L
                    }
                    if (resolvedId > 0L) {
                        deletedNoteIds.add(resolvedId)
                        latestRevisionByNoteId[resolvedId] = Long.MAX_VALUE
                        noteDao.deleteById(resolvedId)
                    }
                }
            }
        }

    suspend fun toggleCompleted(noteId: Long, updatedAt: Long = System.currentTimeMillis()): Result<Note?> =
        withContext(NonCancellable + ioDispatcher) {
            runCatching {
                writeMutex.withLock {
                    val existing = noteDao.getNoteById(noteId) ?: return@withLock null
                    val updated = existing.copy(
                        isCompleted = !existing.isCompleted,
                        updatedAt = maxOf(updatedAt, existing.updatedAt)
                    )
                    noteDao.update(updated)
                    updated
                }
            }
        }

    suspend fun clearAllNotes(): Result<Unit> = withContext(NonCancellable + ioDispatcher) {
        runCatching {
            writeMutex.withLock {
                latestRevisionByNoteId.clear()
                latestRevisionByDraftKey.clear()
                resolvedIdByDraftKey.clear()
                deletedNoteIds.clear()
                deletedDraftKeys.clear()
                noteDao.clearAll()
            }
        }
    }
}
