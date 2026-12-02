package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.SettingsPreferences
import com.example.core.contacts.DeviceContactItem
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.contacts.PhoneNumberOption
import com.example.core.contacts.SelectedContactDetails
import com.example.core.performance.DevicePerformanceMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ContactPickerUiState(
    val hasPermission: Boolean = false,
    val searchQuery: String = "",
    val contacts: List<DeviceContactItem> = emptyList(),
    val totalMatchingContacts: Int = 0,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isResolvingSelection: Boolean = false,
    val errorMessage: String? = null,
    val noticeMessage: String? = null
)

class ContactPickerViewModel(
    private val contactsRepository: PhoneContactsRepository,
    private val settingsPreferences: SettingsPreferences,
    private val performanceMonitor: DevicePerformanceMonitor
) : ViewModel() {

    val hasAskedPermissionBefore: StateFlow<Boolean> = settingsPreferences.contactsPermissionAskedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _uiState = MutableStateFlow(
        ContactPickerUiState(hasPermission = contactsRepository.hasReadContactsPermission())
    )
    val uiState: StateFlow<ContactPickerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var observerJob: Job? = null

    fun refreshPermissionState(loadIfGranted: Boolean = true) {
        val granted = contactsRepository.hasReadContactsPermission()
        _uiState.update { it.copy(hasPermission = granted, errorMessage = null) }
        if (granted && loadIfGranted) {
            loadInitialOrRefresh(forceRefresh = false)
        }
    }

    fun markPermissionAsked() {
        viewModelScope.launch {
            settingsPreferences.setContactsPermissionAsked(true)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, errorMessage = null) }
        if (!_uiState.value.hasPermission) return

        searchDebounceJob?.cancel()
        val debounceMs = performanceMonitor.config.value.searchDebounceMs
        searchDebounceJob = viewModelScope.launch {
            delay(debounceMs)
            loadInitialOrRefresh(forceRefresh = false)
        }
    }

    fun loadInitialOrRefresh(forceRefresh: Boolean = false) {
        if (!contactsRepository.hasReadContactsPermission()) {
            _uiState.update {
                it.copy(
                    hasPermission = false,
                    isLoading = false,
                    isLoadingMore = false,
                    contacts = emptyList(),
                    hasMore = false
                )
            }
            return
        }

        loadJob?.cancel()
        val currentQuery = _uiState.value.searchQuery
        val pageSize = performanceMonitor.config.value.listPageSize.coerceIn(30, 80)

        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    hasPermission = true,
                    isLoading = true,
                    errorMessage = null
                )
            }
            val result = contactsRepository.loadContactsPage(
                query = currentQuery,
                offset = 0,
                limit = pageSize,
                forceRefresh = forceRefresh
            )
            result.onSuccess { page ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        contacts = page.items,
                        totalMatchingContacts = page.totalMatchingContacts,
                        hasMore = page.hasMore,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasPermission = err !is SecurityException,
                        errorMessage = err.message ?: "Unable to read phone contacts."
                    )
                }
            }
        }
    }

    fun loadNextPage() {
        val current = _uiState.value
        if (!current.hasPermission || current.isLoading || current.isLoadingMore || !current.hasMore) return

        loadJob?.cancel()
        val offset = current.contacts.size
        val pageSize = performanceMonitor.config.value.listPageSize.coerceIn(30, 80)

        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val result = contactsRepository.loadContactsPage(
                query = current.searchQuery,
                offset = offset,
                limit = pageSize,
                forceRefresh = false
            )
            result.onSuccess { page ->
                _uiState.update { state ->
                    val merged = (state.contacts + page.items).distinctBy { it.contactId }
                    state.copy(
                        isLoadingMore = false,
                        contacts = merged,
                        totalMatchingContacts = page.totalMatchingContacts,
                        hasMore = page.hasMore
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        errorMessage = err.message ?: "Failed to load more contacts."
                    )
                }
            }
        }
    }

    fun startObservingDeviceContacts() {
        if (!contactsRepository.hasReadContactsPermission()) return
        if (observerJob?.isActive == true) return
        observerJob = viewModelScope.launch {
            contactsRepository.observeContactsChanges().collect {
                _uiState.update {
                    it.copy(noticeMessage = "Phone contacts updated. List refreshed.")
                }
                loadInitialOrRefresh(forceRefresh = true)
            }
        }
    }

    fun stopObservingDeviceContacts() {
        observerJob?.cancel()
        observerJob = null
    }

    fun selectContactDetails(
        contact: DeviceContactItem,
        chosenPhone: PhoneNumberOption?,
        onResolved: (SelectedContactDetails) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingSelection = true, errorMessage = null) }
            val result = contactsRepository.fetchContactDetails(contact, chosenPhone)
            result.onSuccess { details ->
                _uiState.update { it.copy(isResolvingSelection = false) }
                if (details == null) {
                    _uiState.update {
                        it.copy(
                            noticeMessage = "${contact.displayName} is no longer available in phone contacts."
                        )
                    }
                    loadInitialOrRefresh(forceRefresh = true)
                } else {
                    onResolved(details)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isResolvingSelection = false,
                        errorMessage = err.message ?: "Could not inspect selected contact."
                    )
                }
            }
        }
    }

    suspend fun loadThumbnail(uriString: String?): ImageBitmap? =
        contactsRepository.loadThumbnailBitmap(uriString)

    fun dismissNotice() {
        _uiState.update { it.copy(noticeMessage = null, errorMessage = null) }
    }

    fun releaseTransientState() {
        loadJob?.cancel()
        searchDebounceJob?.cancel()
        stopObservingDeviceContacts()
        contactsRepository.clearTransientCaches()
        _uiState.update {
            it.copy(
                searchQuery = "",
                contacts = emptyList(),
                totalMatchingContacts = 0,
                hasMore = false,
                isLoading = false,
                isLoadingMore = false,
                isResolvingSelection = false,
                errorMessage = null,
                noticeMessage = null
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        releaseTransientState()
    }

    class Factory(
        private val contactsRepository: PhoneContactsRepository,
        private val settingsPreferences: SettingsPreferences,
        private val performanceMonitor: DevicePerformanceMonitor
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ContactPickerViewModel(contactsRepository, settingsPreferences, performanceMonitor) as T
        }
    }
}
