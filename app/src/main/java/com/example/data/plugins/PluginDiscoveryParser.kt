package com.example.data.plugins

import com.example.model.LocalModelInfo
import com.example.model.PluginSource
import com.example.model.PluginTool
import java.util.Locale

object PluginDiscoveryParser {

    fun defaultBuiltinTools(jarvisHome: String): List<PluginTool> = listOf(
        PluginTool(
            id = "builtin_jarvis_js",
            name = "Run jarvis.js",
            description = "Execute existing jarvis.js entrypoint in $jarvisHome without modifying it",
            command = "node $jarvisHome/jarvis.js",
            source = PluginSource.BUILTIN,
            workingDir = jarvisHome,
            requiresConfirmation = false,
            category = "Jarvis Core"
        ),
        PluginTool(
            id = "builtin_battery",
            name = "Battery Status",
            description = "Query device power & charging telemetry via Termux:API",
            command = "termux-battery-status",
            source = PluginSource.BUILTIN,
            workingDir = jarvisHome,
            requiresConfirmation = false,
            category = "Telemetry"
        ),
        PluginTool(
            id = "builtin_wifi",
            name = "Wi-Fi Info",
            description = "Inspect current SSID, link speed, and IP via Termux:API",
            command = "termux-wifi-connectioninfo",
            source = PluginSource.BUILTIN,
            workingDir = jarvisHome,
            requiresConfirmation = false,
            category = "Telemetry"
        ),
        PluginTool(
            id = "builtin_tail_log",
            name = "Tail llama.log",
            description = "Read last 40 lines from $jarvisHome/llama.log",
            command = "tail -n 40 $jarvisHome/llama.log",
            source = PluginSource.BUILTIN,
            workingDir = jarvisHome,
            requiresConfirmation = false,
            category = "Diagnostics"
        )
    )

    /**
     * Parses files discovered in ~/jarvis/tools/ (e.g. `ls -1 ~/jarvis/tools`)
     * into interactive PluginTool chips without hardcoding individual tool names.
     */
    fun parseToolsDirectoryListing(listingOutput: String, jarvisHome: String): List<PluginTool> {
        val toolsDir = "$jarvisHome/tools"
        return listingOutput
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("total ") && !it.startsWith(".") }
            .mapNotNull { fileName ->
                val cleanName = fileName.substringAfterLast('/').trim()
                if (cleanName.isBlank()) return@mapNotNull null
                val runner = when {
                    cleanName.endsWith(".py") -> "python3 $toolsDir/$cleanName"
                    cleanName.endsWith(".js") -> "node $toolsDir/$cleanName"
                    cleanName.endsWith(".sh") -> "bash $toolsDir/$cleanName"
                    else -> "$toolsDir/$cleanName"
                }
                val displayName = cleanName
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                PluginTool(
                    id = "tool_${cleanName}",
                    name = displayName,
                    description = "Discovered script in ~/jarvis/tools/$cleanName",
                    command = runner,
                    source = PluginSource.TOOLS_DIR,
                    workingDir = jarvisHome,
                    requiresConfirmation = true,
                    category = "Tools Dir"
                )
            }
            .toList()
    }

    /**
     * Parses ~/jarvis/commands.conf lines.
     * Supports:
     *   name|command|category|confirm(true/false)|description
     *   or key=command
     */
    fun parseCommandsConf(confContent: String, jarvisHome: String): List<PluginTool> {
        return confContent
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapIndexedNotNull { idx, line ->
                if (line.contains("|")) {
                    val parts = line.split("|").map { it.trim() }
                    if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                        PluginTool(
                            id = "conf_${idx}_${parts[0]}",
                            name = parts[0],
                            command = parts[1],
                            category = parts.getOrNull(2)?.ifBlank { "Custom" } ?: "Custom",
                            requiresConfirmation = parts.getOrNull(3)?.equals("true", ignoreCase = true) ?: true,
                            description = parts.getOrNull(4)?.ifBlank { parts[1] } ?: "From commands.conf",
                            source = PluginSource.COMMANDS_CONF,
                            workingDir = jarvisHome
                        )
                    } else null
                } else if (line.contains("=")) {
                    val key = line.substringBefore("=").trim()
                    val cmd = line.substringAfter("=").trim()
                    if (key.isNotBlank() && cmd.isNotBlank()) {
                        PluginTool(
                            id = "conf_${idx}_$key",
                            name = key,
                            command = cmd,
                            description = "From commands.conf: $cmd",
                            source = PluginSource.COMMANDS_CONF,
                            workingDir = jarvisHome,
                            requiresConfirmation = true,
                            category = "Custom"
                        )
                    } else null
                } else null
            }
            .toList()
    }

    /**
     * Parses output of `stat -c '%s %n'` or `ls -la` for GGUF files in ~/llama.cpp/models/
     */
    fun parseModelListing(listingOutput: String, activeModelPath: String): List<LocalModelInfo> {
        return listingOutput
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && (it.endsWith(".gguf", ignoreCase = true) || it.endsWith(".bin", ignoreCase = true)) }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"), limit = 2)
                val (sizeBytes, path) = if (parts.size == 2 && parts[0].toLongOrNull() != null) {
                    parts[0].toLong() to parts[1].trim()
                } else {
                    0L to line
                }
                val fileName = path.substringAfterLast('/')
                val quantMatch = Regex("""(Q[0-9]_[A-Z0-9_]+|f16|f32|int4|int8)""", RegexOption.IGNORE_CASE)
                    .find(fileName)?.value?.uppercase(Locale.US) ?: "GGUF"
                LocalModelInfo(
                    name = fileName,
                    path = path,
                    sizeBytes = sizeBytes,
                    sizeFormatted = formatBytes(sizeBytes),
                    isActive = path == activeModelPath,
                    quantizationHint = quantMatch
                )
            }
            .toList()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
