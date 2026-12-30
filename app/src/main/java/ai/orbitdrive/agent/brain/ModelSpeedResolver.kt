package ai.orbitdrive.agent.brain

import ai.orbitdrive.agent.core.BrainProviderType
import ai.orbitdrive.agent.voice.OrbitDriveLiveAudioEngine

/**
 * Capability-aware AI response speed preference, distinct from [ai.orbitdrive.agent.computeruse.ExecutionProfile]
 * and [ai.orbitdrive.agent.computeruse.InteractionSpeed].
 *
 * Uses ONLY real model IDs already configured in Orbit-Drive — never invents fake model IDs
 * and never silently switches providers.
 */
enum class AiResponseSpeed(val wireValue: String, val label: String) {
    DEFAULT("default", "Default"),
    FAST("fast", "Fast");

    companion object {
        fun fromWire(raw: String?): AiResponseSpeed =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

data class ModelSpeedResolution(
    val requestedSpeed: AiResponseSpeed,
    val provider: BrainProviderType,
    val configuredModel: String,
    val effectiveModel: String,
    val fasterTierSupported: Boolean,
    val explanation: String
)

object ModelSpeedResolver {

    /**
     * Real Gemini models already present in [OrbitDriveLiveAudioEngine.LIVE_MODEL_CHAIN] /
     * [ai.orbitdrive.agent.core.AgentPrefs].
     */
    private const val GEMINI_FAST_TEXT_MODEL = "gemini-3.8-flash"
    private const val GEMINI_FAST_LIVE_MODEL = "gemini-3.8-live"

    fun resolve(
        provider: BrainProviderType,
        configuredModel: String,
        requestedSpeed: AiResponseSpeed,
        isLiveAudio: Boolean = false
    ): ModelSpeedResolution {
        val cleanConfigured = configuredModel.trim()
        val livePrimary = OrbitDriveLiveAudioEngine.LIVE_MODEL_CHAIN.firstOrNull() ?: GEMINI_FAST_LIVE_MODEL

        if (requestedSpeed == AiResponseSpeed.DEFAULT) {
            return ModelSpeedResolution(
                requestedSpeed = requestedSpeed,
                provider = provider,
                configuredModel = cleanConfigured,
                effectiveModel = cleanConfigured.ifBlank { if (isLiveAudio) livePrimary else GEMINI_FAST_TEXT_MODEL },
                fasterTierSupported = supportsFastTier(provider, cleanConfigured, isLiveAudio),
                explanation = "Using default configured model (${cleanConfigured.ifBlank { livePrimary }})."
            )
        }

        return when (provider) {
            BrainProviderType.GEMINI_FREE -> {
                if (isLiveAudio) {
                    val isThinking = cleanConfigured.contains("extended-thinking", ignoreCase = true)
                    if (isThinking) {
                        ModelSpeedResolution(
                            requestedSpeed = requestedSpeed,
                            provider = provider,
                            configuredModel = cleanConfigured,
                            effectiveModel = GEMINI_FAST_LIVE_MODEL,
                            fasterTierSupported = true,
                            explanation = "Fast live tier active: $GEMINI_FAST_LIVE_MODEL (instead of $cleanConfigured)."
                        )
                    } else {
                        ModelSpeedResolution(
                            requestedSpeed = requestedSpeed,
                            provider = provider,
                            configuredModel = cleanConfigured,
                            effectiveModel = livePrimary,
                            fasterTierSupported = false,
                            explanation = "Active Gemini Live model ($livePrimary) is already the fastest configured tier."
                        )
                    }
                } else if (cleanConfigured.equals(GEMINI_FAST_TEXT_MODEL, ignoreCase = true) || cleanConfigured.isBlank()) {
                    ModelSpeedResolution(
                        requestedSpeed = requestedSpeed,
                        provider = provider,
                        configuredModel = cleanConfigured.ifBlank { GEMINI_FAST_TEXT_MODEL },
                        effectiveModel = GEMINI_FAST_TEXT_MODEL,
                        fasterTierSupported = false,
                        explanation = "$GEMINI_FAST_TEXT_MODEL is already the fastest configured Gemini model."
                    )
                } else if (cleanConfigured.contains("pro", ignoreCase = true) || cleanConfigured.contains("thinking", ignoreCase = true)) {
                    ModelSpeedResolution(
                        requestedSpeed = requestedSpeed,
                        provider = provider,
                        configuredModel = cleanConfigured,
                        effectiveModel = GEMINI_FAST_TEXT_MODEL,
                        fasterTierSupported = true,
                        explanation = "Fast tier active: $GEMINI_FAST_TEXT_MODEL (instead of $cleanConfigured)."
                    )
                } else {
                    ModelSpeedResolution(
                        requestedSpeed = requestedSpeed,
                        provider = provider,
                        configuredModel = cleanConfigured,
                        effectiveModel = cleanConfigured,
                        fasterTierSupported = false,
                        explanation = "No separate faster Gemini tier configured for $cleanConfigured; safely using Default."
                    )
                }
            }
            BrainProviderType.GROQ_FREE -> ModelSpeedResolution(
                requestedSpeed = requestedSpeed,
                provider = provider,
                configuredModel = cleanConfigured,
                effectiveModel = cleanConfigured.ifBlank { "openai/gpt-oss-20b" },
                fasterTierSupported = false,
                explanation = "Groq Free exposes one configured fast model (${cleanConfigured.ifBlank { "openai/gpt-oss-20b" }}); using Default."
            )
            BrainProviderType.OPENROUTER_FREE -> ModelSpeedResolution(
                requestedSpeed = requestedSpeed,
                provider = provider,
                configuredModel = cleanConfigured,
                effectiveModel = cleanConfigured.ifBlank { "openrouter/free" },
                fasterTierSupported = false,
                explanation = "OpenRouter Free has no separate fast tier configured; safely keeping ${cleanConfigured.ifBlank { "openrouter/free" }}."
            )
            BrainProviderType.LOCAL_OPENAI -> ModelSpeedResolution(
                requestedSpeed = requestedSpeed,
                provider = provider,
                configuredModel = cleanConfigured,
                effectiveModel = cleanConfigured.ifBlank { "qwen2.5:1.5b" },
                fasterTierSupported = false,
                explanation = "Local endpoint runs your configured model (${cleanConfigured.ifBlank { "qwen2.5:1.5b" }}); no alternate fast tier."
            )
        }
    }

    private fun supportsFastTier(
        provider: BrainProviderType,
        configuredModel: String,
        isLiveAudio: Boolean
    ): Boolean {
        if (provider != BrainProviderType.GEMINI_FREE) return false
        return if (isLiveAudio) {
            configuredModel.contains("extended-thinking", ignoreCase = true)
        } else {
            configuredModel.contains("pro", ignoreCase = true) ||
                configuredModel.contains("thinking", ignoreCase = true)
        }
    }
}
