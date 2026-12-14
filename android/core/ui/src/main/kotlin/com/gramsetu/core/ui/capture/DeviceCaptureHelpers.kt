package com.gramsetu.core.ui.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class CaptureTarget(
    val file: File,
    val contentUri: Uri,
)

object DeviceCaptureHelper {
    fun createCameraCaptureTarget(
        context: Context,
        prefix: String = "photo",
    ): CaptureTarget {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return CaptureTarget(file = file, contentUri = uri)
    }

    fun copyUriToCacheFile(
        context: Context,
        uri: Uri,
        fallbackPrefix: String = "attachment",
    ): String? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)
        val ext =
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: if (mime?.startsWith("audio/") == true) "aac" else "jpg"
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val target = File(dir, "${fallbackPrefix}_${System.currentTimeMillis()}.$ext")
        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
            if (target.exists() && target.length() > 0L) target.absolutePath else null
        }.getOrNull()
    }

    fun hasPermission(
        context: Context,
        permission: String,
    ): Boolean = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    @SuppressLint("MissingPermission")
    fun readLastKnownCoordinates(context: Context): Pair<Double, Double>? {
        val manager =
            if (hasLocationPermission(context)) {
                context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            } else {
                null
            }
        var best: Location? = null
        if (manager != null) {
            for (provider in manager.getProviders(true)) {
                val candidate = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
                if (candidate != null && (best == null || candidate.time > best.time)) {
                    best = candidate
                }
            }
        }
        return best?.let { it.latitude to it.longitude }
    }
}

/**
 * Lightweight 16-kHz mono PCM WAV recorder compatible with both `/v1/assistant/transcribe` and `/v1/media/upload-url`.
 */
class WavAudioRecorder {
    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private val pcmBuffer = ByteArrayOutputStream()

    val isRecording: Boolean
        get() = recording.get()

    @SuppressLint("MissingPermission")
    fun start(context: Context): Boolean {
        val hasPerm = DeviceCaptureHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO)
        var started = false
        if (hasPerm && !recording.getAndSet(true)) {
            pcmBuffer.reset()
            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
            val bufferSize = maxOf(minBuf, SAMPLE_RATE_HZ)
            val recorder =
                runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE_HZ,
                        CHANNEL_CONFIG,
                        AUDIO_FORMAT,
                        bufferSize,
                    )
                }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                recording.set(false)
                runCatching { recorder?.release() }
            } else {
                workerThread = launchReadThread(recorder, bufferSize)
                started = true
            }
        } else if (recording.get()) {
            started = hasPerm
        }
        return started
    }

    private fun launchReadThread(
        recorder: AudioRecord,
        bufferSize: Int,
    ): Thread =
        thread(start = true, name = "gramsetu-wav-recorder") {
            val chunk = ByteArray(bufferSize)
            runCatching { recorder.startRecording() }
            while (recording.get() && pcmBuffer.size() < MAX_CAPTURE_PCM_BYTES) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    pcmBuffer.write(chunk, 0, read)
                }
            }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

    fun stopToWavBytes(): ByteArray {
        recording.set(false)
        runCatching { workerThread?.join(THREAD_JOIN_MS) }
        workerThread = null
        val pcm = pcmBuffer.toByteArray()
        return if (pcm.isEmpty()) ByteArray(0) else wrapWithWavHeader(pcm)
    }

    fun stopToCacheFile(
        context: Context,
        prefix: String = "voice",
    ): File? {
        val wavBytes = stopToWavBytes()
        if (wavBytes.isEmpty()) return null
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.wav")
        file.writeBytes(wavBytes)
        return file
    }

    private fun wrapWithWavHeader(pcmData: ByteArray): ByteArray {
        val totalDataLen = pcmData.size + WAV_HEADER_SIZE - 8
        val byteRate = SAMPLE_RATE_HZ * CHANNELS * BITS_PER_SAMPLE / 8
        val out = ByteArrayOutputStream(WAV_HEADER_SIZE + pcmData.size)
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes(totalDataLen))
        out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes(PCM_FMT_CHUNK_SIZE))
        out.write(shortToLeBytes(PCM_AUDIO_FORMAT.toShort()))
        out.write(shortToLeBytes(CHANNELS.toShort()))
        out.write(intToLeBytes(SAMPLE_RATE_HZ))
        out.write(intToLeBytes(byteRate))
        out.write(shortToLeBytes((CHANNELS * BITS_PER_SAMPLE / 8).toShort()))
        out.write(shortToLeBytes(BITS_PER_SAMPLE.toShort()))
        out.write("data".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes(pcmData.size))
        out.write(pcmData)
        return out.toByteArray()
    }

    private fun intToLeBytes(value: Int): ByteArray =
        byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 24) and 0xFF).toByte(),
        )

    private fun shortToLeBytes(value: Short): ByteArray =
        byteArrayOf(
            (value.toInt() and 0xFF).toByte(),
            ((value.toInt() ushr 8) and 0xFF).toByte(),
        )

    private companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        const val WAV_HEADER_SIZE = 44
        const val PCM_FMT_CHUNK_SIZE = 16
        const val PCM_AUDIO_FORMAT = 1
        const val MAX_CAPTURE_PCM_BYTES = 4 * 1024 * 1024
        const val THREAD_JOIN_MS = 1_500L
    }
}
