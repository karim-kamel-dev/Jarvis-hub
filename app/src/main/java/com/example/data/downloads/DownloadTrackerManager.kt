package com.example.data.downloads

import android.content.Context
import com.example.data.termux.TermuxBridgeManager
import com.example.model.DownloadStatus
import com.example.model.DownloadTaskState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class DownloadTrackerManager(
    context: Context,
    private val termuxBridge: TermuxBridgeManager,
    private val scope: CoroutineScope
) {
    private val downloadDir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val activeJobs = mutableMapOf<String, Job>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _tasks = MutableStateFlow(defaultCatalog())
    val tasks: StateFlow<List<DownloadTaskState>> = _tasks.asStateFlow()

    private fun defaultCatalog(): List<DownloadTaskState> = listOf(
        DownloadTaskState(
            id = "qwen2_5_1_5b_q4",
            title = "Qwen2.5-1.5B-Instruct (Q4_K_M GGUF)",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            destinationPath = File(downloadDir, "qwen2.5-1.5b-instruct-q4_k_m.gguf").absolutePath,
            totalBytes = 1_120_000_000L
        ),
        DownloadTaskState(
            id = "whisper_base_ar",
            title = "Whisper Base GGML (Arabic Offline STT)",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin",
            destinationPath = File(downloadDir, "ggml-base.bin").absolutePath,
            totalBytes = 147_951_465L
        )
    )

    fun addCustomDownload(
        title: String,
        url: String,
        expectedSha256: String = ""
    ) {
        val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "asset_${System.currentTimeMillis()}.bin" }
        val newTask = DownloadTaskState(
            id = "dl_${System.currentTimeMillis()}",
            title = title.ifBlank { fileName },
            url = url.trim(),
            destinationPath = File(downloadDir, fileName).absolutePath,
            sha256Expected = expectedSha256.trim().lowercase()
        )
        _tasks.update { listOf(newTask) + it }
        startOrResumeDirectDownload(newTask.id)
    }

    fun startOrResumeDirectDownload(taskId: String) {
        val task = _tasks.value.find { it.id == taskId } ?: return
        activeJobs[taskId]?.cancel()

        activeJobs[taskId] = scope.launch(Dispatchers.IO) {
            val partFile = File("${task.destinationPath}.part")
            val finalFile = File(task.destinationPath)
            val existingBytes = if (partFile.exists()) partFile.length() else 0L

            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.DOWNLOADING,
                    downloadedBytes = existingBytes,
                    errorMessage = null
                )
            }

            try {
                val requestBuilder = Request.Builder().url(task.url)
                if (existingBytes > 0L) {
                    requestBuilder.addHeader("Range", "bytes=$existingBytes-")
                }
                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        updateTask(taskId) {
                            it.copy(
                                status = DownloadStatus.FAILED,
                                errorMessage = "HTTP ${response.code}: ${response.message}"
                            )
                        }
                        return@launch
                    }

                    val body = response.body ?: error("Empty response body")
                    val isResumed = response.code == 206
                    val startOffset = if (isResumed) existingBytes else 0L
                    val contentLen = body.contentLength()
                    val totalSize = if (contentLen > 0) startOffset + contentLen else task.totalBytes

                    RandomAccessFile(partFile, "rw").use { raf ->
                        raf.seek(startOffset)
                        body.byteStream().use { input ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = startOffset
                            var windowBytes = 0L
                            var lastTickMs = System.currentTimeMillis()

                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                raf.write(buffer, 0, read)
                                downloaded += read
                                windowBytes += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastTickMs
                                if (elapsed >= 350L) {
                                    val speed = (windowBytes * 1000L) / elapsed.coerceAtLeast(1L)
                                    val pct = if (totalSize > 0L) {
                                        ((downloaded * 100L) / totalSize).toInt().coerceIn(0, 100)
                                    } else 0
                                    updateTask(taskId) {
                                        it.copy(
                                            totalBytes = totalSize,
                                            downloadedBytes = downloaded,
                                            speedBytesPerSec = speed,
                                            progressPercent = pct
                                        )
                                    }
                                    windowBytes = 0L
                                    lastTickMs = now
                                }
                            }

                            if (!isActive) {
                                updateTask(taskId) {
                                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
                                }
                                return@launch
                            }

                            // Verify integrity before finalizing
                            updateTask(taskId) {
                                it.copy(
                                    status = DownloadStatus.VERIFYING,
                                    downloadedBytes = downloaded,
                                    totalBytes = downloaded.coerceAtLeast(totalSize),
                                    progressPercent = 100,
                                    speedBytesPerSec = 0L
                                )
                            }
                        }
                    }

                    if (finalFile.exists()) finalFile.delete()
                    partFile.renameTo(finalFile)

                    val actualSha = computeSha256(finalFile)
                    val verified = if (task.sha256Expected.isNotBlank()) {
                        actualSha.equals(task.sha256Expected, ignoreCase = true)
                    } else true

                    updateTask(taskId) {
                        it.copy(
                            status = if (verified) DownloadStatus.COMPLETED else DownloadStatus.FAILED,
                            sha256Actual = actualSha,
                            sha256Verified = verified,
                            errorMessage = if (verified) null else "SHA-256 mismatch! Expected ${task.sha256Expected}, got $actualSha"
                        )
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    updateTask(taskId) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            errorMessage = e.localizedMessage ?: "Download error"
                        )
                    }
                }
            }
        }
    }

    fun pauseDownload(taskId: String) {
        activeJobs[taskId]?.cancel()
        updateTask(taskId) { it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L) }
    }

    fun launchTermuxResumableDownload(taskId: String, targetTermuxDir: String, jarvisHome: String): Boolean {
        val task = _tasks.value.find { it.id == taskId } ?: return false
        val fileName = task.url.substringAfterLast('/').substringBefore('?').ifBlank { "model.gguf" }
        val targetPath = "$targetTermuxDir/$fileName"
        val cmd = """
            mkdir -p "$targetTermuxDir" && \
            if command -v aria2c >/dev/null 2>&1; then \
              aria2c -c -x 4 -s 4 -d "$targetTermuxDir" -o "$fileName" "${task.url}"; \
            else \
              curl -L -C - -o "$targetPath" "${task.url}"; \
            fi && \
            sha256sum "$targetPath"
        """.trimIndent()
        val outcome = termuxBridge.executeBashCommand(
            shellCommand = cmd,
            workingDir = jarvisHome,
            runInBackground = true,
            captureToOutputLog = true,
            jarvisHome = jarvisHome
        )
        updateTask(taskId) {
            it.copy(
                isTermuxAssisted = true,
                destinationPath = targetPath,
                status = if (outcome.dispatched) DownloadStatus.DOWNLOADING else DownloadStatus.FAILED,
                errorMessage = if (outcome.dispatched) null else outcome.message
            )
        }
        return outcome.dispatched
    }

    fun updateTermuxAssistedProgress(targetPath: String, currentBytes: Long, isRunning: Boolean) {
        _tasks.update { list ->
            list.map { task ->
                if (task.destinationPath == targetPath) {
                    val total = task.totalBytes.coerceAtLeast(currentBytes)
                    val pct = if (total > 0L) ((currentBytes * 100L) / total).toInt().coerceIn(0, 100) else 0
                    val nextStatus = when {
                        isRunning -> DownloadStatus.DOWNLOADING
                        currentBytes > 0L && pct >= 99 -> DownloadStatus.COMPLETED
                        currentBytes > 0L -> DownloadStatus.PAUSED
                        else -> task.status
                    }
                    task.copy(
                        downloadedBytes = currentBytes,
                        totalBytes = total,
                        progressPercent = pct,
                        status = nextStatus
                    )
                } else task
            }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTaskState) -> DownloadTaskState) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
