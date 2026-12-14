package com.gramsetu.feature.assistant

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.capture.WavAudioRecorder
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SahayakSessionBanner

@Composable
fun AssistantRoute(
    onBack: () -> Unit,
    onSessionEnded: () -> Unit,
    onOpenGrievance: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AssistantScreen(
        state = state,
        actions =
            AssistantActions(
                onBack = onBack,
                onEndAssistedOrGuest = {
                    viewModel.endAssistedOrGuestSession()
                    onSessionEnded()
                },
                onQueryChange = viewModel::updateQuery,
                onSubmitQuery = viewModel::submitQuery,
                onSelectQuickPrompt = viewModel::submitQuickPrompt,
                onPushToTalkAudio = viewModel::submitRecordedAudio,
                onSpeakAnswer = viewModel::speakCurrentAnswer,
                onOpenGrievance = onOpenGrievance,
                onSetVoiceStatus = viewModel::setVoiceStatusNote,
            ),
    )
}

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    actions: AssistantActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (state.sessionMode is SessionMode.SahayakAssisted) {
                SahayakSessionBanner(
                    beneficiaryName = state.sessionMode.beneficiaryName,
                    operatorName = state.sessionMode.operatorProfile.displayName,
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
                    .padding(16.dp),
        ) {
            AssistantHeaderRow(actions = actions)
            HardwareTierBadge(state = state)
            Spacer(modifier = Modifier.height(10.dp))
            AssistantQueryControls(state = state, actions = actions)
            state.answerResult?.let { result ->
                Spacer(modifier = Modifier.height(14.dp))
                AssistantResultSection(state = state, result = result, actions = actions)
            }
        }
    }
}

@Composable
private fun AssistantHeaderRow(actions: AssistantActions) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = actions.onBack,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(id = R.string.assistant_back),
            )
        }
        Text(
            text = stringResource(id = R.string.assistant_title),
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}

@Composable
private fun AssistantQueryControls(
    state: AssistantUiState,
    actions: AssistantActions,
) {
    val context = LocalContext.current
    var isRecording by remember { mutableStateOf(false) }
    val recorder = remember { WavAudioRecorder() }
    val permDeniedMsg = stringResource(id = R.string.assistant_permission_denied)
    val emptyAudioMsg = stringResource(id = R.string.assistant_recording_empty)
    val micPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                isRecording = recorder.start(context)
            } else {
                actions.onSetVoiceStatus(permDeniedMsg)
            }
        }

    LargeActionButton(
        text =
            stringResource(
                id = if (isRecording) R.string.assistant_ptt_recording else R.string.assistant_ptt_button,
            ),
        onClick = {
            if (isRecording) {
                isRecording = false
                val bytes = recorder.stopToWavBytes()
                if (bytes.isNotEmpty()) {
                    actions.onPushToTalkAudio(bytes)
                } else {
                    actions.onSetVoiceStatus(emptyAudioMsg)
                }
            } else if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                actions.onSetVoiceStatus(null)
                isRecording = recorder.start(context)
            } else {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        modifier = Modifier.testTag("assistant_ptt_btn"),
    )
    if (isRecording) {
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (state.voiceStatusNote != null) {
        Spacer(modifier = Modifier.height(8.dp))
        ProblemErrorBanner(
            message = state.voiceStatusNote.ifBlank { stringResource(id = R.string.assistant_ptt_offline_note) },
            onDismiss = { actions.onSetVoiceStatus(null) },
            modifier = Modifier.testTag("assistant_voice_note"),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    QuickPromptChips(actions = actions)
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = state.queryInput,
        onValueChange = actions.onQueryChange,
        label = { Text(text = stringResource(id = R.string.assistant_query_hint)) },
        minLines = 2,
        modifier = Modifier.fillMaxWidth().testTag("assistant_query_input"),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = actions.onSubmitQuery,
        enabled = state.queryInput.trim().length >= 2 && !state.isLoading,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("assistant_ask_btn"),
    ) {
        Text(text = stringResource(id = R.string.assistant_ask_button))
    }
    if (state.isLoading) {
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun HardwareTierBadge(state: AssistantUiState) {
    val labelRes =
        if (state.capabilities.supportsOnDeviceAsr ||
            state.capabilities.tier == HardwareSpeechTier.ON_DEVICE_ELIGIBLE
        ) {
            R.string.assistant_tier_on_device
        } else {
            R.string.assistant_tier_cloud_fallback
        }
    Text(
        text = stringResource(id = labelRes),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.testTag("hardware_tier_badge"),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickPromptChips(actions: AssistantActions) {
    val sampleWater = stringResource(id = R.string.assistant_sample_water)
    val sampleClean = stringResource(id = R.string.assistant_sample_clean)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(
            onClick = { actions.onSelectQuickPrompt(sampleWater) },
            label = { Text(text = sampleWater) },
            modifier = Modifier.testTag("quick_prompt_water"),
        )
        AssistChip(
            onClick = { actions.onSelectQuickPrompt(sampleClean) },
            label = { Text(text = sampleClean) },
        )
    }
}

@Composable
private fun AssistantResultSection(
    state: AssistantUiState,
    result: AssistantAnswerResult,
    actions: AssistantActions,
) {
    if (result.answer != null) {
        AssistantAnswerCard(state = state, result = result, actions = actions)
    }
    if (result.escalation.needed) {
        if (result.answer != null) Spacer(modifier = Modifier.height(10.dp))
        AssistantEscalationCard(state = state, result = result, actions = actions)
    }
}

@Composable
private fun AssistantAnswerCard(
    state: AssistantUiState,
    result: AssistantAnswerResult,
    actions: AssistantActions,
) {
    val uriHandler = LocalUriHandler.current
    Card(modifier = Modifier.fillMaxWidth().testTag("assistant_answer_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(text = result.answer.orEmpty(), style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = actions.onSpeakAnswer,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("listen_answer_btn"),
            ) {
                val labelRes =
                    if (state.isSpeakingAnswer) R.string.assistant_stop_speaking else R.string.assistant_listen_answer
                Text(text = stringResource(id = labelRes))
            }
            if (result.citations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(id = R.string.assistant_citations_heading),
                    style = MaterialTheme.typography.titleLarge,
                )
                result.citations.forEach { cite ->
                    Text(text = "• ${cite.title} (${cite.passageRef})", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(id = R.string.assistant_citation_verified, cite.verifiedAt, cite.url),
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(cite.url) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantEscalationCard(
    state: AssistantUiState,
    result: AssistantAnswerResult,
    actions: AssistantActions,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("assistant_escalation_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.assistant_escalation_title),
                style = MaterialTheme.typography.titleLarge,
            )
            result.escalation.reason?.let { reason ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = reason, style = MaterialTheme.typography.bodyLarge)
            }
            result.escalation.contact?.let { contact ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = contact, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (state.queryInput.trim().length >= 2) {
                OutlinedButton(
                    onClick = actions.onSubmitQuery,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(text = stringResource(id = R.string.assistant_retry_btn))
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = actions.onOpenGrievance,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.assistant_escalation_file_complaint))
            }
        }
    }
}
