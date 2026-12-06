package com.prince.jarvis.ai

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Encrypted at rest using AndroidX Security Crypto and an Android Keystore-backed master key. */
class ApiKeyStore(context: Context) {
    private val preferences = EncryptedSharedPreferences.create(
        context.applicationContext,
        "jarvis_secure_settings",
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveGeminiKey(key: String) = preferences.edit().putString(KEY_GEMINI, key.trim()).apply()
    fun saveClaudeKey(key: String) = preferences.edit().putString(KEY_CLAUDE, key.trim()).apply()
    fun geminiKey(): String = preferences.getString(KEY_GEMINI, "").orEmpty()
    fun claudeKey(): String = preferences.getString(KEY_CLAUDE, "").orEmpty()

    companion object {
        private const val KEY_GEMINI = "gemini_api_key"
        private const val KEY_CLAUDE = "claude_api_key"
    }
}
