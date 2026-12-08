package com.gramsetu.core.ui.audio

import android.media.MediaPlayer
import com.gramsetu.core.domain.audio.NoticeAudioPlayer
import java.io.File
import java.io.IOException

/**
 * Local cached notice audio player backed by Android MediaPlayer with offline TTS fallback hook.
 */
class AndroidNoticeAudioPlayer : NoticeAudioPlayer {
    private var mediaPlayer: MediaPlayer? = null

    override fun playCachedFile(
        filePath: String,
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
                    setOnCompletionListener {
                        it.release()
                        if (mediaPlayer === it) {
                            mediaPlayer = null
                        }
                    }
                    setOnErrorListener { mp, _, _ ->
                        mp.release()
                        if (mediaPlayer === mp) {
                            mediaPlayer = null
                        }
                        onErrorFallback()
                        true
                    }
                    prepare()
                    start()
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
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }
}
