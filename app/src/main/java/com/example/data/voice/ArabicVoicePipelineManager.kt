package com.example.data.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import com.example.data.termux.TermuxBridgeManager
import com.example.data.termux.TermuxResultBus
import com.example.model.VoicePipelineStage
import com.example.model.VoicePipelineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

class ArabicVoicePipelineManager(
    private val context: Context,
    private val termuxBridge: TermuxBridgeManager,
    private val scope: CoroutineScope
) {
    private val voiceDir: File = File(context.cacheDir, "jarvis_voice").apply { mkdirs() }
    private var mediaRecorder: MediaRecorder? = null
    private var currentM4aFile: File? = null
    private var meterJob: Job? = null

    private val _state = MutableStateFlow(VoicePipelineState())
    val state: StateFlow<VoicePipelineState> = _state.asStateFlow()

    fun setUseTermuxMic(enabled: Boolean) {
        _state.update { it.copy(useTermuxMic = enabled) }
    }

    fun startRecording(jarvisHome: String) {
        if (_state.value.stage == VoicePipelineStage.RECORDING) return
        if (_state.value.useTermuxMic && termuxBridge.isTermuxInstalled()) {
            startTermuxMicRecording(jarvisHome)
            return
        }

        val outFile = File(voiceDir, "arabic_voice_${System.currentTimeMillis()}.m4a")
        currentM4aFile = outFile

        try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            _state.value = VoicePipelineState(
                stage = VoicePipelineStage.RECORDING,
                m4aPath = outFile.absolutePath,
                useTermuxMic = false
            )
            startMeteringLoop(recorder)
        } catch (e: Exception) {
            releaseRecorder()
            _state.update {
                it.copy(
                    stage = VoicePipelineStage.ERROR,
                    errorMessage = "Mic recording failed: ${e.localizedMessage}"
                )
            }
        }
    }

    private fun startTermuxMicRecording(jarvisHome: String) {
        val remoteM4a = "$jarvisHome/tmp/voice_in.m4a"
        val cmd = "mkdir -p \"$jarvisHome/tmp\" && termux-microphone-record -f \"$remoteM4a\" -e aac -r 44100 -c 1"
        termuxBridge.executeBashCommand(
            shellCommand = cmd,
            workingDir = jarvisHome,
            runInBackground = true,
            captureToOutputLog = false,
            jarvisHome = jarvisHome
        )
        _state.value = VoicePipelineState(
            stage = VoicePipelineStage.RECORDING,
            m4aPath = remoteM4a,
            useTermuxMic = true
        )
        meterJob?.cancel()
        meterJob = scope.launch {
            var secs = 0
            while (isActive && _state.value.stage == VoicePipelineStage.RECORDING) {
                delay(1000L)
                secs++
                _state.update { it.copy(elapsedSeconds = secs, amplitudeNormalized = 0.55f) }
            }
        }
    }

    private fun startMeteringLoop(recorder: MediaRecorder) {
        meterJob?.cancel()
        meterJob = scope.launch {
            var ticks = 0
            while (isActive && _state.value.stage == VoicePipelineStage.RECORDING) {
                val amp = runCatching { recorder.maxAmplitude }.getOrDefault(0)
                val normalized = (amp / 18000f).coerceIn(0.05f, 1.0f)
                ticks++
                _state.update {
                    it.copy(
                        amplitudeNormalized = normalized,
                        elapsedSeconds = ticks / 10
                    )
                }
                delay(100L)
            }
        }
    }

    suspend fun stopAndTranscribeArabic(
        jarvisHome: String,
        whisperCommandTemplate: String
    ): Result<String> = withContext(Dispatchers.IO) {
        meterJob?.cancel()
        val usingTermuxMic = _state.value.useTermuxMic

        if (!usingTermuxMic) {
            try {
                mediaRecorder?.stop()
            } catch (_: Exception) {
                // Ignore short tap stop exception
            } finally {
                releaseRecorder()
            }
        } else {
            termuxBridge.executeBashCommand(
                shellCommand = "termux-microphone-record -q",
                workingDir = jarvisHome,
                runInBackground = true,
                captureToOutputLog = false,
                jarvisHome = jarvisHome
            )
            delay(400L)
        }

        if (!termuxBridge.isTermuxInstalled()) {
            val err = "Termux is required to run ffmpeg 16kHz WAV conversion and local Arabic STT."
            _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = err) }
            return@withContext Result.failure(IllegalStateException(err))
        }

        val remoteM4a = "$jarvisHome/tmp/voice_in.m4a"
        val remoteWav = "$jarvisHome/tmp/voice_in.wav"

        _state.update {
            it.copy(
                stage = VoicePipelineStage.CONVERTING_WAV,
                wavPath = remoteWav
            )
        }

        // Push local Android .m4a file bytes to Termux ~/jarvis/tmp/voice_in.m4a if recorded natively
        if (!usingTermuxMic) {
            val localFile = currentM4aFile
            if (localFile == null || !localFile.exists() || localFile.length() == 0L) {
                val err = "Recorded .m4a audio file is empty."
                _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = err) }
                return@withContext Result.failure(IllegalStateException(err))
            }
            val pushCmd = termuxBridge.buildPushBinaryBase64Command(remoteM4a, localFile.readBytes())
            val pushExecId = UUID.randomUUID().toString()
            val outcome = termuxBridge.executeBashCommand(
                shellCommand = pushCmd,
                workingDir = jarvisHome,
                runInBackground = true,
                captureToOutputLog = false,
                jarvisHome = jarvisHome,
                executionId = pushExecId
            )
            if (!outcome.dispatched) {
                _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = outcome.message) }
                return@withContext Result.failure(IllegalStateException(outcome.message))
            }
            withTimeoutOrNull(4000L) {
                TermuxResultBus.results.filter { it.executionId == pushExecId }.first()
            }
        }

        // Step 2 & 3: Convert .m4a -> mono 16kHz PCM WAV via ffmpeg, then run local Arabic transcription
        _state.update { it.copy(stage = VoicePipelineStage.TRANSCRIBING) }
        val sttCmd = whisperCommandTemplate.replace("{wav}", "\"$remoteWav\"")
        val pipelineScript = """
            mkdir -p "$jarvisHome/tmp"
            ffmpeg -y -i "$remoteM4a" -ac 1 -ar 16000 -c:a pcm_s16le "$remoteWav" >/dev/null 2>&1
            if [ $? -ne 0 ]; then
              echo "__ERR__:ffmpeg conversion failed"
              exit 1
            fi
            $sttCmd > "$jarvisHome/tmp/arabic_transcript.txt" 2>"$jarvisHome/tmp/stt_err.log"
            cat "$jarvisHome/tmp/arabic_transcript.txt"
        """.trimIndent()

        val sttExecId = UUID.randomUUID().toString()
        val dispatchOutcome = termuxBridge.executeBashCommand(
            shellCommand = pipelineScript,
            workingDir = jarvisHome,
            runInBackground = true,
            captureToOutputLog = true,
            jarvisHome = jarvisHome,
            executionId = sttExecId
        )

        if (!dispatchOutcome.dispatched) {
            _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = dispatchOutcome.message) }
            return@withContext Result.failure(IllegalStateException(dispatchOutcome.message))
        }

        val result = withTimeoutOrNull(25_000L) {
            TermuxResultBus.results.filter { it.executionId == sttExecId }.first()
        }

        if (result == null) {
            val timeoutErr = "Timed out waiting for Termux ffmpeg + Arabic STT callback. Check ~/jarvis/tmp/last_output.log."
            _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = timeoutErr) }
            return@withContext Result.failure(IllegalStateException(timeoutErr))
        }

        val transcript = result.stdout.trim()
        if (result.exitCode != 0 || transcript.startsWith("__ERR__:") || transcript.isBlank()) {
            val detail = transcript.ifBlank { result.stderr.ifBlank { result.errorMessage } }
            val errMsg = "Arabic STT failed (exit ${result.exitCode}): $detail"
            _state.update { it.copy(stage = VoicePipelineStage.ERROR, errorMessage = errMsg) }
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        _state.update {
            it.copy(
                stage = VoicePipelineStage.IDLE,
                transcribedArabicText = transcript,
                errorMessage = null
            )
        }
        Result.success(transcript)
    }

    fun resetState() {
        meterJob?.cancel()
        releaseRecorder()
        _state.update { VoicePipelineState(useTermuxMic = it.useTermuxMic) }
    }

    private fun releaseRecorder() {
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
    }
}
