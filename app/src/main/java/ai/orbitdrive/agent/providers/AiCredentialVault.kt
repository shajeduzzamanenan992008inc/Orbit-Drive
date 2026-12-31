package ai.orbitdrive.agent.providers

import ai.orbitdrive.agent.core.SecurePreferences
import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Encrypted, scalable, unlimited multi-provider credential vault.
 *
 * - Every API credential is encrypted independently using Android Keystore AES-256-GCM
 *   via [SecurePreferences] (`enc1:` prefix) under `ai_vault_secret_<credentialId>`.
 * - Zero hardcoded key-count maximum per provider.
 * - Metadata store (`orbitdrive_ai_provider_center_meta`) holds ONLY non-secret provider configs,
 *   masked credential records, router settings, and redacted diagnostic switch history.
 * - Raw secrets are never written to metadata, logs, crash reports, or UI state.
 */
internal class AiCredentialVault(
    private val secretRead: (Context, String) -> String = { ctx, name -> securePrefs.read(ctx, name) },
    private val secretWrite: (Context, String, String, Boolean) -> Unit = { ctx, name, value, revokeOld ->
        securePrefs.write(ctx, name, value, revokeOld)
    }
) {
    @Serializable
    internal data class PersistedCenterMeta(
        val schemaVersion: Int = 1,
        val providers: List<AiProviderConfig> = emptyList(),
        val credentials: List<AiCredentialRecord> = emptyList(),
        val settings: AiRouterSettings = AiRouterSettings(),
        val diagnostics: List<AiSwitchDiagnosticEvent> = emptyList()
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun metaPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)

    fun loadMeta(context: Context): PersistedCenterMeta {
        val raw = metaPrefs(context).getString(KEY_META_JSON, null).orEmpty()
        if (raw.isBlank()) return PersistedCenterMeta()
        return runCatching {
            json.decodeFromString(PersistedCenterMeta.serializer(), raw)
        }.getOrElse { PersistedCenterMeta() }
    }

    fun saveMeta(context: Context, meta: PersistedCenterMeta) {
        val bounded = meta.copy(
            diagnostics = meta.diagnostics.takeLast(MAX_DIAGNOSTICS_EVENTS)
        )
        metaPrefs(context).edit()
            .putString(KEY_META_JSON, json.encodeToString(PersistedCenterMeta.serializer(), bounded))
            .apply()
    }

    fun readSecret(context: Context, credentialId: String): String =
        secretRead(context, secretEntryName(credentialId)).trim()

    fun writeSecret(context: Context, credentialId: String, rawSecret: String, revokeOld: Boolean = false) {
        secretWrite(context, secretEntryName(credentialId), rawSecret.trim(), revokeOld)
    }

    fun deleteSecret(context: Context, credentialId: String) {
        secretWrite(context, secretEntryName(credentialId), "", true)
    }

    internal companion object {
        const val META_PREFS_NAME = "orbitdrive_ai_provider_center_meta"
        const val KEY_META_JSON = "ai_center_meta_v1"
        const val SECRET_ENTRY_PREFIX = "ai_vault_secret_"
        const val MAX_DIAGNOSTICS_EVENTS = 150

        private val securePrefs = SecurePreferences()

        fun secretEntryName(credentialId: String): String = "$SECRET_ENTRY_PREFIX$credentialId"
    }
}
