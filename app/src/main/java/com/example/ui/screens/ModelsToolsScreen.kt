package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CommandHistoryEntity
import com.example.data.plugins.PluginDiscoveryParser
import com.example.model.DownloadStatus
import com.example.model.DownloadTaskState
import com.example.model.LocalModelInfo
import com.example.model.ToolReadinessItem
import com.example.model.ToolReadinessStatus
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ModelsToolsScreen(
    activeModelPath: String,
    models: List<LocalModelInfo>,
    downloadTasks: List<DownloadTaskState>,
    toolReadiness: List<ToolReadinessItem>,
    commandHistory: List<CommandHistoryEntity>,
    onScanWorkspace: () -> Unit,
    onSelectModel: (String, Boolean) -> Unit,
    onStartOrResumeDownload: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onLaunchTermuxDownload: (String) -> Unit,
    onProbeTermuxDownload: (String) -> Unit,
    onAddCustomDownload: (String, String, String) -> Unit,
    onInstallTool: (String) -> Unit,
    onRerunCommand: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    var showAddDownloadDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Models, Downloads & Tools", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Manage .gguf weights, live transfers, binaries & command history",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onScanWorkspace,
                    modifier = Modifier.testTag("scan_models_tools_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan")
                }
            }
        }

        // Section 1: Local Models (.gguf)
        item {
            SectionTitle(icon = Icons.Filled.Memory, title = "Local GGUF Models")
        }

        if (models.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Configured Active Model:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = activeModelPath,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Tap Scan to discover all .gguf models inside Termux ~/llama.cpp/models/.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(models, key = { it.path }) { model ->
                val isSelected = model.path == activeModelPath
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        } else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(model.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${model.sizeFormatted} • ${model.quantizationHint}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = model.path,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelected) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldHealthy.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "ACTIVE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldHealthy,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedButton(onClick = { onSelectModel(model.path, false) }) {
                                    Text("Select")
                                }
                                FilledTonalButton(onClick = { onSelectModel(model.path, true) }) {
                                    Text("Use & Restart")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Download & Installation Tracker
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionTitle(icon = Icons.Filled.CloudDownload, title = "Download & Checksum Tracker")
                TextButton(
                    onClick = { showAddDownloadDialog = true },
                    modifier = Modifier.testTag("add_custom_download_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Custom URL")
                }
            }
        }

        items(downloadTasks, key = { it.id }) { task ->
            DownloadTaskCard(
                task = task,
                onStartOrResume = { onStartOrResumeDownload(task.id) },
                onPause = { onPauseDownload(task.id) },
                onTermuxDownload = { onLaunchTermuxDownload(task.id) },
                onProbeTermuxDownload = { onProbeTermuxDownload(task.id) }
            )
        }

        // Section 3: Helper Tools Readiness
        item {
            SectionTitle(icon = Icons.Filled.Terminal, title = "Helper Tools Readiness")
        }

        items(toolReadiness, key = { it.id }) { tool ->
            ToolReadinessRow(tool = tool, onInstall = onInstallTool)
        }

        // Section 4: Command Execution History
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionTitle(icon = Icons.Filled.History, title = "Command History")
                if (commandHistory.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear command history")
                    }
                }
            }
        }

        if (commandHistory.isEmpty()) {
            item {
                Text(
                    text = "No Termux commands executed yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(commandHistory, key = { it.id }) { entry ->
                CommandHistoryCard(entry = entry, onRerun = { onRerunCommand(entry.command) })
            }
        }
    }

    if (showAddDownloadDialog) {
        AddCustomDownloadDialog(
            onDismiss = { showAddDownloadDialog = false },
            onConfirm = { title, url, sha ->
                onAddCustomDownload(title, url, sha)
                showAddDownloadDialog = false
            }
        )
    }
}

@Composable
private fun SectionTitle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskState,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onTermuxDownload: () -> Unit,
    onProbeTermuxDownload: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(task.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = task.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when (task.status) {
                        DownloadStatus.COMPLETED -> EmeraldHealthy.copy(alpha = 0.16f)
                        DownloadStatus.FAILED -> CoralAlert.copy(alpha = 0.16f)
                        DownloadStatus.DOWNLOADING -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = task.status.name,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (task.status == DownloadStatus.DOWNLOADING || task.downloadedBytes > 0L) {
                LinearProgressIndicator(
                    progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                val remaining = (task.totalBytes - task.downloadedBytes).coerceAtLeast(0L)
                val speedText = if (task.speedBytesPerSec > 0) "${PluginDiscoveryParser.formatBytes(task.speedBytesPerSec)}/s" else "0 B/s"
                Text(
                    text = "${task.progressPercent}% • ${PluginDiscoveryParser.formatBytes(task.downloadedBytes)} / ${PluginDiscoveryParser.formatBytes(task.totalBytes)} • $speedText • Rem: ${PluginDiscoveryParser.formatBytes(remaining)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (task.sha256Verified == true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Verified, contentDescription = null, tint = EmeraldHealthy, modifier = Modifier.size(16.dp))
                    Text(
                        text = "SHA-256: ${task.sha256Actual.take(16)}...",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldHealthy
                    )
                }
            }

            task.errorMessage?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = CoralAlert)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (task.status == DownloadStatus.DOWNLOADING && !task.isTermuxAssisted) {
                    OutlinedButton(onClick = onPause) {
                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pause")
                    }
                } else {
                    FilledTonalButton(onClick = onStartOrResume) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (task.downloadedBytes > 0L) "Resume" else "Download")
                    }
                }
                OutlinedButton(onClick = onTermuxDownload) {
                    Text("Termux aria2c/curl")
                }
                if (task.isTermuxAssisted) {
                    IconButton(onClick = onProbeTermuxDownload) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh Termux download progress")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolReadinessRow(
    tool: ToolReadinessItem,
    onInstall: (String) -> Unit
) {
    val (statusColor, statusIcon) = when (tool.status) {
        ToolReadinessStatus.READY, ToolReadinessStatus.INSTALLED -> EmeraldHealthy to Icons.Filled.CheckCircle
        ToolReadinessStatus.MISSING -> CoralAlert to Icons.Filled.Error
        ToolReadinessStatus.UNCHECKED -> AmberSignal to Icons.Filled.Terminal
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(20.dp))
                Column {
                    Text(tool.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(tool.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (tool.status == ToolReadinessStatus.MISSING && tool.installCommand != null) {
                OutlinedButton(onClick = { onInstall(tool.installCommand) }) {
                    Text("Install")
                }
            } else {
                Text(
                    text = tool.status.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor
                )
            }
        }
    }
}

@Composable
private fun CommandHistoryCard(
    entry: CommandHistoryEntity,
    onRerun: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${entry.source} • ${entry.status} • ${formatter.format(Date(entry.timestampMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = entry.command,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.outputExcerpt.isNotBlank()) {
                    Text(
                        text = entry.outputExcerpt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onRerun,
                modifier = Modifier.testTag("rerun_history_${entry.id}")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Re-run command")
            }
        }
    }
}

@Composable
private fun AddCustomDownloadDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var sha256 by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Model / Asset Download") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Direct HTTPS URL (.gguf / .bin)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sha256,
                    onValueChange = { sha256 = it },
                    label = { Text("Expected SHA-256 (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, url, sha256) },
                enabled = url.startsWith("http")
            ) {
                Text("Start Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
