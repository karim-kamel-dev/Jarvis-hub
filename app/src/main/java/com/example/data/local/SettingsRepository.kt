package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.JarvisSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val ACTIVE_MODEL_PATH = stringPreferencesKey("active_model_path")
        val LLAMA_SERVER_BIN = stringPreferencesKey("llama_server_bin")
        val JARVIS_HOME = stringPreferencesKey("jarvis_home")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val VOICE_CONCISE_MODE = booleanPreferencesKey("voice_concise_mode")
        val STRICT_LIBRARY_GROUNDING = booleanPreferencesKey("strict_library_grounding")
        val TTS_MUTED = booleanPreferencesKey("tts_muted")
        val PREFER_TERMUX_TTS = booleanPreferencesKey("prefer_termux_tts")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val WHISPER_CMD = stringPreferencesKey("whisper_cmd")
        val DISABLED_LIB_FILES = stringSetPreferencesKey("disabled_lib_files")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        val defaults = JarvisSettings()
        JarvisSettings(
            host = prefs[Keys.HOST] ?: defaults.host,
            port = prefs[Keys.PORT] ?: defaults.port,
            activeModelPath = prefs[Keys.ACTIVE_MODEL_PATH] ?: defaults.activeModelPath,
            llamaServerBinPath = prefs[Keys.LLAMA_SERVER_BIN] ?: defaults.llamaServerBinPath,
            jarvisHomeDir = prefs[Keys.JARVIS_HOME] ?: defaults.jarvisHomeDir,
            temperature = prefs[Keys.TEMPERATURE] ?: defaults.temperature,
            maxTokens = prefs[Keys.MAX_TOKENS] ?: defaults.maxTokens,
            voiceConciseMode = prefs[Keys.VOICE_CONCISE_MODE] ?: defaults.voiceConciseMode,
            strictLibraryGrounding = prefs[Keys.STRICT_LIBRARY_GROUNDING] ?: defaults.strictLibraryGrounding,
            ttsMuted = prefs[Keys.TTS_MUTED] ?: defaults.ttsMuted,
            preferTermuxTts = prefs[Keys.PREFER_TERMUX_TTS] ?: defaults.preferTermuxTts,
            autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: defaults.autoSpeakResponses,
            whisperCommandTemplate = prefs[Keys.WHISPER_CMD] ?: defaults.whisperCommandTemplate,
            disabledLibraryFiles = prefs[Keys.DISABLED_LIB_FILES] ?: emptySet(),
            darkThemeOverride = prefs[Keys.DARK_THEME] ?: defaults.darkThemeOverride
        )
    }

    suspend fun updateSettings(transform: (JarvisSettings) -> JarvisSettings) {
        context.jarvisDataStore.edit { prefs ->
            val current = JarvisSettings(
                host = prefs[Keys.HOST] ?: "127.0.0.1",
                port = prefs[Keys.PORT] ?: 8080,
                activeModelPath = prefs[Keys.ACTIVE_MODEL_PATH]
                    ?: "/data/data/com.termux/files/home/llama.cpp/models/qwen1.5b.gguf",
                llamaServerBinPath = prefs[Keys.LLAMA_SERVER_BIN]
                    ?: "/data/data/com.termux/files/home/llama.cpp/build/bin/llama-server",
                jarvisHomeDir = prefs[Keys.JARVIS_HOME] ?: "/data/data/com.termux/files/home/jarvis",
                temperature = prefs[Keys.TEMPERATURE] ?: 0.35f,
                maxTokens = prefs[Keys.MAX_TOKENS] ?: 256,
                voiceConciseMode = prefs[Keys.VOICE_CONCISE_MODE] ?: true,
                strictLibraryGrounding = prefs[Keys.STRICT_LIBRARY_GROUNDING] ?: false,
                ttsMuted = prefs[Keys.TTS_MUTED] ?: false,
                preferTermuxTts = prefs[Keys.PREFER_TERMUX_TTS] ?: false,
                autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: true,
                whisperCommandTemplate = prefs[Keys.WHISPER_CMD]
                    ?: "/data/data/com.termux/files/home/whisper.cpp/build/bin/whisper-cli -m /data/data/com.termux/files/home/whisper.cpp/models/ggml-base.bin -l ar -nt -f {wav}",
                disabledLibraryFiles = prefs[Keys.DISABLED_LIB_FILES] ?: emptySet(),
                darkThemeOverride = prefs[Keys.DARK_THEME] ?: true
            )
            val updated = transform(current)
            prefs[Keys.HOST] = updated.host
            prefs[Keys.PORT] = updated.port
            prefs[Keys.ACTIVE_MODEL_PATH] = updated.activeModelPath
            prefs[Keys.LLAMA_SERVER_BIN] = updated.llamaServerBinPath
            prefs[Keys.JARVIS_HOME] = updated.jarvisHomeDir
            prefs[Keys.TEMPERATURE] = updated.temperature
            prefs[Keys.MAX_TOKENS] = updated.maxTokens
            prefs[Keys.VOICE_CONCISE_MODE] = updated.voiceConciseMode
            prefs[Keys.STRICT_LIBRARY_GROUNDING] = updated.strictLibraryGrounding
            prefs[Keys.TTS_MUTED] = updated.ttsMuted
            prefs[Keys.PREFER_TERMUX_TTS] = updated.preferTermuxTts
            prefs[Keys.AUTO_SPEAK] = updated.autoSpeakResponses
            prefs[Keys.WHISPER_CMD] = updated.whisperCommandTemplate
            prefs[Keys.DISABLED_LIB_FILES] = updated.disabledLibraryFiles
            prefs[Keys.DARK_THEME] = updated.darkThemeOverride
        }
    }
}
