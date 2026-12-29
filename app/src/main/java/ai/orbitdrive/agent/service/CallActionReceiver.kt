package ai.orbitdrive.agent.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ai.orbitdrive.agent.voice.VoiceAssistantEngine

/** Only immutable, app-owned PiP actions can reach this private receiver. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (ai.orbitdrive.agent.core.OrbitDrivePolicy.asleep(context)) return
        if (!McpState.isInLiveCall.value) return
        val engine = VoiceAssistantEngine.getShared(context.applicationContext).second
        when (intent.action) {
            "ai.orbitdrive.agent.MUTE" -> engine.toggleCallMute()
            "ai.orbitdrive.agent.END" -> engine.endLiveCall()
        }
    }
}
