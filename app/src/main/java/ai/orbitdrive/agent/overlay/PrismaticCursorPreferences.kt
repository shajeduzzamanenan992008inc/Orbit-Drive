package ai.orbitdrive.agent.overlay

import android.content.Context
import android.content.SharedPreferences
import ai.orbitdrive.agent.core.AgentPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists user-configurable Prismatic AI Cursor settings in app-private SharedPreferences
 * and publishes reactive updates to both overlay views and settings UI.
 */
object PrismaticCursorPreferences {
    private const val KEY_ENABLED = "prismatic_cursor_enabled"
    private const val KEY_THEME = "prismatic_cursor_theme"
    private const val KEY_DEFAULT_ROLE = "prismatic_cursor_default_role"
    private const val KEY_ANIM_ENABLED = "prismatic_cursor_anim_enabled"
    private const val KEY_ANIM_SPEED = "prismatic_cursor_anim_speed"
    private const val KEY_SIZE_SCALE = "prismatic_cursor_size_scale"
    private const val KEY_OPACITY = "prismatic_cursor_opacity"
    private const val KEY_GLOW_ENABLED = "prismatic_cursor_glow_enabled"
    private const val KEY_REDUCED_MOTION = "prismatic_cursor_reduced_motion"
    private const val KEY_PREFER_STATIC = "prismatic_cursor_prefer_static"
    private const val KEY_VARIANTS = "prismatic_cursor_variants_csv"
    private const val KEY_PACK_NAME = "prismatic_cursor_pack_name"
    private const val KEY_PACK_COUNT = "prismatic_cursor_pack_count"

    private val _state = MutableStateFlow(PrismaticCursorSettings())
    val state: StateFlow<PrismaticCursorSettings> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(AgentPrefs.PREFS_NAME, Context.MODE_PRIVATE)

    fun current(context: Context? = null): PrismaticCursorSettings {
        if (!loaded && context != null) {
            reload(context)
        }
        return _state.value
    }

    fun reload(context: Context): PrismaticCursorSettings {
        val p = prefs(context)
        val settings = PrismaticCursorSettings(
            enabled = p.getBoolean(KEY_ENABLED, true),
            theme = PrismaticCursorTheme.fromWire(p.getString(KEY_THEME, PrismaticCursorTheme.PRISMATIC.wireId)),
            defaultRole = PrismaticCursorRole.fromWire(
                p.getString(KEY_DEFAULT_ROLE, PrismaticCursorRole.DEFAULT.wireId)
            ),
            animationEnabled = p.getBoolean(KEY_ANIM_ENABLED, true),
            animationSpeed = p.getFloat(KEY_ANIM_SPEED, 1.0f),
            sizeScale = p.getFloat(KEY_SIZE_SCALE, 1.0f),
            opacity = p.getFloat(KEY_OPACITY, 1.0f),
            glowEnabled = p.getBoolean(KEY_GLOW_ENABLED, true),
            reducedMotion = p.getBoolean(KEY_REDUCED_MOTION, false),
            preferStaticVariants = p.getBoolean(KEY_PREFER_STATIC, false),
            selectedVariants = decodeVariants(p.getString(KEY_VARIANTS, "")),
            importedPackName = p.getString(KEY_PACK_NAME, "").orEmpty(),
            importedPackAssetCount = p.getInt(KEY_PACK_COUNT, 0)
        ).sanitized()
        loaded = true
        _state.value = settings
        PrismaticCursorRoleRouter.setDefaultRole(settings.defaultRole)
        return settings
    }

    fun update(context: Context, transform: (PrismaticCursorSettings) -> PrismaticCursorSettings): PrismaticCursorSettings {
        val next = transform(current(context)).sanitized()
        persist(context, next)
        _state.value = next
        loaded = true
        PrismaticCursorRoleRouter.setDefaultRole(next.defaultRole)
        return next
    }

    fun setVariantForRole(context: Context, role: PrismaticCursorRole, variantId: String): PrismaticCursorSettings {
        val clean = variantId.trim().ifEmpty { "default" }
        return update(context) { cur ->
            val updated = cur.selectedVariants.toMutableMap()
            if (clean == "default") updated.remove(role) else updated[role] = clean
            cur.copy(selectedVariants = updated)
        }
    }

    fun recordImportedPack(context: Context, packName: String, assetCount: Int): PrismaticCursorSettings =
        update(context) { cur ->
            cur.copy(
                importedPackName = packName.trim().take(80),
                importedPackAssetCount = assetCount.coerceAtLeast(0)
            )
        }

    fun restoreDefaults(context: Context): PrismaticCursorSettings {
        val existing = current(context)
        val defaults = PrismaticCursorSettings(
            importedPackName = existing.importedPackName,
            importedPackAssetCount = existing.importedPackAssetCount
        )
        persist(context, defaults)
        _state.value = defaults
        loaded = true
        PrismaticCursorRoleRouter.setDefaultRole(defaults.defaultRole)
        PrismaticCursorRoleRouter.resetToDefault()
        return defaults
    }

    /** Test-only in-memory override without requiring SharedPreferences writes. */
    internal fun setInMemoryForTest(settings: PrismaticCursorSettings) {
        _state.value = settings.sanitized()
        loaded = true
        PrismaticCursorRoleRouter.setDefaultRole(settings.defaultRole)
    }

    private fun persist(context: Context, s: PrismaticCursorSettings) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, s.enabled)
            .putString(KEY_THEME, s.theme.wireId)
            .putString(KEY_DEFAULT_ROLE, s.defaultRole.wireId)
            .putBoolean(KEY_ANIM_ENABLED, s.animationEnabled)
            .putFloat(KEY_ANIM_SPEED, s.animationSpeed)
            .putFloat(KEY_SIZE_SCALE, s.sizeScale)
            .putFloat(KEY_OPACITY, s.opacity)
            .putBoolean(KEY_GLOW_ENABLED, s.glowEnabled)
            .putBoolean(KEY_REDUCED_MOTION, s.reducedMotion)
            .putBoolean(KEY_PREFER_STATIC, s.preferStaticVariants)
            .putString(KEY_VARIANTS, encodeVariants(s.selectedVariants))
            .putString(KEY_PACK_NAME, s.importedPackName)
            .putInt(KEY_PACK_COUNT, s.importedPackAssetCount)
            .apply()
    }

    internal fun encodeVariants(map: Map<PrismaticCursorRole, String>): String =
        map.entries
            .sortedBy { it.key.ordinal }
            .joinToString(",") { "${it.key.wireId}=${it.value.replace(",", "").replace("=", "")}" }

    internal fun decodeVariants(raw: String?): Map<PrismaticCursorRole, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<PrismaticCursorRole, String>()
        for (pair in raw.split(",")) {
            val idx = pair.indexOf('=')
            if (idx <= 0 || idx >= pair.lastIndex) continue
            val roleKey = pair.substring(0, idx).trim()
            val variant = pair.substring(idx + 1).trim()
            val role = PrismaticCursorRole.entries.firstOrNull { it.wireId == roleKey } ?: continue
            if (variant.isNotEmpty()) out[role] = variant
        }
        return out
    }
}
