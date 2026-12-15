package com.gramsetu.core.ui.format

import android.content.Context
import androidx.annotation.StringRes
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.ui.R
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object UiFormatters {
    private val CATEGORY_LABELS: Map<String, Int> =
        mapOf(
            "auto" to R.string.label_cat_auto,
            "water" to R.string.label_cat_water,
            "sanitation" to R.string.label_cat_sanitation,
            "roads" to R.string.label_cat_roads,
            "electricity" to R.string.label_cat_electricity,
            "health" to R.string.label_cat_health,
            "gram_sabha" to R.string.label_cat_gram_sabha,
            "other" to R.string.label_cat_other,
        )

    private val ROLE_LABELS: Map<String, Int> =
        mapOf(
            "resident" to R.string.label_role_resident,
            "sahayak" to R.string.label_role_sahayak,
            "field_worker" to R.string.label_role_field_worker,
            "official" to R.string.label_role_official,
            "verifier" to R.string.label_role_verifier,
            "admin" to R.string.label_role_admin,
            "anm" to R.string.label_role_anm,
            "asha" to R.string.label_role_asha,
            "jal_sakhi" to R.string.label_role_jal_sakhi,
            "gram_sevak" to R.string.label_role_gram_sevak,
            "secretary" to R.string.label_role_secretary,
            "pradhan" to R.string.label_role_pradhan,
            "sarpanch" to R.string.label_role_pradhan,
            "health_centre" to R.string.label_role_health_centre,
            "school" to R.string.label_role_school,
            "panchayat_bhawan" to R.string.label_role_panchayat_bhawan,
            "anganwadi" to R.string.label_role_anganwadi,
        )

    private val STATUS_LABELS: Map<String, Int> =
        mapOf(
            "submitted" to R.string.label_status_submitted,
            "assigned" to R.string.label_status_assigned,
            "in_progress" to R.string.label_status_in_progress,
            "resolved" to R.string.label_status_resolved,
            "verified_closed" to R.string.label_status_verified_closed,
            "reopened" to R.string.label_status_reopened,
            "draft" to R.string.sync_status_draft,
            "queued" to R.string.sync_status_saved_on_device,
            "syncing" to R.string.sync_status_syncing,
            "synced" to R.string.sync_status_server_acknowledged,
            "failed_retry" to R.string.sync_status_failed_retry,
            "failed_retryable" to R.string.sync_status_failed_retry,
            "failed_permanent" to R.string.label_status_action_needed,
            "completed" to R.string.label_status_completed,
            "planned" to R.string.label_status_planned,
            "open" to R.string.label_status_open,
            "done" to R.string.label_status_completed,
        )

    fun localizedCategory(
        context: Context,
        raw: String,
    ): String = lookupOrFormat(context, CATEGORY_LABELS[raw.trim().lowercase(Locale.US)], raw)

    fun localizedRole(
        context: Context,
        raw: String,
    ): String = lookupOrFormat(context, ROLE_LABELS[raw.trim().lowercase(Locale.US)], raw)

    fun localizedStatus(
        context: Context,
        raw: String,
    ): String = lookupOrFormat(context, STATUS_LABELS[raw.trim().lowercase(Locale.US)], raw)

    fun formatFriendlyDateTime(
        rawIso: String?,
        language: LanguageCode,
    ): String {
        val cleaned = rawIso?.trim().orEmpty()
        if (cleaned.isEmpty()) return ""
        val instant =
            runCatching { Instant.parse(cleaned) }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(cleaned).toInstant() }.getOrNull()
        return if (instant != null) {
            formatInstant(instant, language)
        } else {
            cleaned.substringBefore('.').replace('T', ' ')
        }
    }

    fun formatFriendlyEpochMs(
        epochMs: Long,
        language: LanguageCode,
    ): String = formatInstant(Instant.ofEpochMilli(epochMs), language)

    fun localizedOutboxError(
        context: Context,
        rawError: String?,
    ): String? {
        val cleaned = rawError?.trim().orEmpty()
        return when {
            cleaned.isEmpty() -> null
            cleaned == "OUTBOX_AUTH_REQUIRED" -> context.getString(R.string.error_outbox_auth_required)
            else -> cleaned
        }
    }

    fun formatDurationMmSs(durationMs: Long): String {
        val totalSeconds = (durationMs / MILLIS_PER_SECOND).coerceAtLeast(0L)
        val mins = totalSeconds / SECONDS_PER_MINUTE
        val secs = totalSeconds % SECONDS_PER_MINUTE
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    private fun formatInstant(
        instant: Instant,
        language: LanguageCode,
    ): String {
        val locale = Locale.forLanguageTag(if (language == LanguageCode.HINDI) "hi-IN" else "en-IN")
        val formatter =
            DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", locale)
                .withZone(ZoneId.systemDefault())
        return formatter.format(instant)
    }

    private fun lookupOrFormat(
        context: Context,
        @StringRes resId: Int?,
        raw: String,
    ): String {
        return if (resId != null) {
            context.getString(resId)
        } else {
            raw.trim()
                .replace('_', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { token ->
                    token.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
                }
        }
    }

    private const val MILLIS_PER_SECOND = 1_000L
    private const val SECONDS_PER_MINUTE = 60L
}
