package com.gramsetu.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ServerLinkResult
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import com.gramsetu.core.domain.sync.GrievanceDraft
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AppAuthSessionState {
    data object Loading : AppAuthSessionState

    data class Ready(
        val selectedLanguage: LanguageCode?,
        val selectedTenantId: String?,
        val sessionMode: SessionMode?,
        val activeTenantId: String,
        val notices: List<CachedNotice>,
        val noticesFreshness: FreshnessRecord?,
        val grievances: List<GrievanceDraft>,
        val pendingOutboxCount: Int,
        val needsAttentionCount: Int,
        val needsServerSignIn: Boolean,
        val isRefreshingSync: Boolean,
        val syncErrorMessage: String?,
        val serverLinkStatusMessage: String?,
        val isLinkingServer: Boolean,
    ) : AppAuthSessionState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel
    @Inject
    constructor(
        private val onboardingRepository: Lazy<OnboardingRepository>,
        private val sessionRepository: Lazy<SessionRepository>,
        private val outboxRepository: Lazy<OutboxRepository>,
        private val outboxScheduler: Lazy<OutboxScheduler>,
        private val deltaSyncRepository: Lazy<DeltaSyncRepository>,
        private val profileRepository: Lazy<ProfileRepository>,
    ) : ViewModel() {
        private val syncControls = MutableStateFlow(SyncUiFlags())

        private data class SyncUiFlags(
            val isRefreshingSync: Boolean = false,
            val syncErrorMessage: String? = null,
            val serverLinkStatusMessage: String? = null,
            val isLinkingServer: Boolean = false,
        )

        private data class CoreSessionBundle(
            val language: LanguageCode?,
            val selectedTenantId: String?,
            val sessionMode: SessionMode?,
            val activeTenantId: String,
            val activeProfileId: String?,
        )

        private data class SyncDataBundle(
            val notices: List<CachedNotice>,
            val freshness: FreshnessRecord?,
            val grievances: List<GrievanceDraft>,
            val pendingCount: Int,
            val needsAttentionCount: Int,
            val hasServerTokens: Boolean,
        )

        private val coreSessionFlow: Flow<CoreSessionBundle> =
            combine(
                onboardingRepository.get().preferences,
                sessionRepository.get().sessionMode,
            ) { prefs, mode ->
                val activeTenantId =
                    when (mode) {
                        is SessionMode.Guest -> mode.tenantId
                        is SessionMode.Resident -> mode.profile.tenantId
                        is SessionMode.SahayakAssisted -> mode.operatorProfile.tenantId
                        null -> prefs.selectedTenantId ?: FALLBACK_TENANT_ID
                    }
                val profileId =
                    when (mode) {
                        is SessionMode.Resident -> mode.profile.id
                        is SessionMode.SahayakAssisted -> mode.operatorProfile.id
                        is SessionMode.Guest, null -> null
                    }
                CoreSessionBundle(
                    language = prefs.selectedLanguage,
                    selectedTenantId = prefs.selectedTenantId,
                    sessionMode = mode,
                    activeTenantId = activeTenantId,
                    activeProfileId = profileId,
                )
            }

        private val scopedDataFlow: Flow<SyncDataBundle> =
            coreSessionFlow.flatMapLatest { core ->
                val profileId = core.activeProfileId
                val grievancesFlow =
                    if (profileId != null) {
                        outboxRepository.get().observeGrievancesForProfile(core.activeTenantId, profileId)
                    } else {
                        flowOf(emptyList())
                    }
                val pendingFlow =
                    if (profileId != null) {
                        outboxRepository.get().observePendingCountForProfile(profileId)
                    } else {
                        flowOf(0)
                    }
                val attentionFlow =
                    if (profileId != null) {
                        outboxRepository.get().observeNeedsAttentionCountForProfile(profileId)
                    } else {
                        flowOf(0)
                    }
                val tokenFlow =
                    if (profileId != null) {
                        profileRepository.get().observeHasServerTokens(profileId)
                    } else {
                        flowOf(true)
                    }

                combine(
                    deltaSyncRepository.get().observeNotices(core.activeTenantId),
                    deltaSyncRepository.get().observeFreshness(core.activeTenantId, "notices"),
                    grievancesFlow,
                    pendingFlow,
                    attentionFlow,
                    tokenFlow,
                ) { values ->
                    @Suppress("UNCHECKED_CAST")
                    SyncDataBundle(
                        notices = values[0] as List<CachedNotice>,
                        freshness = values[1] as FreshnessRecord?,
                        grievances = values[2] as List<GrievanceDraft>,
                        pendingCount = values[3] as Int,
                        needsAttentionCount = values[4] as Int,
                        hasServerTokens = values[5] as Boolean,
                    )
                }
            }

        val uiState: StateFlow<AppAuthSessionState> =
            combine(coreSessionFlow, scopedDataFlow, syncControls) { core, data, flags ->
                val isAuthenticatedMode =
                    core.sessionMode is SessionMode.Resident || core.sessionMode is SessionMode.SahayakAssisted
                val needsSignIn = isAuthenticatedMode && !data.hasServerTokens
                AppAuthSessionState.Ready(
                    selectedLanguage = core.language,
                    selectedTenantId = core.selectedTenantId,
                    sessionMode = core.sessionMode,
                    activeTenantId = core.activeTenantId,
                    notices = data.notices,
                    noticesFreshness = data.freshness,
                    grievances = data.grievances,
                    pendingOutboxCount = data.pendingCount,
                    needsAttentionCount = data.needsAttentionCount,
                    needsServerSignIn = needsSignIn,
                    isRefreshingSync = flags.isRefreshingSync,
                    syncErrorMessage = flags.syncErrorMessage,
                    serverLinkStatusMessage = flags.serverLinkStatusMessage,
                    isLinkingServer = flags.isLinkingServer,
                )
            }
                .flowOn(Dispatchers.IO)
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = AppAuthSessionState.Loading,
                )

        fun refreshSync() {
            val ready = uiState.value as? AppAuthSessionState.Ready ?: return
            viewModelScope.launch(Dispatchers.IO) {
                syncControls.value =
                    syncControls.value.copy(
                        isRefreshingSync = true,
                        syncErrorMessage = null,
                        serverLinkStatusMessage = null,
                    )
                outboxScheduler.get().scheduleImmediateOrWhenOnline()
                val noticeOutcome = deltaSyncRepository.get().syncNotices(ready.activeTenantId)
                deltaSyncRepository.get().syncSchemes(ready.activeTenantId)
                syncControls.value =
                    syncControls.value.copy(
                        isRefreshingSync = false,
                        syncErrorMessage =
                            if (noticeOutcome.offlineFallback) noticeOutcome.errorMessage else null,
                    )
            }
        }

        fun linkProfileAndResumeSync(pin: String) {
            viewModelScope.launch(Dispatchers.IO) {
                syncControls.value =
                    syncControls.value.copy(isLinkingServer = true, serverLinkStatusMessage = null)
                val message =
                    when (val res = profileRepository.get().linkActiveProfileOnline(pin)) {
                        is ServerLinkResult.Linked -> {
                            outboxScheduler.get().scheduleImmediateOrWhenOnline()
                            null
                        }
                        is ServerLinkResult.InvalidPin ->
                            "Incorrect PIN. ${res.attemptsRemaining} attempt(s) left."
                        ServerLinkResult.LockedOut ->
                            "Profile temporarily locked after repeated failed PIN attempts."
                        is ServerLinkResult.NeedsSignIn -> res.reason
                        is ServerLinkResult.Offline -> res.reason
                    }
                syncControls.value =
                    syncControls.value.copy(
                        isLinkingServer = false,
                        serverLinkStatusMessage = message,
                    )
            }
        }

        fun clearServerLinkMessage() {
            syncControls.value = syncControls.value.copy(serverLinkStatusMessage = null)
        }

        fun endAssistedOrGuestSession(onCompleted: () -> Unit) {
            viewModelScope.launch(Dispatchers.IO) {
                sessionRepository.get().endAssistedOrGuestSession()
                onCompleted()
            }
        }

        private companion object {
            const val FALLBACK_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        }
    }
