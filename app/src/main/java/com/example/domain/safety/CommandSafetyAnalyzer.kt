package com.example.domain.safety

import com.example.model.SafetyRiskLevel
import com.example.model.ToolCallPayload
import com.squareup.moshi.Moshi

data class SafetyAssessment(
    val riskLevel: SafetyRiskLevel,
    val matchedRule: String
)

object CommandSafetyAnalyzer {

    private val moshi: Moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter(Map::class.java)

    private val destructivePatterns = listOf(
        Regex("\\brm\\s+-[a-zA-Z]*r[a-zA-Z]*f?\\s+(/|/\\*|~|\\\$HOME)(?=\\s|$)"),
        Regex("\\brm\\s+-[a-zA-Z]*f[a-zA-Z]*r\\s+(/|/\\*|~|\\\$HOME)(?=\\s|$)"),
        Regex("""\bmkfs(\.[a-z0-9]+)?\b"""),
        Regex("""\bdd\s+.*\bof=/dev/"""),
        Regex(""":\(\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;"""),
        Regex("""\bchmod\s+-R\s+777\s+/"""),
        Regex("""\b(reboot|shutdown|poweroff)\b""")
    )

    private val allowlistedPrefixes = listOf(
        "ls", "pwd", "date", "uptime", "whoami", "uname",
        "df ", "free", "ps ", "pgrep ", "head ", "tail ", "cat ",
        "echo ", "wc ", "which ", "command -v ",
        "termux-battery-status", "termux-wifi-connectioninfo",
        "termux-tts-speak", "termux-volume", "termux-toast",
        "ffmpeg -version", "python3 --version", "node --version",
        "node jarvis.js", "node ~/jarvis/jarvis.js",
        "curl -s http://127.0.0.1:8080/health"
    )

    private val sensitiveTokens = listOf(
        "rm ", "mv ", "cp ", "chmod ", "chown ", "kill", "pkill",
        "pkg ", "apt ", "pip ", "npm ", "curl ", "wget ", "aria2c ",
        "llama-server", "nohup ", "> ", ">> ", "| sh", "| bash", "&&", ";"
    )

    fun extractToolCall(rawResponse: String): ToolCallPayload? {
        val candidates = mutableListOf<String>()

        // 1. Check fenced ```json ... ``` blocks first
        val fenceRegex = Regex("""```(?:json)?\s*(\{[\s\S]*?\})\s*```""", RegexOption.IGNORE_CASE)
        fenceRegex.findAll(rawResponse).forEach { match ->
            candidates.add(match.groupValues[1])
        }

        // 2. Fallback: find outermost JSON object containing "action"
        if (candidates.isEmpty()) {
            val trimmed = rawResponse.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                candidates.add(trimmed)
            } else {
                val inlineRegex = Regex("""\{[^{}]*"action"\s*:[^{}]*\}""")
                inlineRegex.findAll(rawResponse).forEach { candidates.add(it.value) }
            }
        }

        for (candidate in candidates) {
            try {
                val parsed = mapAdapter.fromJson(candidate) ?: continue
                val action = (parsed["action"] as? String)?.trim().orEmpty()
                val cmd = ((parsed["cmd"] ?: parsed["command"]) as? String)?.trim().orEmpty()
                val reason = (parsed["reason"] as? String)?.trim()?.takeIf { it.isNotBlank() }
                if (action.isNotBlank() && cmd.isNotBlank()) {
                    return ToolCallPayload(action = action, cmd = cmd, reason = reason)
                }
            } catch (_: Exception) {
                // Continue trying remaining candidates
            }
        }
        return null
    }

    fun assessCommand(command: String): SafetyAssessment {
        val normalized = command.trim()
        if (normalized.isEmpty()) {
            return SafetyAssessment(SafetyRiskLevel.BLOCKED_DESTRUCTIVE, "Empty command rejected")
        }

        for (pattern in destructivePatterns) {
            if (pattern.containsMatchIn(normalized)) {
                return SafetyAssessment(
                    riskLevel = SafetyRiskLevel.BLOCKED_DESTRUCTIVE,
                    matchedRule = "Matched destructive pattern: ${pattern.pattern}"
                )
            }
        }

        val lower = normalized.lowercase()
        val hasChainingOrMutation = sensitiveTokens.any { lower.contains(it) }
        val matchesAllowlist = allowlistedPrefixes.any { prefix ->
            lower == prefix.trim() || lower.startsWith(prefix)
        }

        return if (matchesAllowlist && !hasChainingOrMutation) {
            SafetyAssessment(
                riskLevel = SafetyRiskLevel.SAFE_ALLOWLISTED,
                matchedRule = "Read-only / approved Termux inspection command"
            )
        } else {
            SafetyAssessment(
                riskLevel = SafetyRiskLevel.REQUIRES_CONFIRMATION,
                matchedRule = "Requires explicit user confirmation before execution"
            )
        }
    }
}
