package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.JarvisSettings
import com.example.model.PendingToolConfirmation
import com.example.model.ServerHealthState
import com.example.model.ServerStatus
import com.example.model.TtsEngineType
import com.example.model.TtsState
import com.example.model.VoicePipelineStage
import com.example.model.VoicePipelineState
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TacticalHeroHeader(
    health: ServerHealthState,
    settings: JarvisSettings,
    ttsState: TtsState,
    onRefreshHealth: () -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenTuneSheet: () -> Unit,
    onSyncWorkspace: () -> Unit
) {
    val statusColor = when (health.status) {
        ServerStatus.ONLINE -> EmeraldHealthy
        ServerStatus.STARTING -> AmberSignal
        ServerStatus.OFFLINE, ServerStatus.ERROR -> CoralAlert
    }

    val pulseTransition = rememberInfiniteTransition(label = "status_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_jarvis_banner),
                contentDescription = stringResource(R.string.cd_jarvis_banner),
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(18.dp)),
                contentScale = ContentScale.Crop,
                alpha = 0.28f
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = if (health.status == ServerStatus.ONLINE || health.status == ServerStatus.STARTING) pulseAlpha else 1f))
                        )
                        Column {
                            Text(
                                text = "JARVIS OS HUB",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${settings.host}:${settings.port} • ${health.statusMessage}",
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleMute,
                            modifier = Modifier.testTag("tts_mute_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (ttsState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = stringResource(R.string.cd_tts_toggle),
                                tint = if (ttsState.isMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onOpenTuneSheet,
                            modifier = Modifier.testTag("generation_tune_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "Generation and endpoint settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val modelName = settings.activeModelPath.substringAfterLast('/')
                    AssistChip(
                        onClick = onRefreshHealth,
                        label = {
                            Text(
                                text = modelName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.cd_server_health),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("check_health_chip")
                    )

                    if (health.status != ServerStatus.ONLINE) {
                        FilledTonalButton(
                            onClick = onStartServer,
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("start_llama_server_button"),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Start Qwen", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStopServer,
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("stop_llama_server_button"),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop Server", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    OutlinedButton(
                        onClick = onSyncWorkspace,
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("sync_termux_workspace_button"),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Text("Sync Termux", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
fun VoicePipelineBanner(
    voiceState: VoicePipelineState,
    onToggleMicSource: (Boolean) -> Unit,
    onCancel: () -> Unit
) {
    AnimatedVisibility(visible = voiceState.stage != VoicePipelineStage.IDLE) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            tonalElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val stageLabel = when (voiceState.stage) {
                        VoicePipelineStage.RECORDING -> "Recording Arabic .m4a (${voiceState.elapsedSeconds}s)"
                        VoicePipelineStage.CONVERTING_WAV -> "Converting .m4a -> 16kHz Mono WAV (ffmpeg)..."
                        VoicePipelineStage.TRANSCRIBING -> "Running Local Arabic STT..."
                        VoicePipelineStage.INFERENCING -> "Sending Arabic transcript to Qwen 1.5B..."
                        VoicePipelineStage.ERROR -> voiceState.errorMessage ?: "Voice pipeline error"
                        VoicePipelineStage.IDLE -> ""
                    }
                    Text(
                        text = stageLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (voiceState.stage == VoicePipelineStage.RECORDING) {
                        val barColor = MaterialTheme.colorScheme.primary
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                        ) {
                            val barCount = 24
                            val spacing = 4.dp.toPx()
                            val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)
                            for (i in 0 until barCount) {
                                val factor = ((i % 5) + 1) / 5f
                                val h = (size.height * voiceState.amplitudeNormalized * factor).coerceAtLeast(4f)
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(i * (barWidth + spacing), (size.height - h) / 2f),
                                    size = Size(barWidth, h),
                                    cornerRadius = CornerRadius(3f, 3f)
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
fun ToolConfirmationDialog(
    pending: PendingToolConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = AmberSignal
            )
        },
        title = {
            Text("Confirm Termux Command", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = pending.matchedRule,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                pending.payload.reason?.let { reason ->
                    Text(
                        text = "Reason: $reason",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = pending.payload.cmd,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = AmberSignal, contentColor = Color.Black),
                modifier = Modifier.testTag("confirm_tool_command_button")
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Run in Termux")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_tool_command_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerationSettingsSheet(
    settings: JarvisSettings,
    useTermuxMic: Boolean,
    onDismiss: () -> Unit,
    onToggleVoiceConcise: () -> Unit,
    onToggleStrictGrounding: () -> Unit,
    onTogglePreferTermuxTts: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onToggleTermuxMic: (Boolean) -> Unit,
    onUpdateGenParams: (Float, Int) -> Unit,
    onSavePaths: (String, Int, String, String, String) -> Unit
) {
    var temp by remember(settings.temperature) { mutableFloatStateOf(settings.temperature) }
    var maxTok by remember(settings.maxTokens) { mutableIntStateOf(settings.maxTokens) }
    var host by remember(settings.host) { mutableStateOf(settings.host) }
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var llamaBin by remember(settings.llamaServerBinPath) { mutableStateOf(settings.llamaServerBinPath) }
    var jarvisHome by remember(settings.jarvisHomeDir) { mutableStateOf(settings.jarvisHomeDir) }
    var whisperCmd by remember(settings.whisperCommandTemplate) { mutableStateOf(settings.whisperCommandTemplate) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Inference, Voice & Bridge Controls", style = MaterialTheme.typography.headlineSmall)

            SettingSwitchRow(
                title = "Voice Concise Mode",
                subtitle = "Keep Qwen replies crisp (2-3 sentences) for fast spoken TTS",
                checked = settings.voiceConciseMode,
                onCheckedChange = { onToggleVoiceConcise() },
                testTag = "switch_voice_concise"
            )
            SettingSwitchRow(
                title = "Strict Library Grounding",
                subtitle = "Answer strictly from enabled ~/jarvis/library/ excerpts when matched",
                checked = settings.strictLibraryGrounding,
                onCheckedChange = { onToggleStrictGrounding() },
                testTag = "switch_strict_grounding"
            )
            SettingSwitchRow(
                title = "Auto-Speak Outputs (Unified TTS)",
                subtitle = "Speak LLM replies and Termux command outputs automatically",
                checked = settings.autoSpeakResponses,
                onCheckedChange = { onToggleAutoSpeak() },
                testTag = "switch_auto_speak"
            )
            SettingSwitchRow(
                title = "Prefer termux-tts-speak",
                subtitle = "Route speech through Termux:API instead of Android native TTS",
                checked = settings.preferTermuxTts,
                onCheckedChange = { onTogglePreferTermuxTts() },
                testTag = "switch_prefer_termux_tts"
            )
            SettingSwitchRow(
                title = "Record Audio via Termux Mic",
                subtitle = "Use termux-microphone-record instead of Android MediaRecorder",
                checked = useTermuxMic,
                onCheckedChange = onToggleTermuxMic,
                testTag = "switch_termux_mic"
            )

            HorizontalDivider()

            Column {
                Text(
                    text = "Temperature: ${"%.2f".format(temp)}",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = temp,
                    onValueChange = { temp = it },
                    onValueChangeFinished = { onUpdateGenParams(temp, maxTok) },
                    valueRange = 0.0f..1.5f
                )
            }

            Column {
                Text(
                    text = "Max Tokens: $maxTok",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = maxTok.toFloat(),
                    onValueChange = { maxTok = ((it / 32f).roundToInt() * 32).coerceIn(64, 2048) },
                    onValueChangeFinished = { onUpdateGenParams(temp, maxTok) },
                    valueRange = 64f..1024f
                )
            }

            HorizontalDivider()

            Text("Localhost & Termux Paths", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host") },
                    singleLine = true,
                    modifier = Modifier.weight(2f)
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit) },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = llamaBin,
                onValueChange = { llamaBin = it },
                label = { Text("llama-server Binary Path") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = jarvisHome,
                onValueChange = { jarvisHome = it },
                label = { Text("Jarvis Home Directory") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = whisperCmd,
                onValueChange = { whisperCmd = it },
                label = { Text("Arabic STT Command ({wav})") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSavePaths(host, portText.toIntOrNull() ?: 8080, llamaBin, jarvisHome, whisperCmd)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Text("Save Bridge Configuration")
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun UnifiedTtsGlobalBar(
    ttsState: TtsState,
    voiceConciseMode: Boolean,
    onToggleMute: () -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engineLabel = when (ttsState.activeEngine) {
        TtsEngineType.ANDROID_TTS -> "Android TTS"
        TtsEngineType.TERMUX_TTS -> "Termux TTS"
    }
    val statusText = when {
        ttsState.isSpeaking -> "Speaking • $engineLabel"
        ttsState.isMuted -> "Muted • $engineLabel"
        else -> "$engineLabel Ready"
    }
    val indicatorColor = when {
        ttsState.isSpeaking -> EmeraldHealthy
        ttsState.isMuted -> CoralAlert
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(
                width = 1.dp,
                color = if (ttsState.isSpeaking) {
                    EmeraldHealthy.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
                shape = RoundedCornerShape(14.dp)
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (ttsState.isSpeaking) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(indicatorColor)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (voiceConciseMode) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "Concise",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    if (ttsState.lastSpokenText.isNotBlank()) {
                        Text(
                            text = ttsState.lastSpokenText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onStopSpeaking,
                    modifier = Modifier.testTag("global_tts_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Stop ongoing speech",
                        tint = if (ttsState.isSpeaking) CoralAlert else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("global_tts_mute_button")
                ) {
                    Icon(
                        imageVector = if (ttsState.isMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = stringResource(R.string.cd_tts_toggle),
                        tint = if (ttsState.isMuted) CoralAlert else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

