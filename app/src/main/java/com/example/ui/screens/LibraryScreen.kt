package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.data.plugins.PluginDiscoveryParser
import com.example.model.LibraryDocument
import com.example.model.RetrievedExcerpt
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun LibraryScreen(
    documents: List<LibraryDocument>,
    indexedChunksCount: Int,
    strictGrounding: Boolean,
    queryPreviewResults: List<RetrievedExcerpt>,
    onToggleStrictGrounding: () -> Unit,
    onCreateNote: (String, String) -> Unit,
    onImportUri: (android.net.Uri) -> Unit,
    onSyncTermuxLibrary: () -> Unit,
    onToggleDocEnabled: (String, Boolean) -> Unit,
    onDeleteDoc: (LibraryDocument) -> Unit,
    onSearchPreview: (String) -> Unit
) {
    var showNewNoteDialog by remember { mutableStateOf(false) }
    var previewDoc by remember { mutableStateOf<LibraryDocument?>(null) }
    var testQuery by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportUri(uri)
        }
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
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Local Knowledge Base", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                text = "${documents.count { it.isEnabled }}/${documents.size} files active • $indexedChunksCount indexed chunks",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strict Library Grounding", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (strictGrounding) "Answers strictly from matched excerpts" else "Hybrid: prioritizes library + general Qwen reasoning",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = strictGrounding,
                            onCheckedChange = { onToggleStrictGrounding() },
                            modifier = Modifier.testTag("library_strict_grounding_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showNewNoteDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("create_library_note_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Note")
                        }
                        OutlinedButton(
                            onClick = {
                                filePickerLauncher.launch(
                                    arrayOf("text/plain", "text/markdown", "text/csv", "application/json", "*/*")
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_library_file_button")
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import")
                        }
                        OutlinedButton(
                            onClick = onSyncTermuxLibrary,
                            modifier = Modifier.testTag("sync_library_termux_button")
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = "Sync Termux ~/jarvis/library", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Live Retrieval Query Tester
        item {
            OutlinedTextField(
                value = testQuery,
                onValueChange = {
                    testQuery = it
                    onSearchPreview(it)
                },
                label = { Text("Test RAG Chunk Retrieval (Arabic / English)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_rag_search_input")
            )
        }

        if (testQuery.isNotBlank()) {
            item {
                Text(
                    text = if (queryPreviewResults.isEmpty()) "No matching chunks in enabled files" else "Top Retrieved Excerpts for Qwen Prompt:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(queryPreviewResults) { excerpt ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${excerpt.docName} #${excerpt.chunkIndex + 1} (score: ${"%.2f".format(excerpt.score)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(excerpt.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (documents.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("Library Empty", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Create a quick note, import .txt/.md/.json/.csv files via Android's Storage Picker, or sync ~/jarvis/library/ from Termux.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(documents, key = { it.id }) { doc ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { previewDoc = doc },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = doc.extension.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = doc.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${PluginDiscoveryParser.formatBytes(doc.sizeBytes)} • ${doc.chunkCount} chunks • ${doc.source.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (doc.contentPreview.isNotBlank()) {
                                Text(
                                    text = doc.contentPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = doc.isEnabled,
                                onCheckedChange = { onToggleDocEnabled(doc.fileName, it) }
                            )
                            IconButton(onClick = { onDeleteDoc(doc) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete document")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewNoteDialog) {
        CreateNoteDialog(
            onDismiss = { showNewNoteDialog = false },
            onSave = { name, body ->
                onCreateNote(name, body)
                showNewNoteDialog = false
            }
        )
    }

    previewDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { previewDoc = null },
            title = { Text(doc.fileName) },
            text = {
                Text(
                    text = doc.fullContent.ifBlank { doc.contentPreview },
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { previewDoc = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun CreateNoteDialog(
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var fileName by remember { mutableStateOf("note_${System.currentTimeMillis() / 1000}.md") }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Library Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Filename (.md / .txt / .json / .csv)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Content (indexed & pushed to ~/jarvis/library)") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(fileName, content) },
                enabled = fileName.isNotBlank() && content.isNotBlank()
            ) {
                Text("Save & Index")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
