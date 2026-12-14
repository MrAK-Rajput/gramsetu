package com.gramsetu.core.domain.model

/**
 * Client outbox and record sync states per `docs/architecture/DATA_MODEL.md`.
 */
enum class SyncStatus {
    DRAFT,
    SAVED_ON_DEVICE,
    SYNCING,
    SERVER_ACKNOWLEDGED,
    FAILED_RETRY,
    FAILED_PERMANENT,
}
