package com.gramsetu.feature.onboarding

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.GramPanchayat
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.format.UiFormatters

@Composable
fun ProfileSwitcherRoute(
    onSessionReady: () -> Unit,
    viewModel: ProfileSwitcherViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val purpose = stringResource(id = R.string.sahayak_purpose_text)
    val withdrawnMsg = stringResource(id = R.string.profile_consent_withdrawn_msg)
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
                onLogout = {},
                onDismissError = viewModel::clearError,
                onLoginWithPin = { username, pin ->
                    viewModel.loginWithPin(username, pin, onSessionReady)
                },
                onSelectTenant = viewModel::selectTenant,
                onContinueActiveProfile = onSessionReady,
                onEraseAccount = {},
                onWithdrawLatestConsent = {},
                onLogoutWithPin = viewModel::logout,
                onEraseAccountWithPin = viewModel::eraseActiveAccount,
                onWithdrawConsentWithPin = { pin -> viewModel.withdrawLatestConsent(pin, withdrawnMsg) },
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
    var showLoginDialog by remember { mutableStateOf(false) }
    var showSahayakDialog by remember { mutableStateOf(false) }
    var showTenantDialog by remember { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var pendingPinProfile by remember { mutableStateOf<UserProfile?>(null) }

    val dialogOpeners =
        ProfileSwitcherDialogOpeners(
            onOpenRegister = {
                actions.onDismissError()
                showRegisterDialog = true
            },
            onOpenLogin = {
                actions.onDismissError()
                showLoginDialog = true
            },
            onOpenSahayak = { showSahayakDialog = true },
            onOpenTenant = { showTenantDialog = true },
            onOpenErase = { showEraseDialog = true },
            onOpenWithdraw = { showWithdrawDialog = true },
            onOpenLogout = { showLogoutDialog = true },
            onOpenPinPrompt = { profile ->
                actions.onDismissError()
                pendingPinProfile = profile
            },
        )

    ProfileSwitcherBody(
        state = state,
        actions = actions,
        dialogOpeners = dialogOpeners,
        modifier = modifier,
    )

    ProfileSwitcherDialogs(
        dialogState =
            DialogVisibilityState(
                showRegisterDialog = showRegisterDialog,
                showLoginDialog = showLoginDialog,
                showSahayakDialog = showSahayakDialog,
                showTenantDialog = showTenantDialog,
                showEraseDialog = showEraseDialog,
                showWithdrawDialog = showWithdrawDialog,
                showLogoutDialog = showLogoutDialog,
                pendingPinProfile = pendingPinProfile,
                activeProfileName = state.activeProfile?.displayName.orEmpty(),
                availableTenants = state.availableTenants,
                selectedTenantId = state.selectedTenantId,
            ),
        actions = actions,
        handlers =
            DialogVisibilityHandlers(
                onDismissRegister = { showRegisterDialog = false },
                onDismissLogin = { showLoginDialog = false },
                onDismissSahayak = { showSahayakDialog = false },
                onDismissTenant = { showTenantDialog = false },
                onDismissErase = { showEraseDialog = false },
                onDismissWithdraw = { showWithdrawDialog = false },
                onDismissLogout = { showLogoutDialog = false },
                onDismissPin = { pendingPinProfile = null },
            ),
    )
}

private data class ProfileSwitcherDialogOpeners(
    val onOpenRegister: () -> Unit,
    val onOpenLogin: () -> Unit,
    val onOpenSahayak: () -> Unit,
    val onOpenTenant: () -> Unit,
    val onOpenErase: () -> Unit,
    val onOpenWithdraw: () -> Unit,
    val onOpenLogout: () -> Unit,
    val onOpenPinPrompt: (UserProfile) -> Unit,
)

@Composable
private fun ProfileSwitcherBody(
    state: ProfileSwitcherUiState,
    actions: ProfileSwitcherActions,
    dialogOpeners: ProfileSwitcherDialogOpeners,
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
            GramPanchayatSelectorCard(
                selectedTenantName = state.selectedTenantName,
                canChange = state.availableTenants.isNotEmpty(),
                onChangeTenant = dialogOpeners.onOpenTenant,
            )
            if (state.error != null) {
                ErrorBanner(error = state.error, onDismiss = actions.onDismissError)
            }
            if (state.statusNote != null) {
                Text(
                    text = state.statusNote,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            state.profiles.forEach { profile ->
                ProfileRowCard(
                    profile = profile,
                    isActive = state.activeProfile?.id == profile.id,
                    onClick = { dialogOpeners.onOpenPinPrompt(profile) },
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            ProfileSwitcherActionButtons(
                activeProfile = state.activeProfile,
                actions = actions,
                dialogOpeners = dialogOpeners,
            )
        }
    }
}

@Composable
private fun GramPanchayatSelectorCard(
    selectedTenantName: String,
    canChange: Boolean,
    onChangeTenant: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("gp_selector_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(id = R.string.profile_gp_label, selectedTenantName),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (canChange) {
                TextButton(
                    onClick = onChangeTenant,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("change_gp_btn"),
                ) {
                    Text(text = stringResource(id = R.string.profile_gp_change))
                }
            }
        }
    }
}

@Composable
private fun ProfileSwitcherActionButtons(
    activeProfile: UserProfile?,
    actions: ProfileSwitcherActions,
    dialogOpeners: ProfileSwitcherDialogOpeners,
) {
    if (activeProfile != null) {
        LargeActionButton(
            text = stringResource(id = R.string.profile_continue_button, activeProfile.displayName),
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            onClick = actions.onContinueActiveProfile,
            modifier = Modifier.testTag("continue_active_btn"),
        )
    }
    LargeActionButton(
        text = stringResource(id = R.string.profile_create_button),
        icon = Icons.Filled.Person,
        onClick = dialogOpeners.onOpenRegister,
        modifier = Modifier.testTag("create_profile_btn"),
    )
    OutlinedButton(
        onClick = dialogOpeners.onOpenLogin,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("login_profile_btn"),
    ) {
        Text(text = stringResource(id = R.string.profile_login_button))
    }
    OutlinedButton(
        onClick = actions.onEnterGuestMode,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("guest_mode_btn"),
    ) {
        Text(text = stringResource(id = R.string.guest_mode_button))
    }
    if (activeProfile != null) {
        if (activeProfile.role in ProfileSwitcherViewModel.SAHAYAK_ELIGIBLE_ROLES) {
            OutlinedButton(
                onClick = dialogOpeners.onOpenSahayak,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("sahayak_mode_btn"),
            ) {
                Text(text = stringResource(id = R.string.sahayak_mode_button))
            }
        }
        OutlinedButton(
            onClick = dialogOpeners.onOpenWithdraw,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("withdraw_consent_btn"),
        ) {
            Text(text = stringResource(id = R.string.profile_withdraw_consent_button))
        }
        OutlinedButton(
            onClick = dialogOpeners.onOpenErase,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("erase_account_btn"),
        ) {
            Text(
                text = stringResource(id = R.string.profile_erase_account_button),
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedButton(
            onClick = dialogOpeners.onOpenLogout,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("logout_btn"),
        ) {
            Text(text = stringResource(id = R.string.profile_logout))
        }
    }
}

private data class DialogVisibilityState(
    val showRegisterDialog: Boolean,
    val showLoginDialog: Boolean,
    val showSahayakDialog: Boolean,
    val showTenantDialog: Boolean,
    val showEraseDialog: Boolean,
    val showWithdrawDialog: Boolean,
    val showLogoutDialog: Boolean,
    val pendingPinProfile: UserProfile?,
    val activeProfileName: String,
    val availableTenants: List<GramPanchayat>,
    val selectedTenantId: String,
)

private data class DialogVisibilityHandlers(
    val onDismissRegister: () -> Unit,
    val onDismissLogin: () -> Unit,
    val onDismissSahayak: () -> Unit,
    val onDismissTenant: () -> Unit,
    val onDismissErase: () -> Unit,
    val onDismissWithdraw: () -> Unit,
    val onDismissLogout: () -> Unit,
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
    if (dialogState.showLoginDialog) {
        LoginWithPinDialog(
            onDismiss = handlers.onDismissLogin,
            onSubmit = { username, pin ->
                handlers.onDismissLogin()
                actions.onLoginWithPin(username, pin)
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
    if (dialogState.showTenantDialog) {
        TenantPickerDialog(
            tenants = dialogState.availableTenants,
            selectedTenantId = dialogState.selectedTenantId,
            onSelect = { tenant ->
                handlers.onDismissTenant()
                actions.onSelectTenant(tenant.id, tenant.name)
            },
            onDismiss = handlers.onDismissTenant,
        )
    }
    SensitiveProfileDialogs(
        dialogState = dialogState,
        actions = actions,
        handlers = handlers,
    )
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

private data class SensitiveActionSpec(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val isDestructive: Boolean,
    val confirmTag: String,
    val onConfirm: (String) -> Unit,
)

@Composable
private fun SensitiveProfileDialogs(
    dialogState: DialogVisibilityState,
    actions: ProfileSwitcherActions,
    handlers: DialogVisibilityHandlers,
) {
    if (dialogState.showEraseDialog) {
        SensitiveActionPinDialog(
            spec =
                SensitiveActionSpec(
                    title = stringResource(id = R.string.profile_erase_confirm_title),
                    body =
                        stringResource(
                            id = R.string.profile_erase_confirm_body_scoped,
                            dialogState.activeProfileName,
                        ),
                    confirmLabel = stringResource(id = R.string.profile_erase_confirm_cta),
                    isDestructive = true,
                    confirmTag = "confirm_erase_btn",
                    onConfirm = { pin ->
                        handlers.onDismissErase()
                        actions.onEraseAccountWithPin(pin)
                    },
                ),
            onDismiss = handlers.onDismissErase,
        )
    }
    if (dialogState.showWithdrawDialog) {
        SensitiveActionPinDialog(
            spec =
                SensitiveActionSpec(
                    title =
                        stringResource(
                            id = R.string.profile_withdraw_confirm_title,
                            dialogState.activeProfileName,
                        ),
                    body =
                        stringResource(
                            id = R.string.profile_withdraw_confirm_body,
                            dialogState.activeProfileName,
                        ),
                    confirmLabel = stringResource(id = R.string.profile_withdraw_confirm_cta),
                    isDestructive = true,
                    confirmTag = "confirm_withdraw_btn",
                    onConfirm = { pin ->
                        handlers.onDismissWithdraw()
                        actions.onWithdrawConsentWithPin(pin)
                    },
                ),
            onDismiss = handlers.onDismissWithdraw,
        )
    }
    if (dialogState.showLogoutDialog) {
        SensitiveActionPinDialog(
            spec =
                SensitiveActionSpec(
                    title =
                        stringResource(
                            id = R.string.profile_logout_confirm_title,
                            dialogState.activeProfileName,
                        ),
                    body =
                        stringResource(
                            id = R.string.profile_logout_confirm_body,
                            dialogState.activeProfileName,
                        ),
                    confirmLabel = stringResource(id = R.string.profile_logout),
                    isDestructive = false,
                    confirmTag = "confirm_logout_btn",
                    onConfirm = { pin ->
                        handlers.onDismissLogout()
                        actions.onLogoutWithPin(pin)
                    },
                ),
            onDismiss = handlers.onDismissLogout,
        )
    }
}

@Composable
private fun ErrorBanner(
    error: ProfileError,
    onDismiss: () -> Unit,
) {
    val msg =
        when (error) {
            is ProfileError.WrongPin ->
                stringResource(id = R.string.profile_error_wrong_pin, error.attemptsRemaining)
            ProfileError.LockedOut -> stringResource(id = R.string.profile_error_locked)
            ProfileError.UsernameExists -> stringResource(id = R.string.profile_error_username_exists)
            ProfileError.InvalidInput -> stringResource(id = R.string.profile_error_invalid_input)
            ProfileError.InvalidCredentials -> stringResource(id = R.string.profile_error_invalid_credentials)
            is ProfileError.ServerMessage -> error.message
        }
    ProblemErrorBanner(
        message = msg,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("profile_error_text"),
    )
}

@Composable
private fun ProfileRowCard(
    profile: UserProfile,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val isLocked = profile.lockedUntilEpochMs != null && profile.lockedUntilEpochMs!! > System.currentTimeMillis()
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isActive) Icons.Filled.CheckCircle else Icons.Filled.Person,
                contentDescription = null,
                tint =
                    if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            val context = LocalContext.current
            Column(modifier = Modifier.weight(1f)) {
                Text(text = profile.displayName, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "@${profile.username} · ${UiFormatters.localizedRole(context, profile.role.wireValue)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (isLocked) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(id = R.string.profile_locked_chip),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else if (isActive) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(id = R.string.profile_active_chip),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                Icon(imageVector = Icons.Filled.Lock, contentDescription = null)
            }
        }
    }
}

@Composable
private fun TenantPickerDialog(
    tenants: List<GramPanchayat>,
    selectedTenantId: String,
    onSelect: (GramPanchayat) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.profile_gp_picker_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tenants.forEach { tenant ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onSelect(tenant) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = tenant.id == selectedTenantId, onClick = { onSelect(tenant) })
                        Column {
                            Text(text = tenant.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${tenant.district}, ${tenant.state}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(id = R.string.profile_cancel)) }
        },
    )
}

@Composable
private fun SensitiveActionPinDialog(
    spec: SensitiveActionSpec,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = spec.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = spec.body, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(id = R.string.profile_pin_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("sensitive_action_pin_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = pin.length in 4..6,
                onClick = { spec.onConfirm(pin) },
                modifier = Modifier.testTag(spec.confirmTag),
            ) {
                Text(
                    text = spec.confirmLabel,
                    color =
                        if (spec.isDestructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(id = R.string.profile_cancel)) }
        },
    )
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.sahayak_purpose_text),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    value = beneficiaryName,
                    onValueChange = { beneficiaryName = it },
                    label = { Text(stringResource(id = R.string.sahayak_beneficiary_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("sahayak_beneficiary_input"),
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
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = consentChecked,
                                role = Role.Checkbox,
                                onValueChange = { consentChecked = it },
                            )
                            .testTag("sahayak_consent_checkbox"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = consentChecked,
                        onCheckedChange = null,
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
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.profile_no_aadhaar_note),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(id = R.string.profile_display_name_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("reg_name_input"),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(id = R.string.profile_username_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("reg_username_input"),
                )
                OutlinedTextField(
                    value = ward,
                    onValueChange = { ward = it },
                    label = { Text(stringResource(id = R.string.profile_ward_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(id = R.string.profile_pin_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("reg_pin_input"),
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
private fun LoginWithPinDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.profile_login_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(id = R.string.profile_username_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("login_username_input"),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(id = R.string.profile_pin_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("login_pin_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = username.isNotBlank() && pin.length >= 4,
                onClick = { onSubmit(username, pin) },
                modifier = Modifier.testTag("login_submit_btn"),
            ) {
                Text(stringResource(id = R.string.profile_login_submit))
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
                onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                label = { Text(stringResource(id = R.string.profile_pin_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth().testTag("unlock_pin_input"),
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
