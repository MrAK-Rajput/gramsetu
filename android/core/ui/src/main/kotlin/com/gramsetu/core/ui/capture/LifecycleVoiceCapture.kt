package com.gramsetu.core.ui.capture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

enum class MicUiState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR,
}

@Stable
class LifecycleVoiceRecorderController(
    val recorder: WavAudioRecorder = WavAudioRecorder(),
) {
    var micState: MicUiState by mutableStateOf(MicUiState.IDLE)
        private set

    var errorMessage: String? by mutableStateOf(null)
        private set

    var isPermissionPermanentlyDenied: Boolean by mutableStateOf(false)
        private set

    fun markListening() {
        errorMessage = null
        isPermissionPermanentlyDenied = false
        micState = MicUiState.LISTENING
    }

    fun markProcessing() {
        micState = MicUiState.PROCESSING
    }

    fun markIdle() {
        micState = MicUiState.IDLE
    }

    fun markError(
        message: String,
        permanentlyDenied: Boolean = false,
    ) {
        recorder.cancelAndDiscard()
        errorMessage = message
        isPermissionPermanentlyDenied = permanentlyDenied
        micState = MicUiState.ERROR
    }

    fun stopAndConsumeBytes(): ByteArray {
        val bytes = recorder.stopToWavBytes()
        micState = if (bytes.isNotEmpty()) MicUiState.PROCESSING else MicUiState.IDLE
        return bytes
    }

    fun cancelActiveRecording() {
        if (recorder.isRecording || micState == MicUiState.LISTENING) {
            recorder.cancelAndDiscard()
            micState = MicUiState.IDLE
        }
    }
}

@Composable
fun rememberLifecycleVoiceRecorderController(
    lifecycleOwner: LifecycleOwner,
    onAutoStopped: (MicStopReason, ByteArray) -> Unit = { _, _ -> },
): LifecycleVoiceRecorderController {
    val controller = remember { LifecycleVoiceRecorderController() }
    DisposableEffect(lifecycleOwner, controller) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && controller.micState == MicUiState.LISTENING) {
                    val reason = MicStopReason.LIFECYCLE_STOP
                    controller.cancelActiveRecording()
                    onAutoStopped(reason, ByteArray(0))
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.cancelActiveRecording()
        }
    }
    return controller
}

@Composable
fun WavAudioRecorder.collectMetrics(): Pair<Int, Float> {
    val elapsed by elapsedSeconds.collectAsState()
    val amplitude by amplitudeLevel.collectAsState()
    return elapsed to amplitude
}
