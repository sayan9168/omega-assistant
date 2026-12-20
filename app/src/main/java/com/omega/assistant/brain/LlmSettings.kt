package com.omega.assistant.brain

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Base URL / Model / API key, stored in EncryptedSharedPreferences
 * (androidx.security:security-crypto).
 *
 * The API key is NEVER written to plain SharedPreferences, BuildConfig, logs,
 * or the repository. If encrypted storage is unavailable we keep values in
 * memory for this session only instead of crashing or downgrading security.
 */
class LlmSettings(context: Context) {

    private val appContext = context.applicationContext
    private val memory = mutableMapOf<String, String>()

    private val prefs: SharedPreferences? = try {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (error: Exception) {
        null
    }

    var baseUrl: String
        get() = read(KEY_BASE_URL, DEFAULT_BASE_URL)
        set(value) = write(KEY_BASE_URL, value.trim())

    var model: String
        get() = read(KEY_MODEL, DEFAULT_MODEL)
        set(value) = write(KEY_MODEL, value.trim())

    var apiKey: String
        get() = read(KEY_API_KEY, "")
        set(value) = write(KEY_API_KEY, value.trim())

    /** App-private path to a user-selected MediaPipe `.task` or llama.cpp `.gguf` model. */
    var localModelPath: String
        get() = read(KEY_LOCAL_MODEL_PATH, "")
        set(value) = write(KEY_LOCAL_MODEL_PATH, value)

    /** Source document URI is only a deduplication hint; inference always uses app-private storage. */
    var localModelSourceUri: String
        get() = read(KEY_LOCAL_MODEL_SOURCE_URI, "")
        set(value) = write(KEY_LOCAL_MODEL_SOURCE_URI, value)

    /** Optional video selected by the user for creator share workflows. */
    var creatorMediaUri: String
        get() = read(KEY_CREATOR_MEDIA_URI, "")
        set(value) = write(KEY_CREATOR_MEDIA_URI, value)

    var creatorMediaMime: String
        get() = read(KEY_CREATOR_MEDIA_MIME, "")
        set(value) = write(KEY_CREATOR_MEDIA_MIME, value)

    var creatorMediaName: String
        get() = read(KEY_CREATOR_MEDIA_NAME, "")
        set(value) = write(KEY_CREATOR_MEDIA_NAME, value)

    /** Choose on-device inference instead of the OpenAI-compatible cloud client. */
    var useLocalModel: Boolean
        get() = read(KEY_USE_LOCAL_MODEL, "true").toBooleanStrictOrNull() ?: true
        set(value) = write(KEY_USE_LOCAL_MODEL, value.toString())

    /** Specialist prompt profile; unknown values safely fall back to general. */
    var agentMode: String
        get() = read(KEY_AGENT_MODE, "general")
        set(value) = write(KEY_AGENT_MODE, value)

    /** Auto-run only reversible, allowlisted actions; high-impact actions still confirm. */
    var autoSafeActions: Boolean
        get() = read(KEY_AUTO_SAFE_ACTIONS, "false").toBooleanStrictOrNull() ?: false
        set(value) = write(KEY_AUTO_SAFE_ACTIONS, value.toString())

    /** Requested speech recognition locale: system, Bengali, Hindi or English. */
    var speechLanguage: String
        get() = read(KEY_SPEECH_LANGUAGE, SPEECH_LANGUAGE_SYSTEM).let { value ->
            value.takeIf { it in SPEECH_LANGUAGE_OPTIONS } ?: SPEECH_LANGUAGE_SYSTEM
        }
        set(value) = write(
            KEY_SPEECH_LANGUAGE,
            value.takeIf { it in SPEECH_LANGUAGE_OPTIONS } ?: SPEECH_LANGUAGE_SYSTEM
        )

    fun speechLanguageTag(): String = when (speechLanguage) {
        SPEECH_LANGUAGE_BENGALI -> "bn-IN"
        SPEECH_LANGUAGE_HINDI -> "hi-IN"
        SPEECH_LANGUAGE_ENGLISH -> "en-IN"
        else -> java.util.Locale.getDefault().toLanguageTag()
    }

    /** Optional continuous wake-word recognition; off by default. */
    var wakeWordEnabled: Boolean
        get() = read(KEY_WAKE_WORD, "false").toBooleanStrictOrNull() ?: false
        set(value) = write(KEY_WAKE_WORD, value.toString())

    /** True when enough information exists to attempt a request. */
    fun isConfigured(): Boolean =
        baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank()

    private fun read(key: String, fallback: String): String =
        try {
            prefs?.getString(key, fallback) ?: (memory[key] ?: fallback)
        } catch (error: Exception) {
            memory[key] ?: fallback
        }

    private fun write(key: String, value: String) {
        memory[key] = value
        try {
            prefs?.edit()?.putString(key, value)?.apply()
        } catch (error: Exception) {
            // Encrypted storage unavailable: in-memory value is enough for now.
        }
    }

    companion object {
        private const val FILE_NAME = "omega_llm_settings"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        private const val KEY_LOCAL_MODEL_SOURCE_URI = "local_model_source_uri"
        private const val KEY_USE_LOCAL_MODEL = "use_local_model"
        private const val KEY_AGENT_MODE = "agent_mode"
        private const val KEY_AUTO_SAFE_ACTIONS = "auto_safe_actions"
        private const val KEY_CREATOR_MEDIA_URI = "creator_media_uri"
        private const val KEY_CREATOR_MEDIA_MIME = "creator_media_mime"
        private const val KEY_CREATOR_MEDIA_NAME = "creator_media_name"
        private const val KEY_SPEECH_LANGUAGE = "speech_language"
        const val SPEECH_LANGUAGE_SYSTEM = "system"
        const val SPEECH_LANGUAGE_BENGALI = "bn"
        const val SPEECH_LANGUAGE_HINDI = "hi"
        const val SPEECH_LANGUAGE_ENGLISH = "en"
        private val SPEECH_LANGUAGE_OPTIONS = setOf(
            SPEECH_LANGUAGE_SYSTEM,
            SPEECH_LANGUAGE_BENGALI,
            SPEECH_LANGUAGE_HINDI,
            SPEECH_LANGUAGE_ENGLISH
        )

        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
    }
}
