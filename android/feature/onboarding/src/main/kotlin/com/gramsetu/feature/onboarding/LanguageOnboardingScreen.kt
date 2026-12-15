package com.gramsetu.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.ui.components.LargeActionButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.gramsetu.core.ui.R as CoreUiR

@Immutable
data class LanguageOnboardingUiState(
    val selectedLanguage: LanguageCode? = null,
    val isLoaded: Boolean = false,
)

@HiltViewModel
class LanguageOnboardingViewModel
    @Inject
    constructor(
        private val onboardingRepository: OnboardingRepository,
        private val audioPromptPlayer: AudioPromptPlayer,
    ) : ViewModel() {
        val uiState: StateFlow<LanguageOnboardingUiState> =
            onboardingRepository.preferences
                .map { prefs ->
                    LanguageOnboardingUiState(
                        selectedLanguage = prefs.selectedLanguage,
                        isLoaded = true,
                    )
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = LanguageOnboardingUiState(),
                )

        fun selectLanguage(
            language: LanguageCode,
            spokenPrompt: String,
        ) {
            viewModelScope.launch {
                onboardingRepository.setLanguage(language)
            }
            audioPromptPlayer.speak(spokenPrompt, language)
        }

        fun speakPrompt(
            language: LanguageCode,
            spokenPrompt: String,
        ) {
            audioPromptPlayer.speak(spokenPrompt, language)
        }
    }

@Composable
fun LanguageOnboardingRoute(
    onLanguageConfirmed: (LanguageCode) -> Unit,
    viewModel: LanguageOnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LanguageOnboardingScreen(
        selectedLanguage = state.selectedLanguage,
        onSelectLanguage = { lang, prompt ->
            viewModel.selectLanguage(lang, prompt)
        },
        onSpeakLanguage = { lang, prompt ->
            viewModel.speakPrompt(lang, prompt)
        },
        onContinue = {
            val chosen = state.selectedLanguage ?: return@LanguageOnboardingScreen
            onLanguageConfirmed(chosen)
        },
    )
}

@Composable
fun LanguageOnboardingScreen(
    selectedLanguage: LanguageCode?,
    onSelectLanguage: (LanguageCode, String) -> Unit,
    onSpeakLanguage: (LanguageCode, String) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hindiPrompt = stringResource(id = R.string.language_hindi_spoken_prompt)
    val englishPrompt = stringResource(id = R.string.language_english_spoken_prompt)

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
            Icon(
                painter = painterResource(id = CoreUiR.drawable.ic_translate),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(id = R.string.language_selection_heading),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = R.string.language_selection_subheading),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(modifier = Modifier.height(24.dp))

            LanguageOptionCard(
                option =
                    LanguageOptionSpec(
                        title = stringResource(id = R.string.language_hindi_title),
                        subtitle = stringResource(id = R.string.language_hindi_subtitle),
                        listenDescription =
                            stringResource(
                                id = R.string.language_listen_prompt,
                                LanguageCode.HINDI.nativeLabel,
                            ),
                        selected = selectedLanguage == LanguageCode.HINDI,
                        testTag = "lang_card_hi",
                    ),
                onSelect = { onSelectLanguage(LanguageCode.HINDI, hindiPrompt) },
                onListen = { onSpeakLanguage(LanguageCode.HINDI, hindiPrompt) },
            )
            Spacer(modifier = Modifier.height(16.dp))
            LanguageOptionCard(
                option =
                    LanguageOptionSpec(
                        title = stringResource(id = R.string.language_english_title),
                        subtitle = stringResource(id = R.string.language_english_subtitle),
                        listenDescription =
                            stringResource(
                                id = R.string.language_listen_prompt,
                                LanguageCode.ENGLISH.nativeLabel,
                            ),
                        selected = selectedLanguage == LanguageCode.ENGLISH,
                        testTag = "lang_card_en",
                    ),
                onSelect = { onSelectLanguage(LanguageCode.ENGLISH, englishPrompt) },
                onListen = { onSpeakLanguage(LanguageCode.ENGLISH, englishPrompt) },
            )
            Spacer(modifier = Modifier.height(28.dp))
            LargeActionButton(
                text = stringResource(id = R.string.onboarding_get_started),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                enabled = selectedLanguage != null,
                onClick = onContinue,
                modifier = Modifier.testTag("lang_continue_btn"),
            )
        }
    }
}

private data class LanguageOptionSpec(
    val title: String,
    val subtitle: String,
    val listenDescription: String,
    val selected: Boolean,
    val testTag: String,
)

@Composable
private fun LanguageOptionCard(
    option: LanguageOptionSpec,
    onSelect: () -> Unit,
    onListen: () -> Unit,
) {
    val borderColor =
        if (option.selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    val containerColor =
        if (option.selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        }

    Card(
        onClick = onSelect,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(width = if (option.selected) 2.dp else 1.dp, color = borderColor),
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 72.dp)
                .testTag(option.testTag)
                .semantics { contentDescription = "${option.title} ${option.subtitle}" },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = option.title, style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = option.subtitle, style = MaterialTheme.typography.bodyLarge)
            }
            if (option.selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            IconButton(
                onClick = onListen,
                modifier =
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = option.listenDescription },
            ) {
                Icon(
                    painter = painterResource(id = CoreUiR.drawable.ic_volume_up),
                    contentDescription = option.listenDescription,
                )
            }
        }
    }
}
