package com.gramsetu.feature.hub

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.ui.components.FreshnessTimestampLabel
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SlimOfflineStrip
import com.gramsetu.core.ui.format.UiFormatters
import com.gramsetu.core.ui.R as CoreUiR

@Composable
fun PanchayatHubRoute(
    onBack: () -> Unit,
    onSessionEnded: () -> Unit,
    onOpenPortalUrl: (String) -> Unit,
    showBackButton: Boolean = true,
    viewModel: PanchayatHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PanchayatHubScreen(
        state = state,
        actions =
            PanchayatHubActions(
                onBack = onBack,
                onEndAssistedOrGuest = {
                    viewModel.endAssistedOrGuestSession()
                    onSessionEnded()
                },
                onRefresh = viewModel::refresh,
                onSelectTab = viewModel::selectTab,
                onSelectCategory = viewModel::selectCategory,
                onToggleListenNotice = viewModel::toggleListenNotice,
                onOpenPortalUrl = onOpenPortalUrl,
                onDismissError = viewModel::dismissError,
            ),
        showBackButton = showBackButton,
    )
}

@Composable
fun PanchayatHubScreen(
    state: PanchayatHubUiState,
    actions: PanchayatHubActions,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (state.sessionMode is SessionMode.SahayakAssisted) {
                SahayakSessionBanner(
                    beneficiaryName = state.sessionMode.beneficiaryName,
                    operatorName = state.sessionMode.operatorProfile.displayName,
                    onEndSession = actions.onEndAssistedOrGuest,
                )
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
        ) {
            HubHeaderSection(state = state, actions = actions, showBackButton = showBackButton)
            if (state.isRefreshing) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("hub_loading_bar"))
            }
            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                SlimOfflineStrip(
                    message = state.errorMessage,
                    onRetry = actions.onRefresh,
                    onDismiss = actions.onDismissError,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            HubTabSelector(selectedTab = state.selectedTab, onSelectTab = actions.onSelectTab)
            Spacer(modifier = Modifier.height(12.dp))
            when (state.selectedTab) {
                HubTab.NOTICES -> NoticesTabContent(state = state, actions = actions)
                HubTab.WEATHER_MANDI ->
                    WeatherMandiTabContent(weather = state.weather, mandi = state.mandi, lang = state.language)
                HubTab.DIRECTORY_WORKS ->
                    DirectoryWorksTabContent(directory = state.directory, works = state.works)
                HubTab.PORTALS_CHARTER ->
                    PortalsCharterTabContent(
                        portals = state.portals,
                        charter = state.charter,
                        lang = state.language,
                        onOpenPortalUrl = actions.onOpenPortalUrl,
                    )
            }
        }
    }
}

@Composable
private fun HubHeaderSection(
    state: PanchayatHubUiState,
    actions: PanchayatHubActions,
    showBackButton: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBackButton) {
            IconButton(
                onClick = actions.onBack,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.hub_back),
                )
            }
        }
        Text(
            text = stringResource(id = R.string.hub_title),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = actions.onRefresh,
            enabled = !state.isRefreshing,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("hub_refresh_btn"),
        ) {
            Icon(imageVector = Icons.Filled.Refresh, contentDescription = null)
            Text(
                text =
                    stringResource(
                        id = if (state.isRefreshing) R.string.hub_refreshing else R.string.hub_refresh,
                    ),
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
    if (state.sessionMode is SessionMode.Guest) {
        Text(
            text = stringResource(id = R.string.hub_guest_readonly, state.sessionMode.tenantName),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("hub_guest_badge"),
        )
    }
    if (state.isCacheLoaded) {
        FreshnessTimestampLabel(
            lastFetchedAtEpochMs = state.freshness?.lastFetchedAtEpochMs,
            isOfflineFallback = state.freshness?.lastSyncError != null,
            nowEpochMs = state.nowEpochMs ?: -1L,
        )
    }
}

@Composable
private fun HubTabSelector(
    selectedTab: HubTab,
    onSelectTab: (HubTab) -> Unit,
) {
    val tabLabels =
        listOf(
            HubTab.NOTICES to R.string.hub_tab_notices,
            HubTab.WEATHER_MANDI to R.string.hub_tab_weather_mandi,
            HubTab.DIRECTORY_WORKS to R.string.hub_tab_directory_works,
            HubTab.PORTALS_CHARTER to R.string.hub_tab_portals_charter,
        )
    TabRow(
        selectedTabIndex = tabLabels.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0),
    ) {
        tabLabels.forEach { (tab, labelRes) ->
            Tab(
                selected = selectedTab == tab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("hub_tab_${tab.name.lowercase()}"),
                text = {
                    Text(
                        text = stringResource(id = labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                },
            )
        }
    }
}

@Composable
private fun NoticesTabContent(
    state: PanchayatHubUiState,
    actions: PanchayatHubActions,
) {
    val categories =
        listOf(
            null to R.string.hub_cat_all,
            "water" to R.string.hub_cat_water,
            "sanitation" to R.string.hub_cat_sanitation,
            "gram_sabha" to R.string.hub_cat_gram_sabha,
        )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(categories, key = { it.first ?: "all" }) { (key, labelRes) ->
            FilterChip(
                selected = state.selectedCategory == key,
                onClick = { actions.onSelectCategory(key) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("cat_${key ?: "all"}"),
                label = { Text(text = stringResource(id = labelRes)) },
            )
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    if (!state.isCacheLoaded) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("hub_initial_loading"))
    } else if (state.notices.isEmpty()) {
        Text(text = stringResource(id = R.string.hub_empty_notices), style = MaterialTheme.typography.bodyLarge)
    } else {
        state.notices.forEach { notice ->
            NoticeCard(
                notice = notice,
                language = state.language,
                isPlaying = state.playingNoticeId == notice.id,
                onToggleListen = { actions.onToggleListenNotice(notice) },
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun NoticeCard(
    notice: CachedNotice,
    language: LanguageCode,
    isPlaying: Boolean,
    onToggleListen: () -> Unit,
) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth().testTag("notice_card_${notice.id}")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = UiFormatters.localizedCategory(context, notice.category),
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = notice.localizedTitle(language), style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = notice.localizedBody(language), style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text =
                    stringResource(
                        id =
                            if (notice.localAudioPath != null) {
                                R.string.hub_audio_cached_tag
                            } else {
                                R.string.hub_tts_fallback_tag
                            },
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
            notice.expiresAtIso?.let { exp ->
                val formattedExp = UiFormatters.formatFriendlyDateTime(exp, language)
                Text(
                    text = stringResource(id = R.string.hub_expires_on, formattedExp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val noticeTitle = notice.localizedTitle(language)
            Button(
                onClick = onToggleListen,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("listen_notice_${notice.id}"),
            ) {
                if (isPlaying) {
                    Icon(
                        painter = painterResource(id = CoreUiR.drawable.ic_stop),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        stringResource(
                            id = if (isPlaying) R.string.hub_stop_notice else R.string.hub_listen_notice,
                            noticeTitle,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WeatherMandiTabContent(
    weather: WeatherFeedCard?,
    mandi: MandiFeedCard?,
    lang: LanguageCode,
) {
    if (weather == null && mandi == null) {
        Text(text = stringResource(id = R.string.hub_empty_feeds), style = MaterialTheme.typography.bodyLarge)
        return
    }
    weather?.let { w ->
        Card(modifier = Modifier.fillMaxWidth().testTag("weather_card")) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    text = stringResource(id = R.string.hub_weather_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                FeedFreshnessMeta(stale = w.stale, fetchedAtIso = w.fetchedAtIso, lang = lang)
                Text(text = w.station, style = MaterialTheme.typography.bodyLarge)
                w.temperatureC?.let {
                    Text(
                        text = stringResource(id = R.string.hub_weather_temp, it),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
                w.humidityPct?.let {
                    Text(
                        text = stringResource(id = R.string.hub_weather_humidity, it),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                w.rainfallMm?.let {
                    Text(
                        text = stringResource(id = R.string.hub_weather_rain, it),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                val forecastText =
                    if (lang == LanguageCode.HINDI && !w.forecastHi.isNullOrBlank()) {
                        w.forecastHi.orEmpty()
                    } else {
                        w.forecast
                    }
                Text(text = forecastText, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
    mandi?.let { m ->
        Card(modifier = Modifier.fillMaxWidth().testTag("mandi_card")) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    text = stringResource(id = R.string.hub_mandi_title, m.market),
                    style = MaterialTheme.typography.titleLarge,
                )
                FeedFreshnessMeta(stale = m.stale, fetchedAtIso = m.fetchedAtIso, lang = lang)
                Spacer(modifier = Modifier.height(6.dp))
                m.commodities.forEach { row ->
                    val label =
                        if (lang == LanguageCode.HINDI && !row.nameHi.isNullOrBlank()) {
                            row.nameHi.orEmpty()
                        } else {
                            row.name
                        }
                    Text(
                        text = "$label — ${stringResource(id = R.string.hub_mandi_modal, row.modalPrice, m.unit)}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun FeedFreshnessMeta(
    stale: Boolean,
    fetchedAtIso: String,
    lang: LanguageCode,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = if (stale) scheme.errorContainer else scheme.primaryContainer,
            shape = MaterialTheme.shapes.extraSmall,
        ) {
            Text(
                text = stringResource(id = if (stale) R.string.hub_feed_age_stale else R.string.hub_feed_age_fresh),
                style = MaterialTheme.typography.labelMedium,
                color = if (stale) scheme.onErrorContainer else scheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (fetchedAtIso.isNotBlank()) {
            val formatted = UiFormatters.formatFriendlyDateTime(fetchedAtIso, lang)
            Text(
                text = stringResource(id = R.string.hub_feed_updated, formatted),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
    if (stale) {
        Text(
            text = stringResource(id = R.string.hub_feed_stale),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.error,
        )
    }
}

@Composable
private fun DirectoryWorksTabContent(
    directory: List<DirectoryItem>,
    works: List<PublicWorkItem>,
) {
    val context = LocalContext.current
    Text(text = stringResource(id = R.string.hub_directory_title), style = MaterialTheme.typography.titleLarge)
    Spacer(modifier = Modifier.height(6.dp))
    if (directory.isEmpty()) {
        Text(text = stringResource(id = R.string.hub_empty_directory), style = MaterialTheme.typography.bodyLarge)
    } else {
        directory.forEach { entry ->
            val roleLabel = UiFormatters.localizedRole(context, entry.roleType)
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("directory_card_${entry.id}")) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(text = entry.name, style = MaterialTheme.typography.titleLarge)
                    Text(text = roleLabel, style = MaterialTheme.typography.bodyMedium)
                    val dialNumber = entry.contact.filter { it.isDigit() || it == '+' }
                    OutlinedButton(
                        onClick = {
                            if (dialNumber.isNotBlank()) {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialNumber"))
                                runCatching { context.startActivity(dialIntent) }
                            }
                        },
                        enabled = dialNumber.isNotBlank(),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("call_contact_${entry.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(id = R.string.hub_call_contact, entry.contact))
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(text = stringResource(id = R.string.hub_works_title), style = MaterialTheme.typography.titleLarge)
    Spacer(modifier = Modifier.height(6.dp))
    if (works.isEmpty()) {
        Text(text = stringResource(id = R.string.hub_empty_works), style = MaterialTheme.typography.bodyLarge)
    } else {
        works.forEach { work ->
            val statusLabel = UiFormatters.localizedStatus(context, work.status)
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("work_card_${work.id}")) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(text = work.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = stringResource(id = R.string.hub_work_budget, work.budgetText, statusLabel),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun PortalsCharterTabContent(
    portals: PortalFeedCard?,
    charter: CachedCharter?,
    lang: LanguageCode,
    onOpenPortalUrl: (String) -> Unit,
) {
    Text(text = stringResource(id = R.string.hub_portals_title), style = MaterialTheme.typography.titleLarge)
    Spacer(modifier = Modifier.height(6.dp))
    val links = portals?.links.orEmpty()
    if (links.isEmpty()) {
        Text(text = stringResource(id = R.string.hub_empty_portals), style = MaterialTheme.typography.bodyLarge)
    } else {
        links.forEach { link ->
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("portal_card_${link.id}")) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    val label =
                        if (lang == LanguageCode.HINDI && !link.titleHi.isNullOrBlank()) {
                            link.titleHi.orEmpty()
                        } else {
                            link.title
                        }
                    Text(text = label, style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { onOpenPortalUrl(link.url) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("open_portal_${link.id}"),
                    ) {
                        Text(text = stringResource(id = R.string.hub_open_portal))
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(text = stringResource(id = R.string.hub_charter_title), style = MaterialTheme.typography.titleLarge)
    Spacer(modifier = Modifier.height(6.dp))
    val services = charter?.services.orEmpty()
    if (services.isEmpty()) {
        Text(text = stringResource(id = R.string.hub_empty_charter), style = MaterialTheme.typography.bodyLarge)
    } else {
        services.forEachIndexed { idx, service ->
            val cardTag = if (idx == 0) "charter_card" else "charter_card_$idx"
            Card(
                colors = CardDefaults.cardColors(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag(cardTag),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(text = service.serviceName, style = MaterialTheme.typography.titleLarge)
                    Text(text = service.department, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(id = R.string.hub_charter_sla, service.slaDays, service.feeText),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}
