package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.downloads.DownloadTrackerManager
import com.example.data.library.LibraryRepository
import com.example.data.llm.LlamaServerClient
import com.example.data.local.CommandHistoryEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.SettingsRepository
import com.example.data.plugins.PluginDiscoveryParser
import com.example.data.termux.TermuxBridgeManager
import com.example.data.termux.TermuxCommandResult
import com.example.data.termux.TermuxResultBus
import com.example.data.tts.UnifiedTtsManager
import com.example.data.voice.ArabicVoicePipelineManager
import com.example.domain.safety.CommandSafetyAnalyzer
import com.example.model.ChatMessage
import com.example.model.ChatRole
import com.example.model.DoctorCheckItem
import com.example.model.DoctorCheckStatus
import com.example.model.DownloadTaskState
import com.example.model.JarvisSettings
import com.example.model.LibraryDocument
import com.example.model.LocalModelInfo
import com.example.model.PendingToolConfirmation
import com.example.model.PluginTool
import com.example.model.RetrievedExcerpt
import com.example.model.SafetyRiskLevel
import com.example.model.ServerHealthState
import com.example.model.ServerStatus
import com.example.model.SystemDoctorReport
import com.example.model.ToolCallPayload
import com.example.model.ToolReadinessItem
import com.example.model.ToolReadinessStatus
import com.example.model.TtsState
import com.example.model.VoicePipelineStage
import com.example.model.VoicePipelineState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class JarvisHubViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)
    private val database = JarvisDatabase.getInstance(appContext)
    private val commandDao = database.commandHistoryDao()
    val termuxBridge = TermuxBridgeManager(appContext)
    private val llamaClient = LlamaServerClient()
    private val libraryRepo = LibraryRepository(appContext, termuxBridge)
    val ttsManager = UnifiedTtsManager(appContext, termuxBridge)
    private val voiceManager = ArabicVoicePipelineManager(appContext, termuxBridge, viewModelScope)
    private val downloadManager = DownloadTrackerManager(appContext, termuxBridge, viewModelScope)

    val settings: StateFlow<JarvisSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, JarvisSettings())

    val commandHistory: StateFlow<List<CommandHistoryEntity>> = commandDao.observeRecentCommands()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val libraryDocuments: StateFlow<List<LibraryDocument>> = libraryRepo.documents
    val voicePipelineState: StateFlow<VoicePipelineState> = voiceManager.state
    val ttsState: StateFlow<TtsState> = ttsManager.state
    val downloadTasks: StateFlow<List<DownloadTaskState>> = downloadManager.tasks

    private val _serverHealth = MutableStateFlow(ServerHealthState())
    val serverHealth: StateFlow<ServerHealthState> = _serverHealth.asStateFlow()

    private val _plugins = MutableStateFlow<List<PluginTool>>(emptyList())
    val plugins: StateFlow<List<PluginTool>> = _plugins.asStateFlow()

    private val _models = MutableStateFlow<List<LocalModelInfo>>(emptyList())
    val models: StateFlow<List<LocalModelInfo>> = _models.asStateFlow()

    private val _toolReadiness = MutableStateFlow(initialToolReadiness())
    val toolReadiness: StateFlow<List<ToolReadinessItem>> = _toolReadiness.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isInferencing = MutableStateFlow(false)
    val isInferencing: StateFlow<Boolean> = _isInferencing.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingToolConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingToolConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _lastOutputLog = MutableStateFlow("")
    val lastOutputLog: StateFlow<String> = _lastOutputLog.asStateFlow()

    private val _llamaLogTail = MutableStateFlow("")
    val llamaLogTail: StateFlow<String> = _llamaLogTail.asStateFlow()

    private val _doctorReport = MutableStateFlow(SystemDoctorReport())
    val doctorReport: StateFlow<SystemDoctorReport> = _doctorReport.asStateFlow()

    private val _uiBannerMessage = MutableStateFlow<String?>(null)
    val uiBannerMessage: StateFlow<String?> = _uiBannerMessage.asStateFlow()

    private val _libraryQueryPreview = MutableStateFlow<List<RetrievedExcerpt>>(emptyList())
    val libraryQueryPreview: StateFlow<List<RetrievedExcerpt>> = _libraryQueryPreview.asStateFlow()

    private val pendingHistoryByExecId = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var probeExecId: String? = null
    private var downloadProbeExecIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var lastTermuxChecksMap: Map<String, String> = emptyMap()
    private var probeTimedOut: Boolean = false

    val indexedChunkCount: StateFlow<Int> = combine(libraryRepo.chunks, settings) { chunks, s ->
        chunks.count { chunk ->
            libraryRepo.documents.value.any { doc -> doc.id == chunk.docId && doc.isEnabled && doc.fileName !in s.disabledLibraryFiles }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                ttsManager.syncPreferences(
                    muted = s.ttsMuted,
                    preferTermux = s.preferTermuxTts,
                    jarvisHome = s.jarvisHomeDir,
                    voiceConcise = s.voiceConciseMode,
                    autoSpeak = s.autoSpeakResponses
                )
                if (_plugins.value.isEmpty()) {
                    _plugins.value = PluginDiscoveryParser.defaultBuiltinTools(s.jarvisHomeDir)
                }
                libraryRepo.reloadIndex(s.disabledLibraryFiles)
            }
        }

        viewModelScope.launch {
            TermuxResultBus.results.collect { result ->
                handleTermuxResult(result)
            }
        }

        // Automatic localhost health polling loop & first-sync Termux bootstrap if RUN_COMMAND is already granted
        viewModelScope.launch {
            runLocalDoctorChecks()
            if (termuxBridge.isTermuxInstalled() && termuxBridge.hasRunCommandPermission()) {
                probeTermuxWorkspace()
            }
            while (true) {
                refreshHealth()
                delay(6000L)
            }
        }
    }

    fun dismissBanner() {
        _uiBannerMessage.value = null
    }

    fun refreshHealth() {
        viewModelScope.launch {
            val currentSettings = settings.value
            val health = llamaClient.checkHealth(currentSettings)
            _serverHealth.value = health
            runLocalDoctorChecks(lastTermuxChecksMap)
        }
    }

    fun startLlamaServer() {
        val s = settings.value
        val cmd = termuxBridge.buildStartLlamaServerCommand(
            llamaBinPath = s.llamaServerBinPath,
            modelPath = s.activeModelPath,
            jarvisHome = s.jarvisHomeDir,
            port = s.port
        )
        _serverHealth.update { it.copy(status = ServerStatus.STARTING, statusMessage = "Launching llama-server in Termux...") }
        executeTermuxCommand(
            command = cmd,
            source = "Server Control",
            bypassConfirmation = true
        )
        viewModelScope.launch {
            repeat(5) {
                delay(1800L)
                val health = llamaClient.checkHealth(settings.value)
                _serverHealth.value = health
                if (health.status == ServerStatus.ONLINE) {
                    ttsManager.speakStatus("Local Qwen server is online.")
                    return@launch
                }
            }
        }
    }

    fun stopLlamaServer() {
        val cmd = termuxBridge.buildStopLlamaServerCommand()
        executeTermuxCommand(
            command = cmd,
            source = "Server Control",
            bypassConfirmation = true
        )
        viewModelScope.launch {
            delay(800L)
            refreshHealth()
            ttsManager.speakStatus("Local Qwen server stopped.")
        }
    }

    fun probeTermuxWorkspace() {
        val s = settings.value
        val id = UUID.randomUUID().toString()
        probeExecId = id
        probeTimedOut = false
        val cmd = termuxBridge.buildWorkspaceProbeCommand(s.jarvisHomeDir)
        val outcome = termuxBridge.executeBashCommand(
            shellCommand = cmd,
            workingDir = s.jarvisHomeDir,
            runInBackground = true,
            captureToOutputLog = false,
            jarvisHome = s.jarvisHomeDir,
            executionId = id
        )
        if (!outcome.dispatched) {
            probeExecId = null
            _uiBannerMessage.value = outcome.message
            ttsManager.speakAlert(outcome.message)
            runLocalDoctorChecks(termuxChecksMap = lastTermuxChecksMap)
        } else {
            _uiBannerMessage.value = "Scanning Termux ~/jarvis workspace..."
            viewModelScope.launch {
                delay(5500L)
                if (probeExecId == id) {
                    probeTimedOut = true
                    runLocalDoctorChecks(termuxChecksMap = lastTermuxChecksMap)
                }
            }
        }
    }

    fun sendToolOutputToQwen(output: String) {
        val trimmed = output.trim().take(1200)
        if (trimmed.isNotBlank()) {
            sendUserPrompt("Analyze this Termux command output and suggest the next step:\n```\n$trimmed\n```")
        }
    }

    fun sendUserPrompt(rawPrompt: String, isArabicVoice: Boolean = false) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _isInferencing.value) return
        ttsManager.stop()

        val s = settings.value
        val excerpts = libraryRepo.queryExcerpts(prompt)
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = ChatRole.USER,
            text = prompt,
            isArabicVoiceInput = isArabicVoice,
            groundedSources = excerpts.map { it.docName }.distinct()
        )
        _chatMessages.update { it + userMsg }

        viewModelScope.launch {
            _isInferencing.value = true
            val historyPairs = _chatMessages.value
                .filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
                .dropLast(1)
                .takeLast(6)
                .map { (if (it.role == ChatRole.USER) "user" else "assistant") to it.text }

            val response = llamaClient.chatCompletion(
                settings = s,
                userMessage = prompt,
                historyPairs = historyPairs,
                retrievedExcerpts = excerpts
            )
            _isInferencing.value = false

            if (!response.success) {
                val errMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.SYSTEM,
                    text = response.errorMessage ?: "Local llama-server error"
                )
                _chatMessages.update { it + errMsg }
                ttsManager.speakAlert("Local server unreachable. Check System Doctor.")
                return@launch
            }

            val parsedTool = CommandSafetyAnalyzer.extractToolCall(response.content)
            val assistantMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = ChatRole.ASSISTANT,
                text = response.content,
                groundedSources = excerpts.map { it.docName }.distinct(),
                parsedAction = parsedTool
            )
            _chatMessages.update { it + assistantMsg }

            if (parsedTool != null) {
                handleParsedToolCall(parsedTool)
            } else {
                ttsManager.speakLlmReply(response.content)
            }
        }
    }

    private fun handleParsedToolCall(payload: ToolCallPayload) {
        val assessment = CommandSafetyAnalyzer.assessCommand(payload.cmd)
        when (assessment.riskLevel) {
            SafetyRiskLevel.SAFE_ALLOWLISTED -> {
                executeTermuxCommand(
                    command = payload.cmd,
                    source = "AI Tool (Safe)",
                    bypassConfirmation = true
                )
            }
            SafetyRiskLevel.REQUIRES_CONFIRMATION -> {
                _pendingConfirmation.value = PendingToolConfirmation(
                    id = UUID.randomUUID().toString(),
                    payload = payload,
                    riskLevel = assessment.riskLevel,
                    matchedRule = assessment.matchedRule
                )
                ttsManager.speakAlert("Confirmation required before running Termux command.")
            }
            SafetyRiskLevel.BLOCKED_DESTRUCTIVE -> {
                val blockedMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.SYSTEM,
                    text = "Blocked destructive command: ${payload.cmd}\nReason: ${assessment.matchedRule}"
                )
                _chatMessages.update { it + blockedMsg }
                ttsManager.speakAlert("Blocked unsafe command.")
            }
        }
    }

    fun confirmPendingCommand() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        executeTermuxCommand(
            command = pending.payload.cmd,
            source = "AI Tool (Confirmed)",
            bypassConfirmation = true
        )
    }

    fun dismissPendingCommand() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        _chatMessages.update {
            it + ChatMessage(
                id = UUID.randomUUID().toString(),
                role = ChatRole.SYSTEM,
                text = "Cancelled command: ${pending.payload.cmd}"
            )
        }
    }

    fun invokePluginTool(tool: PluginTool) {
        ttsManager.stop()
        val assessment = CommandSafetyAnalyzer.assessCommand(tool.command)
        if (assessment.riskLevel == SafetyRiskLevel.BLOCKED_DESTRUCTIVE) {
            _uiBannerMessage.value = "Blocked unsafe plugin command: ${tool.command}"
            ttsManager.speakAlert("Blocked unsafe plugin command.")
            return
        }
        if (tool.requiresConfirmation || assessment.riskLevel == SafetyRiskLevel.REQUIRES_CONFIRMATION) {
            _pendingConfirmation.value = PendingToolConfirmation(
                id = UUID.randomUUID().toString(),
                payload = ToolCallPayload(action = "run_plugin", cmd = tool.command, reason = tool.description),
                riskLevel = SafetyRiskLevel.REQUIRES_CONFIRMATION,
                matchedRule = "Plugin '${tool.name}' (${tool.source.name})"
            )
            ttsManager.speakAlert("Confirmation required for ${tool.name}.")
        } else {
            executeTermuxCommand(
                command = tool.command,
                source = "Plugin: ${tool.name}",
                bypassConfirmation = true
            )
        }
    }

    fun executeTermuxCommand(
        command: String,
        source: String = "Manual",
        bypassConfirmation: Boolean = false
    ) {
        val s = settings.value
        if (!bypassConfirmation) {
            val assessment = CommandSafetyAnalyzer.assessCommand(command)
            if (assessment.riskLevel == SafetyRiskLevel.BLOCKED_DESTRUCTIVE) {
                _uiBannerMessage.value = "Blocked destructive command: ${assessment.matchedRule}"
                ttsManager.speakAlert("Blocked destructive command.")
                return
            }
            if (assessment.riskLevel == SafetyRiskLevel.REQUIRES_CONFIRMATION) {
                _pendingConfirmation.value = PendingToolConfirmation(
                    id = UUID.randomUUID().toString(),
                    payload = ToolCallPayload("run_command", command, "Manual execution"),
                    riskLevel = assessment.riskLevel,
                    matchedRule = assessment.matchedRule
                )
                ttsManager.speakAlert("Confirmation required before executing command.")
                return
            }
        }

        ttsManager.stop()
        val execId = UUID.randomUUID().toString()
        viewModelScope.launch {
            val rowId = commandDao.insertCommand(
                CommandHistoryEntity(
                    command = command,
                    workingDir = s.jarvisHomeDir,
                    source = source,
                    status = "DISPATCHED",
                    outputExcerpt = "Waiting for ~/jarvis/tmp/last_output.log..."
                )
            )
            pendingHistoryByExecId[execId] = rowId

            val outcome = termuxBridge.executeBashCommand(
                shellCommand = command,
                workingDir = s.jarvisHomeDir,
                runInBackground = true,
                captureToOutputLog = true,
                jarvisHome = s.jarvisHomeDir,
                executionId = execId
            )

            if (!outcome.dispatched) {
                commandDao.updateResult(rowId, "FAILED", outcome.message)
                _lastOutputLog.value = outcome.message
                _uiBannerMessage.value = outcome.message
                ttsManager.speakAlert(outcome.message)
            } else if (outcome.usedForegroundFallback) {
                _uiBannerMessage.value = outcome.message
            }
        }
    }

    private fun handleTermuxResult(result: TermuxCommandResult) {
        if (result.executionId == probeExecId) {
            probeExecId = null
            probeTimedOut = false
            if (result.errorMessage.isNotBlank() && result.stdout.isBlank()) {
                _lastOutputLog.value = result.errorMessage
                _uiBannerMessage.value = result.errorMessage
                ttsManager.speakAlert("Termux probe failed. Check System Doctor.")
                runLocalDoctorChecks(lastTermuxChecksMap)
            } else {
                parseWorkspaceProbeOutput(result.stdout)
            }
            return
        }

        if (downloadProbeExecIds.remove(result.executionId)) {
            val line = result.stdout.lineSequence().firstOrNull { it.startsWith("DL_PROBE|") }
            if (line != null) {
                val parts = line.split("|")
                val bytes = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val running = parts.getOrNull(2) == "1"
                val path = parts.getOrNull(3).orEmpty()
                if (path.isNotBlank()) {
                    downloadManager.updateTermuxAssistedProgress(path, bytes, running)
                }
            }
            return
        }

        val combinedOutput = buildString {
            if (result.stdout.isNotBlank()) appendLine(result.stdout.trim())
            if (result.stderr.isNotBlank()) appendLine("[stderr] ${result.stderr.trim()}")
            if (result.errorMessage.isNotBlank()) appendLine("[termux err] ${result.errorMessage}")
        }.trim().ifBlank { "Exit code ${result.exitCode} (no output)" }

        _lastOutputLog.value = combinedOutput

        val rowId = pendingHistoryByExecId.remove(result.executionId)
        if (rowId != null) {
            viewModelScope.launch {
                val statusLabel = if (result.exitCode == 0 && result.errorCode == 0) "OK (0)" else "ERR (${result.exitCode})"
                commandDao.updateResult(rowId, statusLabel, combinedOutput.take(300))
            }
            _chatMessages.update {
                it + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.TOOL,
                    text = "Termux Output (exit ${result.exitCode})",
                    executionOutput = combinedOutput
                )
            }
            ttsManager.speakCommandOutput(combinedOutput)
        }
    }

    private fun parseWorkspaceProbeOutput(stdout: String) {
        val s = settings.value
        val sections = mutableMapOf<String, StringBuilder>()
        var currentKey = ""
        stdout.lineSequence().forEach { line ->
            if (line.startsWith("===") && line.endsWith("===")) {
                currentKey = line.removeSurrounding("===")
                sections[currentKey] = StringBuilder()
            } else if (currentKey.isNotEmpty()) {
                sections[currentKey]?.appendLine(line)
            }
        }

        val toolsOut = sections["TOOLS_DIR"]?.toString().orEmpty()
        val confOut = sections["COMMANDS_CONF"]?.toString().orEmpty()
        val modelsOut = sections["MODELS"]?.toString().orEmpty()
        val libraryOut = sections["LIBRARY"]?.toString().orEmpty()
        val libraryContentsOut = sections["LIBRARY_CONTENTS"]?.toString().orEmpty()
        val checksOut = sections["CHECKS"]?.toString().orEmpty()
        val llamaLogOut = sections["LLAMA_LOG"]?.toString().orEmpty()
        val lastOut = sections["LAST_OUTPUT"]?.toString().orEmpty()

        val discovered = PluginDiscoveryParser.defaultBuiltinTools(s.jarvisHomeDir) +
            PluginDiscoveryParser.parseToolsDirectoryListing(toolsOut, s.jarvisHomeDir) +
            PluginDiscoveryParser.parseCommandsConf(confOut, s.jarvisHomeDir)
        _plugins.value = discovered.distinctBy { it.command }

        val parsedModels = PluginDiscoveryParser.parseModelListing(modelsOut, s.activeModelPath)
        _models.value = parsedModels

        if (llamaLogOut.isNotBlank()) _llamaLogTail.value = llamaLogOut.trim()
        if (lastOut.isNotBlank()) _lastOutputLog.value = lastOut.trim()

        viewModelScope.launch {
            libraryRepo.updateFromTermuxListing(libraryOut, s.disabledLibraryFiles)
            if (libraryContentsOut.isNotBlank()) {
                libraryRepo.syncTermuxLibraryContents(libraryContentsOut, s.disabledLibraryFiles)
            }
        }

        val checksMap = checksOut.lineSequence()
            .filter { it.contains("=") }
            .associate {
                it.substringBefore("=").trim() to it.substringAfter("=").trim()
            }
        lastTermuxChecksMap = checksMap

        _toolReadiness.value = buildToolReadinessFromChecks(checksMap)
        runLocalDoctorChecks(checksMap)
        val syncSummary = "Workspace synced: ${discovered.size} tools, ${parsedModels.size} models."
        _uiBannerMessage.value = syncSummary
        ttsManager.speakStatus(syncSummary)
    }

    // Arabic Voice Pipeline controls
    fun setUseTermuxMic(useTermux: Boolean) = voiceManager.setUseTermuxMic(useTermux)

    fun startArabicVoiceRecording() {
        ttsManager.stop()
        voiceManager.startRecording(settings.value.jarvisHomeDir)
    }

    fun stopAndProcessArabicVoice(autoSendToLlm: Boolean = true, onTranscriptReady: (String) -> Unit = {}) {
        ttsManager.stop()
        viewModelScope.launch {
            val s = settings.value
            val result = voiceManager.stopAndTranscribeArabic(
                jarvisHome = s.jarvisHomeDir,
                whisperCommandTemplate = s.whisperCommandTemplate
            )
            result.onSuccess { arabicText ->
                onTranscriptReady(arabicText)
                if (autoSendToLlm) {
                    sendUserPrompt(arabicText, isArabicVoice = true)
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Arabic voice pipeline error"
                _uiBannerMessage.value = msg
                ttsManager.speakAlert(msg)
            }
        }
    }

    fun resetVoicePipeline() = voiceManager.resetState()

    // Library Manager actions
    fun createLibraryNote(fileName: String, content: String) {
        viewModelScope.launch {
            val s = settings.value
            val res = libraryRepo.createQuickNote(
                fileName = fileName,
                content = content,
                jarvisHome = s.jarvisHomeDir,
                disabledFileNames = s.disabledLibraryFiles
            )
            _uiBannerMessage.value = res.fold(
                onSuccess = { "Saved & indexed ${it.fileName} (${it.chunkCount} chunks)" },
                onFailure = { "Failed to save note: ${it.localizedMessage}" }
            )
        }
    }

    fun importLibraryDocument(uri: Uri) {
        viewModelScope.launch {
            val s = settings.value
            val res = libraryRepo.importFromUri(
                uri = uri,
                jarvisHome = s.jarvisHomeDir,
                disabledFileNames = s.disabledLibraryFiles
            )
            _uiBannerMessage.value = res.fold(
                onSuccess = { "Imported ${it.fileName} (${it.chunkCount} chunks)" },
                onFailure = { "Import failed: ${it.localizedMessage}" }
            )
        }
    }

    fun toggleLibraryDocumentEnabled(fileName: String, enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { current ->
                val updatedSet = if (enabled) {
                    current.disabledLibraryFiles - fileName
                } else {
                    current.disabledLibraryFiles + fileName
                }
                current.copy(disabledLibraryFiles = updatedSet)
            }
        }
    }

    fun deleteLibraryDocument(doc: LibraryDocument) {
        viewModelScope.launch {
            libraryRepo.deleteDocument(doc, settings.value.disabledLibraryFiles)
        }
    }

    fun previewLibrarySearch(query: String) {
        _libraryQueryPreview.value = if (query.isBlank()) {
            emptyList()
        } else {
            libraryRepo.queryExcerpts(query)
        }
    }

    // Settings & Generation Controls
    fun toggleTtsMute() {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(ttsMuted = !it.ttsMuted) }
        }
    }

    fun toggleVoiceConciseMode() {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(voiceConciseMode = !it.voiceConciseMode) }
        }
    }

    fun toggleStrictLibraryGrounding() {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(strictLibraryGrounding = !it.strictLibraryGrounding) }
        }
    }

    fun togglePreferTermuxTts() {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(preferTermuxTts = !it.preferTermuxTts) }
        }
    }

    fun toggleAutoSpeak() {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(autoSpeakResponses = !it.autoSpeakResponses) }
        }
    }

    fun updateGenerationParams(temperature: Float, maxTokens: Int) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    temperature = temperature.coerceIn(0f, 1.5f),
                    maxTokens = maxTokens.coerceIn(64, 2048)
                )
            }
        }
    }

    fun selectActiveModel(modelPath: String, restartServer: Boolean = false) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(activeModelPath = modelPath) }
            _models.update { list -> list.map { it.copy(isActive = it.path == modelPath) } }
            _uiBannerMessage.value = "Active model switched to ${modelPath.substringAfterLast('/')}"
            if (restartServer) {
                stopLlamaServer()
                delay(900L)
                startLlamaServer()
            }
        }
    }

    fun updateEndpointAndPaths(
        host: String,
        port: Int,
        llamaBin: String,
        jarvisHome: String,
        whisperTemplate: String
    ) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    host = host.trim().ifBlank { "127.0.0.1" },
                    port = port.coerceIn(1024, 65535),
                    llamaServerBinPath = llamaBin.trim(),
                    jarvisHomeDir = jarvisHome.trim(),
                    whisperCommandTemplate = whisperTemplate.trim()
                )
            }
            _uiBannerMessage.value = "Updated endpoint & Termux paths"
        }
    }

    // Download Tracker actions
    fun startOrResumeDownload(taskId: String) = downloadManager.startOrResumeDirectDownload(taskId)
    fun pauseDownload(taskId: String) = downloadManager.pauseDownload(taskId)
    fun addCustomDownload(title: String, url: String, sha256: String) =
        downloadManager.addCustomDownload(title, url, sha256)

    fun launchTermuxDownload(taskId: String) {
        val ok = downloadManager.launchTermuxResumableDownload(
            taskId = taskId,
            targetTermuxDir = "/data/data/com.termux/files/home/llama.cpp/models",
            jarvisHome = settings.value.jarvisHomeDir
        )
        _uiBannerMessage.value = if (ok) {
            "Started resumable Termux aria2c/curl download"
        } else {
            "Termux unavailable for background download"
        }
    }

    fun probeTermuxDownloadProgress(taskId: String) {
        val task = downloadTasks.value.find { it.id == taskId } ?: return
        val s = settings.value
        val id = UUID.randomUUID().toString()
        downloadProbeExecIds.add(id)
        termuxBridge.executeBashCommand(
            shellCommand = termuxBridge.buildDownloadProgressProbeCommand(task.destinationPath),
            workingDir = s.jarvisHomeDir,
            runInBackground = true,
            captureToOutputLog = false,
            jarvisHome = s.jarvisHomeDir,
            executionId = id
        )
    }

    fun clearCommandHistory() {
        viewModelScope.launch { commandDao.clearAll() }
    }

    fun speakTextNow(text: String) = ttsManager.speak(text, forceSpeak = true)
    fun stopSpeakingNow() = ttsManager.stop()

    // System Doctor
    fun runFullSystemDoctor() {
        refreshHealth()
        probeTermuxWorkspace()
    }

    fun refreshLocalDoctorPermissions() {
        runLocalDoctorChecks(lastTermuxChecksMap)
    }

    private fun runLocalDoctorChecks(termuxChecksMap: Map<String, String> = emptyMap()) {
        val termuxInstalled = termuxBridge.isTermuxInstalled()
        val termuxApiInstalled = termuxBridge.isTermuxApiInstalled()
        val runCmdGranted = termuxBridge.hasRunCommandPermission()
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val health = _serverHealth.value
        val tts = ttsManager.state.value
        val s = settings.value

        val checks = buildList {
            add(
                DoctorCheckItem(
                    id = "doc_termux",
                    title = "Termux Package & RUN_COMMAND",
                    status = when {
                        termuxInstalled && runCmdGranted -> DoctorCheckStatus.PASS
                        termuxInstalled -> DoctorCheckStatus.WARN
                        else -> DoctorCheckStatus.FAIL
                    },
                    detail = when {
                        termuxInstalled && runCmdGranted -> "com.termux installed and RUN_COMMAND permission granted"
                        termuxInstalled -> "com.termux installed, but RUN_COMMAND permission not granted"
                        else -> "com.termux not detected on device"
                    },
                    fixLabel = if (termuxInstalled && !runCmdGranted) "Grant Permission" else null
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_external_apps",
                    title = "allow-external-apps=true (~/.termux/termux.properties)",
                    status = when {
                        termuxChecksMap["allow_external_apps"] == "READY" -> DoctorCheckStatus.PASS
                        probeTimedOut || termuxChecksMap["allow_external_apps"] == "MISSING" -> DoctorCheckStatus.FAIL
                        else -> DoctorCheckStatus.WARN
                    },
                    detail = when {
                        termuxChecksMap["allow_external_apps"] == "READY" -> "Verified allow-external-apps=true in ~/.termux/termux.properties"
                        probeTimedOut -> "Termux probe timed out — enable allow-external-apps=true and run termux-reload-settings"
                        termuxChecksMap["allow_external_apps"] == "MISSING" -> "Missing allow-external-apps=true in ~/.termux/termux.properties"
                        else -> "Tap Run System Doctor to verify ~/.termux/termux.properties"
                    },
                    fixLabel = "Copy Fix",
                    fixCommand = "mkdir -p ~/.termux && grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings"
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_termux_api",
                    title = "Termux:API App & CLI",
                    status = if (termuxApiInstalled && termuxChecksMap["termux_api"] == "READY") {
                        DoctorCheckStatus.PASS
                    } else if (termuxApiInstalled) {
                        DoctorCheckStatus.WARN
                    } else {
                        DoctorCheckStatus.FAIL
                    },
                    detail = if (termuxApiInstalled) {
                        "com.termux.api app installed (CLI: ${termuxChecksMap["termux_api"] ?: "Tap Run Doctor to probe"})"
                    } else {
                        "Install Termux:API app & run `pkg install termux-api`"
                    },
                    fixLabel = "Install termux-api",
                    fixCommand = "pkg update -y && pkg install -y termux-api"
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_llama_health",
                    title = "llama-server on ${s.host}:${s.port}",
                    status = when (health.status) {
                        ServerStatus.ONLINE -> DoctorCheckStatus.PASS
                        ServerStatus.STARTING -> DoctorCheckStatus.WARN
                        else -> DoctorCheckStatus.FAIL
                    },
                    detail = health.statusMessage,
                    fixLabel = "Start Server",
                    fixCommand = termuxBridge.buildStartLlamaServerCommand(
                        s.llamaServerBinPath,
                        s.activeModelPath,
                        s.jarvisHomeDir,
                        s.port
                    )
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_ffmpeg",
                    title = "FFmpeg & Arabic Voice Mic",
                    status = when {
                        micGranted && termuxChecksMap["ffmpeg"] == "READY" -> DoctorCheckStatus.PASS
                        micGranted -> DoctorCheckStatus.WARN
                        else -> DoctorCheckStatus.FAIL
                    },
                    detail = "RECORD_AUDIO=${if (micGranted) "Granted" else "Denied"}, ffmpeg=${termuxChecksMap["ffmpeg"] ?: "Unchecked"}",
                    fixLabel = if (!micGranted) "Grant Mic" else "Install ffmpeg",
                    fixCommand = if (!micGranted) null else "pkg install -y ffmpeg"
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_jarvis_files",
                    title = "Termux Bootstrap (bridge.sh, folders & scripts)",
                    status = if (termuxChecksMap["library_dir"] == "READY" && termuxChecksMap["bridge_sh"] == "READY") {
                        DoctorCheckStatus.PASS
                    } else DoctorCheckStatus.WARN,
                    detail = "bridge.sh=${termuxChecksMap["bridge_sh"] ?: "Unchecked"}, library/=${termuxChecksMap["library_dir"] ?: "Unchecked"}, jarvis.js=${termuxChecksMap["jarvis_js"] ?: "Unchecked"}, speak_patch.js=${termuxChecksMap["speak_patch_js"] ?: "Unchecked"}, indexed docs=${libraryDocuments.value.size}",
                    fixLabel = "Bootstrap Now",
                    fixCommand = termuxBridge.buildBootstrapCommand(s.jarvisHomeDir)
                )
            )
            add(
                DoctorCheckItem(
                    id = "doc_tts",
                    title = "Unified TTS Dispatcher",
                    status = if (tts.androidTtsReady || termuxChecksMap["termux_tts"] == "READY") DoctorCheckStatus.PASS else DoctorCheckStatus.WARN,
                    detail = tts.statusDetail
                )
            )
        }

        _doctorReport.value = SystemDoctorReport(
            checks = checks,
            runAtMs = System.currentTimeMillis(),
            overallHealthy = checks.none { it.status == DoctorCheckStatus.FAIL }
        )
    }

    private fun initialToolReadiness(): List<ToolReadinessItem> = listOf(
        ToolReadinessItem("bridge_sh", "bridge.sh", "test -x ~/jarvis/bridge.sh", ToolReadinessStatus.UNCHECKED, "Auto-bootstrapped Jarvis Termux helper", null),
        ToolReadinessItem("ffmpeg", "ffmpeg", "command -v ffmpeg", ToolReadinessStatus.UNCHECKED, "Audio .m4a -> 16kHz WAV converter", "pkg install -y ffmpeg"),
        ToolReadinessItem("python3", "python3", "command -v python3", ToolReadinessStatus.UNCHECKED, "Python runtime for tools & STT scripts", "pkg install -y python"),
        ToolReadinessItem("whisper", "Whisper / Arabic STT", "command -v whisper-cli", ToolReadinessStatus.UNCHECKED, "Offline Arabic speech-to-text engine", null),
        ToolReadinessItem("termux_tts", "termux-tts-speak", "command -v termux-tts-speak", ToolReadinessStatus.UNCHECKED, "Termux TTS fallback engine", "pkg install -y termux-api"),
        ToolReadinessItem("termux_api", "termux-api", "command -v termux-battery-status", ToolReadinessStatus.UNCHECKED, "Hardware & sensor CLI bridge", "pkg install -y termux-api"),
        ToolReadinessItem("llama_server", "llama-server", "test -x ~/llama.cpp/build/bin/llama-server", ToolReadinessStatus.UNCHECKED, "Local Qwen 1.5B HTTP server binary", null),
        ToolReadinessItem("jarvis_js", "jarvis.js", "test -f ~/jarvis/jarvis.js", ToolReadinessStatus.UNCHECKED, "Existing Jarvis Node entrypoint (preserved)", null),
        ToolReadinessItem("speak_patch_js", "speak_patch.js", "test -f ~/jarvis/speak_patch.js", ToolReadinessStatus.UNCHECKED, "Existing Jarvis speech patch (preserved)", null)
    )

    private fun buildToolReadinessFromChecks(map: Map<String, String>): List<ToolReadinessItem> {
        fun statusOf(key: String): ToolReadinessStatus = when (map[key]) {
            "READY" -> ToolReadinessStatus.READY
            "MISSING" -> ToolReadinessStatus.MISSING
            else -> ToolReadinessStatus.UNCHECKED
        }
        return initialToolReadiness().map { item ->
            val st = statusOf(item.id)
            item.copy(
                status = st,
                detail = when (st) {
                    ToolReadinessStatus.READY -> "Verified ready in Termux"
                    ToolReadinessStatus.MISSING -> "Not found at expected Termux path"
                    ToolReadinessStatus.INSTALLED -> "Installed"
                    ToolReadinessStatus.UNCHECKED -> item.detail
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.shutdown()
    }
}
