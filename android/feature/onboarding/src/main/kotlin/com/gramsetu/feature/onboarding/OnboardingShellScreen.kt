package com.gramsetu.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.ui.components.LargeActionButton

@Composable
fun OnboardingShellRoute(
    selectedLanguage: LanguageCode?,
    activeProfile: UserProfile?,
    actions: OnboardingShellActions,
) {
    OnboardingShellScreen(
        selectedLanguage = selectedLanguage,
        activeProfile = activeProfile,
        actions = actions,
    )
}

@Composable
fun OnboardingShellScreen(
    selectedLanguage: LanguageCode?,
    activeProfile: UserProfile?,
    actions: OnboardingShellActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(id = R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(id = R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (selectedLanguage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text =
                        stringResource(
                            id = R.string.language_selected_badge,
                            selectedLanguage.nativeLabel,
                        ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            if (activeProfile != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text =
                        stringResource(
                            id = R.string.profile_active_badge,
                            activeProfile.displayName,
                        ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            LargeActionButton(
                text = stringResource(id = R.string.onboarding_get_started),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                onClick = actions.onContinue,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = actions.onSwitchProfile) {
                Text(text = stringResource(id = R.string.profile_switch_action))
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = actions.onChangeLanguage) {
                Text(text = stringResource(id = R.string.onboarding_change_language))
            }
        }
    }
}
