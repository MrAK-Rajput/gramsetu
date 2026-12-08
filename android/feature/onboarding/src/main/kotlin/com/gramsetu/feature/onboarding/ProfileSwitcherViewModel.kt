package com.gramsetu.feature.onboarding

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ProfileSwitchResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ProfileError {
    data class WrongPin(val attemptsRemaining: Int) : ProfileError

    data object LockedOut : ProfileError

    data object UsernameExists : ProfileError

    data object InvalidInput : ProfileError
}

data class ProfileSwitcherActions(
    val onRegisterResident: (String, String, String, String) -> Unit,
    val onUnlockProfile: (String, String) -> Unit,
    val onLogout: () -> Unit,
    val onDismissError: () -> Unit,
)

@Immutable
data class ProfileSwitcherUiState(
    val profiles: List<UserProfile> = emptyList(),
    val activeProfile: UserProfile? = null,
    val selectedLanguage: LanguageCode = LanguageCode.HINDI,
    val selectedTenantId: String = DEFAULT_SEED_TENANT_ID,
    val error: ProfileError? = null,
) {
    companion object {
        const val DEFAULT_SEED_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
    }
}

@HiltViewModel
class ProfileSwitcherViewModel
    @Inject
    constructor(
        private val profileRepository: ProfileRepository,
        onboardingRepository: OnboardingRepository,
    ) : ViewModel() {
        private val errorState = MutableStateFlow<ProfileError?>(null)

        val uiState: StateFlow<ProfileSwitcherUiState> =
            combine(
                profileRepository.profiles,
                profileRepository.activeProfile,
                onboardingRepository.preferences,
                errorState,
            ) { profiles, active, prefs, error ->
                ProfileSwitcherUiState(
                    profiles = profiles,
                    activeProfile = active,
                    selectedLanguage = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    selectedTenantId =
                        prefs.selectedTenantId
                            ?: ProfileSwitcherUiState.DEFAULT_SEED_TENANT_ID,
                    error = error,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ProfileSwitcherUiState(),
            )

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
                        ),
                    )
                when (result) {
                    is RegisterProfileResult.Success -> {
                        errorState.value = null
                        onRegistered()
                    }
                    RegisterProfileResult.UsernameAlreadyExists -> {
                        errorState.value = ProfileError.UsernameExists
                    }
                    is RegisterProfileResult.InvalidInput -> {
                        errorState.value = ProfileError.InvalidInput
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

        fun logout() {
            viewModelScope.launch {
                errorState.value = null
                profileRepository.logout()
            }
        }

        fun clearError() {
            errorState.value = null
        }
    }
