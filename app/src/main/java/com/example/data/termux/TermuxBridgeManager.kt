package com.example.data.termux

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.core.content.ContextCompat
import java.util.UUID

data class TermuxDispatchOutcome(
    val executionId: String,
    val dispatched: Boolean,
    val usedForegroundFallback: Boolean = false,
    val message: String
)

data class TermuxBridgePermissionStatus(
    val termuxInstalled: Boolean,
    val termuxApiInstalled: Boolean,
    val runCommandPermissionGranted: Boolean
) {
    val isReadyToDispatch: Boolean
        get() = termuxInstalled && runCommandPermissionGranted
}

/**
 * Manages Android <-> Termux integration via explicit `com.termux.RUN_COMMAND` Intents,
 * permission/installation verification, bash execution with output capture, foreground fallback,
 * and idempotent bootstrapping of `~/jarvis/{library,tools,tmp}` and `~/jarvis/bridge.sh`.
 */
class TermuxBridgeManager(private val context: Context) {

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_API_PACKAGE = "com.termux.api"
        const val TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService"
        const val TERMUX_ACTIVITY = "com.termux.app.TermuxActivity"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"

        // Official Termux RUN_COMMAND Intent Extras
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_COMMAND_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_RUN_IN_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
        const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

        const val DEFAULT_BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
        const val DEFAULT_JARVIS_HOME = "/data/data/com.termux/files/home/jarvis"
    }

    fun isTermuxInstalled(): Boolean = isPackageInstalled(TERMUX_PACKAGE)

    fun isTermuxApiInstalled(): Boolean = isPackageInstalled(TERMUX_API_PACKAGE)

    fun hasRunCommandPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun checkBridgeReadiness(): TermuxBridgePermissionStatus {
        return TermuxBridgePermissionStatus(
            termuxInstalled = isTermuxInstalled(),
            termuxApiInstalled = isTermuxApiInstalled(),
            runCommandPermissionGranted = hasRunCommandPermission()
        )
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Constructs the explicit `Intent` targeting Termux `RunCommandService` (`com.termux.RUN_COMMAND`).
     */
    fun buildRunCommandIntent(
        shellCommand: String,
        workingDir: String = DEFAULT_JARVIS_HOME,
        runInBackground: Boolean = true,
        captureToOutputLog: Boolean = true,
        jarvisHome: String = DEFAULT_JARVIS_HOME,
        executionId: String = UUID.randomUUID().toString(),
        pendingIntent: PendingIntent? = createResultPendingIntent(executionId)
    ): Intent {
        val finalScript = if (captureToOutputLog) {
            "mkdir -p \"$jarvisHome/tmp\" && ( $shellCommand ) 2>&1 | tee \"$jarvisHome/tmp/last_output.log\""
        } else {
            shellCommand
        }

        return Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PACKAGE, TERMUX_RUN_SERVICE)
            putExtra(EXTRA_COMMAND_PATH, DEFAULT_BASH_PATH)
            putExtra(EXTRA_COMMAND_ARGUMENTS, arrayOf("-lc", finalScript))
            putExtra(EXTRA_WORKDIR, workingDir)
            putExtra(EXTRA_RUN_IN_BACKGROUND, runInBackground)
            if (!runInBackground) {
                putExtra(EXTRA_SESSION_ACTION, "0")
            }
            if (pendingIntent != null) {
                putExtra(EXTRA_PENDING_INTENT, pendingIntent)
            }
        }
    }

    private fun createResultPendingIntent(executionId: String): PendingIntent {
        val resultIntent = Intent(context, TermuxResultReceiver::class.java).apply {
            action = TermuxResultReceiver.ACTION_TERMUX_RESULT
            putExtra(TermuxResultReceiver.EXTRA_EXECUTION_ID, executionId)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            executionId.hashCode(),
            resultIntent,
            pendingFlags
        )
    }

    /**
     * Executes a bash command inside Termux via `RunCommandService`, with automatic fallback
     * to bringing Termux to foreground if Android restricts background service starts.
     */
    fun executeBashCommand(
        shellCommand: String,
        workingDir: String = DEFAULT_JARVIS_HOME,
        runInBackground: Boolean = true,
        captureToOutputLog: Boolean = true,
        jarvisHome: String = DEFAULT_JARVIS_HOME,
        executionId: String = UUID.randomUUID().toString()
    ): TermuxDispatchOutcome {
        val readiness = checkBridgeReadiness()
        if (!readiness.termuxInstalled) {
            return TermuxDispatchOutcome(
                executionId = executionId,
                dispatched = false,
                message = "Termux (com.termux) is not installed on this device."
            )
        }

        val intent = buildRunCommandIntent(
            shellCommand = shellCommand,
            workingDir = workingDir,
            runInBackground = runInBackground,
            captureToOutputLog = captureToOutputLog,
            jarvisHome = jarvisHome,
            executionId = executionId
        )

        return try {
            context.startService(intent)
            TermuxDispatchOutcome(
                executionId = executionId,
                dispatched = true,
                usedForegroundFallback = false,
                message = "Dispatched to Termux RunCommandService"
            )
        } catch (bgException: Exception) {
            // Android 12+ background start restriction fallback: launch Termux Activity and retry
            val launchedTermux = launchTermuxActivity()
            if (launchedTermux) {
                try {
                    val fgIntent = Intent(intent).apply {
                        putExtra(EXTRA_RUN_IN_BACKGROUND, false)
                        putExtra(EXTRA_SESSION_ACTION, "0")
                    }
                    context.startService(fgIntent)
                    TermuxDispatchOutcome(
                        executionId = executionId,
                        dispatched = true,
                        usedForegroundFallback = true,
                        message = "Background start restricted; launched Termux foreground fallback"
                    )
                } catch (fgException: Exception) {
                    TermuxDispatchOutcome(
                        executionId = executionId,
                        dispatched = false,
                        usedForegroundFallback = true,
                        message = "Termux fallback failed: ${fgException.localizedMessage ?: bgException.localizedMessage}"
                    )
                }
            } else {
                TermuxDispatchOutcome(
                    executionId = executionId,
                    dispatched = false,
                    message = "Failed to start Termux service: ${bgException.localizedMessage}"
                )
            }
        }
    }

    /**
     * Ensures `~/jarvis/library`, `~/jarvis/tools`, `~/jarvis/tmp`, and `~/jarvis/bridge.sh`
     * are created via Termux shell execution without modifying existing `jarvis.js` or `speak_patch.js`.
     */
    fun bootstrap(
        jarvisHome: String = DEFAULT_JARVIS_HOME,
        executionId: String = UUID.randomUUID().toString()
    ): TermuxDispatchOutcome {
        return executeBashCommand(
            shellCommand = buildBootstrapCommand(jarvisHome),
            workingDir = "/data/data/com.termux/files/home",
            runInBackground = true,
            captureToOutputLog = false,
            jarvisHome = jarvisHome,
            executionId = executionId
        )
    }

    fun autoBootstrapJarvisWorkspace(
        jarvisHome: String = DEFAULT_JARVIS_HOME,
        executionId: String = UUID.randomUUID().toString()
    ): TermuxDispatchOutcome = bootstrap(jarvisHome = jarvisHome, executionId = executionId)

    fun launchTermuxActivity(): Boolean {
        return try {
            val launchIntent = Intent().apply {
                component = ComponentName(TERMUX_PACKAGE, TERMUX_ACTIVITY)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            val fallback = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true
            } else false
        }
    }

    fun buildStartLlamaServerCommand(
        llamaBinPath: String,
        modelPath: String,
        jarvisHome: String,
        port: Int = 8080
    ): String {
        return "mkdir -p \"$jarvisHome/tmp\" && nohup \"$llamaBinPath\" -m \"$modelPath\" --host 127.0.0.1 --port $port -c 2048 > \"$jarvisHome/llama.log\" 2>&1 < /dev/null &"
    }

    fun buildStopLlamaServerCommand(): String = "pkill -f llama-server || true"

    fun buildPushTextFileCommand(
        targetPath: String,
        content: String
    ): String {
        val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val parentDir = targetPath.substringBeforeLast('/')
        return "mkdir -p \"$parentDir\" && echo '$encoded' | base64 -d > \"$targetPath\""
    }

    fun buildPushBinaryBase64Command(
        targetPath: String,
        bytes: ByteArray
    ): String {
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val parentDir = targetPath.substringBeforeLast('/')
        return "mkdir -p \"$parentDir\" && echo '$encoded' | base64 -d > \"$targetPath\""
    }

    fun buildBridgeScriptContent(jarvisHome: String = DEFAULT_JARVIS_HOME): String {
        return """
            #!/data/data/com.termux/files/usr/bin/bash
            # JARVIS_BRIDGE_VERSION=2
            set -e
            JARVIS_HOME="${'$'}{JARVIS_HOME:-$jarvisHome}"
            mkdir -p "${'$'}JARVIS_HOME/library" "${'$'}JARVIS_HOME/tools" "${'$'}JARVIS_HOME/tmp"

            case "${'$'}1" in
              health)
                curl -sS http://127.0.0.1:8080/health || echo '{"status":"offline"}'
                ;;
              start-server)
                MODEL="${'$'}{2:-/data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf}"
                PORT="${'$'}{3:-8080}"
                BIN="/data/data/com.termux/files/home/llama.cpp/build/bin/llama-server"
                nohup "${'$'}BIN" -m "${'$'}MODEL" --host 127.0.0.1 --port "${'$'}PORT" -c 2048 > "${'$'}JARVIS_HOME/llama.log" 2>&1 < /dev/null &
                echo "Started llama-server on port ${'$'}PORT"
                ;;
              stop-server)
                pkill -f llama-server || true
                echo "Stopped llama-server"
                ;;
              run)
                shift
                ( eval "${'$'}*" ) 2>&1 | tee "${'$'}JARVIS_HOME/tmp/last_output.log"
                ;;
              speak)
                LANG_CODE="${'$'}{2:-en}"
                shift 2 || true
                if command -v termux-tts-speak >/dev/null 2>&1; then
                  termux-tts-speak -l "${'$'}LANG_CODE" "${'$'}*"
                else
                  echo "termux-tts-speak not installed" >&2
                  exit 1
                fi
                ;;
              stt)
                IN_M4A="${'$'}2"
                OUT_WAV="${'$'}{3:-${'$'}JARVIS_HOME/tmp/voice_in.wav}"
                ffmpeg -y -i "${'$'}IN_M4A" -ac 1 -ar 16000 -c:a pcm_s16le "${'$'}OUT_WAV" >/dev/null 2>&1
                WHISPER_BIN="/data/data/com.termux/files/home/whisper.cpp/build/bin/whisper-cli"
                WHISPER_MODEL="/data/data/com.termux/files/home/whisper.cpp/models/ggml-base.bin"
                if [ -x "${'$'}WHISPER_BIN" ]; then
                  "${'$'}WHISPER_BIN" -m "${'$'}WHISPER_MODEL" -l ar -nt -f "${'$'}OUT_WAV"
                else
                  whisper-cli -m "${'$'}WHISPER_MODEL" -l ar -nt -f "${'$'}OUT_WAV"
                fi
                ;;
              *)
                echo "Jarvis OS Hub bridge.sh v2 (usage: health|start-server|stop-server|run|speak|stt)"
                ;;
            esac
        """.trimIndent() + "\n"
    }

    fun buildBootstrapCommand(jarvisHome: String = DEFAULT_JARVIS_HOME): String {
        val bridgeContent = buildBridgeScriptContent(jarvisHome)
        val encoded = Base64.encodeToString(bridgeContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return """
            mkdir -p "$jarvisHome/tools" "$jarvisHome/library" "$jarvisHome/tmp"
            if [ ! -f "$jarvisHome/bridge.sh" ] || ! grep -q "JARVIS_BRIDGE_VERSION=2" "$jarvisHome/bridge.sh" 2>/dev/null; then
              echo '$encoded' | base64 -d > "$jarvisHome/bridge.sh"
              chmod +x "$jarvisHome/bridge.sh"
              echo "bridge_bootstrapped=UPDATED"
            else
              chmod +x "$jarvisHome/bridge.sh" 2>/dev/null || true
              echo "bridge_bootstrapped=OK"
            fi
        """.trimIndent()
    }

    fun buildWorkspaceProbeCommand(jarvisHome: String): String {
        val bootstrap = buildBootstrapCommand(jarvisHome)
        return """
            $bootstrap
            echo "===TOOLS_DIR==="
            ls -1 "$jarvisHome/tools" 2>/dev/null || true
            echo "===COMMANDS_CONF==="
            cat "$jarvisHome/commands.conf" 2>/dev/null || true
            echo "===MODELS==="
            stat -c '%s %n' /data/data/com.termux/files/home/llama.cpp/models/*.gguf 2>/dev/null || true
            echo "===LIBRARY==="
            stat -c '%s %n' "$jarvisHome/library/"* 2>/dev/null || true
            echo "===LIBRARY_CONTENTS==="
            for f in "$jarvisHome/library/"*.txt "$jarvisHome/library/"*.md "$jarvisHome/library/"*.json "$jarvisHome/library/"*.csv; do
              [ -f "${'$'}f" ] || continue
              sz=$(stat -c '%s' "${'$'}f" 2>/dev/null || echo 0)
              if [ "${'$'}sz" -le 49152 ]; then
                b64=$(base64 -w 0 "${'$'}f" 2>/dev/null || base64 "${'$'}f" | tr -d '\n')
                echo "$(basename "${'$'}f")|${'$'}b64"
              fi
            done
            echo "===CHECKS==="
            echo "allow_external_apps=$(grep -qsE '^[[:space:]]*allow-external-apps[[:space:]]*=[[:space:]]*true' ~/.termux/termux.properties && echo READY || echo MISSING)"
            echo "library_dir=$([ -d "$jarvisHome/library" ] && echo READY || echo MISSING)"
            echo "bridge_sh=$([ -x "$jarvisHome/bridge.sh" ] && echo READY || echo MISSING)"
            echo "ffmpeg=$(command -v ffmpeg >/dev/null 2>&1 && echo READY || echo MISSING)"
            echo "python3=$(command -v python3 >/dev/null 2>&1 && echo READY || echo MISSING)"
            echo "whisper=$( (command -v whisper-cli >/dev/null 2>&1 || [ -x /data/data/com.termux/files/home/whisper.cpp/build/bin/whisper-cli ]) && echo READY || echo MISSING)"
            echo "termux_tts=$(command -v termux-tts-speak >/dev/null 2>&1 && echo READY || echo MISSING)"
            echo "termux_api=$(command -v termux-battery-status >/dev/null 2>&1 && echo READY || echo MISSING)"
            echo "llama_server=$([ -x /data/data/com.termux/files/home/llama.cpp/build/bin/llama-server ] && echo READY || echo MISSING)"
            echo "jarvis_js=$([ -f "$jarvisHome/jarvis.js" ] && echo READY || echo MISSING)"
            echo "speak_patch_js=$([ -f "$jarvisHome/speak_patch.js" ] && echo READY || echo MISSING)"
            echo "===LLAMA_LOG==="
            tail -n 25 "$jarvisHome/llama.log" 2>/dev/null || true
            echo "===LAST_OUTPUT==="
            tail -n 40 "$jarvisHome/tmp/last_output.log" 2>/dev/null || true
        """.trimIndent()
    }

    fun buildDownloadProgressProbeCommand(targetPath: String): String {
        return """
            sz=$(stat -c '%s' "$targetPath" 2>/dev/null || stat -c '%s' "${targetPath}.aria2" 2>/dev/null || echo 0)
            running=$(pgrep -f "aria2c|curl|wget" >/dev/null 2>&1 && echo 1 || echo 0)
            echo "DL_PROBE|${'$'}sz|${'$'}running|$targetPath"
        """.trimIndent()
    }
}
