package ai.orbitdrive.agent.brain

import android.content.Context
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.PaidApiTierMode

enum class PaidCapabilityId(
    val title: String,
    val primaryModel: String,
    val fallbackModel: String,
    val requiresPaidKey: Boolean,
    val androidSupported: Boolean,
    val summary: String
) {
    REASONING_CHAT(
        title = "Pro Reasoning Chat",
        primaryModel = "gemini-4-carbon",
        fallbackModel = "gemini-3.8-flash",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Deep multi-step reasoning (`gemini-4-carbon` / `gemini-4-neon`) with fast fallback."
    ),
    LIVE_VOICE(
        title = "Live Voice Conversations",
        primaryModel = "gemini-4-live",
        fallbackModel = "gemini-3.8-live",
        requiresPaidKey = false,
        androidSupported = true,
        summary = "Real-time bidirectional voice sessions with automatic Live fallback."
    ),
    LIVE_TRANSLATE(
        title = "Live Speech Translation",
        primaryModel = "gemini-4-live-translate",
        fallbackModel = "gemini-3.8-live",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Real-time speech-to-speech translation over Gemini Live `v1beta`."
    ),
    SEARCH_GROUNDING(
        title = "Google Search Grounding",
        primaryModel = "gemini-helium",
        fallbackModel = "gemini-4-hydrogen",
        requiresPaidKey = false,
        androidSupported = true,
        summary = "Up-to-date answers grounded with `googleSearch` tool citations."
    ),
    MAPS_GROUNDING(
        title = "Google Maps Grounding",
        primaryModel = "gemini-helium",
        fallbackModel = "gemini-3.8-flash",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Live places and directions grounding via `googleMaps` tool."
    ),
    DOC_ANALYSIS(
        title = "Analyze Docs & Files",
        primaryModel = "gemini-helium",
        fallbackModel = "gemini-3.8-flash",
        requiresPaidKey = false,
        androidSupported = true,
        summary = "PDF, DOCX, XLSX, and PPTX analysis via MIME `inlineData`."
    ),
    DEEP_RESEARCH(
        title = "Deep Web Research",
        primaryModel = "deep-research-preview-04-2026",
        fallbackModel = "",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Autonomous multi-step web research with cited findings (Interactions API)."
    ),
    IMAGE_LAYERS(
        title = "Images & Editable SVG Layers",
        primaryModel = "gemini-nano-banana-3",
        fallbackModel = "gemini-3.1-flash-image",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "High-quality image synthesis, cutouts, and editable layered SVG output."
    ),
    VIDEO_GEN(
        title = "Video Generation (16:9 / 9:16)",
        primaryModel = "gemini-omni-1.2-flash",
        fallbackModel = "",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Text-to-video and image-to-video via Interactions API."
    ),
    MUSIC_GEN(
        title = "Music Generation",
        primaryModel = "lyria-4",
        fallbackModel = "lyria-3-clip-preview",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Full-length songs (`lyria-4` / `lyria-3.5`) and 30s clips (`lyria-3-clip-preview`)."
    ),
    DECISIONS(
        title = "Sort, Score & Decide",
        primaryModel = "gemini-decision-2",
        fallbackModel = "",
        requiresPaidKey = true,
        androidSupported = true,
        summary = "Fast calibrated yes/no checks, classification, and rubric scoring."
    ),
    EMBEDDINGS(
        title = "Semantic Search & Match",
        primaryModel = "gemini-embedding-2",
        fallbackModel = "",
        requiresPaidKey = false,
        androidSupported = true,
        summary = "Multimodal embeddings (`embedContent`) with on-device cosine similarity."
    ),
    TRANSCRIBE(
        title = "Audio Transcription",
        primaryModel = "gemini-3.5-transcribe-live",
        fallbackModel = "gemini-3.5-transcribe",
        requiresPaidKey = false,
        androidSupported = true,
        summary = "Live streaming mic transcription and pre-recorded file transcription."
    ),
    PLAYABLE_WORLD(
        title = "Interactive Playable Worlds",
        primaryModel = "models/genie-4",
        fallbackModel = "",
        requiresPaidKey = true,
        androidSupported = false,
        summary = "Browser WebRTC Live Interactions API (not yet natively supported on Android)."
    )
}

enum class PaidCapabilityStatus(val label: String) {
    READY_PAID("Ready (Paid)"),
    READY_FREE_FALLBACK("Ready (Free Key)"),
    NEEDS_PAID_KEY("Needs Paid Key"),
    BLOCKED_FREE_ONLY("Free Only Mode"),
    UNSUPPORTED_PLATFORM("WebRTC / Planned")
}

data class PaidCapabilityReadiness(
    val capability: PaidCapabilityId,
    val status: PaidCapabilityStatus,
    val activeModel: String,
    val detail: String
)

/**
 * Evaluates live readiness across all Orbit-Drive paid/advanced Gemini capabilities
 * strictly from actual saved keys and tier mode — never fakes connected states.
 */
object PaidApiCatalog {

    fun evaluate(context: Context): List<PaidCapabilityReadiness> {
        val tier = AgentPrefs.getPaidApiTierMode(context)
        val hasPaid = AgentPrefs.hasPaidGeminiApiKey(context)
        val hasFree = AgentPrefs.getEffectiveGeminiApiKey(context).isNotEmpty()
        return evaluate(tierMode = tier, hasPaidKey = hasPaid, hasFreeKey = hasFree)
    }

    fun evaluate(
        tierMode: PaidApiTierMode,
        hasPaidKey: Boolean,
        hasFreeKey: Boolean
    ): List<PaidCapabilityReadiness> = PaidCapabilityId.entries.map { cap ->
        if (!cap.androidSupported) {
            return@map PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.UNSUPPORTED_PLATFORM,
                activeModel = cap.primaryModel,
                detail = cap.summary
            )
        }
        when {
            cap.requiresPaidKey && tierMode == PaidApiTierMode.FREE_ONLY -> {
                if (cap.fallbackModel.isNotBlank() && hasFreeKey) {
                    PaidCapabilityReadiness(
                        capability = cap,
                        status = PaidCapabilityStatus.READY_FREE_FALLBACK,
                        activeModel = cap.fallbackModel,
                        detail = "Free Only mode active — falling back to ${cap.fallbackModel}."
                    )
                } else {
                    PaidCapabilityReadiness(
                        capability = cap,
                        status = PaidCapabilityStatus.BLOCKED_FREE_ONLY,
                        activeModel = cap.primaryModel,
                        detail = "Switch routing off Free Only and add a paid key to enable."
                    )
                }
            }
            cap.requiresPaidKey && hasPaidKey -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.READY_PAID,
                activeModel = cap.primaryModel,
                detail = "Paid key configured — ready to call ${cap.primaryModel}."
            )
            cap.requiresPaidKey && !hasPaidKey -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.NEEDS_PAID_KEY,
                activeModel = cap.primaryModel,
                detail = if (cap.fallbackModel.isNotBlank() && hasFreeKey) {
                    "Add a paid key for ${cap.primaryModel} (fallback ${cap.fallbackModel} available)."
                } else {
                    "Waiting for paid Gemini API key to activate ${cap.primaryModel}."
                }
            )
            tierMode == PaidApiTierMode.PREFER_PAID && hasPaidKey -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.READY_PAID,
                activeModel = cap.primaryModel,
                detail = "Routing via paid key (${cap.primaryModel})."
            )
            hasFreeKey -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.READY_FREE_FALLBACK,
                activeModel = if (cap.fallbackModel.isNotBlank()) cap.fallbackModel else cap.primaryModel,
                detail = "Ready using your existing free Gemini API key."
            )
            tierMode != PaidApiTierMode.FREE_ONLY && hasPaidKey -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.READY_PAID,
                activeModel = cap.primaryModel,
                detail = "Routing via paid key (${cap.primaryModel})."
            )
            else -> PaidCapabilityReadiness(
                capability = cap,
                status = PaidCapabilityStatus.NEEDS_PAID_KEY,
                activeModel = cap.primaryModel,
                detail = "Add a Gemini API key (free or paid) in Online AI settings."
            )
        }
    }
}
