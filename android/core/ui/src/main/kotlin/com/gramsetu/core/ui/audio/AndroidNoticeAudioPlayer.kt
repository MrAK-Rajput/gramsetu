package com.gramsetu.core.ui.audio

import android.media.MediaPlayer
import com.gramsetu.core.domain.audio.NoticeAudioPlayer
import java.io.File
import java.io.IOException

/**
 * Local cached notice audio player backed by async Android MediaPlayer with completion & fallback callbacks.
 */
class AndroidNoticeAudioPlayer : NoticeAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null

    override fun playCachedFile(
        filePath: String,
        onErrorFallback: () -> Unit,
    ) {
        playCachedFile(filePath = filePath, onCompleted = {}, onErrorFallback = onErrorFallback)
    }

    override fun playCachedFile(
        filePath: String,
        onCompleted: () -> Unit,
        onErrorFallback: () -> Unit,
    ) {
        stop()
        val file = File(filePath)
        if (!file.exists() || !file.isFile || file.length() == 0L) {
            onErrorFallback()
            return
        }
        try {
            val player =
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    setOnPreparedListener { mp ->
                        if (mediaPlayer === mp) {
                            mp.start()
                        } else {
                            mp.release()
                        }
                    }
                    setOnCompletionListener { mp ->
                        mp.release()
                        if (mediaPlayer === mp) {
                            mediaPlayer = null
                        }
                        onCompleted()
                    }
                    setOnErrorListener { mp, _, _ ->
                        mp.release()
                        if (mediaPlayer === mp) {
                            mediaPlayer = null
                        }
                        onErrorFallback()
                        true
                    }
                    prepareAsync()
                }
            mediaPlayer = player
        } catch (_: IOException) {
            onErrorFallback()
        } catch (_: IllegalStateException) {
            onErrorFallback()
        } catch (_: IllegalArgumentException) {
            onErrorFallback()
        }
    }

    override fun stop() {
        val current = mediaPlayer
        mediaPlayer = null
        runCatching { current?.stop() }
        runCatching { current?.release() }
    }
}
