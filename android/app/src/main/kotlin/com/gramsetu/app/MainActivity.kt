package com.gramsetu.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.feature.assistant.AssistantRoute
import com.gramsetu.feature.field.FieldRoute
import com.gramsetu.feature.grievance.GrievanceRoute
import com.gramsetu.feature.hub.PanchayatHubRoute
import com.gramsetu.feature.onboarding.LanguageOnboardingRoute
import com.gramsetu.feature.onboarding.OnboardingShellActions
import com.gramsetu.feature.onboarding.OnboardingShellRoute
import com.gramsetu.feature.onboarding.OnboardingSyncOverview
import com.gramsetu.feature.onboarding.ProfileSwitcherRoute
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var onboardingRepository: OnboardingRepository

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var outboxRepository: Lazy<OutboxRepository>

    @Inject
    lateinit var outboxScheduler: Lazy<OutboxScheduler>

    @Inject
    lateinit var deltaSyncRepository: Lazy<DeltaSyncRepository>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs by onboardingRepository.preferences.collectAsStateWithLifecycle(initialValue = null)
            val sessionMode by sessionRepository.sessionMode.collectAsStateWithLifecycle(initialValue = null)
            GramSetuTheme {
                val resolvedPrefs = prefs ?: return@GramSetuTheme
                val navController = rememberNavController()
                val startDestination =
                    when {
                        resolvedPrefs.selectedLanguage == null -> "language_onboarding"
                        sessionMode == null -> "profile_switcher"
                        else -> "welcome"
                    }
                GramSetuNavGraph(
                    navController = navController,
                    startDestination = startDestination,
                    selectedLanguage = resolvedPrefs.selectedLanguage,
                    sessionMode = sessionMode,
                )
            }
        }
    }

    @Composable
    private fun GramSetuNavGraph(
        navController: NavHostController,
        startDestination: String,
        selectedLanguage: LanguageCode?,
        sessionMode: SessionMode?,
    ) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
        ) {
            composable("language_onboarding") {
                LanguageOnboardingRoute(
                    onLanguageConfirmed = { lang ->
                        applyAppLocale(lang)
                        navController.navigate("profile_switcher") {
                            popUpTo("language_onboarding") { inclusive = true }
                        }
                    },
                )
            }
            composable("profile_switcher") {
                ProfileSwitcherRoute(
                    onSessionReady = {
                        navController.navigate("welcome") {
                            popUpTo("profile_switcher") { inclusive = true }
                        }
                    },
                )
            }
            composable("welcome") {
                WelcomeDestination(
                    selectedLanguage = selectedLanguage,
                    sessionMode = sessionMode,
                    navController = navController,
                )
            }
            composable("hub") {
                PanchayatHubRoute(
                    onBack = { navController.popBackStack() },
                    onSessionEnded = { navController.navigate("profile_switcher") },
                    onOpenPortalUrl = { url -> openExternalPortal(url) },
                )
            }
            composable("grievance") {
                GrievanceRoute(
                    onBack = { navController.popBackStack() },
                    onSwitchProfile = { navController.navigate("profile_switcher") },
                    onSessionEnded = { navController.navigate("profile_switcher") },
                )
            }
            composable("assistant") {
                AssistantRoute(
                    onBack = { navController.popBackStack() },
                    onSessionEnded = { navController.navigate("profile_switcher") },
                    onOpenGrievance = { navController.navigate("grievance") },
                )
            }
            composable("field") {
                FieldRoute(onBack = { navController.popBackStack() })
            }
        }
    }

    @Composable
    private fun WelcomeDestination(
        selectedLanguage: LanguageCode?,
        sessionMode: SessionMode?,
        navController: NavHostController,
    ) {
        val activeTenantId =
            when (sessionMode) {
                is SessionMode.Guest -> sessionMode.tenantId
                is SessionMode.Resident -> sessionMode.profile.tenantId
                is SessionMode.SahayakAssisted -> sessionMode.operatorProfile.tenantId
                null -> DEFAULT_TENANT_ID
            }
        val notices by
            deltaSyncRepository.get().observeNotices(activeTenantId)
                .collectAsStateWithLifecycle(initialValue = emptyList())
        val freshness by
            deltaSyncRepository.get().observeFreshness(activeTenantId, "notices")
                .collectAsStateWithLifecycle(initialValue = null)
        val grievances by
            outboxRepository.get().observeGrievances(activeTenantId)
                .collectAsStateWithLifecycle(initialValue = emptyList())
        val pendingCount by
            outboxRepository.get().observePendingCount()
                .collectAsStateWithLifecycle(initialValue = 0)
        OnboardingShellRoute(
            selectedLanguage = selectedLanguage,
            sessionMode = sessionMode,
            syncOverview =
                OnboardingSyncOverview(
                    noticesFreshness = freshness,
                    notices = notices,
                    grievances = grievances,
                    pendingOutboxCount = pendingCount,
                ),
            actions =
                OnboardingShellActions(
                    onChangeLanguage = { navController.navigate("language_onboarding") },
                    onSwitchProfile = { navController.navigate("profile_switcher") },
                    onEndAssistedOrGuest = {
                        lifecycleScope.launch {
                            sessionRepository.endAssistedOrGuestSession()
                        }
                        navController.navigate("profile_switcher")
                    },
                    onContinue = { navController.navigate("hub") },
                    onOpenGrievance = { navController.navigate("grievance") },
                    onOpenAssistant = { navController.navigate("assistant") },
                    onOpenFieldMode = { navController.navigate("field") },
                    onRefreshSync = {
                        lifecycleScope.launch {
                            outboxScheduler.get().scheduleImmediateOrWhenOnline()
                            deltaSyncRepository.get().syncNotices(activeTenantId)
                        }
                    },
                ),
        )
    }

    private fun openExternalPortal(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private companion object {
        const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
    }

    private fun applyAppLocale(language: LanguageCode) {
        val locales = LocaleListCompat.forLanguageTags(language.tag)
        if (AppCompatDelegate.getApplicationLocales() != locales) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }
}
