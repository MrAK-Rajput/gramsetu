package com.gramsetu.feature.grievance

import androidx.lifecycle.SavedStateHandle
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.sync.GrievanceDraft
import java.io.File

internal data class GrievanceDraftForm(
    val selectedTab: GrievanceTab = GrievanceTab.FILE_COMPLAINT,
    val category: String = "water",
    val channel: String = "app",
    val description: String = "",
    val attachedMediaPaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val showReadBackConfirm: Boolean = false,
    val lastSavedDraft: GrievanceDraft? = null,
    val trackingIdQuery: String = "",
    val trackedResult: TrackedGrievanceResult? = null,
    val reopenReasonInput: String = "",
    val feedbackCommentInput: String = "",
    val statusFeedbackBanner: String? = null,
    val duplicateWarnings: List<DuplicateCandidate> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
)

internal data class GrievanceActorTriple(
    val tenantId: String,
    val reporterId: String,
    val operatorId: String?,
    val consentLogId: String?,
)

internal object GrievanceDraftHelper {
    private const val KEY_SELECTED_TAB = "draft_tab"
    private const val KEY_CATEGORY = "draft_category"
    private const val KEY_CHANNEL = "draft_channel"
    private const val KEY_DESCRIPTION = "draft_description"
    private const val KEY_MEDIA_PATHS = "draft_media_paths"
    private const val KEY_INCLUDE_LOCATION = "draft_include_location"
    private const val KEY_LATITUDE = "draft_lat"
    private const val KEY_LONGITUDE = "draft_lon"
    private const val KEY_SHOW_READBACK = "draft_show_readback"
    private const val KEY_PENDING_CAPTURE_PATH = "draft_pending_capture_path"

    fun restore(handle: SavedStateHandle): GrievanceDraftForm {
        val tabName = handle.get<String>(KEY_SELECTED_TAB)
        val tab =
            tabName?.let { runCatching { GrievanceTab.valueOf(it) }.getOrNull() }
                ?: GrievanceTab.FILE_COMPLAINT
        val media = handle.get<ArrayList<String>>(KEY_MEDIA_PATHS)?.toList().orEmpty()
        return GrievanceDraftForm(
            selectedTab = tab,
            category = handle.get<String>(KEY_CATEGORY) ?: "water",
            channel = handle.get<String>(KEY_CHANNEL) ?: "app",
            description = handle.get<String>(KEY_DESCRIPTION) ?: "",
            attachedMediaPaths = media,
            includeLocation = handle.get<Boolean>(KEY_INCLUDE_LOCATION) ?: false,
            latitudeInput = handle.get<String>(KEY_LATITUDE) ?: "",
            longitudeInput = handle.get<String>(KEY_LONGITUDE) ?: "",
            showReadBackConfirm = handle.get<Boolean>(KEY_SHOW_READBACK) ?: false,
        )
    }

    fun save(
        handle: SavedStateHandle,
        state: GrievanceDraftForm,
    ) {
        handle[KEY_SELECTED_TAB] = state.selectedTab.name
        handle[KEY_CATEGORY] = state.category
        handle[KEY_CHANNEL] = state.channel
        handle[KEY_DESCRIPTION] = state.description
        handle[KEY_MEDIA_PATHS] = ArrayList(state.attachedMediaPaths)
        handle[KEY_INCLUDE_LOCATION] = state.includeLocation
        handle[KEY_LATITUDE] = state.latitudeInput
        handle[KEY_LONGITUDE] = state.longitudeInput
        handle[KEY_SHOW_READBACK] = state.showReadBackConfirm
    }

    fun setPendingCapturePath(
        handle: SavedStateHandle,
        path: String?,
    ) {
        handle[KEY_PENDING_CAPTURE_PATH] = path
    }

    fun takePendingCapturePath(handle: SavedStateHandle): String? {
        val path = handle.get<String>(KEY_PENDING_CAPTURE_PATH)
        handle[KEY_PENDING_CAPTURE_PATH] = null
        return path
    }

    fun mergeRoomDraft(
        current: GrievanceDraftForm,
        draft: GrievanceDraft,
    ): GrievanceDraftForm {
        val hasCoords = draft.latitude != null && draft.longitude != null
        return current.copy(
            category = draft.category.ifBlank { "water" },
            channel = draft.channel.ifBlank { "app" },
            description = draft.description,
            attachedMediaPaths = draft.localMediaPaths.filter { File(it).exists() },
            includeLocation = hasCoords,
            latitudeInput = draft.latitude?.toString().orEmpty(),
            longitudeInput = draft.longitude?.toString().orEmpty(),
        )
    }

    fun resolveCoordinates(
        latStr: String,
        lonStr: String,
    ): Pair<Double, Double>? {
        val lat = latStr.trim().toDoubleOrNull()
        val lon = lonStr.trim().toDoubleOrNull()
        val coordinates = if (lat != null && lon != null) lat to lon else null
        return coordinates?.takeIf { (y, x) -> y in -90.0..90.0 && x in -180.0..180.0 }
    }

    fun localizedCategory(
        category: String,
        lang: LanguageCode,
    ): String {
        return if (lang == LanguageCode.HINDI) {
            when (category.lowercase()) {
                "water" -> "पेयजल"
                "sanitation" -> "स्वच्छता"
                "roads" -> "सड़क व नाली"
                "electricity" -> "बिजली"
                "health" -> "स्वास्थ्य"
                else -> "अन्य"
            }
        } else {
            category.replaceFirstChar { it.uppercaseChar() }
        }
    }

    fun resolveProfileId(mode: SessionMode?): String? =
        when (mode) {
            is SessionMode.Resident -> mode.profile.id
            is SessionMode.SahayakAssisted -> mode.operatorProfile.id
            is SessionMode.Guest, null -> null
        }

    fun sessionKeyFor(mode: SessionMode?): String =
        when (mode) {
            is SessionMode.Resident -> "resident:${mode.profile.id}"
            is SessionMode.SahayakAssisted -> "sahayak:${mode.operatorProfile.id}:${mode.consentLogId}"
            is SessionMode.Guest -> "guest:${mode.tenantId}"
            null -> "none"
        }

    fun resolveActors(sessionMode: SessionMode?): GrievanceActorTriple? =
        when (sessionMode) {
            is SessionMode.Resident ->
                GrievanceActorTriple(
                    tenantId = sessionMode.profile.tenantId,
                    reporterId = sessionMode.profile.id,
                    operatorId = null,
                    consentLogId = null,
                )
            is SessionMode.SahayakAssisted ->
                GrievanceActorTriple(
                    tenantId = sessionMode.operatorProfile.tenantId,
                    reporterId = sessionMode.operatorProfile.id,
                    operatorId = sessionMode.operatorProfile.id,
                    consentLogId = sessionMode.consentLogId,
                )
            is SessionMode.Guest, null -> null
        }
}
