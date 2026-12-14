package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.model.GramPanchayat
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
    val tenantName: String = "",
)

data class LoginProfileInput(
    val tenantId: String,
    val tenantName: String = "",
    val username: String,
    val pin: String,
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

sealed interface LoginProfileResult {
    data class Success(val profile: UserProfile) : LoginProfileResult

    data object InvalidCredentials : LoginProfileResult

    data object LockedOut : LoginProfileResult

    data class Failure(val reason: String) : LoginProfileResult
}

sealed interface ServerLinkResult {
    data class Linked(val profile: UserProfile) : ServerLinkResult

    data class InvalidPin(val attemptsRemaining: Int) : ServerLinkResult

    data object LockedOut : ServerLinkResult

    data class NeedsSignIn(val reason: String) : ServerLinkResult

    data class Offline(val reason: String) : ServerLinkResult
}

/**
 * Manages shared-device multi-user PIN profiles inside encrypted Room and syncs JWT auth.
 */
interface ProfileRepository {
    val profiles: Flow<List<UserProfile>>
    val activeProfile: Flow<UserProfile?>

    suspend fun fetchTenants(): List<GramPanchayat> = emptyList()

    fun observeHasServerTokens(profileId: String): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)

    suspend fun hasServerTokens(profileId: String): Boolean = false

    suspend fun linkActiveProfileOnline(pin: String): ServerLinkResult {
        return ServerLinkResult.Offline("Online linking unavailable")
    }

    suspend fun registerResident(input: RegisterResidentInput): RegisterProfileResult

    suspend fun login(input: LoginProfileInput): LoginProfileResult = LoginProfileResult.Failure("Login disabled")

    suspend fun switchProfile(
        profileId: String,
        pin: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ProfileSwitchResult

    suspend fun eraseMyAccount(): Result<Unit> = Result.success(Unit)

    suspend fun logout()
}
