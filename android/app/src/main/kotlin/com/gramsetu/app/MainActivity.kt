package com.gramsetu.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserRole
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.gramsetu.feature.onboarding.R as OnboardingR

private data class AppBootstrapState(
    val selectedLanguage: LanguageCode?,
    val selectedTenantId: String?,
    val sessionMode: SessionMode?,
)

private data class BottomTabSpec(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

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
        val bootstrapFlow =
            combine(
                onboardingRepository.preferences,
                sessionRepository.sessionMode,
            ) { prefs, session ->
                AppBootstrapState(
                    selectedLanguage = prefs.selectedLanguage,
                    selectedTenantId = prefs.selectedTenantId,
                    sessionMode = session,
                )
            }
        setContent {
            val bootstrap by bootstrapFlow.collectAsStateWithLifecycle(initialValue = null)
            GramSetuTheme {
                val resolved = bootstrap ?: return@GramSetuTheme
                val navController = rememberNavController()
                val startDestination =
                    when {
                        resolved.selectedLanguage == null -> "language_onboarding"
                        resolved.sessionMode == null -> "profile_switcher"
                        else -> "welcome"
                    }
                GramSetuMainScaffold(
                    navController = navController,
                    startDestination = startDestination,
                    bootstrap = resolved,
                )
            }
        }
    }

    @Composable
    private fun GramSetuMainScaffold(
        navController: NavHostController,
        startDestination: String,
        bootstrap: AppBootstrapState,
    ) {
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route
        val showBottomNav = currentRoute in MAIN_SHELL_ROUTES
        val showFieldTab =
            bootstrap.sessionMode is SessionMode.Resident &&
                bootstrap.sessionMode.profile.role in FIELD_ELIGIBLE_ROLES

        Scaffold(
            bottomBar = {
                if (showBottomNav) {
                    GramSetuBottomBar(
                        currentRoute = currentRoute,
                        showFieldTab = showFieldTab,
                        onSelectRoute = { target ->
                            navController.navigate(target) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                GramSetuNavGraph(
                    navController = navController,
                    startDestination = startDestination,
                    bootstrap = bootstrap,
                )
            }
        }
    }

    @Composable
    private fun GramSetuBottomBar(
        currentRoute: String?,
        showFieldTab: Boolean,
        onSelectRoute: (String) -> Unit,
    ) {
        val tabs =
            buildList {
                add(BottomTabSpec("welcome", OnboardingR.string.nav_home, Icons.Filled.Home))
                add(BottomTabSpec("hub", OnboardingR.string.nav_hub, Icons.AutoMirrored.Filled.List))
                add(BottomTabSpec("grievance", OnboardingR.string.nav_grievance, Icons.Filled.Edit))
                add(BottomTabSpec("assistant", OnboardingR.string.nav_assistant, Icons.Filled.Info))
                if (showFieldTab) {
                    add(BottomTabSpec("field", OnboardingR.string.nav_field, Icons.Filled.Build))
                }
            }
        NavigationBar {
            tabs.forEach { tab ->
                NavigationBarItem(
                    selected = currentRoute == tab.route,
                    onClick = { onSelectRoute(tab.route) },
                    icon = { Icon(imageVector = tab.icon, contentDescription = stringResource(id = tab.labelRes)) },
                    label = { Text(text = stringResource(id = tab.labelRes)) },
                )
            }
        }
    }

    @Composable
    private fun GramSetuNavGraph(
        navController: NavHostController,
        startDestination: String,
        bootstrap: AppBootstrapState,
    ) {
        val navigateToProfileSwitcher: () -> Unit = {
            lifecycleScope.launch {
                sessionRepository.endAssistedOrGuestSession()
                navController.navigate("profile_switcher") {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        NavHost(
            navController = navController,
            startDestination = startDestination,
        ) {
            composable("language_onboarding") {
                LanguageOnboardingRoute(
                    onLanguageConfirmed = { lang ->
                        val target = if (bootstrap.sessionMode == null) "profile_switcher" else "welcome"
                        applyAppLocale(lang)
                        navController.navigate(target) {
                            popUpTo("language_onboarding") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("profile_switcher") {
                ProfileSwitcherRoute(
                    onSessionReady = {
                        navController.navigate("welcome") {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("welcome") {
                WelcomeDestination(
                    bootstrap = bootstrap,
                    navController = navController,
                    onNavigateToProfileSwitcher = navigateToProfileSwitcher,
                )
            }
            composable("hub") {
                PanchayatHubRoute(
                    onBack = { navController.popBackStack() },
                    onSessionEnded = navigateToProfileSwitcher,
                    onOpenPortalUrl = { url -> openExternalPortal(url) },
                )
            }
            composable("grievance") {
                GrievanceRoute(
                    onBack = { navController.popBackStack() },
                    onSwitchProfile = navigateToProfileSwitcher,
                    onSessionEnded = navigateToProfileSwitcher,
                )
            }
            composable("assistant") {
                AssistantRoute(
                    onBack = { navController.popBackStack() },
                    onSessionEnded = navigateToProfileSwitcher,
                    onOpenGrievance = { navController.navigate("grievance") { launchSingleTop = true } },
                )
            }
            composable("field") {
                FieldRoute(onBack = { navController.popBackStack() })
            }
        }
    }

    @Composable
    private fun WelcomeDestination(
        bootstrap: AppBootstrapState,
        navController: NavHostController,
        onNavigateToProfileSwitcher: () -> Unit,
    ) {
        val activeTenantId =
            when (val mode = bootstrap.sessionMode) {
                is SessionMode.Guest -> mode.tenantId
                is SessionMode.Resident -> mode.profile.tenantId
                is SessionMode.SahayakAssisted -> mode.operatorProfile.tenantId
                null -> bootstrap.selectedTenantId ?: DEFAULT_TENANT_ID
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
        var isRefreshing by remember { mutableStateOf(false) }
        var syncError by remember { mutableStateOf<String?>(null) }

        OnboardingShellRoute(
            selectedLanguage = bootstrap.selectedLanguage,
            sessionMode = bootstrap.sessionMode,
            syncOverview =
                OnboardingSyncOverview(
                    noticesFreshness = freshness,
                    notices = notices,
                    grievances = grievances,
                    pendingOutboxCount = pendingCount,
                    isRefreshingSync = isRefreshing,
                    syncErrorMessage = syncError,
                ),
            actions =
                OnboardingShellActions(
                    onChangeLanguage = { navController.navigate("language_onboarding") { launchSingleTop = true } },
                    onSwitchProfile = onNavigateToProfileSwitcher,
                    onEndAssistedOrGuest = onNavigateToProfileSwitcher,
                    onContinue = { navController.navigate("hub") { launchSingleTop = true } },
                    onOpenGrievance = { navController.navigate("grievance") { launchSingleTop = true } },
                    onOpenAssistant = { navController.navigate("assistant") { launchSingleTop = true } },
                    onOpenFieldMode = { navController.navigate("field") { launchSingleTop = true } },
                    onRefreshSync = {
                        lifecycleScope.launch {
                            isRefreshing = true
                            syncError = null
                            outboxScheduler.get().scheduleImmediateOrWhenOnline()
                            val noticeOutcome = deltaSyncRepository.get().syncNotices(activeTenantId)
                            deltaSyncRepository.get().syncSchemes(activeTenantId)
                            if (noticeOutcome.offlineFallback && noticeOutcome.errorMessage != null) {
                                syncError = noticeOutcome.errorMessage
                            }
                            isRefreshing = false
                        }
                    },
                ),
        )
    }

    private fun openExternalPortal(url: String) {
        val launched =
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.isSuccess
        if (!launched) {
            Toast.makeText(
                this,
                getString(OnboardingR.string.onboarding_portal_error),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun applyAppLocale(language: LanguageCode) {
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (currentTags != language.tag) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
        }
    }

    private companion object {
        const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        val MAIN_SHELL_ROUTES = setOf("welcome", "hub", "grievance", "assistant", "field")
        val FIELD_ELIGIBLE_ROLES = setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
    }
}
