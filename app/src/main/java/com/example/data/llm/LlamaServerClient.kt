package com.example.data.llm

import com.example.model.JarvisSettings
import com.example.model.RetrievedExcerpt
import com.example.model.ServerHealthState
import com.example.model.ServerStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LlmInferenceResult(
    val success: Boolean,
    val content: String,
    val latencyMs: Long,
    val errorMessage: String? = null
)

class LlamaServerClient {

    private val healthClient = OkHttpClient.Builder()
        .connectTimeout(1800, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private val inferenceClient = OkHttpClient.Builder()
        .connectTimeout(3000, TimeUnit.MILLISECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkHealth(settings: JarvisSettings): ServerHealthState = withContext(Dispatchers.IO) {
        val url = "http://${settings.host}:${settings.port}/health"
        val startMs = System.currentTimeMillis()
        try {
            val request = Request.Builder().url(url).get().build()
            healthClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startMs
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val statusStr = json?.optString("status", "ok") ?: "ok"
                    val idle = json?.optInt("slots_idle", 1) ?: 1
                    val processing = json?.optInt("slots_processing", 0) ?: 0
                    val status = when (statusStr.lowercase()) {
                        "ok" -> ServerStatus.ONLINE
                        "loading model" -> ServerStatus.STARTING
                        else -> ServerStatus.ONLINE
                    }
                    ServerHealthState(
                        status = status,
                        latencyMs = latency,
                        activeModelPath = settings.activeModelPath,
                        slotsIdle = idle,
                        slotsProcessing = processing,
                        lastCheckedMs = System.currentTimeMillis(),
                        statusMessage = "llama-server $statusStr (${latency}ms)"
                    )
                } else if (response.code == 503) {
                    ServerHealthState(
                        status = ServerStatus.STARTING,
                        latencyMs = latency,
                        activeModelPath = settings.activeModelPath,
                        lastCheckedMs = System.currentTimeMillis(),
                        statusMessage = "Model loading (HTTP 503)"
                    )
                } else {
                    ServerHealthState(
                        status = ServerStatus.ERROR,
                        latencyMs = latency,
                        activeModelPath = settings.activeModelPath,
                        lastCheckedMs = System.currentTimeMillis(),
                        statusMessage = "HTTP ${response.code}: ${body.take(100)}"
                    )
                }
            }
        } catch (e: Exception) {
            ServerHealthState(
                status = ServerStatus.OFFLINE,
                latencyMs = null,
                activeModelPath = settings.activeModelPath,
                lastCheckedMs = System.currentTimeMillis(),
                statusMessage = "Offline on ${settings.host}:${settings.port} (${e.javaClass.simpleName})"
            )
        }
    }

    suspend fun chatCompletion(
        settings: JarvisSettings,
        userMessage: String,
        historyPairs: List<Pair<String, String>>,
        retrievedExcerpts: List<RetrievedExcerpt>
    ): LlmInferenceResult = withContext(Dispatchers.IO) {
        val url = "http://${settings.host}:${settings.port}/v1/chat/completions"
        val startMs = System.currentTimeMillis()

        val systemPrompt = buildSystemPrompt(
            settings = settings,
            retrievedExcerpts = retrievedExcerpts
        )

        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            historyPairs.takeLast(6).forEach { (role, text) ->
                put(JSONObject().put("role", role).put("content", text))
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }

        val payload = JSONObject().apply {
            put("model", settings.activeModelPath.substringAfterLast('/'))
            put("messages", messagesArray)
            put("temperature", settings.temperature.toDouble())
            put("max_tokens", settings.maxTokens)
            put("stream", false)
        }

        try {
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            inferenceClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startMs
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext LlmInferenceResult(
                        success = false,
                        content = "",
                        latencyMs = latency,
                        errorMessage = "llama-server HTTP ${response.code}: ${rawBody.take(180)}"
                    )
                }
                val json = JSONObject(rawBody)
                val choices = json.optJSONArray("choices")
                val messageContent = choices
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    ?.trim()
                    .orEmpty()

                if (messageContent.isBlank()) {
                    LlmInferenceResult(
                        success = false,
                        content = "",
                        latencyMs = latency,
                        errorMessage = "Empty completion returned by llama-server"
                    )
                } else {
                    LlmInferenceResult(
                        success = true,
                        content = messageContent,
                        latencyMs = latency
                    )
                }
            }
        } catch (e: Exception) {
            LlmInferenceResult(
                success = false,
                content = "",
                latencyMs = System.currentTimeMillis() - startMs,
                errorMessage = "Failed to reach llama-server at ${settings.host}:${settings.port}: ${e.localizedMessage}"
            )
        }
    }

    fun buildSystemPrompt(
        settings: JarvisSettings,
        retrievedExcerpts: List<RetrievedExcerpt>
    ): String {
        return buildString {
            appendLine("You are Jarvis OS Hub, a concise, accurate local assistant running on Qwen 1.5B inside Termux.")
            appendLine("You understand both Arabic and English seamlessly and reply in the user's language.")
            if (settings.voiceConciseMode) {
                appendLine("VOICE CONCISE MODE: Keep spoken answers under 2-3 short, crisp sentences without markdown clutter unless returning a JSON tool command.")
            }
            appendLine("TOOL CALLING PROTOCOL: If the user asks you to run a Termux shell action, check device telemetry, or invoke a local script, respond with ONLY a JSON object:")
            appendLine("""{"action": "run_command", "cmd": "<shell_command>", "reason": "<short_reason>"}""")
            if (retrievedExcerpts.isNotEmpty()) {
                appendLine()
                if (settings.strictLibraryGrounding) {
                    appendLine("STRICT LIBRARY GROUNDING ENABLED: Answer ONLY using the verified excerpts below. If the answer is not in the excerpts, explicitly state that it is missing from the library.")
                } else {
                    appendLine("LIBRARY CONTEXT (Prioritize these verified local library excerpts when relevant, then supplement with general capability):")
                }
                retrievedExcerpts.forEachIndexed { index, excerpt ->
                    appendLine("[Source ${index + 1}: ${excerpt.docName}]")
                    appendLine(excerpt.text)
                }
            } else if (settings.strictLibraryGrounding) {
                appendLine("STRICT LIBRARY GROUNDING ENABLED: No matching library documents were found for this query. Inform the user that no relevant library document is enabled or matched.")
            }
        }.trim()
    }
}
