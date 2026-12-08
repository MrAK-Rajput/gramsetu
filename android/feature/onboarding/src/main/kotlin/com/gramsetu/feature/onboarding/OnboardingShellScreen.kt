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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.SahayakSessionBanner

@Composable
fun OnboardingShellRoute(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    actions: OnboardingShellActions,
) {
    OnboardingShellScreen(
        selectedLanguage = selectedLanguage,
        sessionMode = sessionMode,
        actions = actions,
    )
}

@Composable
fun OnboardingShellScreen(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    actions: OnboardingShellActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (sessionMode is SessionMode.SahayakAssisted) {
                SahayakSessionBanner(
                    beneficiaryName = sessionMode.beneficiaryName,
                    operatorName = sessionMode.operatorProfile.displayName,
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
            SessionStatusSection(sessionMode = sessionMode, onEndGuest = actions.onEndAssistedOrGuest)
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

@Composable
private fun SessionStatusSection(
    sessionMode: SessionMode?,
    onEndGuest: () -> Unit,
) {
    when (sessionMode) {
        is SessionMode.Guest -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = R.string.guest_mode_badge, sessionMode.tenantName),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("guest_badge"),
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(onClick = onEndGuest, modifier = Modifier.testTag("exit_guest_btn")) {
                Text(text = stringResource(id = R.string.guest_mode_exit))
            }
        }
        is SessionMode.Resident -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = R.string.profile_active_badge, sessionMode.profile.displayName),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        is SessionMode.SahayakAssisted -> Unit
        null -> Unit
    }
}
