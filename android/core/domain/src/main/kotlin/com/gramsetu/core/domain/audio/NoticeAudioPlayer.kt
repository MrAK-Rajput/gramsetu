package com.gramsetu.core.domain.audio

/**
 * Abstraction over local cached notice audio file playback with fallback callback.
 */
interface NoticeAudioPlayer {
    fun playCachedFile(
        filePath: String,
        onErrorFallback: () -> Unit,
    )

    fun playCachedFile(
        filePath: String,
        onCompleted: () -> Unit,
        onErrorFallback: () -> Unit,
    ) {
        playCachedFile(filePath, onErrorFallback)
    }

    fun stop()
}
