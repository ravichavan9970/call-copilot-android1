package com.callcopilot.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecurePreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val apiKey = decryptApiKey(
            prefs.getString(KEY_API_KEY_CIPHER, null),
            prefs.getString(KEY_API_KEY_IV, null)
        )
        return AppSettings(
            apiKey = apiKey,
            modelId = prefs.getString(KEY_MODEL_ID, GeminiModelPreset.FLASH_35_LITE.modelId)
                ?.ifBlank { GeminiModelPreset.FLASH_35_LITE.modelId }
                ?: GeminiModelPreset.FLASH_35_LITE.modelId,
            answerMode = AnswerMode.fromId(prefs.getString(KEY_ANSWER_MODE, AnswerMode.BULLETS.id)),
            answerLanguage = AnswerLanguage.fromId(
                prefs.getString(KEY_ANSWER_LANGUAGE, AnswerLanguage.MATCH_SPEAKER.id)
            ),
            speechLanguage = SpeechLanguage.fromTag(
                prefs.getString(KEY_SPEECH_LANGUAGE, SpeechLanguage.ENGLISH_INDIA.tag)
            ),
            silenceTimeoutMs = prefs.getLong(KEY_SILENCE_TIMEOUT_MS, 900L).coerceIn(650L, 2500L),
            autoAnswer = prefs.getBoolean(KEY_AUTO_ANSWER, true),
            customRoleContext = prefs.getString(KEY_CUSTOM_ROLE, "") ?: "",
            customSystemPrompt = prefs.getString(KEY_CUSTOM_SYSTEM_PROMPT, "") ?: "",
            customSystemPromptEnabled = prefs.getBoolean(KEY_CUSTOM_SYSTEM_PROMPT_ENABLED, false),
            tipDismissed = prefs.getBoolean(KEY_TIP_DISMISSED, false),
            hrLiveCallMode = prefs.getBoolean(KEY_HR_LIVE_CALL_MODE, false),
            secondDeviceMode = prefs.getBoolean(KEY_SECOND_DEVICE_MODE, false),
            audioEngineMode = AudioCaptureEngineMode.fromId(
                prefs.getString(KEY_AUDIO_ENGINE_MODE, AudioCaptureEngineMode.GEMINI_AUDIO_VAD.id)
            ),
            enableNoiseSuppressor = prefs.getBoolean(KEY_ENABLE_NOISE_SUPPRESSOR, true),
            enableAecAndNs = prefs.getBoolean(KEY_ENABLE_SPEAKER_AEC, false),
            questionsOnly = prefs.getBoolean(KEY_QUESTIONS_ONLY, true),
            ignoreOwnVoice = prefs.getBoolean(KEY_IGNORE_OWN_VOICE, false),
            autoDetectCalls = prefs.getBoolean(KEY_AUTO_DETECT_CALLS, true),
            autoPauseOnCallEnd = prefs.getBoolean(KEY_AUTO_PAUSE_CALL_END, true),
            floatingHudEnabled = prefs.getBoolean(KEY_FLOATING_HUD_ENABLED, true)
        )
    }

    fun saveApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit()
                .remove(KEY_API_KEY_CIPHER)
                .remove(KEY_API_KEY_IV)
                .apply()
            return
        }
        val (cipherBase64, ivBase64) = encryptApiKey(trimmed)
        prefs.edit()
            .putString(KEY_API_KEY_CIPHER, cipherBase64)
            .putString(KEY_API_KEY_IV, ivBase64)
            .apply()
    }

    fun saveSettings(settings: AppSettings) {
        saveApiKey(settings.apiKey)
        prefs.edit()
            .putString(
                KEY_MODEL_ID,
                settings.modelId.trim().ifBlank { GeminiModelPreset.FLASH_35_LITE.modelId }
            )
            .putString(KEY_ANSWER_MODE, settings.answerMode.id)
            .putString(KEY_ANSWER_LANGUAGE, settings.answerLanguage.id)
            .putString(KEY_SPEECH_LANGUAGE, settings.speechLanguage.tag)
            .putLong(KEY_SILENCE_TIMEOUT_MS, settings.silenceTimeoutMs.coerceIn(650L, 2500L))
            .putBoolean(KEY_AUTO_ANSWER, settings.autoAnswer)
            .putString(KEY_CUSTOM_ROLE, settings.customRoleContext.trim())
            .putString(KEY_CUSTOM_SYSTEM_PROMPT, settings.customSystemPrompt.trim())
            .putBoolean(KEY_CUSTOM_SYSTEM_PROMPT_ENABLED, settings.customSystemPromptEnabled)
            .putBoolean(KEY_TIP_DISMISSED, settings.tipDismissed)
            .putBoolean(KEY_HR_LIVE_CALL_MODE, settings.hrLiveCallMode)
            .putBoolean(KEY_SECOND_DEVICE_MODE, settings.secondDeviceMode)
            .putString(KEY_AUDIO_ENGINE_MODE, settings.audioEngineMode.id)
            .putBoolean(KEY_ENABLE_NOISE_SUPPRESSOR, settings.enableNoiseSuppressor)
            .putBoolean(KEY_ENABLE_SPEAKER_AEC, settings.enableAecAndNs)
            .putBoolean(KEY_QUESTIONS_ONLY, settings.questionsOnly)
            .putBoolean(KEY_IGNORE_OWN_VOICE, settings.ignoreOwnVoice)
            .putBoolean(KEY_AUTO_DETECT_CALLS, settings.autoDetectCalls)
            .putBoolean(KEY_AUTO_PAUSE_CALL_END, settings.autoPauseOnCallEnd)
            .putBoolean(KEY_FLOATING_HUD_ENABLED, settings.floatingHudEnabled)
            .apply()
    }

    fun setAnswerMode(mode: AnswerMode) {
        prefs.edit().putString(KEY_ANSWER_MODE, mode.id).apply()
    }

    fun setCustomSystemPrompt(prompt: String, enabled: Boolean) {
        prefs.edit()
            .putString(KEY_CUSTOM_SYSTEM_PROMPT, prompt.trim())
            .putBoolean(KEY_CUSTOM_SYSTEM_PROMPT_ENABLED, enabled)
            .apply()
    }

    fun setCustomSystemPromptEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_SYSTEM_PROMPT_ENABLED, enabled).apply()
    }

    fun setTipDismissed(dismissed: Boolean) {
        prefs.edit().putBoolean(KEY_TIP_DISMISSED, dismissed).apply()
    }

    fun setHrLiveCallMode(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_HR_LIVE_CALL_MODE, enabled)
            .apply()
    }

    fun setSecondDeviceMode(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_SECOND_DEVICE_MODE, enabled)
            .apply()
    }

    fun setAutoDetectCalls(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DETECT_CALLS, enabled).apply()
    }

    fun setFloatingHudEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLOATING_HUD_ENABLED, enabled).apply()
    }

    fun setIgnoreOwnVoice(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IGNORE_OWN_VOICE, enabled).apply()
    }

    fun setQuestionsOnly(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUESTIONS_ONLY, enabled).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptApiKey(plainText: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun decryptApiKey(cipherBase64: String?, ivBase64: String?): String {
        if (cipherBase64.isNullOrBlank() || ivBase64.isNullOrBlank()) return ""
        return try {
            val cipherBytes = Base64.decode(cipherBase64, Base64.NO_WRAP)
            val ivBytes = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, ivBytes))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val PREFS_NAME = "call_copilot_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "call_copilot_api_key_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_API_KEY_CIPHER = "api_key_cipher"
        private const val KEY_API_KEY_IV = "api_key_iv"
        private const val KEY_MODEL_ID = "model_id"
        private const val KEY_ANSWER_MODE = "answer_mode"
        private const val KEY_ANSWER_LANGUAGE = "answer_language"
        private const val KEY_SPEECH_LANGUAGE = "speech_language"
        private const val KEY_SILENCE_TIMEOUT_MS = "silence_timeout_ms"
        private const val KEY_AUTO_ANSWER = "auto_answer"
        private const val KEY_CUSTOM_ROLE = "custom_role_context"
        private const val KEY_CUSTOM_SYSTEM_PROMPT = "custom_system_prompt"
        private const val KEY_CUSTOM_SYSTEM_PROMPT_ENABLED = "custom_system_prompt_enabled"
        private const val KEY_TIP_DISMISSED = "tip_dismissed"

        private const val KEY_HR_LIVE_CALL_MODE = "hr_live_call_mode"
        private const val KEY_SECOND_DEVICE_MODE = "second_device_mode"
        private const val KEY_AUDIO_ENGINE_MODE = "audio_engine_mode"
        private const val KEY_ENABLE_NOISE_SUPPRESSOR = "enable_noise_suppressor"
        private const val KEY_ENABLE_SPEAKER_AEC = "enable_speaker_aec_v2"
        private const val KEY_QUESTIONS_ONLY = "questions_only"
        private const val KEY_IGNORE_OWN_VOICE = "ignore_own_voice"
        private const val KEY_AUTO_DETECT_CALLS = "auto_detect_calls"
        private const val KEY_AUTO_PAUSE_CALL_END = "auto_pause_call_end"
        private const val KEY_FLOATING_HUD_ENABLED = "floating_hud_enabled"
    }
}
