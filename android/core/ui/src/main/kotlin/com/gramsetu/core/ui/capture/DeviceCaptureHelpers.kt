package com.gramsetu.core.ui.capture

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.math.sqrt

data class CaptureTarget(
    val file: File,
    val contentUri: Uri,
)

sealed interface GpsCaptureOutcome {
    data class Success(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Float,
        val provider: String,
    ) : GpsCaptureOutcome

    data object PermissionMissing : GpsCaptureOutcome

    data object LocationDisabled : GpsCaptureOutcome

    data object NoFix : GpsCaptureOutcome
}

enum class MicStopReason {
    USER_STOPPED,
    SILENCE,
    TIMEOUT,
    INTERRUPTED,
    LIFECYCLE_STOP,
}

object DeviceCaptureHelper {
    private const val RECENT_FIX_MAX_AGE_MS = 300_000L
    private const val DEFAULT_GPS_TIMEOUT_MS = 10_000L
    private const val MAX_IMAGE_DIMENSION_PX = 1_280
    private const val JPEG_QUALITY = 80
    private const val THUMBNAIL_MAX_PX = 256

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
        val copied =
            runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                target.exists() && target.length() > 0L
            }.getOrDefault(false)
        val resultPath =
            if (!copied) {
                null
            } else if (mime?.startsWith("image/") == true || isImagePath(target.absolutePath)) {
                compressCapturedImageInPlace(target.absolutePath)
            } else {
                target.absolutePath
            }
        return resultPath
    }

    fun compressCapturedImageInPlace(filePath: String): String {
        val source = File(filePath)
        val compressedFile = File(source.parentFile, "${source.nameWithoutExtension}_clean.jpg")
        val ok = compressImageToCleanJpeg(source.absolutePath, compressedFile)
        val resultPath =
            if (ok && compressedFile.exists() && compressedFile.length() > 0L) {
                runCatching { source.delete() }
                compressedFile.absolutePath
            } else {
                runCatching { compressedFile.delete() }
                filePath
            }
        return resultPath
    }

    fun compressImageToCleanJpeg(
        sourcePath: String,
        targetFile: File,
        maxDimensionPx: Int = MAX_IMAGE_DIMENSION_PX,
        quality: Int = JPEG_QUALITY,
    ): Boolean {
        val bitmap = decodeSampledBitmap(sourcePath, maxDimensionPx) ?: return false
        return try {
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            bitmap.recycle()
        }
    }

    fun decodeSampledBitmap(
        filePath: String,
        maxDimensionPx: Int = THUMBNAIL_MAX_PX,
    ): Bitmap? {
        val decoded =
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(filePath, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                    val opts =
                        BitmapFactory.Options().apply {
                            inSampleSize = sampleSize
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                    BitmapFactory.decodeFile(filePath, opts)
                } else {
                    null
                }
            }.getOrNull()
        return decoded?.let { scaleDownIfNeeded(it, maxDimensionPx) }
    }

    suspend fun readAudioDurationMs(path: String): Long? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists() || file.length() == 0L) return@runCatching null
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                } finally {
                    retriever.release()
                }
            }.getOrNull()
        }

    fun isImagePath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
    }

    fun isAudioPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".m4a") ||
            lower.endsWith(".mp3") || lower.endsWith(".ogg") || lower.endsWith(".3gp")
    }

    private fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDim: Int,
    ): Int {
        var inSampleSize = 1
        val largest = maxOf(width, height)
        while ((largest / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownIfNeeded(
        bitmap: Bitmap,
        maxDim: Int,
    ): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val dstW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val dstH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    fun hasPermission(
        context: Context,
        permission: String,
    ): Boolean = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun isPermissionPermanentlyDenied(
        context: Context,
        vararg permissions: String,
    ): Boolean {
        val activity = context.findActivity() ?: return false
        return permissions.none { hasPermission(context, it) } &&
            permissions.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
    }

    fun openAppSettings(context: Context) {
        val intent =
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        runCatching { context.startActivity(intent) }
    }

    @SuppressLint("MissingPermission")
    suspend fun captureCurrentLocation(
        context: Context,
        timeoutMs: Long = DEFAULT_GPS_TIMEOUT_MS,
    ): GpsCaptureOutcome {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return when {
            !hasLocationPermission(context) -> GpsCaptureOutcome.PermissionMissing
            manager == null -> GpsCaptureOutcome.NoFix
            !LocationManagerCompat.isLocationEnabled(manager) -> GpsCaptureOutcome.LocationDisabled
            else -> fetchBestLocation(context, manager, timeoutMs)
        }
    }

    private suspend fun fetchBestLocation(
        context: Context,
        manager: LocationManager,
        timeoutMs: Long,
    ): GpsCaptureOutcome {
        val providers = buildOrderedProviders(manager)
        var best: Location? = null
        for (provider in providers) {
            val perProviderMs = (timeoutMs / providers.size.coerceAtLeast(1)).coerceAtLeast(3_000L)
            val candidate = awaitProviderFix(context, manager, provider, perProviderMs)
            if (candidate != null) {
                best = candidate
                break
            }
        }
        val resolved = best ?: readRecentLastKnownLocation(manager)
        return resolved?.let {
            GpsCaptureOutcome.Success(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyMeters = if (it.hasAccuracy()) it.accuracy else 25f,
                provider = it.provider ?: LocationManager.GPS_PROVIDER,
            )
        } ?: GpsCaptureOutcome.NoFix
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitProviderFix(
        context: Context,
        manager: LocationManager,
        provider: String,
        timeoutMs: Long,
    ): Location? =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    LocationManagerCompat.getCurrentLocation(
                        manager,
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(context),
                    ) { location ->
                        if (cont.isActive) {
                            cont.resume(location)
                        }
                    }
                }.onFailure {
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                }
            }
        }

    private fun buildOrderedProviders(manager: LocationManager): List<String> {
        val candidates = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            candidates.add(LocationManager.FUSED_PROVIDER)
        }
        candidates.add(LocationManager.GPS_PROVIDER)
        candidates.add(LocationManager.NETWORK_PROVIDER)
        return candidates.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }.distinct()
    }

    @SuppressLint("MissingPermission")
    private fun readRecentLastKnownLocation(manager: LocationManager): Location? {
        val cutoffMs = System.currentTimeMillis() - RECENT_FIX_MAX_AGE_MS
        var best: Location? = null
        for (provider in manager.getProviders(true)) {
            val candidate = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            val isFresh = candidate != null && candidate.time >= cutoffMs
            if (isFresh && (best == null || candidate!!.time > best.time)) {
                best = candidate
            }
        }
        return best
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}

/**
 * Lightweight 16-kHz mono PCM WAV recorder with live amplitude RMS, silence auto-stop, and lifecycle cleanup.
 */
class WavAudioRecorder {
    private val recording = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private val pcmBuffer = ByteArrayOutputStream()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val amplitudeState = MutableStateFlow(0f)
    private val elapsedState = MutableStateFlow(0)

    val isRecording: Boolean
        get() = recording.get()

    val amplitudeLevel: StateFlow<Float> = amplitudeState.asStateFlow()
    val elapsedSeconds: StateFlow<Int> = elapsedState.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(
        context: Context,
        onAutoStop: ((MicStopReason) -> Unit)? = null,
    ): Boolean {
        val hasPerm = DeviceCaptureHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO)
        var started = false
        if (hasPerm && !recording.getAndSet(true)) {
            pcmBuffer.reset()
            amplitudeState.value = 0f
            elapsedState.value = 0
            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
            val bufferSize = maxOf(minBuf, SAMPLE_RATE_HZ / 2)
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
                workerThread = launchReadThread(recorder, bufferSize, onAutoStop)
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
        onAutoStop: ((MicStopReason) -> Unit)?,
    ): Thread =
        thread(start = true, name = "gramsetu-wav-recorder") {
            val chunk = ByteArray(bufferSize)
            val startMs = System.currentTimeMillis()
            var lastVoiceMs = startMs
            var heardSpeech = false
            var autoStopReason: MicStopReason? = null
            try {
                runCatching { recorder.startRecording() }
                while (recording.get() && pcmBuffer.size() < MAX_CAPTURE_PCM_BYTES) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        pcmBuffer.write(chunk, 0, read)
                        val rms = computeNormalizedRms(chunk, read)
                        amplitudeState.value = rms
                        val now = System.currentTimeMillis()
                        elapsedState.value = ((now - startMs) / 1_000L).toInt()
                        if (rms >= SPEECH_RMS_THRESHOLD) {
                            heardSpeech = true
                            lastVoiceMs = now
                        }
                        val elapsedMs = now - startMs
                        val silentMs = now - lastVoiceMs
                        val silenceLimit = if (heardSpeech) TRAILING_SILENCE_MS else INITIAL_SILENCE_MS
                        if (elapsedMs >= MAX_RECORDING_DURATION_MS) {
                            autoStopReason = MicStopReason.TIMEOUT
                            recording.set(false)
                        } else if (silentMs >= silenceLimit && elapsedMs >= MIN_CAPTURE_WINDOW_MS) {
                            autoStopReason = MicStopReason.SILENCE
                            recording.set(false)
                        }
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                amplitudeState.value = 0f
            }
            if (autoStopReason != null && onAutoStop != null) {
                val reason = autoStopReason
                mainHandler.post { onAutoStop(reason) }
            }
        }

    fun stopToWavBytes(): ByteArray {
        recording.set(false)
        runCatching { workerThread?.join(THREAD_JOIN_MS) }
        workerThread = null
        amplitudeState.value = 0f
        elapsedState.value = 0
        val pcm = pcmBuffer.toByteArray()
        return if (pcm.isEmpty()) ByteArray(0) else wrapWithWavHeader(pcm)
    }

    fun cancelAndDiscard() {
        recording.set(false)
        runCatching { workerThread?.join(THREAD_JOIN_MS) }
        workerThread = null
        pcmBuffer.reset()
        amplitudeState.value = 0f
        elapsedState.value = 0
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

    private fun computeNormalizedRms(
        bytes: ByteArray,
        read: Int,
    ): Float {
        val sampleCount = read / 2
        if (sampleCount <= 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < read) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() shl 8
            val sample = (hi or lo).toShort().toDouble() / Short.MAX_VALUE
            sumSq += sample * sample
            i += 2
        }
        return sqrt(sumSq / sampleCount).toFloat().coerceIn(0f, 1f)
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
        const val MAX_RECORDING_DURATION_MS = 20_000L
        const val TRAILING_SILENCE_MS = 2_800L
        const val INITIAL_SILENCE_MS = 6_000L
        const val MIN_CAPTURE_WINDOW_MS = 1_200L
        const val SPEECH_RMS_THRESHOLD = 0.025f
    }
}
