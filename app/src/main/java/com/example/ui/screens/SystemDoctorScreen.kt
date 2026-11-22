package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DoctorCheckStatus
import com.example.model.JarvisSettings
import com.example.model.SystemDoctorReport
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFamily

private data class SetupStep(
    val stepNumber: Int,
    val title: String,
    val explanation: String,
    val command: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemDoctorScreen(
    report: SystemDoctorReport,
    settings: JarvisSettings,
    lastOutputLog: String,
    llamaLogTail: String,
    onRunDoctor: () -> Unit,
    onRunFixCommand: (String) -> Unit,
    onPermissionsUpdated: () -> Unit,
    onLaunchTermux: () -> Unit,
    onSpeakText: (String) -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var selectedLogTab by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onPermissionsUpdated()
    }

    val setupSteps = remember(settings.jarvisHomeDir, settings.activeModelPath, settings.llamaServerBinPath) {
        listOf(
            SetupStep(
                stepNumber = 1,
                title = "Enable Termux External Apps Permission",
                explanation = "Required so Jarvis OS Hub can execute commands via com.termux.RUN_COMMAND.",
                command = "mkdir -p ~/.termux && grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings"
            ),
            SetupStep(
                stepNumber = 2,
                title = "Initialize Jarvis Modular Directories",
                explanation = "Creates tools/, library/, and tmp/ without modifying existing jarvis.js or speak_patch.js.",
                command = "mkdir -p ${settings.jarvisHomeDir}/{tools,library,tmp}"
            ),
            SetupStep(
                stepNumber = 3,
                title = "Install FFmpeg, Python & Termux:API",
                explanation = "Enables .m4a -> 16kHz mono WAV conversion, hardware telemetry, and termux-tts-speak fallback.",
                command = "pkg update -y && pkg install -y ffmpeg python termux-api aria2"
            ),
            SetupStep(
                stepNumber = 4,
                title = "Start Local Qwen 1.5B llama-server",
                explanation = "Binds OpenAI-compatible HTTP endpoint on 127.0.0.1:${settings.port} with logs in ~/jarvis/llama.log.",
                command = "nohup ${settings.llamaServerBinPath} -m ${settings.activeModelPath} --host ${settings.host} --port ${settings.port} -c 2048 > ${settings.jarvisHomeDir}/llama.log 2>&1 &"
            )
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.HealthAndSafety,
                            contentDescription = null,
                            tint = if (report.overallHealthy) EmeraldHealthy else AmberSignal,
                            modifier = Modifier.size(30.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("System Doctor", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                text = if (report.overallHealthy) "Core subsystems ready" else "Review warnings or run probe",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRunDoctor,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("run_system_doctor_button")
                        ) {
                            Icon(
                                Icons.Filled.HealthAndSafety,
                                contentDescription = stringResource(R.string.cd_run_doctor),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Run System Doctor")
                        }
                        OutlinedButton(
                            onClick = onLaunchTermux,
                            modifier = Modifier.testTag("launch_termux_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Termux")
                        }
                    }
                }
            }
        }

        items(report.checks, key = { it.id }) { check ->
            val (color, icon) = when (check.status) {
                DoctorCheckStatus.PASS -> EmeraldHealthy to Icons.Filled.CheckCircle
                DoctorCheckStatus.WARN, DoctorCheckStatus.PENDING -> AmberSignal to Icons.Filled.Warning
                DoctorCheckStatus.FAIL -> CoralAlert to Icons.Filled.Error
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                        Column {
                            Text(check.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (check.status != DoctorCheckStatus.PASS && check.fixLabel != null) {
                        OutlinedButton(
                            onClick = {
                                when (check.id) {
                                    "doc_termux" -> permissionLauncher.launch("com.termux.permission.RUN_COMMAND")
                                    "doc_ffmpeg" -> if (check.fixCommand == null) {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        onRunFixCommand(check.fixCommand)
                                    }
                                    "doc_external_apps" -> check.fixCommand?.let {
                                        clipboard.setText(AnnotatedString(it))
                                    }
                                    else -> check.fixCommand?.let { onRunFixCommand(it) }
                                }
                            }
                        ) {
                            Text(check.fixLabel)
                        }
                    }
                }
            }
        }

        // Captured Logs Viewer
        item {
            Text("Captured Termux Logs", style = MaterialTheme.typography.titleLarge)
            SecondaryTabRow(selectedTabIndex = selectedLogTab) {
                Tab(
                    selected = selectedLogTab == 0,
                    onClick = { selectedLogTab = 0 },
                    text = { Text("last_output.log") }
                )
                Tab(
                    selected = selectedLogTab == 1,
                    onClick = { selectedLogTab = 1 },
                    text = { Text("llama.log") }
                )
            }
            val activeLog = if (selectedLogTab == 0) {
                lastOutputLog.ifBlank { "No ~/jarvis/tmp/last_output.log output captured yet." }
            } else {
                llamaLogTail.ifBlank { "No ~/jarvis/llama.log lines captured yet. Tap Run System Doctor to sync." }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = { onSpeakText(activeLog) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Speak log output", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(activeLog)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy log", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = activeLog,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Step-by-Step Termux Setup Checklist
        item {
            Text("Device & Termux Setup Checklist", style = MaterialTheme.typography.titleLarge)
        }

        items(setupSteps, key = { it.stepNumber }) { step ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${step.stepNumber}. ${step.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = step.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = step.command,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(step.command)) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy setup command", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
