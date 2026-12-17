package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.HostSettings
import com.example.core.security.KeystoreCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.hostSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "telem_host_settings")

class HostSettingsRepository(private val context: Context) {

    private object Keys {
        val ACTIVE_BOT_ID = longPreferencesKey("active_bot_id")
        val KEEP_WAKELOCK = booleanPreferencesKey("keep_wakelock")
        val MAX_RESTART_RETRIES = intPreferencesKey("max_restart_retries")
        val SHOW_MANIFESTO_TIPS = booleanPreferencesKey("show_manifesto_tips")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val ENCRYPTED_GEMINI_KEY = stringPreferencesKey("encrypted_gemini_key")
    }

    val settingsFlow: Flow<HostSettings> = context.hostSettingsDataStore.data.map { prefs ->
        HostSettings(
            activeBotId = prefs[Keys.ACTIVE_BOT_ID]?.takeIf { it > 0L },
            keepWakeLock = prefs[Keys.KEEP_WAKELOCK] ?: true,
            maxRestartRetries = prefs[Keys.MAX_RESTART_RETRIES] ?: 5,
            showManifestoTips = prefs[Keys.SHOW_MANIFESTO_TIPS] ?: true,
            selectedGeminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash",
            encryptedGeminiKey = prefs[Keys.ENCRYPTED_GEMINI_KEY] ?: ""
        )
    }

    suspend fun setActiveBotId(botId: Long?) {
        context.hostSettingsDataStore.edit { prefs ->
            if (botId == null) prefs.remove(Keys.ACTIVE_BOT_ID) else prefs[Keys.ACTIVE_BOT_ID] = botId
        }
    }

    suspend fun setKeepWakeLock(enabled: Boolean) {
        context.hostSettingsDataStore.edit { it[Keys.KEEP_WAKELOCK] = enabled }
    }

    suspend fun setMaxRestartRetries(retries: Int) {
        context.hostSettingsDataStore.edit { it[Keys.MAX_RESTART_RETRIES] = retries.coerceIn(0, 20) }
    }

    suspend fun setShowManifestoTips(show: Boolean) {
        context.hostSettingsDataStore.edit { it[Keys.SHOW_MANIFESTO_TIPS] = show }
    }

    suspend fun setGeminiModel(model: String) {
        context.hostSettingsDataStore.edit { it[Keys.GEMINI_MODEL] = model }
    }

    suspend fun saveGeminiApiKey(plainKey: String) {
        val encrypted = if (plainKey.isBlank()) "" else KeystoreCrypto.encrypt(plainKey.trim())
        context.hostSettingsDataStore.edit { it[Keys.ENCRYPTED_GEMINI_KEY] = encrypted }
    }

    suspend fun getDecryptedGeminiApiKey(): String {
        val encrypted = settingsFlow.first().encryptedGeminiKey
        return KeystoreCrypto.decrypt(encrypted)
    }
}
