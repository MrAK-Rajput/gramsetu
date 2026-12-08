package com.gramsetu.feature.onboarding

data class OnboardingShellActions(
    val onChangeLanguage: () -> Unit,
    val onSwitchProfile: () -> Unit,
    val onContinue: () -> Unit,
)
