package com.gramsetu.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.core.ui.theme.GramSetuTransitions
import com.gramsetu.core.ui.theme.GramSetuTransitions.popEnter
import com.gramsetu.core.ui.theme.GramSetuTransitions.popExit
import com.gramsetu.core.ui.theme.GramSetuTransitions.pushEnter
import com.gramsetu.core.ui.theme.GramSetuTransitions.pushExit
import com.gramsetu.feature.assistant.AssistantRoute
import com.gramsetu.feature.field.FieldRoute
import com.gramsetu.feature.grievance.GrievanceRoute
import com.gramsetu.feature.hub.PanchayatHubRoute
import com.gramsetu.feature.onboarding.LanguageOnboardingRoute
import com.gramsetu.feature.onboarding.OnboardingShellActions
import com.gramsetu.feature.onboarding.OnboardingShellRoute
import com.gramsetu.feature.onboarding.OnboardingSyncOverview
import com.gramsetu.feature.onboarding.ProfileSwitcherRoute
import dagger.hilt.android.AndroidEntryPoint
import android.graphics.Color as AndroidColor
import com.gramsetu.core.ui.R as CoreUiR
import com.gramsetu.feature.onboarding.R as OnboardingR

private data class BottomTabSpec(
    val route: String,
    val labelRes: Int,
    val vectorIcon: ImageVector? = null,
    val drawableIconRes: Int? = null,
)

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val appState by mainViewModel.uiState.collectAsStateWithLifecycle()
            GramSetuTheme {
                when (val resolved = appState) {
                    AppAuthSessionState.Loading -> GramSetuStartupLoading()
                    is AppAuthSessionState.Ready -> {
                        LaunchedEffect(resolved.selectedLanguage) {
                            resolved.selectedLanguage?.let { applyAppLocale(it) }
                        }
                        val navController = rememberNavController()
                        val startDestination =
                            remember(resolved.selectedLanguage == null, resolved.sessionMode == null) {
                                when {
                                    resolved.selectedLanguage == null -> "language_onboarding"
                                    resolved.sessionMode == null -> "profile_switcher"
                                    else -> "welcome"
                                }
                            }
                        GramSetuMainScaffold(
                            navController = navController,
                            startDestination = startDestination,
                            ready = resolved,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GramSetuStartupLoading() {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(id = OnboardingR.string.onboarding_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
    }

    @Composable
    private fun GramSetuMainScaffold(
        navController: NavHostController,
        startDestination: String,
        ready: AppAuthSessionState.Ready,
    ) {
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route
        val showBottomNav = currentRoute in MAIN_SHELL_ROUTES
        val showFieldTab =
            ready.sessionMode is SessionMode.Resident &&
                ready.sessionMode.profile.role in FIELD_ELIGIBLE_ROLES

        Scaffold(
            bottomBar = {
                if (showBottomNav) {
                    GramSetuBottomBar(
                        currentRoute = currentRoute,
                        showFieldTab = showFieldTab,
                        onSelectRoute = { target ->
                            if (target != currentRoute) {
                                navigateTopLevelTab(navController, target)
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
                    ready = ready,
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
                add(BottomTabSpec("welcome", OnboardingR.string.nav_home, vectorIcon = Icons.Filled.Home))
                add(BottomTabSpec("hub", OnboardingR.string.nav_hub, drawableIconRes = CoreUiR.drawable.ic_campaign))
                add(BottomTabSpec("grievance", OnboardingR.string.nav_grievance, vectorIcon = Icons.Filled.Edit))
                add(
                    BottomTabSpec(
                        "assistant",
                        OnboardingR.string.nav_assistant,
                        drawableIconRes = CoreUiR.drawable.ic_sahayak_chat,
                    ),
                )
                if (showFieldTab) {
                    add(BottomTabSpec("field", OnboardingR.string.nav_field, vectorIcon = Icons.Filled.Build))
                }
            }
        val scheme = MaterialTheme.colorScheme
        NavigationBar(
            containerColor = scheme.surfaceContainerLow,
            tonalElevation = GramSetuTheme.elevation.stickyBar,
        ) {
            tabs.forEach { tab ->
                val label = stringResource(id = tab.labelRes)
                NavigationBarItem(
                    selected = currentRoute == tab.route,
                    onClick = { onSelectRoute(tab.route) },
                    alwaysShowLabel = true,
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = scheme.onPrimaryContainer,
                            selectedTextColor = scheme.primary,
                            indicatorColor = scheme.primaryContainer,
                            unselectedIconColor = scheme.onSurfaceVariant,
                            unselectedTextColor = scheme.onSurfaceVariant,
                        ),
                    icon = {
                        when {
                            tab.vectorIcon != null -> Icon(imageVector = tab.vectorIcon, contentDescription = label)
                            tab.drawableIconRes != null ->
                                Icon(painter = painterResource(id = tab.drawableIconRes), contentDescription = label)
                        }
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun GramSetuNavGraph(
        navController: NavHostController,
        startDestination: String,
        ready: AppAuthSessionState.Ready,
    ) {
        val navigateToProfileSwitcher: () -> Unit = {
            mainViewModel.endAssistedOrGuestSession {
                runOnUiThread {
                    navController.navigate("profile_switcher") {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }

        var openTrackTabNonce by remember { mutableIntStateOf(0) }
        val reduceMotion = GramSetuTheme.motion.reduceMotion
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = {
                if (isShellTabTransition(initialState.destination.route, targetState.destination.route)) {
                    GramSetuTransitions.tabEnter(reduceMotion)
                } else {
                    pushEnter(reduceMotion)
                }
            },
            exitTransition = {
                if (isShellTabTransition(initialState.destination.route, targetState.destination.route)) {
                    GramSetuTransitions.tabExit(reduceMotion)
                } else {
                    pushExit(reduceMotion)
                }
            },
            popEnterTransition = { popEnter(reduceMotion) },
            popExitTransition = { popExit(reduceMotion) },
        ) {
            addOnboardingDestinations(navController = navController, ready = ready)
            addMainTabDestinations(
                navController = navController,
                ready = ready,
                openTrackTabNonce = openTrackTabNonce,
                onOpenMyComplaints = {
                    openTrackTabNonce += 1
                    navigateTopLevelTab(navController, "grievance")
                },
                onNavigateToProfileSwitcher = navigateToProfileSwitcher,
            )
        }
    }

    private fun isShellTabTransition(
        fromRoute: String?,
        toRoute: String?,
    ): Boolean = fromRoute in MAIN_SHELL_ROUTES && toRoute in MAIN_SHELL_ROUTES

    private fun NavGraphBuilder.addOnboardingDestinations(
        navController: NavHostController,
        ready: AppAuthSessionState.Ready,
    ) {
        composable("language_onboarding") {
            LanguageOnboardingRoute(
                onLanguageConfirmed = { lang ->
                    val target = if (ready.sessionMode == null) "profile_switcher" else "welcome"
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
    }

    private fun NavGraphBuilder.addMainTabDestinations(
        navController: NavHostController,
        ready: AppAuthSessionState.Ready,
        openTrackTabNonce: Int,
        onOpenMyComplaints: () -> Unit,
        onNavigateToProfileSwitcher: () -> Unit,
    ) {
        composable("welcome") {
            WelcomeDestination(
                ready = ready,
                navController = navController,
                onNavigateToProfileSwitcher = onNavigateToProfileSwitcher,
                onOpenMyComplaints = onOpenMyComplaints,
            )
        }
        composable("hub") {
            PanchayatHubRoute(
                onBack = { navController.popBackStack() },
                onSessionEnded = onNavigateToProfileSwitcher,
                onOpenPortalUrl = { url -> openExternalPortal(url) },
                showBackButton = false,
            )
        }
        composable("grievance") {
            GrievanceRoute(
                onBack = { navController.popBackStack() },
                onSwitchProfile = onNavigateToProfileSwitcher,
                onSessionEnded = onNavigateToProfileSwitcher,
                openTrackTabNonce = openTrackTabNonce,
            )
        }
        composable("assistant") {
            AssistantRoute(
                onBack = { navController.popBackStack() },
                onSessionEnded = onNavigateToProfileSwitcher,
                onOpenGrievance = { navigateTopLevelTab(navController, "grievance") },
                showBackButton = false,
            )
        }
        composable("field") {
            FieldRoute(onBack = { navController.popBackStack() }, showBackButton = false)
        }
    }

    private fun navigateTopLevelTab(
        navController: NavHostController,
        route: String,
    ) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    @Composable
    private fun WelcomeDestination(
        ready: AppAuthSessionState.Ready,
        navController: NavHostController,
        onNavigateToProfileSwitcher: () -> Unit,
        onOpenMyComplaints: () -> Unit,
    ) {
        var showLinkPinDialog by remember { mutableStateOf(false) }

        OnboardingShellRoute(
            selectedLanguage = ready.selectedLanguage,
            sessionMode = ready.sessionMode,
            syncOverview =
                OnboardingSyncOverview(
                    noticesFreshness = ready.noticesFreshness,
                    notices = ready.notices,
                    grievances = ready.grievances,
                    pendingOutboxCount = ready.pendingOutboxCount,
                    isRefreshingSync = ready.isRefreshingSync,
                    syncErrorMessage = ready.syncErrorMessage ?: ready.serverLinkStatusMessage,
                    needsServerSignIn = ready.needsServerSignIn,
                    needsAttentionCount = ready.needsAttentionCount,
                ),
            actions =
                OnboardingShellActions(
                    onChangeLanguage = { navController.navigate("language_onboarding") { launchSingleTop = true } },
                    onSwitchProfile = onNavigateToProfileSwitcher,
                    onEndAssistedOrGuest = onNavigateToProfileSwitcher,
                    onContinue = { navigateTopLevelTab(navController, "hub") },
                    onOpenGrievance = { navigateTopLevelTab(navController, "grievance") },
                    onOpenMyComplaints = onOpenMyComplaints,
                    onOpenAssistant = { navigateTopLevelTab(navController, "assistant") },
                    onOpenFieldMode = { navigateTopLevelTab(navController, "field") },
                    onRefreshSync = { mainViewModel.refreshSync() },
                    onRequestServerSignIn = {
                        mainViewModel.clearServerLinkMessage()
                        showLinkPinDialog = true
                    },
                ),
        )

        if (showLinkPinDialog) {
            SyncSignInPinDialog(
                onDismiss = { showLinkPinDialog = false },
                onConfirm = { pin ->
                    showLinkPinDialog = false
                    mainViewModel.linkProfileAndResumeSync(pin)
                },
            )
        }
    }

    @Composable
    private fun SyncSignInPinDialog(
        onDismiss: () -> Unit,
        onConfirm: (String) -> Unit,
    ) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = stringResource(id = OnboardingR.string.sync_signin_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(id = OnboardingR.string.sync_signin_dialog_body))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                        label = { Text(stringResource(id = OnboardingR.string.profile_pin_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pin.length in 4..6,
                    onClick = { onConfirm(pin) },
                ) {
                    Text(text = stringResource(id = OnboardingR.string.sync_signin_button))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(id = OnboardingR.string.profile_cancel))
                }
            },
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
        val MAIN_SHELL_ROUTES = setOf("welcome", "hub", "grievance", "assistant", "field")
        val FIELD_ELIGIBLE_ROLES = setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
    }
}
