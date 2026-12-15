package com.gramsetu.feature.grievance

import androidx.lifecycle.SavedStateHandle
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.GrievanceTimelineEvent
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.TenantBoundingBox
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import java.io.File
import java.time.Instant

internal data class GrievanceDraftForm(
    val selectedTab: GrievanceTab = GrievanceTab.FILE_COMPLAINT,
    val currentStep: GrievanceStep = GrievanceStep.CATEGORY,
    val showSubmissionSuccess: Boolean = false,
    val category: String = "water",
    val channel: String = "app",
    val description: String = "",
    val attachedMediaPaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val gpsAccuracyMeters: Float? = null,
    val isCapturingGps: Boolean = false,
    val gpsErrorMessage: String? = null,
    val gpsPermanentlyDenied: Boolean = false,
    val locationLabel: String = "",
    val showReadBackConfirm: Boolean = false,
    val lastSavedDraft: GrievanceDraft? = null,
    val trackingIdQuery: String = "",
    val trackedResult: TrackedGrievanceResult? = null,
    val reopenReasonInput: String = "",
    val feedbackCommentInput: String = "",
    val statusFeedbackBanner: String? = null,
    val duplicateWarnings: List<DuplicateCandidate> = emptyList(),
    val duplicateCheckState: DuplicateCheckUiState = DuplicateCheckUiState.Idle,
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
    private const val KEY_CURRENT_STEP = "draft_step"
    private const val KEY_CATEGORY = "draft_category"
    private const val KEY_CHANNEL = "draft_channel"
    private const val KEY_DESCRIPTION = "draft_description"
    private const val KEY_MEDIA_PATHS = "draft_media_paths"
    private const val KEY_INCLUDE_LOCATION = "draft_include_location"
    private const val KEY_LATITUDE = "draft_lat"
    private const val KEY_LONGITUDE = "draft_lon"
    private const val KEY_GPS_ACCURACY = "draft_gps_acc"
    private const val KEY_LOCATION_LABEL = "draft_location_label"
    private const val KEY_SHOW_READBACK = "draft_show_readback"
    private const val KEY_PENDING_CAPTURE_PATH = "draft_pending_capture_path"

    fun restore(handle: SavedStateHandle): GrievanceDraftForm {
        val tabName = handle.get<String>(KEY_SELECTED_TAB)
        val tab =
            tabName?.let { runCatching { GrievanceTab.valueOf(it) }.getOrNull() }
                ?: GrievanceTab.FILE_COMPLAINT
        val step =
            handle.get<String>(KEY_CURRENT_STEP)?.let { runCatching { GrievanceStep.valueOf(it) }.getOrNull() }
                ?: GrievanceStep.CATEGORY
        val media = handle.get<ArrayList<String>>(KEY_MEDIA_PATHS)?.toList().orEmpty()
        return GrievanceDraftForm(
            selectedTab = tab,
            currentStep = step,
            category = handle.get<String>(KEY_CATEGORY) ?: "water",
            channel = handle.get<String>(KEY_CHANNEL) ?: "app",
            description = handle.get<String>(KEY_DESCRIPTION) ?: "",
            attachedMediaPaths = media,
            includeLocation = handle.get<Boolean>(KEY_INCLUDE_LOCATION) ?: false,
            latitudeInput = handle.get<String>(KEY_LATITUDE) ?: "",
            longitudeInput = handle.get<String>(KEY_LONGITUDE) ?: "",
            gpsAccuracyMeters = handle.get<Float>(KEY_GPS_ACCURACY),
            locationLabel = handle.get<String>(KEY_LOCATION_LABEL) ?: "",
            showReadBackConfirm = handle.get<Boolean>(KEY_SHOW_READBACK) ?: false,
        )
    }

    fun save(
        handle: SavedStateHandle,
        state: GrievanceDraftForm,
    ) {
        handle[KEY_SELECTED_TAB] = state.selectedTab.name
        handle[KEY_CURRENT_STEP] = state.currentStep.name
        handle[KEY_CATEGORY] = state.category
        handle[KEY_CHANNEL] = state.channel
        handle[KEY_DESCRIPTION] = state.description
        handle[KEY_MEDIA_PATHS] = ArrayList(state.attachedMediaPaths)
        handle[KEY_INCLUDE_LOCATION] = state.includeLocation
        handle[KEY_LATITUDE] = state.latitudeInput
        handle[KEY_LONGITUDE] = state.longitudeInput
        handle[KEY_GPS_ACCURACY] = state.gpsAccuracyMeters
        handle[KEY_LOCATION_LABEL] = state.locationLabel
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
        val hasLocation =
            (draft.latitude != null && draft.longitude != null) || !draft.locationLabel.isNullOrBlank()
        return current.copy(
            category = draft.category.ifBlank { "water" },
            channel = draft.channel.ifBlank { "app" },
            description = draft.description,
            attachedMediaPaths = draft.localMediaPaths.filter { File(it).exists() },
            includeLocation = hasLocation,
            latitudeInput = draft.latitude?.toString().orEmpty(),
            longitudeInput = draft.longitude?.toString().orEmpty(),
            locationLabel = draft.locationLabel.orEmpty(),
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

    fun validateOptionalCoordinates(
        latStr: String,
        lonStr: String,
        bbox: TenantBoundingBox?,
        language: LanguageCode,
    ): Pair<Pair<Double, Double>?, String?> {
        val latRaw = latStr.trim()
        val lonRaw = lonStr.trim()
        val error: String?
        var validCoords: Pair<Double, Double>? = null
        if (latRaw.isEmpty() && lonRaw.isEmpty()) {
            error = null
        } else {
            val lat = latRaw.toDoubleOrNull()
            val lon = lonRaw.toDoubleOrNull()
            error =
                when {
                    lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0 ->
                        if (language == LanguageCode.HINDI) {
                            "अमान्य अक्षांश या देशांतर (-90..90, -180..180)। कृपया GPS दोबारा लें या वार्ड चुनें।"
                        } else {
                            "Invalid GPS coordinates. Recapture GPS or select your ward/landmark instead."
                        }
                    bbox != null && !bbox.contains(lat, lon) ->
                        if (language == LanguageCode.HINDI) {
                            "यह स्थान आपकी ग्राम पंचायत की सीमा के बाहर है। कृपया GPS दोबारा लें या वार्ड चुनें।"
                        } else {
                            "Location lies outside this Gram Panchayat boundary. Recapture GPS or pick a Ward instead."
                        }
                    else -> {
                        validCoords = lat to lon
                        null
                    }
                }
        }
        return validCoords to error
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

    fun buildOfflineInputFromState(
        actors: GrievanceActorTriple,
        current: GrievanceUiState,
        coords: Pair<Double?, Double?>,
    ): CreateGrievanceOfflineInput {
        val rawDesc = current.description.trim()
        val effectiveDesc =
            if (rawDesc.length >= 3) {
                rawDesc
            } else if (current.attachedMediaPaths.isNotEmpty()) {
                if (current.language == LanguageCode.HINDI) "आवाज़ संदेश संलग्न है" else "Voice note attached"
            } else {
                rawDesc
            }
        return CreateGrievanceOfflineInput(
            tenantId = actors.tenantId,
            reporterId = actors.reporterId,
            operatorId = actors.operatorId,
            consentLogId = actors.consentLogId,
            channel = current.channel,
            category = current.category,
            description = effectiveDesc,
            localMediaPaths = current.attachedMediaPaths,
            latitude = coords.first,
            longitude = coords.second,
            locationLabel =
                current.locationLabel.trim()
                    .takeIf { current.includeLocation && it.isNotEmpty() },
        )
    }

    fun buildOfflineInputFromForm(
        actors: GrievanceActorTriple,
        next: GrievanceDraftForm,
    ): CreateGrievanceOfflineInput {
        val coords = resolveCoordinates(next.latitudeInput, next.longitudeInput)
        return CreateGrievanceOfflineInput(
            tenantId = actors.tenantId,
            reporterId = actors.reporterId,
            operatorId = actors.operatorId,
            consentLogId = actors.consentLogId,
            channel = next.channel,
            category = next.category,
            description = next.description,
            localMediaPaths = next.attachedMediaPaths,
            latitude = if (next.includeLocation) coords?.first else null,
            longitude = if (next.includeLocation) coords?.second else null,
            locationLabel =
                next.locationLabel.trim()
                    .takeIf { next.includeLocation && it.isNotEmpty() },
        )
    }

    fun previousStepOf(step: GrievanceStep): GrievanceStep =
        when (step) {
            GrievanceStep.CATEGORY -> GrievanceStep.CATEGORY
            GrievanceStep.DESCRIBE -> GrievanceStep.CATEGORY
            GrievanceStep.PHOTO_LOCATION -> GrievanceStep.DESCRIBE
            GrievanceStep.REVIEW -> GrievanceStep.PHOTO_LOCATION
        }

    fun resolveStepOnNext(current: GrievanceUiState): GrievanceStep? =
        when (current.currentStep) {
            GrievanceStep.CATEGORY -> GrievanceStep.DESCRIBE
            GrievanceStep.DESCRIBE -> {
                val hasTextOrAudio =
                    current.description.trim().length >= 3 ||
                        current.attachedMediaPaths.any { DeviceCaptureHelper.isAudioPath(it) }
                if (hasTextOrAudio) GrievanceStep.PHOTO_LOCATION else null
            }
            GrievanceStep.PHOTO_LOCATION, GrievanceStep.REVIEW -> null
        }

    fun resetAfterSubmit(
        current: GrievanceDraftForm,
        saved: GrievanceDraft,
    ): GrievanceDraftForm =
        current.copy(
            selectedTab = GrievanceTab.FILE_COMPLAINT,
            currentStep = GrievanceStep.CATEGORY,
            showSubmissionSuccess = true,
            category = "water",
            channel = "app",
            description = "",
            attachedMediaPaths = emptyList(),
            includeLocation = false,
            latitudeInput = "",
            longitudeInput = "",
            gpsAccuracyMeters = null,
            gpsErrorMessage = null,
            gpsPermanentlyDenied = false,
            locationLabel = "",
            showReadBackConfirm = false,
            lastSavedDraft = saved,
            duplicateWarnings = emptyList(),
            duplicateCheckState = DuplicateCheckUiState.Idle,
            isSaving = false,
        )

    fun buildReadBackSummary(
        category: String,
        description: String,
        mediaCount: Int,
        language: LanguageCode,
    ): String {
        val localizedCategory = localizedCategory(category, language)
        val descText =
            description.trim().ifEmpty {
                if (language == LanguageCode.HINDI) "आवाज़ संदेश संलग्न है" else "Voice note attached"
            }
        return if (language == LanguageCode.HINDI) {
            "श्रेणी: $localizedCategory। विवरण: $descText। संलग्न फ़ाइलें: $mediaCount।"
        } else {
            "Category: $localizedCategory. Complaint: $descText. Attachments: $mediaCount."
        }
    }

    fun resolveOfflineTrackedFallback(
        drafts: List<GrievanceDraft>,
        cleanedQuery: String,
    ): TrackedGrievanceResult? {
        val draft =
            drafts.firstOrNull {
                it.serverTrackingId.equals(cleanedQuery, ignoreCase = true) ||
                    it.clientUuid.equals(cleanedQuery, ignoreCase = true)
            } ?: return null
        val asOfIso = Instant.ofEpochMilli(draft.updatedAtEpochMs).toString()
        return TrackedGrievanceResult(
            id = null,
            trackingId = draft.serverTrackingId ?: cleanedQuery.uppercase(),
            tenantId = draft.tenantId,
            category = draft.category,
            status = draft.syncStatus.name,
            priority = "normal",
            createdAtIso = Instant.ofEpochMilli(draft.createdAtEpochMs).toString(),
            updatedAtIso = asOfIso,
            events =
                listOf(
                    GrievanceTimelineEvent(
                        fromStatus = null,
                        toStatus = draft.syncStatus.name,
                        note = draft.lastError,
                        createdAtIso = asOfIso,
                    ),
                ),
            isCachedFallback = true,
        )
    }
}
