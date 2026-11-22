package com.example.model

enum class ServerStatus {
    OFFLINE,
    STARTING,
    ONLINE,
    ERROR
}

data class ServerHealthState(
    val status: ServerStatus = ServerStatus.OFFLINE,
    val latencyMs: Long? = null,
    val activeModelPath: String = "/data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf",
    val slotsIdle: Int = 0,
    val slotsProcessing: Int = 0,
    val lastCheckedMs: Long = 0L,
    val statusMessage: String = "Not checked yet",
    val logTail: String = ""
)

enum class PluginSource {
    TOOLS_DIR,
    COMMANDS_CONF,
    BUILTIN
}

data class PluginTool(
    val id: String,
    val name: String,
    val description: String,
    val command: String,
    val source: PluginSource,
    val workingDir: String = "/data/data/com.termux/files/home/jarvis",
    val requiresConfirmation: Boolean = false,
    val category: String = "System"
)

data class LocalModelInfo(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val sizeFormatted: String,
    val isActive: Boolean = false,
    val quantizationHint: String = "GGUF"
)

enum class ToolReadinessStatus {
    READY,
    INSTALLED,
    MISSING,
    UNCHECKED
}

data class ToolReadinessItem(
    val id: String,
    val name: String,
    val checkCommand: String,
    val status: ToolReadinessStatus = ToolReadinessStatus.UNCHECKED,
    val detail: String = "Tap Scan to verify in Termux",
    val installCommand: String? = null
)

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED
}

data class DownloadTaskState(
    val id: String,
    val title: String,
    val url: String,
    val destinationPath: String,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val progressPercent: Int = 0,
    val status: DownloadStatus = DownloadStatus.IDLE,
    val sha256Expected: String = "",
    val sha256Actual: String = "",
    val sha256Verified: Boolean? = null,
    val errorMessage: String? = null,
    val isTermuxAssisted: Boolean = false
)

enum class LibrarySource {
    LOCAL_HUB,
    TERMUX_SYNC
}

data class LibraryDocument(
    val id: String,
    val fileName: String,
    val path: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isEnabled: Boolean = true,
    val chunkCount: Int = 0,
    val contentPreview: String = "",
    val fullContent: String = "",
    val source: LibrarySource = LibrarySource.LOCAL_HUB
)

data class DocumentChunk(
    val docId: String,
    val docName: String,
    val chunkIndex: Int,
    val text: String,
    val normalizedTokens: Set<String>
)

data class RetrievedExcerpt(
    val docName: String,
    val chunkIndex: Int,
    val text: String,
    val score: Double
)

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM,
    TOOL
}

data class ToolCallPayload(
    val action: String,
    val cmd: String,
    val reason: String? = null
)

enum class SafetyRiskLevel {
    SAFE_ALLOWLISTED,
    REQUIRES_CONFIRMATION,
    BLOCKED_DESTRUCTIVE
}

data class PendingToolConfirmation(
    val id: String,
    val payload: ToolCallPayload,
    val riskLevel: SafetyRiskLevel,
    val matchedRule: String
)

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val text: String,
    val isArabicVoiceInput: Boolean = false,
    val groundedSources: List<String> = emptyList(),
    val parsedAction: ToolCallPayload? = null,
    val executionOutput: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class VoicePipelineStage {
    IDLE,
    RECORDING,
    CONVERTING_WAV,
    TRANSCRIBING,
    INFERENCING,
    ERROR
}

data class VoicePipelineState(
    val stage: VoicePipelineStage = VoicePipelineStage.IDLE,
    val amplitudeNormalized: Float = 0f,
    val elapsedSeconds: Int = 0,
    val m4aPath: String? = null,
    val wavPath: String? = null,
    val transcribedArabicText: String = "",
    val errorMessage: String? = null,
    val useTermuxMic: Boolean = false
)

enum class TtsEngineType {
    ANDROID_TTS,
    TERMUX_TTS
}

data class TtsState(
    val isMuted: Boolean = false,
    val isSpeaking: Boolean = false,
    val activeEngine: TtsEngineType = TtsEngineType.ANDROID_TTS,
    val arabicSupported: Boolean = false,
    val androidTtsReady: Boolean = false,
    val lastSpokenText: String = "",
    val statusDetail: String = "Initializing TTS"
)

enum class DoctorCheckStatus {
    PASS,
    WARN,
    FAIL,
    PENDING
}

data class DoctorCheckItem(
    val id: String,
    val title: String,
    val status: DoctorCheckStatus,
    val detail: String,
    val fixLabel: String? = null,
    val fixCommand: String? = null
)

data class SystemDoctorReport(
    val checks: List<DoctorCheckItem> = emptyList(),
    val runAtMs: Long = 0L,
    val overallHealthy: Boolean = false
)

data class JarvisSettings(
    val host: String = "127.0.0.1",
    val port: Int = 8080,
    val activeModelPath: String = "/data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf",
    val llamaServerBinPath: String = "/data/data/com.termux/files/home/llama.cpp/build/bin/llama-server",
    val jarvisHomeDir: String = "/data/data/com.termux/files/home/jarvis",
    val temperature: Float = 0.35f,
    val maxTokens: Int = 256,
    val voiceConciseMode: Boolean = true,
    val strictLibraryGrounding: Boolean = false,
    val ttsMuted: Boolean = false,
    val preferTermuxTts: Boolean = false,
    val autoSpeakResponses: Boolean = true,
    val whisperCommandTemplate: String = "/data/data/com.termux/files/home/whisper.cpp/build/bin/whisper-cli -m /data/data/com.termux/files/home/whisper.cpp/models/ggml-base.bin -l ar -nt -f {wav}",
    val disabledLibraryFiles: Set<String> = emptySet(),
    val darkThemeOverride: Boolean = true
)
