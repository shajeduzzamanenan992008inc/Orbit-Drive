package ai.orbitdrive.agent.computeruse

import android.content.Context
import ai.orbitdrive.agent.core.MemoryStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Privacy-safe persisted snapshot of recoverable Android Computer Use task state.
 * Stores workflow metadata and step history only — never passwords, tokens, or raw screen text.
 */
@Serializable
data class PersistedComputerUseSession(
    val sessionId: String,
    val taskId: String,
    val goal: String,
    val stateName: String,
    val currentApp: String = "",
    val appTrail: List<String> = emptyList(),
    val executionProfileName: String = ExecutionProfile.BALANCED.name,
    val interactionSpeedMode: String = InteractionSpeed.NORMAL.name,
    val customDurationScale: Float = 1.0f,
    val customSettleMs: Long = 320L,
    val accentColorHex: String = "#70EEFF",
    val textColorHex: String = "#FFFFFF",
    val backgroundColorHex: String = "#0B1220",
    val alpha: Float = 0.90f,
    val strokeColorHex: String = "#70EEFF",
    val strokeWidthDp: Float = 3.0f,
    val highlightStyle: String = "spotlight",
    val annotationsVisible: Boolean = true,
    val textScale: Float = 1.0f,
    val animationsEnabled: Boolean = true,
    val customInstructions: String = "",
    val blockedKeywords: List<String> = emptyList(),
    val stepNumber: Int = 0,
    val maxSteps: Int = 0,
    val completedStepSummaries: List<String> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

object ComputerUseSessionStore {

    private const val PREFS_NAME = "orbitdrive_cu_session"
    private const val KEY_SESSION = "latest_session_json"
    private const val MAX_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours
    private val json = Json { ignoreUnknownKeys = true }

    fun save(context: Context, state: ComputerUseTaskState) {
        if (state.taskId.isBlank() || state.goal.isBlank()) return
        val snapshot = PersistedComputerUseSession(
            sessionId = state.sessionId,
            taskId = state.taskId,
            goal = MemoryStore.redactSecrets(state.goal).take(240),
            stateName = state.state.name,
            currentApp = state.currentApp.take(80),
            appTrail = state.appTrail.takeLast(12),
            executionProfileName = state.executionProfile.name,
            interactionSpeedMode = state.interactionSpeed.mode.name,
            customDurationScale = state.interactionSpeed.customDurationScale,
            customSettleMs = state.interactionSpeed.customSettleMs,
            accentColorHex = state.overlaySettings.accentColorHex,
            textColorHex = state.overlaySettings.textColorHex,
            backgroundColorHex = state.overlaySettings.backgroundColorHex,
            alpha = state.overlaySettings.alpha.coerceIn(0.25f, 1.0f),
            strokeColorHex = state.overlaySettings.strokeColorHex,
            strokeWidthDp = state.overlaySettings.strokeWidthDp.coerceIn(1.0f, 16.0f),
            highlightStyle = state.overlaySettings.highlightStyle,
            annotationsVisible = state.overlaySettings.annotationsVisible,
            textScale = state.overlaySettings.textScale,
            animationsEnabled = state.overlaySettings.animationsEnabled,
            customInstructions = MemoryStore.redactSecrets(state.customInstructions).take(360),
            blockedKeywords = state.blockedKeywords.take(24),
            stepNumber = state.stepNumber,
            maxSteps = state.maxSteps,
            completedStepSummaries = state.steps.filter { it.verified }.takeLast(16).map {
                MemoryStore.redactSecrets("#${it.stepNumber} ${it.actionType} ${it.targetLabel}".trim()).take(80)
            },
            updatedAtMs = state.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SESSION, json.encodeToString(snapshot))
                .apply()
        }
    }

    fun load(context: Context, nowMs: Long = System.currentTimeMillis()): PersistedComputerUseSession? {
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SESSION, null)
        }.getOrNull() ?: return null
        val parsed = runCatching { json.decodeFromString<PersistedComputerUseSession>(raw) }.getOrNull()
            ?: return null
        if (nowMs - parsed.updatedAtMs > MAX_AGE_MS) {
            clear(context)
            return null
        }
        return parsed
    }

    fun clear(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_SESSION)
                .apply()
        }
    }
}
