package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.tts.UnifiedTtsManager
import com.example.model.ChatMessage
import com.example.model.ChatRole
import com.example.model.JarvisSettings
import com.example.model.PluginTool
import com.example.model.ServerHealthState
import com.example.model.TtsState
import com.example.model.VoicePipelineStage
import com.example.model.VoicePipelineState
import com.example.ui.components.TacticalHeroHeader
import com.example.ui.components.VoicePipelineBanner
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun CommandHubScreen(
    health: ServerHealthState,
    settings: JarvisSettings,
    ttsState: TtsState,
    plugins: List<PluginTool>,
    messages: List<ChatMessage>,
    isInferencing: Boolean,
    voiceState: VoicePipelineState,
    indexedChunksCount: Int,
    onRefreshHealth: () -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVoiceConcise: () -> Unit,
    onToggleStrictGrounding: () -> Unit,
    onOpenTuneSheet: () -> Unit,
    onSyncWorkspace: () -> Unit,
    onInvokePlugin: (PluginTool) -> Unit,
    onSendPrompt: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopAndTranscribe: (onReady: (String) -> Unit) -> Unit,
    onCancelVoice: () -> Unit,
    onToggleTermuxMic: (Boolean) -> Unit,
    onSpeakText: (String) -> Unit,
    onExecuteDirectCmd: (String) -> Unit,
    onAnalyzeToolOutput: (String) -> Unit
) {
    val context = LocalContext.current
    var promptInput by remember { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            onStartRecording()
        } else {
            micPermissionError = "Microphone permission is required for local .m4a Arabic voice capture."
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TacticalHeroHeader(
            health = health,
            settings = settings,
            ttsState = ttsState,
            onRefreshHealth = onRefreshHealth,
            onStartServer = onStartServer,
            onStopServer = onStopServer,
            onToggleMute = onToggleMute,
            onOpenTuneSheet = onOpenTuneSheet,
            onSyncWorkspace = onSyncWorkspace
        )

        // Status Telemetry Strip (clickable inline mode toggles)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = settings.voiceConciseMode,
                onClick = onToggleVoiceConcise,
                label = {
                    Text(
                        text = if (settings.voiceConciseMode) "Voice Concise: ON" else "Voice Concise: OFF",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                modifier = Modifier.testTag("hub_voice_concise_chip")
            )
            FilterChip(
                selected = settings.strictLibraryGrounding,
                onClick = onToggleStrictGrounding,
                label = {
                    Text(
                        text = "RAG: $indexedChunksCount (${if (settings.strictLibraryGrounding) "Strict" else "Hybrid"})",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                modifier = Modifier.testTag("hub_rag_mode_chip")
            )
        }

        // Dynamic Modular Plugin Chips discovered from ~/jarvis/tools & commands.conf
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.testTag("plugin_chips_row")
        ) {
            items(plugins, key = { it.id }) { plugin ->
                FilterChip(
                    selected = false,
                    onClick = { onInvokePlugin(plugin) },
                    label = { Text(plugin.name, style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        VoicePipelineBanner(
            voiceState = voiceState,
            onToggleMicSource = onToggleTermuxMic,
            onCancel = onCancelVoice
        )

        micPermissionError?.let { err ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Interactive Conversation & Execution Feed
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                HubEmptyState(
                    modifier = Modifier.align(Alignment.Center),
                    onQuickPrompt = { promptInput = it }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatMessageCard(
                            message = msg,
                            onSpeak = { onSpeakText(msg.executionOutput ?: msg.text) },
                            onRunCommand = { cmd -> onExecuteDirectCmd(cmd) },
                            onAnalyzeOutput = { out -> onAnalyzeToolOutput(out) }
                        )
                    }
                    if (isInferencing) {
                        item(key = "inferencing_indicator") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Qwen 1.5B thinking locally...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Voice + Text Command Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isRecording = voiceState.stage == VoicePipelineStage.RECORDING
            FilledIconButton(
                onClick = {
                    if (isRecording) {
                        onStopAndTranscribe { _ -> }
                    } else if (voiceState.useTermuxMic) {
                        onStartRecording()
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            onStartRecording()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isRecording) CoralAlert else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (isRecording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .size(50.dp)
                    .testTag("arabic_voice_record_button")
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = stringResource(
                        if (isRecording) R.string.cd_voice_stop else R.string.cd_voice_record
                    )
                )
            }

            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                placeholder = {
                    Text(
                        text = "Ask Jarvis (العربية / English) or run /cmd...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("command_prompt_input")
            )

            FilledIconButton(
                onClick = {
                    val trimmed = promptInput.trim()
                    if (trimmed.startsWith("/")) {
                        val rawCmd = trimmed.removePrefix("/").trim()
                        if (rawCmd.isNotEmpty()) {
                            onExecuteDirectCmd(rawCmd)
                            promptInput = ""
                        }
                    } else if (trimmed.isNotEmpty()) {
                        onSendPrompt(trimmed)
                        promptInput = ""
                    }
                },
                enabled = promptInput.isNotBlank() && !isInferencing,
                shape = CircleShape,
                modifier = Modifier
                    .size(50.dp)
                    .testTag("send_prompt_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_command)
                )
            }
        }
    }
}

@Composable
private fun ChatMessageCard(
    message: ChatMessage,
    onSpeak: () -> Unit,
    onRunCommand: (String) -> Unit,
    onAnalyzeOutput: (String) -> Unit
) {
    val isUser = message.role == ChatRole.USER
    val isTool = message.role == ChatRole.TOOL
    val isRtl = UnifiedTtsManager.containsArabicScript(message.text)

    val containerColor = when (message.role) {
        ChatRole.USER -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ChatRole.ASSISTANT -> MaterialTheme.colorScheme.surface
        ChatRole.TOOL -> MaterialTheme.colorScheme.surfaceVariant
        ChatRole.SYSTEM -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (message.isArabicVoiceInput) {
                        Icon(
                            Icons.Filled.GraphicEq,
                            contentDescription = "Arabic Voice Input",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else if (isTool) {
                        Icon(
                            Icons.Filled.Terminal,
                            contentDescription = null,
                            tint = EmeraldHealthy,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = when (message.role) {
                            ChatRole.USER -> if (message.isArabicVoiceInput) "Arabic Voice (STT)" else "Operator"
                            ChatRole.ASSISTANT -> "Qwen 1.5B Local"
                            ChatRole.TOOL -> "Termux Bridge"
                            ChatRole.SYSTEM -> "System"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onSpeak,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Speak message",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (message.groundedSources.isNotEmpty()) {
                Text(
                    text = "Grounded: ${message.groundedSources.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            message.parsedAction?.let { action ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ACTION: ${action.action}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = action.cmd,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { onRunCommand(action.cmd) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Re-run command")
                        }
                    }
                }
            }

            message.executionOutput?.let { out ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = out,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldHealthy
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(
                                onClick = { onAnalyzeOutput(out) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.AutoAwesome,
                                    contentDescription = "Send output to Qwen",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HubEmptyState(
    modifier: Modifier = Modifier,
    onQuickPrompt: (String) -> Unit
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Terminal,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = "Local Command Deck Ready",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Speak in Arabic via the local .m4a -> 16kHz WAV pipeline, tap a discovered Termux tool chip, or type /command to run directly.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = false,
                onClick = { onQuickPrompt("اعطني حالة البطارية والذاكرة") },
                label = { Text("مثال عربي") }
            )
            FilterChip(
                selected = false,
                onClick = { onQuickPrompt("/ls -la ~/jarvis") },
                label = { Text("/ls ~/jarvis") }
            )
        }
    }
}
