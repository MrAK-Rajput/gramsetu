package com.gramsetu.feature.grievance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.format.UiFormatters

@Composable
fun GrievanceRoute(
    onBack: () -> Unit,
    onSwitchProfile: () -> Unit,
    onSessionEnded: () -> Unit,
    openTrackTabNonce: Int = 0,
    viewModel: GrievanceViewModel = hiltViewModel(),
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    LaunchedEffect(openTrackTabNonce) {
        if (openTrackTabNonce > 0) {
            viewModel.selectTab(GrievanceTab.TRACK_COMPLAINTS)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.dismissSavedBanner()
        }
    }
    GrievanceScreen(
        state = state,
        showBackButton = false,
        actions =
            GrievanceActions(
                onBack = onBack,
                onSwitchProfile = onSwitchProfile,
                onEndAssistedOrGuest = {
                    viewModel.endAssistedOrGuestSession()
                    onSessionEnded()
                },
                onSelectTab = viewModel::selectTab,
                onSelectCategory = viewModel::selectCategory,
                onSelectChannel = viewModel::selectChannel,
                onDescriptionChange = viewModel::updateDescription,
                onAttachMediaPath = viewModel::attachMediaPath,
                onToggleLocation = viewModel::setLocationEnabled,
                onLatitudeChange = viewModel::updateLatitude,
                onLongitudeChange = viewModel::updateLongitude,
                onRequestReadBack = viewModel::requestReadBack,
                onReplayReadBack = viewModel::speakReadBack,
                onDismissReadBack = viewModel::dismissReadBack,
                onConfirmSaveOffline = viewModel::confirmAndSaveOffline,
                onTrackingQueryChange = viewModel::updateTrackingQuery,
                onLookupTrackingId = viewModel::lookupTrackingId,
                onReopenReasonChange = viewModel::updateReopenReason,
                onSubmitReopen = viewModel::submitReopen,
                onFeedbackCommentChange = viewModel::updateFeedbackComment,
                onSubmitFeedback = viewModel::submitFeedback,
                onCheckDuplicates = viewModel::checkSimilarGrievances,
                onVerifyResolution = viewModel::verifyResolution,
                onRemoveMediaPath = viewModel::removeMediaPath,
                onRetryDraftSync = viewModel::retryDraftSync,
                onDismissError = viewModel::dismissError,
                onSetError = viewModel::setError,
                onPrepareCameraCapture = viewModel::prepareCameraCapture,
                onCompleteCameraCapture = viewModel::completeCameraCapture,
                onCancelCameraCapture = viewModel::cancelCameraCapture,
                onLinkWithPin = viewModel::linkWithPin,
                onDismissSavedBanner = viewModel::dismissSavedBanner,
                onLocationLabelChange = viewModel::updateLocationLabel,
                onStartGpsCapture = viewModel::startGpsCapture,
                onApplyGpsFix = viewModel::applyGpsFix,
                onGpsCaptureError = viewModel::onGpsCaptureError,
                onClearGpsFix = viewModel::clearGpsFix,
                onSelectStep = viewModel::selectStep,
                onNextStep = viewModel::nextStep,
                onPreviousStep = viewModel::previousStep,
                onSyncAllPending = viewModel::syncAllPending,
                onTrackLatestDraft = viewModel::trackLatestDraft,
                onDoneAfterSubmit = viewModel::doneAfterSubmit,
            ),
    )
}

@Composable
fun GrievanceScreen(
    state: GrievanceUiState,
    actions: GrievanceActions,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
) {
    val canSubmit = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    val showStickyStepBar =
        state.selectedTab == GrievanceTab.FILE_COMPLAINT &&
            state.isSessionLoaded &&
            canSubmit &&
            !state.showSubmissionSuccess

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
        bottomBar = {
            if (showStickyStepBar) {
                StickyStepBottomBar(state = state, actions = actions)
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
            GrievanceHeaderRow(actions = actions, showBackButton = showBackButton)
            if (state.isLoading || state.isSaving) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ProblemErrorBanner(
                    message = state.errorMessage,
                    onDismiss = actions.onDismissError,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TabRow(selectedTabIndex = state.selectedTab.ordinal) {
                Tab(
                    selected = state.selectedTab == GrievanceTab.FILE_COMPLAINT,
                    onClick = { actions.onSelectTab(GrievanceTab.FILE_COMPLAINT) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tab_file_grievance"),
                    text = { Text(text = stringResource(id = R.string.grievance_tab_file)) },
                )
                Tab(
                    selected = state.selectedTab == GrievanceTab.TRACK_COMPLAINTS,
                    onClick = { actions.onSelectTab(GrievanceTab.TRACK_COMPLAINTS) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tab_track_grievance"),
                    text = { Text(text = stringResource(id = R.string.grievance_tab_track)) },
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            when (state.selectedTab) {
                GrievanceTab.FILE_COMPLAINT -> FileComplaintSection(state = state, actions = actions)
                GrievanceTab.TRACK_COMPLAINTS -> TrackComplaintsSection(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun GrievanceHeaderRow(
    actions: GrievanceActions,
    showBackButton: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBackButton) {
            IconButton(
                onClick = actions.onBack,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.grievance_back),
                )
            }
        }
        Text(
            text = stringResource(id = R.string.grievance_screen_title),
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}

@Composable
private fun FileComplaintSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val canSubmit = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    val saved = state.lastSavedDraft
    when {
        !state.isSessionLoaded ->
            Box(
                modifier = Modifier.fillMaxWidth().padding(32.dp).testTag("grievance_session_loading"),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        !canSubmit -> {
            val blockedMsgRes =
                if (state.sessionMode is SessionMode.Guest) {
                    R.string.grievance_guest_blocked
                } else {
                    R.string.grievance_logged_out_blocked
                }
            Card(modifier = Modifier.fillMaxWidth().testTag("guest_grievance_block")) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(text = stringResource(id = blockedMsgRes), style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(12.dp))
                    LargeActionButton(
                        text = stringResource(id = R.string.grievance_switch_profile),
                        onClick = actions.onSwitchProfile,
                    )
                }
            }
        }
        state.showSubmissionSuccess && saved != null ->
            SubmissionSuccessCard(
                draft = saved,
                onTrackComplaints = {
                    actions.onTrackLatestDraft(saved.serverTrackingId.orEmpty())
                },
                onFileAnother = actions.onDoneAfterSubmit,
            )
        else -> {
            val activeStep = if (state.showReadBackConfirm) GrievanceStep.REVIEW else state.currentStep
            StepperProgressHeader(activeStep = activeStep, state = state, onSelectStep = actions.onSelectStep)
            Spacer(modifier = Modifier.height(12.dp))
            when (activeStep) {
                GrievanceStep.CATEGORY ->
                    CategoryTilesStep(selectedCategory = state.category, onSelectCategory = actions.onSelectCategory)
                GrievanceStep.DESCRIBE ->
                    GrievanceDescribeStep(state = state, actions = actions)
                GrievanceStep.PHOTO_LOCATION ->
                    GrievancePhotoLocationStep(state = state, actions = actions)
                GrievanceStep.REVIEW ->
                    ReadBackConfirmationCard(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun StepperProgressHeader(
    activeStep: GrievanceStep,
    state: GrievanceUiState,
    onSelectStep: (GrievanceStep) -> Unit,
) {
    val describeReady =
        state.description.trim().length >= 3 ||
            state.attachedMediaPaths.any { DeviceCaptureHelper.isAudioPath(it) }
    val steps =
        listOf(
            GrievanceStep.CATEGORY to R.string.grievance_step_category,
            GrievanceStep.DESCRIBE to R.string.grievance_step_describe,
            GrievanceStep.PHOTO_LOCATION to R.string.grievance_step_media_loc,
            GrievanceStep.REVIEW to R.string.grievance_step_review,
        )
    val listState = rememberLazyListState()
    LaunchedEffect(activeStep) {
        listState.animateScrollToItem(activeStep.ordinal)
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("grievance_stepper_row"),
    ) {
        items(steps, key = { it.first.name }) { (step, labelRes) ->
            val enabled = step.ordinal <= GrievanceStep.DESCRIBE.ordinal || describeReady
            FilterChip(
                selected = activeStep == step,
                enabled = enabled,
                onClick = { onSelectStep(step) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("step_chip_${step.name.lowercase()}"),
                label = { Text(text = stringResource(id = labelRes)) },
            )
        }
    }
}

@Composable
private fun CategoryTilesStep(
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
) {
    val categories =
        listOf(
            "auto" to R.string.grievance_cat_auto,
            "water" to R.string.grievance_cat_water,
            "sanitation" to R.string.grievance_cat_sanitation,
            "roads" to R.string.grievance_cat_roads,
            "electricity" to R.string.grievance_cat_electricity,
            "health" to R.string.grievance_cat_health,
            "other" to R.string.grievance_cat_other,
        )
    Text(text = stringResource(id = R.string.grievance_category_label), style = MaterialTheme.typography.titleMedium)
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (key, labelRes) ->
                    CategoryOptionTile(
                        key = key,
                        label = stringResource(id = labelRes),
                        selected = selectedCategory == key,
                        onClick = { onSelectCategory(key) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CategoryOptionTile(
    key: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onClick,
        colors =
            CardDefaults.outlinedCardColors(
                containerColor = if (selected) scheme.primaryContainer else scheme.surface,
                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            ),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = modifier.defaultMinSize(minHeight = 68.dp).testTag("grievance_cat_$key"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(imageVector = categoryIconForKey(key), contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ReadBackConfirmationCard(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val categoryLabel = UiFormatters.localizedCategory(context, state.category)
    Card(modifier = Modifier.fillMaxWidth().testTag("readback_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(id = R.string.grievance_readback_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text =
                    stringResource(
                        id = R.string.grievance_readback_template,
                        categoryLabel,
                        state.description.trim().ifEmpty {
                            stringResource(id = R.string.grievance_voice_only_fallback)
                        },
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.includeLocation &&
                (state.locationLabel.isNotBlank() || state.latitudeInput.isNotBlank())
            ) {
                val placeText =
                    state.locationLabel.ifBlank {
                        "${state.latitudeInput}, ${state.longitudeInput}"
                    }
                Text(text = placeText, style = MaterialTheme.typography.bodyMedium)
            }
            AttachedMediaGallery(paths = state.attachedMediaPaths, onRemove = null)
            OutlinedButton(
                onClick = actions.onReplayReadBack,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("replay_readback_btn"),
            ) {
                Text(text = stringResource(id = R.string.grievance_replay_readback_btn))
            }
        }
    }
}

@Composable
private fun SubmissionSuccessCard(
    draft: GrievanceDraft,
    onTrackComplaints: () -> Unit,
    onFileAnother: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val localRef = draft.serverTrackingId ?: "GS-LOCAL-${draft.clientUuid.take(8).uppercase()}"
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().testTag("submission_success_card"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = stringResource(id = R.string.grievance_success_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onPrimaryContainer,
                )
            }
            Text(
                text = "${stringResource(id = R.string.grievance_success_ref_label)}: $localRef",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onPrimaryContainer,
                modifier = Modifier.testTag("success_ref_id"),
            )
            SyncStatusBadge(status = draft.syncStatus)
            Text(
                text = stringResource(id = R.string.grievance_success_next_heading),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(id = R.string.grievance_success_step_1),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(id = R.string.grievance_success_step_2),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(id = R.string.grievance_success_step_3),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            LargeActionButton(
                text = stringResource(id = R.string.grievance_success_track_btn),
                onClick = onTrackComplaints,
                modifier = Modifier.testTag("success_track_btn"),
            )
            OutlinedButton(
                onClick = onFileAnother,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("success_another_btn"),
            ) {
                Text(text = stringResource(id = R.string.grievance_success_another_btn))
            }
        }
    }
}

private data class StepBottomConfig(
    val activeStep: GrievanceStep,
    val primaryEnabled: Boolean,
    val primaryLabelRes: Int,
    val primaryTag: String,
)

private fun resolveStepBottomConfig(state: GrievanceUiState): StepBottomConfig {
    val activeStep = if (state.showReadBackConfirm) GrievanceStep.REVIEW else state.currentStep
    val hasDescribe =
        state.description.trim().length >= 3 ||
            state.attachedMediaPaths.any { DeviceCaptureHelper.isAudioPath(it) }
    return when (activeStep) {
        GrievanceStep.CATEGORY ->
            StepBottomConfig(activeStep, true, R.string.grievance_step_next_describe, "step_next_btn")
        GrievanceStep.DESCRIBE ->
            StepBottomConfig(activeStep, hasDescribe, R.string.grievance_step_next_media, "step_next_btn")
        GrievanceStep.PHOTO_LOCATION ->
            StepBottomConfig(
                activeStep = activeStep,
                primaryEnabled = !state.isCapturingGps,
                primaryLabelRes = R.string.grievance_step_next_review,
                primaryTag = "review_readback_btn",
            )
        GrievanceStep.REVIEW ->
            StepBottomConfig(activeStep, !state.isSaving, R.string.grievance_confirm_save_btn, "confirm_save_btn")
    }
}

@Composable
private fun StickyStepBottomBar(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val config = resolveStepBottomConfig(state)
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().imePadding()) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (!config.primaryEnabled && config.activeStep == GrievanceStep.DESCRIBE) {
                Text(
                    text = stringResource(id = R.string.grievance_describe_disabled_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp).testTag("describe_disabled_hint"),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (config.activeStep != GrievanceStep.CATEGORY) {
                    OutlinedButton(
                        onClick = actions.onPreviousStep,
                        modifier = Modifier.defaultMinSize(minHeight = 52.dp).testTag("step_previous_btn"),
                    ) {
                        Text(text = stringResource(id = R.string.grievance_step_previous))
                    }
                }
                Button(
                    onClick = {
                        when (config.activeStep) {
                            GrievanceStep.PHOTO_LOCATION -> actions.onRequestReadBack()
                            GrievanceStep.REVIEW -> actions.onConfirmSaveOffline()
                            else -> actions.onNextStep()
                        }
                    },
                    enabled = config.primaryEnabled,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp).testTag(config.primaryTag),
                ) {
                    Text(text = stringResource(id = config.primaryLabelRes))
                }
            }
        }
    }
}
