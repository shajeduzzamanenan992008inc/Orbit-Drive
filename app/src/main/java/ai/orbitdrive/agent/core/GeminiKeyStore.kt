package ai.orbitdrive.agent.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Scalable, unlimited credential storage for Gemini API keys.
 *
 * Design:
 * - Zero hardcoded key-count cap: stores as many keys as Android storage & memory safely allow.
 * - Each raw API key is encrypted independently in Android Keystore-backed [SecurePreferences]
 *   under its own `gemini_pool_secret_<id>` entry (AES-256-GCM `enc1:` format).
 * - Metadata index (`gemini_pool_meta_v1`) stores ONLY non-secret metadata (masked fingerprint,
 *   health, cooldowns, counters, strategy, bounded switch history tail) — NEVER raw keys.
 * - Atomic single-key updates avoid re-encrypting the entire pool on add/edit/remove.
 */
internal class GeminiKeyStore(
    private val secretRead: (Context, String) -> String = { ctx, name -> secrets.read(ctx, name) },
    private val secretWrite: (Context, String, String, Boolean) -> Unit = { ctx, name, value, revokeOld ->
        secrets.write(ctx, name, value, revokeOld)
    }
) {
    @Serializable
    internal data class PersistedPoolMeta(
        val schemaVersion: Int = 1,
        val strategy: GeminiKeySelectionStrategy = GeminiKeySelectionStrategy.HEALTH_AWARE,
        val keys: List<GeminiKeyRecord> = emptyList(),
        val recentSwitches: List<GeminiKeySwitchEvent> = emptyList()
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(POOL_PREFS_NAME, Context.MODE_PRIVATE)

    fun loadMeta(context: Context): PersistedPoolMeta {
        val raw = prefs(context).getString(KEY_META_JSON, null).orEmpty()
        if (raw.isBlank()) return PersistedPoolMeta()
        return runCatching {
            json.decodeFromString(PersistedPoolMeta.serializer(), raw)
        }.getOrElse { PersistedPoolMeta() }
    }

    fun saveMeta(context: Context, meta: PersistedPoolMeta) {
        val safeMeta = meta.copy(
            recentSwitches = meta.recentSwitches.takeLast(MAX_PERSISTED_SWITCH_EVENTS)
        )
        prefs(context).edit()
            .putString(KEY_META_JSON, json.encodeToString(PersistedPoolMeta.serializer(), safeMeta))
            .apply()
    }

    fun readSecret(context: Context, keyId: String): String =
        secretRead(context, secretEntryName(keyId)).trim()

    fun writeSecret(context: Context, keyId: String, rawApiKey: String, revokeOld: Boolean = false) {
        secretWrite(context, secretEntryName(keyId), rawApiKey.trim(), revokeOld)
    }

    fun deleteSecret(context: Context, keyId: String) {
        secretWrite(context, secretEntryName(keyId), "", true)
    }

    internal companion object {
        const val POOL_PREFS_NAME = "orbitdrive_gemini_key_pool_meta"
        const val KEY_META_JSON = "gemini_pool_meta_v1"
        const val SECRET_ENTRY_PREFIX = "gemini_pool_secret_"
        const val MAX_PERSISTED_SWITCH_EVENTS = 100

        private val secrets = SecurePreferences()

        fun secretEntryName(keyId: String): String = "$SECRET_ENTRY_PREFIX$keyId"
    }
}
