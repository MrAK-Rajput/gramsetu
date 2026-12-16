package com.gramsetu.feature.hub

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.CharterService
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.MandiPriceRow
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PortalLinkItem
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PanchayatHubScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `loading cache does not flash empty notices or not synced yet before Room emits`() {
        val state =
            PanchayatHubUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                selectedTab = HubTab.NOTICES,
                isCacheLoaded = false,
                notices = emptyList(),
            )
        composeRule.setContent {
            GramSetuTheme {
                PanchayatHubScreen(state = state, actions = sampleActions())
            }
        }

        composeRule.onNodeWithTag("hub_initial_loading").assertIsDisplayed()
        composeRule.onNodeWithText("No notices in this category yet.").assertDoesNotExist()
        composeRule.onNodeWithText("Not synced yet").assertDoesNotExist()
    }

    @Test
    fun `notices tab renders categorised notices, offline freshness, and triggers audio listen`() {
        var listenedId: String? = null
        val state = sampleState(HubTab.NOTICES)

        composeRule.setContent {
            GramSetuTheme {
                PanchayatHubScreen(
                    state = state,
                    actions =
                        sampleActions(
                            onToggleListenNotice = { listenedId = it.id },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("hub_guest_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Updated: 5 min ago").assertIsDisplayed()
        composeRule.onNodeWithText("Chlorination Schedule").assertIsDisplayed()
        composeRule.onNodeWithTag("listen_notice_n-1").performScrollTo().performClick()
        assertEquals("n-1", listenedId)
    }

    @Test
    fun `weather mandi directory works charter and portals tabs render and deep-link cleanly`() {
        var openedUrl: String? = null
        val tabState = androidx.compose.runtime.mutableStateOf(HubTab.WEATHER_MANDI)

        composeRule.setContent {
            GramSetuTheme {
                PanchayatHubScreen(
                    state = sampleState(tabState.value),
                    actions =
                        sampleActions(
                            onSelectTab = { tabState.value = it },
                            onOpenPortalUrl = { openedUrl = it },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("weather_card").assertIsDisplayed()
        composeRule.onNodeWithText("29.1 °C").assertIsDisplayed()
        composeRule.onNodeWithTag("mandi_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sitapur Mandi", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("hub_tab_directory_works").performScrollTo().performClick()
        composeRule.onNodeWithText("Dr. Asha Verma").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("call_contact_d-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ward 1 Drain Desilting").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("hub_tab_portals_charter").performScrollTo().performClick()
        composeRule.onNodeWithText("eGramSwaraj Portal").assertIsDisplayed()
        composeRule.onNodeWithTag("open_portal_egramswaraj").performClick()
        assertEquals("https://egramswaraj.gov.in/", openedUrl)
        composeRule.onNodeWithTag("charter_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Handpump Repair").performScrollTo().assertIsDisplayed()
    }

    private fun sampleState(tab: HubTab): PanchayatHubUiState {
        val now = 1_765_000_000_000L
        return PanchayatHubUiState(
            language = LanguageCode.ENGLISH,
            sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
            selectedTab = tab,
            notices =
                listOf(
                    CachedNotice(
                        id = "n-1",
                        tenantId = "gp-1",
                        category = "water",
                        title = "Chlorination Schedule",
                        body = "Wednesday 7 AM",
                        audioAssetId = null,
                        publishAtIso = "2026-12-09T00:00:00Z",
                        expiresAtIso = null,
                        updatedAtIso = "2026-12-09T00:00:00Z",
                        fetchedAtEpochMs = now,
                    ),
                ),
            directory = sampleDirectory(now),
            works = sampleWorks(now),
            charter = sampleCharter(now),
            weather = sampleWeather(now),
            mandi = sampleMandi(now),
            portals = samplePortals(now),
            freshness =
                FreshnessRecord(
                    tenantId = "gp-1",
                    resource = "hub",
                    cursor = null,
                    lastFetchedAtEpochMs = now - 5 * 60_000L,
                    lastSyncError = null,
                ),
            nowEpochMs = now,
        )
    }

    private fun sampleDirectory(now: Long): List<DirectoryItem> =
        listOf(
            DirectoryItem(
                id = "d-1",
                tenantId = "gp-1",
                name = "Dr. Asha Verma",
                roleType = "anm",
                contact = "9900112233",
                latitude = 27.57,
                longitude = 80.68,
                updatedAtIso = "2026-12-09T00:00:00Z",
                fetchedAtEpochMs = now,
            ),
        )

    private fun sampleWorks(now: Long): List<PublicWorkItem> =
        listOf(
            PublicWorkItem(
                id = "w-1",
                tenantId = "gp-1",
                title = "Ward 1 Drain Desilting",
                status = "completed",
                budgetText = "INR 1,20,000",
                latitude = null,
                longitude = null,
                updatedAtIso = "2026-12-09T00:00:00Z",
                fetchedAtEpochMs = now,
            ),
        )

    private fun sampleCharter(now: Long): CachedCharter =
        CachedCharter(
            tenantId = "gp-1",
            services =
                listOf(
                    CharterService(
                        serviceName = "Handpump Repair",
                        department = "Water & Sanitation",
                        slaDays = 3,
                        feeText = "Free",
                        requiredDocs = listOf("Ward detail"),
                    ),
                ),
            fetchedAtIso = "2026-12-09T00:00:00Z",
            fetchedAtEpochMs = now,
        )

    private fun sampleWeather(now: Long): WeatherFeedCard =
        WeatherFeedCard(
            station = "Rampur GP",
            temperatureC = 29.1,
            humidityPct = 58,
            rainfallMm = 0.0,
            forecast = "Clear sky",
            forecastHi = "साफ मौसम",
            source = "imd_live",
            fetchedAtIso = "2026-12-09T00:00:00Z",
            fetchedAtEpochMs = now,
            stale = false,
        )

    private fun sampleMandi(now: Long): MandiFeedCard =
        MandiFeedCard(
            market = "Sitapur Mandi",
            state = "UP",
            unit = "INR/Quintal",
            commodities = listOf(MandiPriceRow("Wheat", "गेहूँ", 2360.0, 2250.0, 2400.0)),
            source = "agmarknet_live",
            fetchedAtIso = "2026-12-09T00:00:00Z",
            fetchedAtEpochMs = now,
            stale = false,
        )

    private fun samplePortals(now: Long): PortalFeedCard =
        PortalFeedCard(
            state = "UP",
            links =
                listOf(
                    PortalLinkItem(
                        id = "egramswaraj",
                        title = "eGramSwaraj Portal",
                        titleHi = "ई-ग्रामस्वराज पोर्टल",
                        url = "https://egramswaraj.gov.in/",
                        category = "works",
                        readOnly = true,
                    ),
                ),
            fetchedAtIso = "2026-12-09T00:00:00Z",
            fetchedAtEpochMs = now,
        )

    private fun sampleActions(
        onSelectTab: (HubTab) -> Unit = {},
        onToggleListenNotice: (CachedNotice) -> Unit = {},
        onOpenPortalUrl: (String) -> Unit = {},
    ): PanchayatHubActions {
        return PanchayatHubActions(
            onBack = {},
            onEndAssistedOrGuest = {},
            onRefresh = {},
            onSelectTab = onSelectTab,
            onSelectCategory = {},
            onToggleListenNotice = onToggleListenNotice,
            onOpenPortalUrl = onOpenPortalUrl,
        )
    }
}
