package com.gramsetu.feature.onboarding

import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import com.gramsetu.core.domain.sync.GrievanceDraft

data class OnboardingSyncOverview(
    val noticesFreshness: FreshnessRecord? = null,
    val notices: List<CachedNotice> = emptyList(),
    val grievances: List<GrievanceDraft> = emptyList(),
    val pendingOutboxCount: Int = 0,
    val nowEpochMs: Long? = null,
    val isRefreshingSync: Boolean = false,
    val syncErrorMessage: String? = null,
    val needsServerSignIn: Boolean = false,
    val needsAttentionCount: Int = 0,
)

data class OnboardingShellActions(
    val onChangeLanguage: () -> Unit,
    val onSwitchProfile: () -> Unit,
    val onEndAssistedOrGuest: () -> Unit,
    val onContinue: () -> Unit,
    val onRefreshSync: () -> Unit = {},
    val onRequestServerSignIn: () -> Unit = {},
    val onOpenGrievance: () -> Unit = {},
    val onOpenMyComplaints: () -> Unit = {},
    val onOpenAssistant: () -> Unit = {},
    val onOpenFieldMode: () -> Unit = {},
)
