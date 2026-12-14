package com.gramsetu.feature.hub

import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord

enum class HubTab {
    NOTICES,
    WEATHER_MANDI,
    DIRECTORY_WORKS,
    PORTALS_CHARTER,
}

data class PanchayatHubUiState(
    val language: LanguageCode = LanguageCode.HINDI,
    val sessionMode: SessionMode? = null,
    val selectedTab: HubTab = HubTab.NOTICES,
    val selectedCategory: String? = null,
    val notices: List<CachedNotice> = emptyList(),
    val directory: List<DirectoryItem> = emptyList(),
    val works: List<PublicWorkItem> = emptyList(),
    val charter: CachedCharter? = null,
    val weather: WeatherFeedCard? = null,
    val mandi: MandiFeedCard? = null,
    val portals: PortalFeedCard? = null,
    val freshness: FreshnessRecord? = null,
    val playingNoticeId: String? = null,
    val isCacheLoaded: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val nowEpochMs: Long? = null,
)

data class PanchayatHubActions(
    val onBack: () -> Unit,
    val onEndAssistedOrGuest: () -> Unit,
    val onRefresh: () -> Unit,
    val onSelectTab: (HubTab) -> Unit,
    val onSelectCategory: (String?) -> Unit,
    val onToggleListenNotice: (CachedNotice) -> Unit,
    val onOpenPortalUrl: (String) -> Unit,
    val onDismissError: () -> Unit = {},
)
