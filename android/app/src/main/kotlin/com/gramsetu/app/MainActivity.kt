package com.gramsetu.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.feature.onboarding.LanguageOnboardingRoute
import com.gramsetu.feature.onboarding.OnboardingShellActions
import com.gramsetu.feature.onboarding.OnboardingShellRoute
import com.gramsetu.feature.onboarding.ProfileSwitcherRoute
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var onboardingRepository: OnboardingRepository

    @Inject
    lateinit var profileRepository: ProfileRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs by onboardingRepository.preferences.collectAsStateWithLifecycle(initialValue = null)
            val activeProfile by profileRepository.activeProfile.collectAsStateWithLifecycle(initialValue = null)
            GramSetuTheme {
                val resolvedPrefs = prefs ?: return@GramSetuTheme
                val navController = rememberNavController()
                val startDestination =
                    when {
                        resolvedPrefs.selectedLanguage == null -> "language_onboarding"
                        activeProfile == null -> "profile_switcher"
                        else -> "welcome"
                    }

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
                            onProfileActivated = {
                                navController.navigate("welcome") {
                                    popUpTo("profile_switcher") { inclusive = true }
                                }
                            },
                        )
                    }
                    composable("welcome") {
                        OnboardingShellRoute(
                            selectedLanguage = resolvedPrefs.selectedLanguage,
                            activeProfile = activeProfile,
                            actions =
                                OnboardingShellActions(
                                    onChangeLanguage = {
                                        navController.navigate("language_onboarding")
                                    },
                                    onSwitchProfile = {
                                        navController.navigate("profile_switcher")
                                    },
                                    onContinue = {},
                                ),
                        )
                    }
                }
            }
        }
    }

    private fun applyAppLocale(language: LanguageCode) {
        val locales = LocaleListCompat.forLanguageTags(language.tag)
        if (AppCompatDelegate.getApplicationLocales() != locales) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }
}
