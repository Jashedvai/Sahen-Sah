package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.Note
import com.example.data.repository.NotesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class NoteSaveStatus {
    NEW_DRAFT,
    TYPING,
    SAVING,
    SAVED,
    ERROR
}

data class QuickNoteEditorState(
    val sessionKey: String,
    val noteId: Long,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isCompleted: Boolean,
    val openedAsNewDraft: Boolean,
    val hasPersistedInDb: Boolean,
    val revision: Long,
    val saveStatus: NoteSaveStatus,
    val lastSavedAt: Long? = null,
    val errorMessage: String? = null,
    val showDeleteConfirmation: Boolean = false
)

class NotesViewModel(
    private val notesRepository: NotesRepository,
    private val debounceMs: Long = 500L,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val callbackDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    val notes: StateFlow<List<Note>> = notesRepository.notesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _editorState = MutableStateFlow<QuickNoteEditorState?>(null)
    val editorState: StateFlow<QuickNoteEditorState?> = _editorState.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private var debounceJob: Job? = null
    private var pendingOpenNoteId: Long? = null

    fun openNewNote() {
        pendingOpenNoteId = null
        val current = _editorState.value
        if (current != null) {
            if (current.openedAsNewDraft && !current.hasPersistedInDb && current.content.isBlank()) {
                return
            }
            closeEditor()
        }
        val now = clock()
        _editorState.value = QuickNoteEditorState(
            sessionKey = "draft_${UUID.randomUUID()}",
            noteId = 0L,
            content = "",
            createdAt = now,
            updatedAt = now,
            isCompleted = false,
            openedAsNewDraft = true,
            hasPersistedInDb = false,
            revision = 0L,
            saveStatus = NoteSaveStatus.NEW_DRAFT,
            lastSavedAt = null
        )
    }

    fun openExistingNote(noteId: Long) {
        if (noteId <= 0L) return
        val current = _editorState.value
        if (current?.noteId == noteId) {
            pendingOpenNoteId = null
            return
        }
        if (current != null) {
            closeEditor()
        }
        val cached = notes.value.firstOrNull { it.id == noteId }
        if (cached != null) {
            pendingOpenNoteId = null
            setEditorFromNote(cached)
            return
        }
        pendingOpenNoteId = noteId
        viewModelScope.launch(workDispatcher) {
            val loaded = notesRepository.getNoteById(noteId)
            withContext(callbackDispatcher) {
                if (loaded != null && pendingOpenNoteId == noteId && _editorState.value == null) {
                    pendingOpenNoteId = null
                    setEditorFromNote(loaded)
                }
            }
        }
    }

    private fun setEditorFromNote(note: Note) {
        val baseRevision = maxOf(1L, notesRepository.latestRevision(note.id))
        _editorState.value = QuickNoteEditorState(
            sessionKey = "note_${note.id}",
            noteId = note.id,
            content = note.content,
            createdAt = note.createdAt,
            updatedAt = note.updatedAt,
            isCompleted = note.isCompleted,
            openedAsNewDraft = false,
            hasPersistedInDb = true,
            revision = baseRevision,
            saveStatus = NoteSaveStatus.SAVED,
            lastSavedAt = note.updatedAt
        )
    }

    fun onContentChanged(newContent: String) {
        val current = _editorState.value ?: return
        if (current.content == newContent) return

        val now = clock()
        val nextRevision = current.revision + 1L
        val shouldScheduleWrite = !current.openedAsNewDraft || newContent.isNotBlank() || current.hasPersistedInDb

        val nextState = current.copy(
            content = newContent,
            updatedAt = now,
            revision = nextRevision,
            saveStatus = if (shouldScheduleWrite) NoteSaveStatus.TYPING else NoteSaveStatus.NEW_DRAFT,
            errorMessage = null
        )
        _editorState.value = nextState

        debounceJob?.cancel()
        if (!shouldScheduleWrite) {
            return
        }

        debounceJob = viewModelScope.launch(workDispatcher) {
            delay(debounceMs)
            persistSnapshot(nextState)
        }
    }

    fun toggleEditorCompletion() {
        val current = _editorState.value ?: return
        val now = clock()
        val nextCompleted = !current.isCompleted
        val nextRev = current.revision + 1L
        val shouldPersist = !current.openedAsNewDraft || current.content.isNotBlank() || current.hasPersistedInDb
        val updated = current.copy(
            isCompleted = nextCompleted,
            updatedAt = now,
            revision = nextRev,
            saveStatus = if (shouldPersist) NoteSaveStatus.SAVING else current.saveStatus
        )
        _editorState.value = updated
        if (shouldPersist) {
            debounceJob?.cancel()
            viewModelScope.launch(workDispatcher) {
                persistSnapshot(updated)
            }
        }
    }

    fun flushCurrentNote() {
        val current = _editorState.value ?: return
        debounceJob?.cancel()
        if (current.openedAsNewDraft && current.content.isBlank() && !current.hasPersistedInDb) {
            return
        }
        notesRepository.persistenceScope.launch {
            persistSnapshot(current)
        }
    }

    suspend fun flushCurrentNoteNow(): Result<Note?> {
        val current = _editorState.value ?: return Result.success(null)
        debounceJob?.cancel()
        if (current.openedAsNewDraft && current.content.isBlank() && !current.hasPersistedInDb) {
            return Result.success(null)
        }
        return persistSnapshot(current)
    }

    fun prepareShareCurrentNote(onReady: (String) -> Unit) {
        val current = _editorState.value ?: return
        val textToShare = current.content
        if (textToShare.isBlank()) {
            _feedbackMessage.value = "Type a note before sharing."
            return
        }
        debounceJob?.cancel()
        viewModelScope.launch(workDispatcher) {
            val result = persistSnapshot(current)
            withContext(callbackDispatcher) {
                if (result.isFailure) {
                    _feedbackMessage.value = "Could not save before sharing. Try again."
                } else {
                    onReady(textToShare)
                }
            }
        }
    }

    fun closeEditor() {
        pendingOpenNoteId = null
        val current = _editorState.value ?: return
        debounceJob?.cancel()
        _editorState.value = null

        notesRepository.persistenceScope.launch {
            if (current.openedAsNewDraft && current.content.isBlank()) {
                if (current.hasPersistedInDb || current.revision > 0L) {
                    val delResult = notesRepository.deleteDraftIfEmpty(
                        noteId = current.noteId,
                        revision = current.revision,
                        draftKey = current.sessionKey
                    )
                    if (delResult.isFailure) {
                        _feedbackMessage.value = "Unable to clean up empty draft."
                    }
                }
            } else {
                val saveResult = notesRepository.saveNoteRevision(
                    noteId = current.noteId,
                    content = current.content,
                    createdAt = current.createdAt,
                    updatedAt = current.updatedAt,
                    isCompleted = current.isCompleted,
                    revision = current.revision,
                    draftKey = current.sessionKey
                )
                if (saveResult.isFailure) {
                    _feedbackMessage.value = "Unable to save note changes to local storage."
                }
            }
        }
    }

    fun requestDeleteCurrentNote() {
        val current = _editorState.value ?: return
        if (current.openedAsNewDraft && !current.hasPersistedInDb && current.noteId <= 0L) return
        _editorState.value = current.copy(showDeleteConfirmation = true)
    }

    fun dismissDeleteConfirmation() {
        val current = _editorState.value ?: return
        _editorState.value = current.copy(showDeleteConfirmation = false)
    }

    fun confirmDeleteCurrentNote() {
        pendingOpenNoteId = null
        val current = _editorState.value ?: return
        debounceJob?.cancel()
        _editorState.value = null
        notesRepository.persistenceScope.launch {
            val res = notesRepository.deleteNoteById(current.noteId, current.sessionKey)
            if (res.isFailure) {
                _feedbackMessage.value = "Could not delete note."
            } else {
                _feedbackMessage.value = "Note deleted."
            }
        }
    }

    fun deleteNoteById(noteId: Long) {
        if (pendingOpenNoteId == noteId) {
            pendingOpenNoteId = null
        }
        val current = _editorState.value
        val draftKey = if (current?.noteId == noteId) {
            debounceJob?.cancel()
            _editorState.value = null
            current.sessionKey
        } else {
            null
        }
        notesRepository.persistenceScope.launch {
            val res = notesRepository.deleteNoteById(noteId, draftKey)
            if (res.isFailure) {
                _feedbackMessage.value = "Could not delete note."
            } else {
                _feedbackMessage.value = "Note deleted."
            }
        }
    }

    fun toggleNoteCompletion(noteId: Long) {
        val now = clock()
        notesRepository.persistenceScope.launch {
            val res = notesRepository.toggleCompleted(noteId, now)
            res.onSuccess { updated ->
                if (updated != null) {
                    _editorState.update { open ->
                        if (open != null && open.noteId == noteId) {
                            open.copy(
                                isCompleted = updated.isCompleted,
                                updatedAt = updated.updatedAt,
                                lastSavedAt = updated.updatedAt,
                                saveStatus = NoteSaveStatus.SAVED
                            )
                        } else {
                            open
                        }
                    }
                }
            }.onFailure {
                _feedbackMessage.value = "Could not update note status."
            }
        }
    }

    fun reportFeedback(message: String) {
        _feedbackMessage.value = message
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private suspend fun persistSnapshot(snapshot: QuickNoteEditorState): Result<Note?> {
        _editorState.update { currentOpen ->
            if (currentOpen != null && currentOpen.sessionKey == snapshot.sessionKey && currentOpen.revision == snapshot.revision) {
                currentOpen.copy(saveStatus = NoteSaveStatus.SAVING)
            } else {
                currentOpen
            }
        }
        val result = notesRepository.saveNoteRevision(
            noteId = snapshot.noteId,
            content = snapshot.content,
            createdAt = snapshot.createdAt,
            updatedAt = snapshot.updatedAt,
            isCompleted = snapshot.isCompleted,
            revision = snapshot.revision,
            draftKey = snapshot.sessionKey
        )
        result.onSuccess { saved ->
            _editorState.update { latest ->
                if (latest != null && latest.sessionKey == snapshot.sessionKey) {
                    val stillCurrentRevision = latest.revision == snapshot.revision
                    latest.copy(
                        noteId = saved?.id ?: latest.noteId,
                        hasPersistedInDb = latest.hasPersistedInDb || saved != null,
                        createdAt = saved?.createdAt ?: latest.createdAt,
                        saveStatus = if (stillCurrentRevision) NoteSaveStatus.SAVED else latest.saveStatus,
                        lastSavedAt = saved?.updatedAt ?: latest.lastSavedAt,
                        errorMessage = null
                    )
                } else {
                    latest
                }
            }
        }.onFailure { err ->
            _editorState.update { latest ->
                if (latest != null && latest.sessionKey == snapshot.sessionKey) {
                    latest.copy(
                        saveStatus = NoteSaveStatus.ERROR,
                        errorMessage = err.message ?: "Unable to save note locally."
                    )
                } else {
                    latest
                }
            }
            _feedbackMessage.value = "Auto-save failed. Check device storage."
        }
        return result
    }

    override fun onCleared() {
        pendingOpenNoteId = null
        debounceJob?.cancel()
        flushCurrentNote()
        super.onCleared()
    }

    class Factory(
        private val notesRepository: NotesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NotesViewModel(notesRepository) as T
        }
    }
}
