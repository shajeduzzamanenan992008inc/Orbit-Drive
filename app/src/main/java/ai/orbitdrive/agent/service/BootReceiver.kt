package ai.orbitdrive.agent.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ai.orbitdrive.agent.core.AgentPrefs

/**
 * Silently restarts the persistent local OrbitDrive MCP server after phone reboot or app update
 * once the user has completed one-time setup — so AntiGem reconnects automatically with zero taps.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        ai.orbitdrive.agent.core.OrbitDrivePolicy.wake(context)
        val shouldAutoStart = AgentPrefs.isMcpPairedOnce(context) || AgentPrefs.isSetupComplete(context)
        if (!shouldAutoStart) return

        // Guarded so Android 15+ background FGS restrictions never crash on boot
        runCatching {
            McpService.start(context.applicationContext)
        }
    }
}
