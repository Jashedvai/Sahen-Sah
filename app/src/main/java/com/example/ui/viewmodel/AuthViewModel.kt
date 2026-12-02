package com.example.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.entity.BranchEntity
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.ConsentStatuses
import com.example.data.entity.ConsentTypes
import com.example.data.entity.LegalVersions
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.OperationsRepository
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val actionMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val operationsRepository: OperationsRepository
) : ViewModel() {

    val session: StateFlow<AuthenticatedSession?> = authRepository.session
    val users: StateFlow<List<UserEntity>> = authRepository.usersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hasAnyUsers: StateFlow<Boolean> = authRepository.usersFlow
        .map { users ->
            com.example.data.db.DatabaseSeeder.awaitSeedReady()
            users.isNotEmpty()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val roles: StateFlow<List<RoleEntity>> = authRepository.rolesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val branches: StateFlow<List<BranchEntity>> = operationsRepository.branchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentUserConsents: StateFlow<List<ConsentRecordEntity>> = combine(
        authRepository.session,
        authRepository.consentsFlow
    ) { activeSession, allConsents ->
        val uid = activeSession?.user?.id ?: return@combine emptyList()
        allConsents.filter { it.userId == uid }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hasRequiredConsents: StateFlow<Boolean> = combine(
        authRepository.session,
        currentUserConsents
    ) { activeSession, records ->
        if (activeSession == null) return@combine false
        val latestTerms = records.firstOrNull { it.consentType == ConsentTypes.TERMS_OF_SERVICE }
        val latestPrivacy = records.firstOrNull { it.consentType == ConsentTypes.PRIVACY_POLICY_ACK }
        latestTerms?.status == ConsentStatuses.GRANTED &&
            latestTerms.documentVersion == LegalVersions.CURRENT_TERMS_VERSION &&
            latestPrivacy?.status == ConsentStatuses.GRANTED &&
            latestPrivacy.documentVersion == LegalVersions.CURRENT_POLICY_VERSION
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun login(username: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            val result = authRepository.login(username, password)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState(isLoading = false) },
                onFailure = { AuthUiState(isLoading = false, errorMessage = it.message ?: "Authentication failed.") }
            )
        }
    }

    fun setupInitialOwner(username: String, fullName: String, phone: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            val result = authRepository.setupInitialOwnerAccount(username, fullName, phone, password)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState(isLoading = false, actionMessage = "Owner account created.") },
                onFailure = { AuthUiState(isLoading = false, errorMessage = it.message ?: "Could not initialize owner account.") }
            )
        }
    }

    fun submitConsentGate(
        acceptedTerms: Boolean,
        acknowledgedPrivacy: Boolean,
        marketingOptIn: Boolean
    ) {
        viewModelScope.launch {
            val result = authRepository.recordConsentGateDecisions(
                acceptedTerms = acceptedTerms,
                acknowledgedPrivacyPolicy = acknowledgedPrivacy,
                marketingConsentOptIn = marketingOptIn
            )
            _uiState.value = result.fold(
                onSuccess = { AuthUiState(actionMessage = "Preferences saved.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not save consent selection.") }
            )
        }
    }

    fun declineConsentGateAndLogout() {
        viewModelScope.launch {
            authRepository.recordConsentGateDecisions(
                acceptedTerms = false,
                acknowledgedPrivacyPolicy = false,
                marketingConsentOptIn = false
            )
            _uiState.value = AuthUiState(errorMessage = "Required Terms and Privacy acknowledgement declined. Signed out.")
        }
    }

    fun setMarketingConsent(granted: Boolean) {
        viewModelScope.launch {
            val res = authRepository.setMarketingConsent(granted)
            _uiState.value = res.fold(
                onSuccess = {
                    val label = if (granted) "granted" else "withdrawn/declined"
                    AuthUiState(actionMessage = "Marketing communications preference $label.")
                },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not update marketing preference.") }
            )
        }
    }

    fun withdrawLegalConsent(consentType: String) {
        viewModelScope.launch {
            val res = authRepository.withdrawRequiredLegalConsent(consentType)
            _uiState.value = res.fold(
                onSuccess = { AuthUiState(actionMessage = "Consent withdrawn and active session closed.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not withdraw consent.") }
            )
        }
    }

    fun changePasscode(currentPassword: String, newPassword: String) {
        viewModelScope.launch {
            val res = authRepository.changePasscode(currentPassword, newPassword)
            _uiState.value = res.fold(
                onSuccess = { AuthUiState(actionMessage = "Passcode updated.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not update passcode.") }
            )
        }
    }

    fun deleteOwnAccount(
        reauthPassword: String,
        wipeShopDataConfirmed: Boolean,
        appContext: Context
    ) {
        viewModelScope.launch {
            val res = authRepository.deleteAccount(
                targetUserId = null,
                reauthPassword = reauthPassword,
                wipeShopDataConfirmed = wipeShopDataConfirmed,
                appContext = appContext
            )
            _uiState.value = res.fold(
                onSuccess = { msg -> AuthUiState(actionMessage = msg) },
                onFailure = { err -> AuthUiState(errorMessage = err.message ?: "Account deletion failed.") }
            )
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _uiState.value = AuthUiState()
        }
    }

    fun verifyCurrentPasscode(passcode: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val valid = authRepository.verifyCurrentUserReauth(passcode)
            onResult(valid)
        }
    }

    fun createUser(
        username: String,
        fullName: String,
        phone: String,
        password: String,
        roleId: String,
        branchIds: Set<String>
    ) {
        viewModelScope.launch {
            val res = authRepository.createUser(username, fullName, phone, password, roleId, branchIds)
            _uiState.value = res.fold(
                onSuccess = { AuthUiState(actionMessage = "User account created for ${it.fullName}.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not create user.") }
            )
        }
    }

    fun updateUserAccess(userId: String, roleId: String, branchIds: Set<String>, isActive: Boolean) {
        viewModelScope.launch {
            val res = authRepository.updateUserAccess(userId, roleId, branchIds, isActive)
            _uiState.value = res.fold(
                onSuccess = { AuthUiState(actionMessage = "User access updated.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not update user.") }
            )
        }
    }

    fun saveCustomRole(roleId: String?, name: String, description: String, permissions: Set<AppPermission>) {
        viewModelScope.launch {
            val res = authRepository.saveCustomRole(roleId, name, description, permissions)
            _uiState.value = res.fold(
                onSuccess = { AuthUiState(actionMessage = "Role ${it.name} saved.") },
                onFailure = { AuthUiState(errorMessage = it.message ?: "Could not save role.") }
            )
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, actionMessage = null)
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val operationsRepository: OperationsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(authRepository, operationsRepository) as T
        }
    }
}
