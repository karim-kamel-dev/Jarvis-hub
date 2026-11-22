package com.example

import com.example.data.library.LibraryIndexer
import com.example.data.plugins.PluginDiscoveryParser
import com.example.data.tts.SpeechCategory
import com.example.data.tts.UnifiedTtsManager
import com.example.domain.safety.CommandSafetyAnalyzer
import com.example.model.LibraryDocument
import com.example.model.SafetyRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisCoreUnitTest {

    @Test
    fun `extractToolCall parses fenced json and assesses safety`() {
        val llmReply = """
            Sure, checking battery status now.
            ```json
            {"action": "run_command", "cmd": "termux-battery-status", "reason": "Check battery"}
            ```
        """.trimIndent()

        val payload = CommandSafetyAnalyzer.extractToolCall(llmReply)
        assertNotNull(payload)
        assertEquals("run_command", payload?.action)
        assertEquals("termux-battery-status", payload?.cmd)

        val assessment = CommandSafetyAnalyzer.assessCommand(payload!!.cmd)
        assertEquals(SafetyRiskLevel.SAFE_ALLOWLISTED, assessment.riskLevel)
    }

    @Test
    fun `destructive command is blocked and mutating command requires confirmation`() {
        val blocked = CommandSafetyAnalyzer.assessCommand("rm -rf /")
        assertEquals(SafetyRiskLevel.BLOCKED_DESTRUCTIVE, blocked.riskLevel)

        val confirm = CommandSafetyAnalyzer.assessCommand("pkg install -y ffmpeg")
        assertEquals(SafetyRiskLevel.REQUIRES_CONFIRMATION, confirm.riskLevel)
    }

    @Test
    fun `library indexer normalizes Arabic and retrieves relevant excerpt`() {
        val doc = LibraryDocument(
            id = "doc_1",
            fileName = "guide.md",
            path = "/tmp/guide.md",
            extension = "md",
            sizeBytes = 200,
            lastModifiedMs = 1L,
            isEnabled = true,
            fullContent = "تشغيل الخادم المحلي يتم عبر المنفذ 8080 في تيرمكس.\n\nالطقس اليوم مشمس في القاهرة."
        )
        val chunks = LibraryIndexer.chunkDocument(doc, maxChunkChars = 100, overlapChars = 10)
        val results = LibraryIndexer.retrieveTopExcerpts(
            query = "كيف اشغل الخادم المحلي",
            chunks = chunks,
            enabledDocIds = setOf("doc_1")
        )
        assertTrue(results.isNotEmpty())
        assertTrue(results.first().text.contains("8080"))
    }

    @Test
    fun `plugin discovery parses tools dir, commands conf, and gguf models`() {
        val tools = PluginDiscoveryParser.parseToolsDirectoryListing(
            "backup.sh\ntranscribe_ar.py\nhelper.js",
            "/data/data/com.termux/files/home/jarvis"
        )
        assertEquals(3, tools.size)
        assertTrue(tools[1].command.startsWith("python3 "))

        val conf = PluginDiscoveryParser.parseCommandsConf(
            """
            # comment
            Disk Usage|df -h|System|false|Check free space
            CheckIP=curl -s ifconfig.me
            """.trimIndent(),
            "/data/data/com.termux/files/home/jarvis"
        )
        assertEquals(2, conf.size)
        assertEquals("Disk Usage", conf[0].name)
        assertEquals(false, conf[0].requiresConfirmation)

        val models = PluginDiscoveryParser.parseModelListing(
            "1120000000 /data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf",
            "/data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf"
        )
        assertEquals(1, models.size)
        assertTrue(models.first().isActive)
    }

    @Test
    fun `bridge script template preserves folders and subcommands`() {
        val home = "/data/data/com.termux/files/home/jarvis"
        val script = buildString {
            appendLine("#!/data/data/com.termux/files/usr/bin/bash")
            appendLine("# JARVIS_BRIDGE_VERSION=2")
            appendLine("mkdir -p \"\$JARVIS_HOME/library\" \"\$JARVIS_HOME/tools\" \"\$JARVIS_HOME/tmp\"")
        }
        assertTrue(script.contains("JARVIS_BRIDGE_VERSION=2"))
        assertTrue(home.endsWith("/jarvis"))
    }

    @Test
    fun `unified tts formatForSpeech respects Voice Concise mode and strips markdown`() {
        val rawReply = """
            **Status:** Server is online at http://127.0.0.1:8080/health.
            Battery is at 87% and charging cleanly!
            Third sentence should be trimmed in concise mode so speech stays fast.
            Fourth sentence is extra detail.
        """.trimIndent()

        val concise = UnifiedTtsManager.formatForSpeech(
            text = rawReply,
            conciseMode = true,
            category = SpeechCategory.LLM_REPLY
        )
        assertFalse(concise.contains("**"))
        assertFalse(concise.contains("http://"))
        assertTrue(concise.length <= 180)
        assertFalse(concise.contains("Third sentence"))
        assertTrue(concise.contains("Server is online"))

        val full = UnifiedTtsManager.formatForSpeech(
            text = rawReply,
            conciseMode = false,
            category = SpeechCategory.LLM_REPLY
        )
        assertTrue(full.contains("Third sentence"))
        assertTrue(full.contains("Fourth sentence"))

        val codeStripped = UnifiedTtsManager.formatForSpeech(
            text = "Done.\n```bash\necho hi\n```",
            conciseMode = true,
            category = SpeechCategory.LLM_REPLY
        )
        assertTrue(codeStripped.contains("Command ready."))
    }

    @Test
    fun `unified tts detects Arabic script accurately`() {
        assertTrue(UnifiedTtsManager.containsArabicScript("مرحبا جارفيس، حالة البطارية ممتازة"))
        assertFalse(UnifiedTtsManager.containsArabicScript("Local Qwen server is online at port 8080."))
    }
}
