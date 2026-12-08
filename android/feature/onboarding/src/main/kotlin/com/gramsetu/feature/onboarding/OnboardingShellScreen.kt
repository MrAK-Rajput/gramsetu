package com.gramsetu.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.ui.components.LargeActionButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@Immutable
data class OnboardingShellUiState(
    val selectedLanguage: LanguageCode? = null,
)

@HiltViewModel
class OnboardingShellViewModel
    @Inject
    constructor() : ViewModel() {
        private val _uiState = MutableStateFlow(OnboardingShellUiState())
        val uiState: StateFlow<OnboardingShellUiState> = _uiState.asStateFlow()

        fun selectLanguage(language: LanguageCode) {
            _uiState.value = _uiState.value.copy(selectedLanguage = language)
        }
    }

@Composable
fun OnboardingShellRoute(
    onContinue: () -> Unit,
    viewModel: OnboardingShellViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OnboardingShellScreen(
        selectedLanguage = state.selectedLanguage,
        onContinue = onContinue,
    )
}

@Composable
fun OnboardingShellScreen(
    selectedLanguage: LanguageCode?,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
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
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = selectedLanguage.nativeLabel,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            LargeActionButton(
                text = stringResource(id = R.string.onboarding_get_started),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                onClick = onContinue,
            )
        }
    }
}
