package com.gramsetu.feature.onboarding

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.GramPanchayat
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.CaptureConsentInput
import com.gramsetu.core.domain.repository.ConsentRepository
import com.gramsetu.core.domain.repository.LoginProfileInput
import com.gramsetu.core.domain.repository.LoginProfileResult
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ProfileSwitchResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import com.gramsetu.core.domain.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ProfileError {
    data class WrongPin(val attemptsRemaining: Int) : ProfileError

    data object LockedOut : ProfileError

    data object UsernameExists : ProfileError

    data object InvalidInput : ProfileError

    data object InvalidCredentials : ProfileError

    data class ServerMessage(val message: String) : ProfileError
}

data class ProfileSwitcherActions(
    val onRegisterResident: (String, String, String, String) -> Unit,
    val onUnlockProfile: (String, String) -> Unit,
    val onEnterGuestMode: () -> Unit,
    val onStartSahayakSession: (String, ConsentMode) -> Unit,
    val onSpeakConsentPrompt: (String) -> Unit,
    val onLogout: () -> Unit,
    val onDismissError: () -> Unit,
    val onLoginWithPin: (String, String) -> Unit = { _, _ -> },
    val onSelectTenant: (String, String) -> Unit = { _, _ -> },
    val onContinueActiveProfile: () -> Unit = {},
    val onEraseAccount: () -> Unit = {},
    val onWithdrawLatestConsent: () -> Unit = {},
    val onLogoutWithPin: (String) -> Unit = { onLogout() },
    val onEraseAccountWithPin: (String) -> Unit = { onEraseAccount() },
    val onWithdrawConsentWithPin: (String) -> Unit = { onWithdrawLatestConsent() },
)

@Immutable
data class ProfileSwitcherUiState(
    val profiles: List<UserProfile> = emptyList(),
    val activeProfile: UserProfile? = null,
    val availableTenants: List<GramPanchayat> = emptyList(),
    val selectedLanguage: LanguageCode = LanguageCode.HINDI,
    val selectedTenantId: String = DEFAULT_SEED_TENANT_ID,
    val selectedTenantName: String = DEFAULT_SEED_TENANT_NAME,
    val hasActiveConsent: Boolean = false,
    val statusNote: String? = null,
    val error: ProfileError? = null,
) {
    companion object {
        const val DEFAULT_SEED_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        const val DEFAULT_SEED_TENANT_NAME = "Rampur GP"
    }
}

@HiltViewModel
class ProfileSwitcherViewModel
    @Inject
    constructor(
        private val profileRepository: ProfileRepository,
        private val onboardingRepository: OnboardingRepository,
        private val consentRepository: ConsentRepository,
        private val sessionRepository: SessionRepository,
        private val audioPromptPlayer: AudioPromptPlayer,
    ) : ViewModel() {
        private val errorState = MutableStateFlow<ProfileError?>(null)
        private val tenantsState = MutableStateFlow<List<GramPanchayat>>(emptyList())
        private val statusNoteState = MutableStateFlow<String?>(null)

        val uiState: StateFlow<ProfileSwitcherUiState> =
            combine(
                profileRepository.profiles,
                profileRepository.activeProfile,
                onboardingRepository.preferences,
                tenantsState,
                errorState,
            ) { profiles, active, prefs, tenants, error ->
                val tenantId = prefs.selectedTenantId ?: ProfileSwitcherUiState.DEFAULT_SEED_TENANT_ID
                val tenantName =
                    prefs.selectedTenantName
                        ?: tenants.firstOrNull { it.id == tenantId }?.name
                        ?: ProfileSwitcherUiState.DEFAULT_SEED_TENANT_NAME
                ProfileSwitcherUiState(
                    profiles = profiles,
                    activeProfile = active,
                    availableTenants = tenants,
                    selectedLanguage = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    selectedTenantId = tenantId,
                    selectedTenantName = tenantName,
                    error = error,
                )
            }.combine(statusNoteState) { state, note ->
                state.copy(statusNote = note)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ProfileSwitcherUiState(),
            )

        init {
            viewModelScope.launch {
                val tenants = profileRepository.fetchTenants()
                if (tenants.isNotEmpty()) {
                    tenantsState.value = tenants
                    val current = uiState.value
                    val matched = tenants.firstOrNull { it.id == current.selectedTenantId }
                    if (matched != null &&
                        (matched.name != current.selectedTenantName || matched.bbox != null)
                    ) {
                        onboardingRepository.setSelectedTenantWithBbox(matched.id, matched.name, matched.bbox)
                    }
                }
            }
        }

        fun selectTenant(
            tenantId: String,
            tenantName: String,
        ) {
            viewModelScope.launch {
                val matched = tenantsState.value.firstOrNull { it.id == tenantId }
                onboardingRepository.setSelectedTenantWithBbox(tenantId, tenantName, matched?.bbox)
                statusNoteState.value = null
                errorState.value = null
            }
        }

        fun registerResident(
            username: String,
            displayName: String,
            ward: String,
            pin: String,
            onRegistered: () -> Unit = {},
        ) {
            viewModelScope.launch {
                val current = uiState.value
                val result =
                    profileRepository.registerResident(
                        RegisterResidentInput(
                            tenantId = current.selectedTenantId,
                            username = username,
                            pin = pin,
                            displayName = displayName,
                            language = current.selectedLanguage,
                            ward = ward.ifBlank { null },
                            tenantName = current.selectedTenantName,
                        ),
                    )
                when (result) {
                    is RegisterProfileResult.Success -> {
                        sessionRepository.endAssistedOrGuestSession()
                        errorState.value = null
                        statusNoteState.value = null
                        onRegistered()
                    }
                    RegisterProfileResult.UsernameAlreadyExists -> {
                        errorState.value = ProfileError.UsernameExists
                    }
                    is RegisterProfileResult.InvalidInput -> {
                        errorState.value = ProfileError.ServerMessage(result.reason)
                    }
                }
            }
        }

        fun loginWithPin(
            username: String,
            pin: String,
            onLoggedIn: () -> Unit = {},
        ) {
            viewModelScope.launch {
                val current = uiState.value
                when (
                    val result =
                        profileRepository.login(
                            LoginProfileInput(
                                tenantId = current.selectedTenantId,
                                tenantName = current.selectedTenantName,
                                username = username,
                                pin = pin,
                            ),
                        )
                ) {
                    is LoginProfileResult.Success -> {
                        sessionRepository.endAssistedOrGuestSession()
                        errorState.value = null
                        statusNoteState.value = null
                        onLoggedIn()
                    }
                    LoginProfileResult.InvalidCredentials -> {
                        errorState.value = ProfileError.InvalidCredentials
                    }
                    LoginProfileResult.LockedOut -> {
                        errorState.value = ProfileError.LockedOut
                    }
                    is LoginProfileResult.Failure -> {
                        errorState.value = ProfileError.ServerMessage(result.reason)
                    }
                }
            }
        }

        fun unlockProfile(
            profileId: String,
            pin: String,
            onUnlocked: () -> Unit = {},
        ) {
            viewModelScope.launch {
                when (val result = profileRepository.switchProfile(profileId, pin)) {
                    is ProfileSwitchResult.Success -> {
                        sessionRepository.endAssistedOrGuestSession()
                        onboardingRepository.setSelectedTenant(
                            result.profile.tenantId,
                            result.profile.tenantName.ifBlank { uiState.value.selectedTenantName },
                        )
                        errorState.value = null
                        onUnlocked()
                    }
                    is ProfileSwitchResult.InvalidPin -> {
                        errorState.value = ProfileError.WrongPin(result.attemptsRemaining)
                    }
                    is ProfileSwitchResult.LockedOut -> {
                        errorState.value = ProfileError.LockedOut
                    }
                    ProfileSwitchResult.NotFound -> {
                        errorState.value = ProfileError.InvalidInput
                    }
                }
            }
        }

        fun enterGuestMode(onEntered: () -> Unit = {}) {
            viewModelScope.launch {
                val current = uiState.value
                sessionRepository.enterGuestMode(current.selectedTenantId, current.selectedTenantName)
                onEntered()
            }
        }

        fun startSahayakSession(
            beneficiaryName: String,
            mode: ConsentMode,
            purpose: String,
            onStarted: () -> Unit = {},
        ) {
            viewModelScope.launch {
                val current = uiState.value
                val operator = current.activeProfile
                if (
                    operator == null ||
                    operator.role !in SAHAYAK_ELIGIBLE_ROLES ||
                    beneficiaryName.isBlank()
                ) {
                    errorState.value = ProfileError.InvalidInput
                    return@launch
                }
                val consent =
                    consentRepository.recordConsent(
                        CaptureConsentInput(
                            tenantId = current.selectedTenantId,
                            operatorId = operator.id,
                            beneficiaryName = beneficiaryName.trim(),
                            purpose = purpose,
                            mode = mode,
                            consentGranted = true,
                        ),
                    )
                sessionRepository.startSahayakSession(
                    operator = operator,
                    beneficiaryId = consent.beneficiaryId,
                    beneficiaryName = consent.beneficiaryName,
                    consentLogId = consent.id,
                )
                errorState.value = null
                onStarted()
            }
        }

        fun withdrawLatestConsent(
            pin: String,
            successNote: String,
        ) {
            viewModelScope.launch {
                if (!verifyActiveProfilePin(pin)) return@launch
                val tenantId = uiState.value.selectedTenantId
                val latest =
                    consentRepository.observeConsentsForTenant(tenantId).first()
                        .firstOrNull { it.withdrawnAtEpochMs == null }
                if (latest != null && consentRepository.withdrawConsent(latest.id, "Withdrawn on device")) {
                    statusNoteState.value = successNote
                } else {
                    errorState.value = ProfileError.ServerMessage("No synced active consent found to withdraw.")
                }
            }
        }

        fun eraseActiveAccount(pin: String) {
            viewModelScope.launch {
                if (!verifyActiveProfilePin(pin)) return@launch
                val outcome = profileRepository.eraseMyAccount()
                if (outcome.isSuccess) {
                    sessionRepository.endAssistedOrGuestSession()
                    errorState.value = null
                } else {
                    errorState.value =
                        ProfileError.ServerMessage(outcome.exceptionOrNull()?.message ?: "Account erasure failed")
                }
            }
        }

        fun speakConsentPrompt(prompt: String) {
            audioPromptPlayer.speak(prompt, uiState.value.selectedLanguage)
        }

        fun logout(pin: String) {
            viewModelScope.launch {
                if (!verifyActiveProfilePin(pin)) return@launch
                errorState.value = null
                sessionRepository.endAssistedOrGuestSession()
                profileRepository.logout()
            }
        }

        private suspend fun verifyActiveProfilePin(pin: String): Boolean {
            val active = uiState.value.activeProfile
            return if (active == null) {
                errorState.value = ProfileError.InvalidInput
                false
            } else {
                when (val result = profileRepository.switchProfile(active.id, pin)) {
                    is ProfileSwitchResult.Success -> true
                    is ProfileSwitchResult.InvalidPin -> {
                        errorState.value = ProfileError.WrongPin(result.attemptsRemaining)
                        false
                    }
                    is ProfileSwitchResult.LockedOut -> {
                        errorState.value = ProfileError.LockedOut
                        false
                    }
                    ProfileSwitchResult.NotFound -> {
                        errorState.value = ProfileError.InvalidInput
                        false
                    }
                }
            }
        }

        fun clearError() {
            errorState.value = null
        }

        companion object {
            val SAHAYAK_ELIGIBLE_ROLES = setOf(UserRole.SAHAYAK, UserRole.OFFICIAL, UserRole.ADMIN)
        }
    }
