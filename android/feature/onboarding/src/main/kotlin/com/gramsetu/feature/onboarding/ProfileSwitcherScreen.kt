package com.gramsetu.feature.onboarding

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.ui.components.LargeActionButton

@Composable
fun ProfileSwitcherRoute(
    onSessionReady: () -> Unit,
    viewModel: ProfileSwitcherViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val purpose = stringResource(id = R.string.sahayak_purpose_text)
    ProfileSwitcherScreen(
        state = state,
        actions =
            ProfileSwitcherActions(
                onRegisterResident = { username, name, ward, pin ->
                    viewModel.registerResident(username, name, ward, pin, onSessionReady)
                },
                onUnlockProfile = { profileId, pin ->
                    viewModel.unlockProfile(profileId, pin, onSessionReady)
                },
                onEnterGuestMode = { viewModel.enterGuestMode(onSessionReady) },
                onStartSahayakSession = { beneficiary, mode ->
                    viewModel.startSahayakSession(beneficiary, mode, purpose, onSessionReady)
                },
                onSpeakConsentPrompt = viewModel::speakConsentPrompt,
                onLogout = viewModel::logout,
                onDismissError = viewModel::clearError,
            ),
    )
}

@Composable
fun ProfileSwitcherScreen(
    state: ProfileSwitcherUiState,
    actions: ProfileSwitcherActions,
    modifier: Modifier = Modifier,
) {
    var showRegisterDialog by remember { mutableStateOf(false) }
    var showSahayakDialog by remember { mutableStateOf(false) }
    var pendingPinProfile by remember { mutableStateOf<UserProfile?>(null) }

    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(id = R.string.profile_switcher_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(id = R.string.profile_switcher_subtitle),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.error != null) {
                ErrorBanner(error = state.error)
            }

            state.profiles.forEach { profile ->
                ProfileRowCard(
                    profile = profile,
                    onClick = {
                        actions.onDismissError()
                        pendingPinProfile = profile
                    },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            ProfileSwitcherActionButtons(
                hasActiveProfile = state.activeProfile != null,
                onCreateProfile = {
                    actions.onDismissError()
                    showRegisterDialog = true
                },
                onEnterGuestMode = actions.onEnterGuestMode,
                onOpenSahayak = { showSahayakDialog = true },
                onLogout = actions.onLogout,
            )
        }
    }

    ProfileSwitcherDialogs(
        dialogState =
            DialogVisibilityState(
                showRegisterDialog = showRegisterDialog,
                showSahayakDialog = showSahayakDialog,
                pendingPinProfile = pendingPinProfile,
            ),
        actions = actions,
        handlers =
            DialogVisibilityHandlers(
                onDismissRegister = { showRegisterDialog = false },
                onDismissSahayak = { showSahayakDialog = false },
                onDismissPin = { pendingPinProfile = null },
            ),
    )
}

@Composable
private fun ProfileSwitcherActionButtons(
    hasActiveProfile: Boolean,
    onCreateProfile: () -> Unit,
    onEnterGuestMode: () -> Unit,
    onOpenSahayak: () -> Unit,
    onLogout: () -> Unit,
) {
    LargeActionButton(
        text = stringResource(id = R.string.profile_create_button),
        icon = Icons.Filled.Person,
        onClick = onCreateProfile,
        modifier = Modifier.testTag("create_profile_btn"),
    )
    OutlinedButton(
        onClick = onEnterGuestMode,
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("guest_mode_btn"),
    ) {
        Text(text = stringResource(id = R.string.guest_mode_button))
    }
    if (hasActiveProfile) {
        OutlinedButton(
            onClick = onOpenSahayak,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("sahayak_mode_btn"),
        ) {
            Text(text = stringResource(id = R.string.sahayak_mode_button))
        }
        OutlinedButton(
            onClick = onLogout,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("logout_btn"),
        ) {
            Text(text = stringResource(id = R.string.profile_logout))
        }
    }
}

private data class DialogVisibilityState(
    val showRegisterDialog: Boolean,
    val showSahayakDialog: Boolean,
    val pendingPinProfile: UserProfile?,
)

private data class DialogVisibilityHandlers(
    val onDismissRegister: () -> Unit,
    val onDismissSahayak: () -> Unit,
    val onDismissPin: () -> Unit,
)

@Composable
private fun ProfileSwitcherDialogs(
    dialogState: DialogVisibilityState,
    actions: ProfileSwitcherActions,
    handlers: DialogVisibilityHandlers,
) {
    if (dialogState.showRegisterDialog) {
        RegisterResidentDialog(
            onDismiss = handlers.onDismissRegister,
            onSubmit = { username, name, ward, pin ->
                handlers.onDismissRegister()
                actions.onRegisterResident(username, name, ward, pin)
            },
        )
    }
    if (dialogState.showSahayakDialog) {
        SahayakConsentDialog(
            onDismiss = handlers.onDismissSahayak,
            onSpeakPrompt = actions.onSpeakConsentPrompt,
            onConfirm = { beneficiaryName, mode ->
                handlers.onDismissSahayak()
                actions.onStartSahayakSession(beneficiaryName, mode)
            },
        )
    }
    val pinProfile = dialogState.pendingPinProfile
    if (pinProfile != null) {
        PinPromptDialog(
            profileName = pinProfile.displayName,
            onDismiss = handlers.onDismissPin,
            onConfirm = { pin ->
                handlers.onDismissPin()
                actions.onUnlockProfile(pinProfile.id, pin)
            },
        )
    }
}

@Composable
private fun ErrorBanner(error: ProfileError) {
    val msg =
        when (error) {
            is ProfileError.WrongPin ->
                stringResource(id = R.string.profile_error_wrong_pin, error.attemptsRemaining)
            ProfileError.LockedOut -> stringResource(id = R.string.profile_error_locked)
            ProfileError.UsernameExists -> stringResource(id = R.string.profile_error_username_exists)
            ProfileError.InvalidInput -> stringResource(id = R.string.profile_error_invalid_input)
        }
    Text(
        text = msg,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.testTag("profile_error_text"),
    )
}

@Composable
private fun ProfileRowCard(
    profile: UserProfile,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .testTag("profile_card_${profile.username}")
                .semantics { contentDescription = "${profile.displayName} ${profile.username}" },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = profile.displayName, style = MaterialTheme.typography.titleLarge)
                Text(text = "@${profile.username}", style = MaterialTheme.typography.bodyLarge)
            }
            Icon(imageVector = Icons.Filled.Lock, contentDescription = null)
        }
    }
}

@Composable
private fun SahayakConsentDialog(
    onDismiss: () -> Unit,
    onSpeakPrompt: (String) -> Unit,
    onConfirm: (String, ConsentMode) -> Unit,
) {
    var beneficiaryName by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(ConsentMode.VOICE) }
    var consentChecked by remember { mutableStateOf(false) }
    val spokenPrompt = stringResource(id = R.string.sahayak_consent_spoken_prompt)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.sahayak_consent_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.sahayak_purpose_text),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    value = beneficiaryName,
                    onValueChange = { beneficiaryName = it },
                    label = { Text(stringResource(id = R.string.sahayak_beneficiary_label)) },
                    modifier = Modifier.testTag("sahayak_beneficiary_input"),
                )
                TextButton(onClick = { onSpeakPrompt(spokenPrompt) }) {
                    Text(stringResource(id = R.string.sahayak_speak_prompt))
                }
                ConsentModeOption(
                    label = stringResource(id = R.string.sahayak_mode_voice),
                    selected = selectedMode == ConsentMode.VOICE,
                    tag = "consent_mode_voice",
                    onSelect = { selectedMode = ConsentMode.VOICE },
                )
                ConsentModeOption(
                    label = stringResource(id = R.string.sahayak_mode_visual),
                    selected = selectedMode == ConsentMode.VISUAL,
                    tag = "consent_mode_visual",
                    onSelect = { selectedMode = ConsentMode.VISUAL },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = consentChecked,
                        onCheckedChange = { consentChecked = it },
                        modifier = Modifier.testTag("sahayak_consent_checkbox"),
                    )
                    Text(text = stringResource(id = R.string.sahayak_consent_confirm_checkbox))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = beneficiaryName.isNotBlank() && consentChecked,
                onClick = { onConfirm(beneficiaryName, selectedMode) },
                modifier = Modifier.testTag("sahayak_consent_submit_btn"),
            ) {
                Text(stringResource(id = R.string.sahayak_consent_start))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.profile_cancel))
            }
        },
    )
}

@Composable
private fun ConsentModeOption(
    label: String,
    selected: Boolean,
    tag: String,
    onSelect: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            modifier = Modifier.testTag(tag),
        )
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RegisterResidentDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var ward by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.profile_register_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.profile_no_aadhaar_note),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(id = R.string.profile_display_name_label)) },
                    modifier = Modifier.testTag("reg_name_input"),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(id = R.string.profile_username_label)) },
                    modifier = Modifier.testTag("reg_username_input"),
                )
                OutlinedTextField(
                    value = ward,
                    onValueChange = { ward = it },
                    label = { Text(stringResource(id = R.string.profile_ward_label)) },
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6) pin = it },
                    label = { Text(stringResource(id = R.string.profile_pin_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.testTag("reg_pin_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(username, displayName, ward, pin) },
                modifier = Modifier.testTag("reg_submit_btn"),
            ) {
                Text(stringResource(id = R.string.profile_save_register))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.profile_cancel))
            }
        },
    )
}

@Composable
private fun PinPromptDialog(
    profileName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.profile_enter_pin_for, profileName)) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 6) pin = it },
                label = { Text(stringResource(id = R.string.profile_pin_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.testTag("unlock_pin_input"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(pin) },
                modifier = Modifier.testTag("unlock_submit_btn"),
            ) {
                Text(stringResource(id = R.string.profile_pin_confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.profile_cancel))
            }
        },
    )
}
