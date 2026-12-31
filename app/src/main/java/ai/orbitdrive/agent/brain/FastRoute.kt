package ai.orbitdrive.agent.brain

import ai.orbitdrive.agent.control.OneTaskModelOverride
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.BrainProviderType
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal object FastRoute {
    fun attemptOrder(size: Int, preferred: Int) =
        (0 until size).sortedBy { if (it == preferred) 0 else 1 }

    fun offlineTurn(mode: OneTaskModelOverride, connected: Boolean) =
        mode == OneTaskModelOverride.QWEN_LOCAL || (mode == OneTaskModelOverride.AUTO && !connected)

    fun responseBudget(query: String) = IntelligenceDirector.onDeviceTokenBudget(query)

    fun online(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    fun preferNetwork(mode: OneTaskModelOverride, provider: BrainProviderType, hasKey: Boolean, connected: Boolean) =
        hasKey && provider != BrainProviderType.LOCAL_OPENAI &&
            (mode == OneTaskModelOverride.CLOUD || (mode == OneTaskModelOverride.AUTO && connected))

    fun preferNetwork(context: Context, mode: OneTaskModelOverride): Boolean {
        val provider = AgentPrefs.getBrainProvider(context)
        if (provider == BrainProviderType.LOCAL_OPENAI) return false
        val key = if (provider == BrainProviderType.GEMINI_FREE) AgentPrefs.getEffectiveGeminiApiKey(context)
            else AgentPrefs.getBrainApiKey(context)
        if (key.isNotBlank()) {
            return preferNetwork(mode, provider, hasKey = true, connected = online(context))
        }
        val orchestratorReady = runCatching {
            ai.orbitdrive.agent.providers.CentralAiOrchestrator.hasEligibleProvider(
                context = context,
                requiredCapabilities = setOf(ai.orbitdrive.agent.providers.AiCapability.TEXT_GENERATION)
            )
        }.getOrDefault(false)
        if (orchestratorReady) {
            return preferNetwork(mode, BrainProviderType.GEMINI_FREE, hasKey = true, connected = online(context))
        }
        return preferNetwork(mode, provider, false, false)
    }

    private val current = Regex("""(?i)\b(?:weather|temperature|forecast|price|prices|exchange rate|score|scores|stock price|right now|latest|today|current|live|aaj|abhi|mausam|bhav)\b|मौसम|आज|अभी|तापमान|भाव|कीमत|स्कोर|ताज़ा|ताजा|लेटेस्ट""")
    private val privateOrAction = Regex("""(?i)\b(?:i|we|my|me at|our|your|here|near me|open|click|tap|scroll|send|call|set|remind|alarm|schedule|play|turn on|turn off|make|create|generate|render|animate|draw|video|image|photo|poster|clip|battery|time now|date today|time is it|messages?|contact|location|address|password|email|otp|screen|device|phone|clipboard|mera|meri|mere)\b|मेरे|मेरी|मेरा|खोल|भेज|फोन|स्क्रीन|पासवर्ड|अलार्म|बनाओ|वीडियो|फोटो|इमेज|@|https?://""")
    fun liveFact(text: String) = current.containsMatchIn(text) && !privateOrAction.containsMatchIn(text) &&
        Regex("""(?i)\b(?:weather|forecast|temperature|price|prices|rate|score|scores|match|news|market|bitcoin|gold|stock|dollar|election|mausam|bhav|president|prime minister|ceo|population)\b|मौसम|तापमान|भाव|कीमत|स्कोर|समाचार|खबर|मैच|बाज़ार""").containsMatchIn(text)
}
