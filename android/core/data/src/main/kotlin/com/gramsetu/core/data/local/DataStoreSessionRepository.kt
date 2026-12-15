package com.gramsetu.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.SessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_session_mode",
)

private object SessionKeys {
    val IS_GUEST = booleanPreferencesKey("is_guest")
    val GUEST_TENANT_ID = stringPreferencesKey("guest_tenant_id")
    val GUEST_TENANT_NAME = stringPreferencesKey("guest_tenant_name")
    val SAHAYAK_BENEFICIARY_ID = stringPreferencesKey("sahayak_beneficiary_id")
    val SAHAYAK_BENEFICIARY_NAME = stringPreferencesKey("sahayak_beneficiary_name")
    val SAHAYAK_CONSENT_ID = stringPreferencesKey("sahayak_consent_id")
}

/**
 * Lightweight reader for Guest mode state so OkHttp authenticators can enforce
 * Guest-vs-Resident token separation without depending on ProfileRepository or Retrofit.
 */
@Singleton
class GuestModeStateStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun isGuestActive(): Boolean {
            return context.sessionDataStore.data.map { it[SessionKeys.IS_GUEST] == true }.first()
        }

        suspend fun guestTenantId(): String? =
            context.sessionDataStore.data.map { prefs ->
                if (prefs[SessionKeys.IS_GUEST] == true) prefs[SessionKeys.GUEST_TENANT_ID] else null
            }.first()
    }

@Singleton
class DataStoreSessionRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        profileRepository: ProfileRepository,
    ) : SessionRepository {
        override val sessionMode: Flow<SessionMode?> =
            combine(
                context.sessionDataStore.data,
                profileRepository.activeProfile,
            ) { prefs, activeProfile ->
                val isGuest = prefs[SessionKeys.IS_GUEST] == true
                val guestTenantId = prefs[SessionKeys.GUEST_TENANT_ID]
                val guestTenantName = prefs[SessionKeys.GUEST_TENANT_NAME]
                val beneficiaryId = prefs[SessionKeys.SAHAYAK_BENEFICIARY_ID]
                val beneficiaryName = prefs[SessionKeys.SAHAYAK_BENEFICIARY_NAME]
                val consentId = prefs[SessionKeys.SAHAYAK_CONSENT_ID]

                when {
                    isGuest && guestTenantId != null ->
                        SessionMode.Guest(
                            tenantId = guestTenantId,
                            tenantName = guestTenantName ?: guestTenantId,
                        )
                    activeProfile != null &&
                        beneficiaryId != null &&
                        beneficiaryName != null &&
                        consentId != null ->
                        SessionMode.SahayakAssisted(
                            operatorProfile = activeProfile,
                            beneficiaryId = beneficiaryId,
                            beneficiaryName = beneficiaryName,
                            consentLogId = consentId,
                        )
                    activeProfile != null -> SessionMode.Resident(activeProfile)
                    else -> null
                }
            }

        override suspend fun enterGuestMode(
            tenantId: String,
            tenantName: String,
        ) {
            context.sessionDataStore.edit { prefs ->
                prefs.clear()
                prefs[SessionKeys.IS_GUEST] = true
                prefs[SessionKeys.GUEST_TENANT_ID] = tenantId
                prefs[SessionKeys.GUEST_TENANT_NAME] = tenantName
            }
        }

        override suspend fun startSahayakSession(
            operator: UserProfile,
            beneficiaryId: String,
            beneficiaryName: String,
            consentLogId: String,
        ) {
            context.sessionDataStore.edit { prefs ->
                prefs.clear()
                prefs[SessionKeys.IS_GUEST] = false
                prefs[SessionKeys.SAHAYAK_BENEFICIARY_ID] = beneficiaryId
                prefs[SessionKeys.SAHAYAK_BENEFICIARY_NAME] = beneficiaryName
                prefs[SessionKeys.SAHAYAK_CONSENT_ID] = consentLogId
            }
        }

        override suspend fun endAssistedOrGuestSession() {
            context.sessionDataStore.edit { prefs -> prefs.clear() }
        }
    }
