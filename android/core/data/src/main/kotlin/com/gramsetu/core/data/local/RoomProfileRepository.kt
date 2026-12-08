package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.security.PinHasher
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ProfileSwitchResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomProfileRepository
    @Inject
    constructor(
        private val profileDao: ProfileDao,
    ) : ProfileRepository {
        override val profiles: Flow<List<UserProfile>> =
            profileDao.observeAll().map { entities -> entities.map { it.toDomain() } }

        override val activeProfile: Flow<UserProfile?> =
            profileDao.observeActive().map { entity -> entity?.toDomain() }

        override suspend fun registerResident(input: RegisterResidentInput): RegisterProfileResult {
            val normalizedUsername = input.username.trim().lowercase()
            val displayName = input.displayName.trim()
            val validationError = validateRegistration(normalizedUsername, displayName, input.pin)
            return when {
                validationError != null -> RegisterProfileResult.InvalidInput(validationError)
                profileDao.getByUsername(input.tenantId, normalizedUsername) != null ->
                    RegisterProfileResult.UsernameAlreadyExists
                else -> {
                    val saved = persistNewResident(input, normalizedUsername, displayName)
                    RegisterProfileResult.Success(saved.toDomain())
                }
            }
        }

        private fun validateRegistration(
            username: String,
            displayName: String,
            pin: String,
        ): String? {
            return when {
                username.length < 3 -> "Username must be at least 3 characters."
                displayName.isEmpty() -> "Display name is required."
                !PinHasher.isValidPinFormat(pin) -> "PIN must be 4 to 6 digits."
                else -> null
            }
        }

        private suspend fun persistNewResident(
            input: RegisterResidentInput,
            normalizedUsername: String,
            displayName: String,
        ): ProfileEntity {
            val hashed = PinHasher.hash(input.pin)
            val entity =
                ProfileEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = input.tenantId,
                    username = normalizedUsername,
                    displayName = displayName,
                    pinHash = hashed.hashBase64,
                    pinSalt = hashed.saltBase64,
                    language = input.language.tag,
                    ward = input.ward?.trim()?.takeIf { it.isNotEmpty() },
                    role = UserRole.RESIDENT.wireValue,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
            profileDao.insertAndActivate(entity)
            return profileDao.getById(entity.id) ?: entity.copy(isActiveSession = true)
        }

        override suspend fun switchProfile(
            profileId: String,
            pin: String,
            nowEpochMs: Long,
        ): ProfileSwitchResult {
            val profile = profileDao.getById(profileId)
            val lockedUntil = profile?.lockedUntilEpochMs
            return when {
                profile == null -> ProfileSwitchResult.NotFound
                lockedUntil != null && lockedUntil > nowEpochMs -> ProfileSwitchResult.LockedOut(lockedUntil)
                !PinHasher.verify(pin, profile.pinHash, profile.pinSalt) ->
                    recordFailedAttempt(profile, nowEpochMs)
                else -> {
                    profileDao.activateProfile(profile.id)
                    val updated = profileDao.getById(profile.id) ?: profile.copy(isActiveSession = true)
                    ProfileSwitchResult.Success(updated.toDomain())
                }
            }
        }

        private suspend fun recordFailedAttempt(
            profile: ProfileEntity,
            nowEpochMs: Long,
        ): ProfileSwitchResult {
            val nextAttempts = profile.failedPinAttempts + 1
            return if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
                val lockoutUntil = nowEpochMs + LOCKOUT_DURATION_MS
                profileDao.updateFailureState(profile.id, nextAttempts, lockoutUntil)
                ProfileSwitchResult.LockedOut(lockoutUntil)
            } else {
                profileDao.updateFailureState(profile.id, nextAttempts, null)
                ProfileSwitchResult.InvalidPin(attemptsRemaining = MAX_FAILED_ATTEMPTS - nextAttempts)
            }
        }

        override suspend fun logout() {
            profileDao.clearAllActiveSessions()
        }

        companion object {
            const val MAX_FAILED_ATTEMPTS = 5
            const val LOCKOUT_DURATION_MS = 300_000L
        }
    }
