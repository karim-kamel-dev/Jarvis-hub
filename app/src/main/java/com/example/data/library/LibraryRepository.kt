package com.example.data.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.termux.TermuxBridgeManager
import com.example.model.DocumentChunk
import com.example.model.LibraryDocument
import com.example.model.LibrarySource
import com.example.model.RetrievedExcerpt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class LibraryRepository(
    private val context: Context,
    private val termuxBridge: TermuxBridgeManager
) {
    private val libraryDir: File = File(context.filesDir, "jarvis_library").apply { mkdirs() }
    private val supportedExtensions = setOf("txt", "md", "json", "csv")

    private val _documents = MutableStateFlow<List<LibraryDocument>>(emptyList())
    val documents: StateFlow<List<LibraryDocument>> = _documents.asStateFlow()

    private val _chunks = MutableStateFlow<List<DocumentChunk>>(emptyList())
    val chunks: StateFlow<List<DocumentChunk>> = _chunks.asStateFlow()

    private val _termuxSyncedFiles = MutableStateFlow<List<LibraryDocument>>(emptyList())

    suspend fun reloadIndex(disabledFileNames: Set<String>) = withContext(Dispatchers.IO) {
        val localDocs = libraryDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in supportedExtensions }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                val doc = LibraryDocument(
                    id = "local_${file.name}",
                    fileName = file.name,
                    path = file.absolutePath,
                    extension = file.extension.lowercase(),
                    sizeBytes = file.length(),
                    lastModifiedMs = file.lastModified(),
                    isEnabled = file.name !in disabledFileNames,
                    contentPreview = content.take(180).replace("\n", " "),
                    fullContent = content,
                    source = LibrarySource.LOCAL_HUB
                )
                val docChunks = LibraryIndexer.chunkDocument(doc)
                doc.copy(chunkCount = docChunks.size) to docChunks
            } ?: emptyList()

        val localFileNames = localDocs.map { it.first.fileName }.toSet()
        val remoteOnlyDocs = _termuxSyncedFiles.value
            .filter { it.fileName !in localFileNames }
            .map { remote ->
                val enabled = remote.fileName !in disabledFileNames
                val docChunks = if (remote.fullContent.isNotBlank()) {
                    LibraryIndexer.chunkDocument(remote)
                } else emptyList()
                remote.copy(isEnabled = enabled, chunkCount = docChunks.size) to docChunks
            }

        val allPairs = localDocs + remoteOnlyDocs
        _documents.value = allPairs.map { it.first }
        _chunks.value = allPairs.flatMap { it.second }
    }

    suspend fun createQuickNote(
        fileName: String,
        content: String,
        jarvisHome: String,
        disabledFileNames: Set<String>,
        pushToTermux: Boolean = true
    ): Result<LibraryDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitizedName = fileName.trim()
                .replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
                .let { base ->
                    val ext = base.substringAfterLast('.', "").lowercase()
                    if (ext in supportedExtensions) base else "$base.md"
                }
            val target = File(libraryDir, sanitizedName)
            target.writeText(content, Charsets.UTF_8)

            if (pushToTermux && termuxBridge.isTermuxInstalled()) {
                val cmd = termuxBridge.buildPushTextFileCommand(
                    targetPath = "$jarvisHome/library/$sanitizedName",
                    content = content
                )
                termuxBridge.executeBashCommand(
                    shellCommand = cmd,
                    workingDir = jarvisHome,
                    runInBackground = true,
                    captureToOutputLog = false,
                    jarvisHome = jarvisHome
                )
            }

            reloadIndex(disabledFileNames)
            _documents.value.first { it.fileName == sanitizedName }
        }
    }

    suspend fun importFromUri(
        uri: Uri,
        jarvisHome: String,
        disabledFileNames: Set<String>,
        pushToTermux: Boolean = true
    ): Result<LibraryDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedName = resolveFileName(uri) ?: "imported_${System.currentTimeMillis()}.txt"
            val ext = resolvedName.substringAfterLast('.', "txt").lowercase()
            val finalName = if (ext in supportedExtensions) resolvedName else "$resolvedName.txt"

            val textContent = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to read selected document")

            val target = File(libraryDir, finalName)
            target.writeText(textContent, Charsets.UTF_8)

            if (pushToTermux && termuxBridge.isTermuxInstalled()) {
                val cmd = termuxBridge.buildPushTextFileCommand(
                    targetPath = "$jarvisHome/library/$finalName",
                    content = textContent
                )
                termuxBridge.executeBashCommand(
                    shellCommand = cmd,
                    workingDir = jarvisHome,
                    runInBackground = true,
                    captureToOutputLog = false,
                    jarvisHome = jarvisHome
                )
            }

            reloadIndex(disabledFileNames)
            _documents.value.first { it.fileName == finalName }
        }
    }

    suspend fun deleteDocument(doc: LibraryDocument, disabledFileNames: Set<String>) = withContext(Dispatchers.IO) {
        if (doc.source == LibrarySource.LOCAL_HUB) {
            File(doc.path).delete()
        } else {
            _termuxSyncedFiles.value = _termuxSyncedFiles.value.filterNot { it.id == doc.id }
        }
        reloadIndex(disabledFileNames)
    }

    suspend fun updateFromTermuxListing(listingOutput: String, disabledFileNames: Set<String>) {
        val parsed = listingOutput
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"), limit = 2)
                val (sizeBytes, path) = if (parts.size == 2 && parts[0].toLongOrNull() != null) {
                    parts[0].toLong() to parts[1].trim()
                } else {
                    0L to line
                }
                val fileName = path.substringAfterLast('/')
                val ext = fileName.substringAfterLast('.', "").lowercase()
                if (ext !in supportedExtensions) return@mapNotNull null
                LibraryDocument(
                    id = "termux_$fileName",
                    fileName = fileName,
                    path = path,
                    extension = ext,
                    sizeBytes = sizeBytes,
                    lastModifiedMs = System.currentTimeMillis(),
                    isEnabled = fileName !in disabledFileNames,
                    contentPreview = "Synced from Termux $path (tap Sync Content to cache locally)",
                    fullContent = "",
                    source = LibrarySource.TERMUX_SYNC
                )
            }
            .toList()
        _termuxSyncedFiles.value = parsed
        reloadIndex(disabledFileNames)
    }

    suspend fun ingestTermuxDocumentContent(
        fileName: String,
        content: String,
        disabledFileNames: Set<String>
    ) = withContext(Dispatchers.IO) {
        val target = File(libraryDir, fileName)
        target.writeText(content, Charsets.UTF_8)
        reloadIndex(disabledFileNames)
    }

    suspend fun syncTermuxLibraryContents(
        contentsSection: String,
        disabledFileNames: Set<String>
    ) = withContext(Dispatchers.IO) {
        var updatedAny = false
        contentsSection.lineSequence()
            .map { it.trim() }
            .filter { it.contains("|") }
            .forEach { line ->
                val fileName = line.substringBefore("|").trim()
                val b64 = line.substringAfter("|").trim()
                if (fileName.isNotBlank() && b64.isNotBlank()) {
                    val decoded = runCatching {
                        String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
                    }.getOrNull()
                    if (decoded != null) {
                        File(libraryDir, fileName).writeText(decoded, Charsets.UTF_8)
                        updatedAny = true
                    }
                }
            }
        if (updatedAny) {
            reloadIndex(disabledFileNames)
        }
    }

    fun queryExcerpts(query: String): List<RetrievedExcerpt> {
        val enabledIds = _documents.value.filter { it.isEnabled }.map { it.id }.toSet()
        return LibraryIndexer.retrieveTopExcerpts(
            query = query,
            chunks = _chunks.value,
            enabledDocIds = enabledIds
        )
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(nameIdx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
