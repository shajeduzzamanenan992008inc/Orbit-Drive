package ai.orbitdrive.agent

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.brain.OnDeviceLiteRtBrain
import ai.orbitdrive.agent.voice.VoiceAssistantEngine

/**
 * Process-scoped holder for [PhoneAgentBackend] and [VoiceAssistantEngine].
 * Keeps application-scoped instances off static companion fields (zero StaticFieldLeak),
 * installs a privacy-safe crash breadcrumb handler, and reclaims idle native LLM weights under memory pressure.
 */
class OrbitDriveApplication : Application() {
    private val sharedLock = Any()

    @Volatile
    private var backendInstance: PhoneAgentBackend? = null

    @Volatile
    private var engineInstance: VoiceAssistantEngine? = null

    override fun onCreate() {
        super.onCreate()
        ai.orbitdrive.agent.core.OrbitDrivePolicy.restore(this)
        ai.orbitdrive.agent.core.GeminiApiKeyManager.ensureLoaded(this)
        ai.orbitdrive.agent.providers.AiProviderRegistry.ensureLoaded(this)
        ai.orbitdrive.agent.overlay.PrismaticCursorPreferences.reload(this)
        ai.orbitdrive.agent.overlay.PrismaticCursorRoleRouter.resetToDefault()
        installCrashBreadcrumbHandler()
    }

    private fun installCrashBreadcrumbHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val topFrame = throwable.stackTrace.firstOrNull()
                    ?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    ?: "unknown"
                // Anonymized summary only (zero user prompts, transcripts, or API keys)
                val summary = "${throwable.javaClass.simpleName}@$topFrame@${System.currentTimeMillis()}"
                getSharedPreferences("deepdive_diag", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_crash_meta", summary)
                    .commit()
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            // Reclaim idle GPU/CPU LiteRT-LM weights and persist recoverable task metadata
            if (!OnDeviceLiteRtBrain.isLoading()) {
                runCatching { OnDeviceLiteRtBrain.unload() }
            }
            runCatching {
                ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine.persistSession(this)
                ai.orbitdrive.agent.computeruse.OverlayAnnotationBridge.clear()
                ai.orbitdrive.agent.overlay.PrismaticCursorPackManager.onTrimMemory(level)
            }
        } else {
            runCatching {
                ai.orbitdrive.agent.overlay.PrismaticCursorPackManager.onTrimMemory(level)
            }
        }
    }

    fun getOrCreateSharedVoice(): Pair<PhoneAgentBackend, VoiceAssistantEngine> {
        val existingB = backendInstance
        val existingE = engineInstance
        if (existingB != null && existingE != null) return existingB to existingE
        return synchronized(sharedLock) {
            val b = backendInstance ?: PhoneAgentBackend(this).also { backendInstance = it }
            val e = engineInstance ?: VoiceAssistantEngine(this, b).also { engineInstance = it }
            b to e
        }
    }

    fun endOrbitDriveSession() {
        val voice = synchronized(sharedLock) {
            backendInstance = null
            engineInstance.also { engineInstance = null }
        }
        runCatching { voice?.endLiveCall() }
        runCatching { voice?.destroy() }
    }

    fun clearSharedEngineIfSame(target: VoiceAssistantEngine) {
        synchronized(sharedLock) {
            if (engineInstance === target) {
                engineInstance = null
            }
        }
    }
}
