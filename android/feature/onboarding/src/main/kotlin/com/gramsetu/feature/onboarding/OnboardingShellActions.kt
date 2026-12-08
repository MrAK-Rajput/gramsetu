package com.gramsetu.feature.onboarding

data class OnboardingShellActions(
    val onChangeLanguage: () -> Unit,
    val onSwitchProfile: () -> Unit,
    val onEndAssistedOrGuest: () -> Unit,
    val onContinue: () -> Unit,
)
