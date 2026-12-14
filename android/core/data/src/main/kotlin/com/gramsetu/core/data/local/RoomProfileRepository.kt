package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.OutboxDao
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.remote.AuthApi
import com.gramsetu.core.data.remote.GramSetuPublicApi
import com.gramsetu.core.data.remote.LoginRequestDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.remote.RegisterRequestDto
import com.gramsetu.core.data.remote.TokenResponseDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.data.security.PinHasher
import com.gramsetu.core.domain.model.GramPanchayat
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.LoginProfileInput
import com.gramsetu.core.domain.repository.LoginProfileResult
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ProfileSwitchResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import com.gramsetu.core.domain.repository.ServerLinkResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomProfileRepository
    @Inject
    @Suppress("LongParameterList")
    constructor(
        private val profileDao: ProfileDao,
        private val authApi: AuthApi? = null,
        private val publicApi: GramSetuPublicApi? = null,
        private val tokenStore: EncryptedTokenStore? = null,
        private val json: Json = Json { ignoreUnknownKeys = true },
        private val outboxDao: OutboxDao? = null,
        private val outboxScheduler: OutboxScheduler? = null,
    ) : ProfileRepository {
        constructor(profileDao: ProfileDao) : this(profileDao, null, null, null, Json, null, null)

        constructor(
            profileDao: ProfileDao,
            authApi: AuthApi?,
            publicApi: GramSetuPublicApi?,
            tokenStore: EncryptedTokenStore?,
            json: Json,
        ) : this(profileDao, authApi, publicApi, tokenStore, json, null, null)

        override val profiles: Flow<List<UserProfile>> =
            profileDao.observeAll().map { entities -> entities.map { it.toDomain() } }

        override val activeProfile: Flow<UserProfile?> =
            profileDao.observeActive().map { entity -> entity?.toDomain() }

        override fun observeHasServerTokens(profileId: String): Flow<Boolean> {
            return tokenStore?.observeHasTokens(profileId) ?: flowOf(false)
        }

        override suspend fun hasServerTokens(profileId: String): Boolean = tokenStore?.hasTokens(profileId) ?: false

        override suspend fun fetchTenants(): List<GramPanchayat> {
            val api = publicApi ?: return emptyList()
            return try {
                api.listTenants().map { it.toDomain() }
            } catch (_: IOException) {
                emptyList()
            } catch (_: SerializationException) {
                emptyList()
            }
        }

        override suspend fun registerResident(input: RegisterResidentInput): RegisterProfileResult {
            val normalizedUsername = input.username.trim().lowercase()
            val displayName = input.displayName.trim()
            val validationError = validateRegistration(normalizedUsername, displayName, input.pin)
            return when {
                validationError != null -> RegisterProfileResult.InvalidInput(validationError)
                profileDao.getByUsername(input.tenantId, normalizedUsername) != null ->
                    RegisterProfileResult.UsernameAlreadyExists
                authApi == null -> {
                    val saved = persistLocalProfile(input, normalizedUsername, displayName)
                    RegisterProfileResult.Success(saved.toDomain())
                }
                else -> registerViaServerOrOfflineFallback(input, normalizedUsername, displayName)
            }
        }

        private suspend fun registerViaServerOrOfflineFallback(
            input: RegisterResidentInput,
            normalizedUsername: String,
            displayName: String,
        ): RegisterProfileResult {
            val api = authApi ?: return RegisterProfileResult.InvalidInput("Auth client unavailable")
            return try {
                val resp =
                    api.register(
                        RegisterRequestDto(
                            tenantId = input.tenantId,
                            username = normalizedUsername,
                            pin = input.pin,
                            displayName = displayName,
                            language = input.language.tag,
                            ward = input.ward?.trim()?.takeIf { it.isNotEmpty() },
                        ),
                    )
                val body = resp.body()
                when {
                    resp.isSuccessful && body != null -> {
                        val saved =
                            saveAuthenticatedProfile(
                                AuthProfileSeed(
                                    tenantId = input.tenantId,
                                    tenantName = input.tenantName,
                                    username = normalizedUsername,
                                    pin = input.pin,
                                    fallbackDisplayName = displayName,
                                    fallbackLanguage = input.language.tag,
                                    fallbackWard = input.ward,
                                ),
                                tokens = body,
                            )
                        RegisterProfileResult.Success(saved.toDomain())
                    }
                    resp.code() == HTTP_CONFLICT -> RegisterProfileResult.UsernameAlreadyExists
                    else -> RegisterProfileResult.InvalidInput(ProblemDetailParser.parseMessage(json, resp))
                }
            } catch (_: IOException) {
                val saved = persistLocalProfile(input, normalizedUsername, displayName)
                RegisterProfileResult.Success(saved.toDomain())
            } catch (e: SerializationException) {
                RegisterProfileResult.InvalidInput(e.message ?: "Malformed auth response")
            }
        }

        override suspend fun login(input: LoginProfileInput): LoginProfileResult {
            val api = authApi
            val normalizedUsername = input.username.trim().lowercase()
            return when {
                api == null -> LoginProfileResult.Failure("Server auth not configured")
                normalizedUsername.length < 3 || !PinHasher.isValidPinFormat(input.pin) ->
                    LoginProfileResult.InvalidCredentials
                else -> executeLoginRequest(api, input, normalizedUsername)
            }
        }

        private suspend fun executeLoginRequest(
            api: AuthApi,
            input: LoginProfileInput,
            normalizedUsername: String,
        ): LoginProfileResult {
            return try {
                val resp =
                    api.login(
                        LoginRequestDto(
                            tenantId = input.tenantId,
                            username = normalizedUsername,
                            pin = input.pin,
                        ),
                    )
                val body = resp.body()
                when {
                    resp.isSuccessful && body != null -> {
                        val saved =
                            saveAuthenticatedProfile(
                                AuthProfileSeed(
                                    tenantId = input.tenantId,
                                    tenantName = input.tenantName,
                                    username = normalizedUsername,
                                    pin = input.pin,
                                    fallbackDisplayName = normalizedUsername,
                                    fallbackLanguage = "hi",
                                    fallbackWard = null,
                                ),
                                tokens = body,
                            )
                        LoginProfileResult.Success(saved.toDomain())
                    }
                    resp.code() == HTTP_LOCKED -> LoginProfileResult.LockedOut
                    resp.code() == HTTP_UNAUTHORIZED -> LoginProfileResult.InvalidCredentials
                    else -> LoginProfileResult.Failure(ProblemDetailParser.parseMessage(json, resp))
                }
            } catch (_: IOException) {
                LoginProfileResult.Failure("Server unreachable; check connection.")
            } catch (e: SerializationException) {
                LoginProfileResult.Failure(e.message ?: "Malformed auth response")
            }
        }

        private suspend fun saveAuthenticatedProfile(
            seed: AuthProfileSeed,
            tokens: TokenResponseDto,
        ): ProfileEntity {
            val bearer = "Bearer ${tokens.accessToken}"
            val me = runCatching { authApi?.getMe(bearer) }.getOrNull()?.takeIf { it.isSuccessful }?.body()
            val resolvedId = me?.userId ?: UUID.randomUUID().toString()
            val existingLocal = profileDao.getByUsername(seed.tenantId, seed.username)
            if (existingLocal != null && existingLocal.id != resolvedId) {
                outboxDao?.reassignProfileOwnership(existingLocal.id, resolvedId)
                tokenStore?.clearTokens(existingLocal.id)
                profileDao.deleteById(existingLocal.id)
            }
            val hashed = PinHasher.hash(seed.pin)
            val entity =
                ProfileEntity(
                    id = resolvedId,
                    tenantId = me?.tenantId ?: tokens.tenantId,
                    username = me?.username ?: seed.username,
                    displayName = me?.displayName ?: seed.fallbackDisplayName,
                    pinHash = hashed.hashBase64,
                    pinSalt = hashed.saltBase64,
                    language = me?.language ?: seed.fallbackLanguage,
                    ward = me?.ward ?: seed.fallbackWard?.trim()?.takeIf { it.isNotEmpty() },
                    role = me?.role ?: tokens.role,
                    createdAtEpochMs = existingLocal?.createdAtEpochMs ?: System.currentTimeMillis(),
                    tenantName = seed.tenantName.ifBlank { existingLocal?.tenantName.orEmpty() },
                    syncLinked = true,
                )
            profileDao.upsertAndActivate(entity)
            tokenStore?.saveTokens(resolvedId, tokens.accessToken, tokens.refreshToken)
            outboxScheduler?.scheduleImmediateOrWhenOnline()
            return profileDao.getById(resolvedId) ?: entity.copy(isActiveSession = true)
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

        private suspend fun persistLocalProfile(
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
                    tenantName = input.tenantName,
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
                    refreshServerTokenOnSwitch(profile, pin)
                    val updated = profileDao.getById(profile.id) ?: profile.copy(isActiveSession = true)
                    ProfileSwitchResult.Success(updated.toDomain())
                }
            }
        }

        override suspend fun linkActiveProfileOnline(pin: String): ServerLinkResult {
            val active =
                profileDao.getActive()
                    ?: return ServerLinkResult.NeedsSignIn("No active profile selected.")
            val now = System.currentTimeMillis()
            val lockedUntil = active.lockedUntilEpochMs
            return when {
                lockedUntil != null && lockedUntil > now -> ServerLinkResult.LockedOut
                !PinHasher.verify(pin, active.pinHash, active.pinSalt) -> {
                    when (val fail = recordFailedAttempt(active, now)) {
                        is ProfileSwitchResult.LockedOut -> ServerLinkResult.LockedOut
                        is ProfileSwitchResult.InvalidPin ->
                            ServerLinkResult.InvalidPin(fail.attemptsRemaining)
                        else -> ServerLinkResult.NeedsSignIn("Invalid PIN.")
                    }
                }
                else -> linkProfileOnlineInternal(active, pin)
            }
        }

        private suspend fun linkProfileOnlineInternal(
            profile: ProfileEntity,
            pin: String,
        ): ServerLinkResult {
            val api = authApi ?: return ServerLinkResult.Offline("Server client not configured.")
            return try {
                val loginResp =
                    api.login(
                        LoginRequestDto(
                            tenantId = profile.tenantId,
                            username = profile.username,
                            pin = pin,
                        ),
                    )
                val loginBody = loginResp.body()
                when {
                    loginResp.isSuccessful && loginBody != null ->
                        ServerLinkResult.Linked(saveAuthenticatedProfile(seedFrom(profile, pin), loginBody).toDomain())
                    loginResp.code() == HTTP_LOCKED -> ServerLinkResult.LockedOut
                    loginResp.code() == HTTP_UNAUTHORIZED && !profile.syncLinked ->
                        registerOfflineProfileOnline(api, profile, pin)
                    else -> ServerLinkResult.NeedsSignIn(ProblemDetailParser.parseMessage(json, loginResp))
                }
            } catch (e: IOException) {
                ServerLinkResult.Offline(ProblemDetailParser.formatNetworkError(e))
            } catch (e: SerializationException) {
                ServerLinkResult.Offline(e.message ?: "Malformed auth response")
            }
        }

        private suspend fun registerOfflineProfileOnline(
            api: AuthApi,
            profile: ProfileEntity,
            pin: String,
        ): ServerLinkResult {
            val regResp =
                api.register(
                    RegisterRequestDto(
                        tenantId = profile.tenantId,
                        username = profile.username,
                        pin = pin,
                        displayName = profile.displayName,
                        language = profile.language,
                        ward = profile.ward,
                    ),
                )
            val regBody = regResp.body()
            return when {
                regResp.isSuccessful && regBody != null ->
                    ServerLinkResult.Linked(saveAuthenticatedProfile(seedFrom(profile, pin), regBody).toDomain())
                regResp.code() == HTTP_CONFLICT ->
                    ServerLinkResult.NeedsSignIn(
                        "Account exists on server with a different PIN; sign in with server PIN.",
                    )
                else -> ServerLinkResult.NeedsSignIn(ProblemDetailParser.parseMessage(json, regResp))
            }
        }

        private fun seedFrom(
            profile: ProfileEntity,
            pin: String,
        ): AuthProfileSeed =
            AuthProfileSeed(
                tenantId = profile.tenantId,
                tenantName = profile.tenantName,
                username = profile.username,
                pin = pin,
                fallbackDisplayName = profile.displayName,
                fallbackLanguage = profile.language,
                fallbackWard = profile.ward,
            )

        private suspend fun refreshServerTokenOnSwitch(
            profile: ProfileEntity,
            pin: String,
        ) {
            if (authApi == null) return
            if (tokenStore?.getTokens(profile.id) != null) {
                outboxScheduler?.scheduleImmediateOrWhenOnline()
                return
            }
            linkProfileOnlineInternal(profile, pin)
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

        override suspend fun eraseMyAccount(): Result<Unit> {
            val active =
                profileDao.getActive()
                    ?: return Result.failure(IllegalStateException("No active profile to erase"))
            val api = authApi
            val bearer = tokenStore?.getTokens(active.id)?.accessToken?.let { "Bearer $it" }
            return if (api != null && bearer != null) {
                try {
                    val resp = api.deleteMe(bearer)
                    if (resp.isSuccessful) {
                        outboxDao?.deleteAllForProfile(active.id)
                        tokenStore?.clearTokens(active.id)
                        profileDao.deleteById(active.id)
                        Result.success(Unit)
                    } else {
                        Result.failure(IllegalStateException(ProblemDetailParser.parseMessage(json, resp)))
                    }
                } catch (e: IOException) {
                    Result.failure(e)
                }
            } else {
                outboxDao?.deleteAllForProfile(active.id)
                tokenStore?.clearTokens(active.id)
                profileDao.deleteById(active.id)
                Result.success(Unit)
            }
        }

        override suspend fun logout() {
            profileDao.clearAllActiveSessions()
        }

        private data class AuthProfileSeed(
            val tenantId: String,
            val tenantName: String,
            val username: String,
            val pin: String,
            val fallbackDisplayName: String,
            val fallbackLanguage: String,
            val fallbackWard: String?,
        )

        companion object {
            const val MAX_FAILED_ATTEMPTS = 5
            const val LOCKOUT_DURATION_MS = 5 * 60 * 1000L
            private const val HTTP_UNAUTHORIZED = 401
            private const val HTTP_CONFLICT = 409
            private const val HTTP_LOCKED = 423
        }
    }
