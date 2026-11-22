package com.example.data.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.termux.TermuxBridgeManager
import com.example.model.TtsEngineType
import com.example.model.TtsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID

enum class SpeechCategory {
    LLM_REPLY,
    COMMAND_OUTPUT,
    ALERT,
    STATUS
}

class UnifiedTtsManager(
    context: Context,
    private val termuxBridge: TermuxBridgeManager
) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private var textToSpeech: TextToSpeech? = TextToSpeech(appContext, this)

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private var preferTermuxTts: Boolean = false
    private var voiceConciseMode: Boolean = true
    private var autoSpeakEnabled: Boolean = true
    private var jarvisHomeDir: String = TermuxBridgeManager.DEFAULT_JARVIS_HOME
    private val pendingTextsByUtteranceId = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val tts = textToSpeech
            val arAvailability = tts?.isLanguageAvailable(Locale("ar")) ?: TextToSpeech.LANG_NOT_SUPPORTED
            val arSupported = arAvailability >= TextToSpeech.LANG_AVAILABLE
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = true) }
                }

                override fun onDone(utteranceId: String?) {
                    utteranceId?.let { pendingTextsByUtteranceId.remove(it) }
                    _state.update { it.copy(isSpeaking = false) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    val failedText = utteranceId?.let { pendingTextsByUtteranceId.remove(it) }
                    _state.update { it.copy(isSpeaking = false) }
                    // Automatic fallback to Termux TTS if Android TTS utterance fails
                    if (!failedText.isNullOrBlank() && !_state.value.isMuted && termuxBridge.isTermuxInstalled()) {
                        speakViaTermux(failedText, containsArabicScript(failedText), allowAndroidFallback = false)
                    }
                }
            })
            _state.update {
                it.copy(
                    androidTtsReady = true,
                    arabicSupported = arSupported,
                    statusDetail = if (arSupported) "Android TTS ready (AR + EN)" else "Android TTS ready (EN; AR via Termux fallback)"
                )
            }
        } else {
            _state.update {
                it.copy(
                    androidTtsReady = false,
                    activeEngine = TtsEngineType.TERMUX_TTS,
                    statusDetail = "Android TTS unavailable; fallback to termux-tts-speak"
                )
            }
        }
    }

    fun syncPreferences(
        muted: Boolean,
        preferTermux: Boolean,
        jarvisHome: String,
        voiceConcise: Boolean = voiceConciseMode,
        autoSpeak: Boolean = autoSpeakEnabled
    ) {
        preferTermuxTts = preferTermux
        jarvisHomeDir = jarvisHome
        voiceConciseMode = voiceConcise
        autoSpeakEnabled = autoSpeak
        _state.update {
            it.copy(
                isMuted = muted,
                activeEngine = if (preferTermux || !it.androidTtsReady) TtsEngineType.TERMUX_TTS else TtsEngineType.ANDROID_TTS
            )
        }
        if (muted) {
            stop()
        }
    }

    fun speakLlmReply(rawText: String) {
        if (!autoSpeakEnabled) return
        speak(rawText, category = SpeechCategory.LLM_REPLY)
    }

    fun speakCommandOutput(rawOutput: String, commandLabel: String? = null) {
        if (!autoSpeakEnabled) return
        val formatted = if (voiceConciseMode && !commandLabel.isNullOrBlank()) {
            "$commandLabel: $rawOutput"
        } else {
            rawOutput
        }
        speak(formatted, category = SpeechCategory.COMMAND_OUTPUT)
    }

    fun speakAlert(alertText: String) {
        if (!autoSpeakEnabled) return
        speak(alertText, category = SpeechCategory.ALERT)
    }

    fun speakStatus(statusText: String) {
        if (!autoSpeakEnabled) return
        speak(statusText, category = SpeechCategory.STATUS)
    }

    fun speak(
        rawText: String,
        forceSpeak: Boolean = false,
        category: SpeechCategory = SpeechCategory.LLM_REPLY
    ) {
        val cleanText = formatForSpeech(rawText, conciseMode = voiceConciseMode, category = category)
        if (cleanText.isBlank()) return
        if (_state.value.isMuted && !forceSpeak) {
            _state.update { it.copy(lastSpokenText = cleanText) }
            return
        }

        _state.update { it.copy(lastSpokenText = cleanText) }

        val containsArabic = containsArabicScript(cleanText)
        val shouldUseTermux = preferTermuxTts ||
            !_state.value.androidTtsReady ||
            (containsArabic && !_state.value.arabicSupported && termuxBridge.isTermuxInstalled())

        if (shouldUseTermux && termuxBridge.isTermuxInstalled()) {
            speakViaTermux(cleanText, containsArabic, allowAndroidFallback = true)
        } else if (_state.value.androidTtsReady) {
            speakViaAndroid(cleanText, containsArabic, allowTermuxFallback = true)
        } else if (termuxBridge.isTermuxInstalled()) {
            speakViaTermux(cleanText, containsArabic, allowAndroidFallback = false)
        }
    }

    private fun speakViaAndroid(
        text: String,
        isArabic: Boolean,
        allowTermuxFallback: Boolean
    ) {
        val tts = textToSpeech
        if (tts == null) {
            if (allowTermuxFallback && termuxBridge.isTermuxInstalled()) {
                speakViaTermux(text, isArabic, allowAndroidFallback = false)
            }
            return
        }
        val locale = if (isArabic && _state.value.arabicSupported) Locale("ar") else Locale.US
        tts.language = locale
        tts.setSpeechRate(if (voiceConciseMode) 1.08f else 1.0f)
        val utteranceId = UUID.randomUUID().toString()
        pendingTextsByUtteranceId[utteranceId] = text
        _state.update { it.copy(activeEngine = TtsEngineType.ANDROID_TTS, isSpeaking = true) }

        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            pendingTextsByUtteranceId.remove(utteranceId)
            _state.update { it.copy(isSpeaking = false) }
            if (allowTermuxFallback && termuxBridge.isTermuxInstalled()) {
                speakViaTermux(text, isArabic, allowAndroidFallback = false)
            }
        }
    }

    private fun speakViaTermux(
        text: String,
        isArabic: Boolean,
        allowAndroidFallback: Boolean
    ) {
        val escaped = text.replace("'", "'\"'\"'")
        val langFlag = if (isArabic) "ar" else "en"
        // Route through bridge.sh speak if available, falling back directly to termux-tts-speak
        val cmd = "if [ -x \"$jarvisHomeDir/bridge.sh\" ]; then \"$jarvisHomeDir/bridge.sh\" speak $langFlag '$escaped'; else termux-tts-speak -l $langFlag '$escaped'; fi"
        _state.update { it.copy(activeEngine = TtsEngineType.TERMUX_TTS, isSpeaking = true) }
        val outcome = termuxBridge.executeBashCommand(
            shellCommand = cmd,
            workingDir = jarvisHomeDir,
            runInBackground = true,
            captureToOutputLog = false,
            jarvisHome = jarvisHomeDir
        )
        _state.update { it.copy(isSpeaking = false) }
        if (!outcome.dispatched && allowAndroidFallback && _state.value.androidTtsReady) {
            speakViaAndroid(text, isArabic, allowTermuxFallback = false)
        }
    }

    /**
     * Immediately interrupts any ongoing speech across Android TTS and Termux TTS.
     */
    fun stop() {
        pendingTextsByUtteranceId.clear()
        runCatching { textToSpeech?.stop() }
        if (_state.value.activeEngine == TtsEngineType.TERMUX_TTS && termuxBridge.isTermuxInstalled()) {
            termuxBridge.executeBashCommand(
                shellCommand = "pkill -f termux-tts-speak || true",
                workingDir = jarvisHomeDir,
                runInBackground = true,
                captureToOutputLog = false,
                jarvisHome = jarvisHomeDir
            )
        }
        _state.update { it.copy(isSpeaking = false) }
    }

    fun shutdown() {
        pendingTextsByUtteranceId.clear()
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
    }

    companion object {
        fun containsArabicScript(text: String): Boolean {
            return text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' }
        }

        fun formatForSpeech(
            text: String,
            conciseMode: Boolean = true,
            category: SpeechCategory = SpeechCategory.LLM_REPLY
        ): String {
            val cleaned = text
                .replace(Regex("```[\\s\\S]*?```"), if (category == SpeechCategory.COMMAND_OUTPUT) " " else "Command ready.")
                .replace(Regex("https?://[^\\s]+?(?=[.,!?؟](?:\\s|$)|\\s|$)"), "link")
                .replace(Regex("[`*_#>{}\\[\\]|]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (cleaned.isBlank()) return ""
            if (!conciseMode) return cleaned.take(650)

            // Concise mode: keep at most 2 crisp sentences and <= 180 chars
            val sentences = cleaned.split(Regex("(?<=[.!؟?\\n])\\s+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString(" ")
            return if (sentences.length > 180) {
                sentences.take(177).trimEnd() + "..."
            } else {
                sentences
            }
        }

        fun sanitizeForSpeech(text: String): String = formatForSpeech(text, conciseMode = false)
    }
}
