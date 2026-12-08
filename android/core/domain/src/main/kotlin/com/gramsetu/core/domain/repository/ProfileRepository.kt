package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

data class RegisterResidentInput(
    val tenantId: String,
    val username: String,
    val pin: String,
    val displayName: String,
    val language: LanguageCode,
    val ward: String?,
)

sealed interface ProfileSwitchResult {
    data class Success(val profile: UserProfile) : ProfileSwitchResult

    data class InvalidPin(val attemptsRemaining: Int) : ProfileSwitchResult

    data class LockedOut(val lockedUntilEpochMs: Long) : ProfileSwitchResult

    data object NotFound : ProfileSwitchResult
}

sealed interface RegisterProfileResult {
    data class Success(val profile: UserProfile) : RegisterProfileResult

    data object UsernameAlreadyExists : RegisterProfileResult

    data class InvalidInput(val reason: String) : RegisterProfileResult
}

/**
 * Manages shared-device multi-user PIN profiles inside encrypted Room.
 */
interface ProfileRepository {
    val profiles: Flow<List<UserProfile>>
    val activeProfile: Flow<UserProfile?>

    suspend fun registerResident(input: RegisterResidentInput): RegisterProfileResult

    suspend fun switchProfile(
        profileId: String,
        pin: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ProfileSwitchResult

    suspend fun logout()
}
