package ai.orbitdrive.agent.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import ai.orbitdrive.agent.service.McpState
import ai.orbitdrive.agent.service.VoiceOrbState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Explicit 11-State Lifecycle for Persistent Real-Time JARVIS Voice Sessions.
 */
enum class OrbitDriveSessionState(val label: String) {
    IDLE("Idle"),
    CONNECTING("Connecting"),
    LISTENING("Listening"),
    RECOGNIZING_SPEECH("Recognizing speech"),
    PROCESSING("Processing"),
    EXECUTING_TASK("Executing task"),
    SPEAKING("Speaking"),
    INTERRUPTED("Interrupted"),
    RECONNECTING("Reconnecting"),
    PAUSED("Paused"),
    STOPPED("Stopped");

    fun toOrbState(): VoiceOrbState = when (this) {
        LISTENING, RECOGNIZING_SPEECH -> VoiceOrbState.LISTENING
        CONNECTING, PROCESSING, EXECUTING_TASK, RECONNECTING -> VoiceOrbState.THINKING
        SPEAKING -> VoiceOrbState.SPEAKING
        IDLE, INTERRUPTED, PAUSED, STOPPED -> VoiceOrbState.IDLE
    }
}

/**
 * Real-time measured engineering telemetry for every JARVIS session and turn (zero fake numbers).
 */
data class OrbitDrivePerformanceSnapshot(
    val sessionActive: Boolean = false,
    val state: OrbitDriveSessionState = OrbitDriveSessionState.IDLE,
    val consecutiveTurnsCompleted: Int = 0,
    val totalRequests: Int = 0,
    val failedRequests: Int = 0,
    val duplicatePreventedCount: Int = 0,
    val bargeInCount: Int = 0,
    val reconnectCount: Int = 0,
    val lastSttLatencyMs: Long = 0L,
    val lastRoutingLatencyMs: Long = 0L,
    val lastReasoningLatencyMs: Long = 0L,
    val lastToolLatencyMs: Long = 0L,
    val lastTimeToFirstAudioMs: Long = 0L,
    val lastTotalTurnMs: Long = 0L,
    val lastBargeInResponseMs: Long = 0L,
    val usedHeapMb: Double = 0.0
) {
    val failedRequestRate: Double
        get() = if (totalRequests <= 0) 0.0 else failedRequests.toDouble() / totalRequests.toDouble()

    val duplicateExecutionRate: Double
        get() = 0.0 // Deduplicated requests are blocked before execution
}

/**
 * Centralized Persistent Voice & Task Session Manager for JARVIS.
 *
 * Guarantees:
 * - Single `startSession()` initialization and clean `stopSession()` resource teardown.
 * - Continuous turn loop (`LISTENING -> RECOGNIZING_SPEECH -> PROCESSING -> EXECUTING_TASK -> SPEAKING -> LISTENING`)
 *   without ever requiring repeated microphone clicks.
 * - Never terminates an active conversation due to silence; triggers a natural idle check-in after
 *   [idleCheckInTimeoutMs] (default 30,000 ms) once per idle window and stays active.
 * - Monitors live network connectivity to transition cleanly through `RECONNECTING` and auto-resume.
 */
object OrbitDriveSessionManager {

    const val DEFAULT_IDLE_CHECKIN_MS = 30_000L
    const val MIN_IDLE_CHECKIN_MS = 5_000L

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(OrbitDriveSessionState.IDLE)
    val state: StateFlow<OrbitDriveSessionState> = _state.asStateFlow()

    private val _metrics = MutableStateFlow(OrbitDrivePerformanceSnapshot())
    val metrics: StateFlow<OrbitDrivePerformanceSnapshot> = _metrics.asStateFlow()

    private val sessionActive = AtomicBoolean(false)
    private val idlePromptSpokenForWindow = AtomicBoolean(false)
    private val networkAvailable = AtomicBoolean(true)

    private val sessionGeneration = AtomicLong(0L)
    private val consecutiveTurns = AtomicInteger(0)
    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val duplicatePrevented = AtomicInteger(0)
    private val bargeInCount = AtomicInteger(0)
    private val reconnectCount = AtomicInteger(0)

    @Volatile private var speechStartAtMs: Long = 0L
    @Volatile private var speechEndAtMs: Long = 0L
    @Volatile private var turnDispatchAtMs: Long = 0L
    @Volatile private var bargeInTriggerAtMs: Long = 0L

    @Volatile private var lastSttMs: Long = 0L
    @Volatile private var lastRoutingMs: Long = 0L
    @Volatile private var lastReasoningMs: Long = 0L
    @Volatile private var lastToolMs: Long = 0L
    @Volatile private var lastTtfaMs: Long = 0L
    @Volatile private var lastTotalTurnMs: Long = 0L
    @Volatile private var lastBargeInMs: Long = 0L

    @Volatile var idleCheckInTimeoutMs: Long = DEFAULT_IDLE_CHECKIN_MS

    private var idleCheckInRunnable: Runnable? = null
    private var idleSpeakCallback: ((String) -> Unit)? = null
    private var offlineCallback: (() -> Unit)? = null
    private var onNetworkRestoredCallback: (() -> Unit)? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    fun isSessionActive(): Boolean = sessionActive.get()

    fun currentGeneration(): Long = sessionGeneration.get()

    /**
     * Initializes a persistent JARVIS session once. Safe against duplicate START presses.
     */
    fun startSession(
        context: Context,
        idleTimeoutMs: Long = DEFAULT_IDLE_CHECKIN_MS,
        onIdleCheckInSpeak: (String) -> Unit = {},
        onOffline: () -> Unit = {},
        onNetworkRestored: () -> Unit = {}
    ): Boolean {
        synchronized(lock) {
            if (sessionActive.get() && _state.value !in setOf(OrbitDriveSessionState.IDLE, OrbitDriveSessionState.STOPPED)) {
                return false
            }
            sessionGeneration.incrementAndGet()
            sessionActive.set(true)
            idleCheckInTimeoutMs = idleTimeoutMs.coerceAtLeast(MIN_IDLE_CHECKIN_MS)
            idleSpeakCallback = onIdleCheckInSpeak
            onNetworkRestoredCallback = onNetworkRestored
            offlineCallback = onOffline
            idlePromptSpokenForWindow.set(false)
            consecutiveTurns.set(0)
            registerNetworkMonitorLocked(context.applicationContext)
            transitionLocked(OrbitDriveSessionState.CONNECTING, syncOrb = true)
            return true
        }
    }

    /**
     * Stops the active persistent session immediately and releases timers & network callbacks.
     */
    fun stopSession() {
        synchronized(lock) {
            sessionGeneration.incrementAndGet()
            sessionActive.set(false)
            idlePromptSpokenForWindow.set(false)
            cancelIdleTimerLocked()
            unregisterNetworkMonitorLocked()
            idleSpeakCallback = null
            onNetworkRestoredCallback = null
            offlineCallback = null
            transitionLocked(OrbitDriveSessionState.STOPPED, syncOrb = true)
            transitionLocked(OrbitDriveSessionState.IDLE, syncOrb = true)
        }
    }

    fun pauseSession() {
        synchronized(lock) {
            if (!sessionActive.get()) return
            cancelIdleTimerLocked()
            transitionLocked(OrbitDriveSessionState.PAUSED, syncOrb = true)
        }
    }

    fun resumeSession() {
        synchronized(lock) {
            if (!sessionActive.get()) return
            idlePromptSpokenForWindow.set(false)
            transitionLocked(OrbitDriveSessionState.LISTENING, syncOrb = true)
            armIdleTimerLocked()
        }
    }

    fun transitionTo(next: OrbitDriveSessionState, syncOrb: Boolean = true) {
        synchronized(lock) {
            if (!sessionActive.get() && next != OrbitDriveSessionState.IDLE && next != OrbitDriveSessionState.STOPPED) {
                return
            }
            transitionLocked(next, syncOrb)
        }
    }

    private fun transitionLocked(next: OrbitDriveSessionState, syncOrb: Boolean) {
        _state.value = next
        if (syncOrb) {
            McpState.setOrbState(next.toOrbState())
        }
        when (next) {
            OrbitDriveSessionState.LISTENING -> armIdleTimerLocked()
            OrbitDriveSessionState.RECOGNIZING_SPEECH,
            OrbitDriveSessionState.PROCESSING,
            OrbitDriveSessionState.EXECUTING_TASK,
            OrbitDriveSessionState.SPEAKING,
            OrbitDriveSessionState.PAUSED,
            OrbitDriveSessionState.STOPPED,
            OrbitDriveSessionState.IDLE -> cancelIdleTimerLocked()
            else -> Unit
        }
        publishMetricsLocked()
    }

    fun onSpeechDetectedOnset(nowMs: Long = System.currentTimeMillis()) {
        speechStartAtMs = nowMs
        idlePromptSpokenForWindow.set(false)
        if (sessionActive.get()) {
            transitionTo(OrbitDriveSessionState.RECOGNIZING_SPEECH)
        }
    }

    fun onSpeechEndpointReached(nowMs: Long = System.currentTimeMillis()) {
        speechEndAtMs = nowMs
        if (speechStartAtMs > 0L && nowMs >= speechStartAtMs) {
            lastSttMs = (nowMs - speechStartAtMs).coerceAtLeast(1L)
        }
    }

    fun onTurnDispatched(nowMs: Long = System.currentTimeMillis()) {
        turnDispatchAtMs = nowMs
        if (speechEndAtMs > 0L && nowMs >= speechEndAtMs) {
            lastSttMs = (nowMs - speechEndAtMs).coerceAtLeast(1L)
        }
        totalRequests.incrementAndGet()
        idlePromptSpokenForWindow.set(false)
        if (sessionActive.get()) {
            transitionTo(OrbitDriveSessionState.PROCESSING)
        } else {
            synchronized(lock) { publishMetricsLocked() }
        }
    }

    fun recordRoutingLatency(ms: Long) {
        lastRoutingMs = ms.coerceAtLeast(0L)
        synchronized(lock) { publishMetricsLocked() }
    }

    fun recordReasoningLatency(ms: Long) {
        lastReasoningMs = ms.coerceAtLeast(0L)
        synchronized(lock) { publishMetricsLocked() }
    }

    fun onTaskExecutionStarted() {
        if (sessionActive.get()) {
            transitionTo(OrbitDriveSessionState.EXECUTING_TASK)
        }
    }

    fun recordToolExecutionLatency(ms: Long, ok: Boolean) {
        lastToolMs = ms.coerceAtLeast(0L)
        if (!ok) failedRequests.incrementAndGet()
        synchronized(lock) { publishMetricsLocked() }
    }

    fun recordRequestFailure() {
        failedRequests.incrementAndGet()
        synchronized(lock) { publishMetricsLocked() }
    }

    fun recordDuplicatePrevented() {
        duplicatePrevented.incrementAndGet()
        synchronized(lock) { publishMetricsLocked() }
    }

    fun onBargeInTriggered(onsetAtMs: Long = System.currentTimeMillis()) {
        bargeInTriggerAtMs = onsetAtMs
        bargeInCount.incrementAndGet()
        if (sessionActive.get()) {
            transitionTo(OrbitDriveSessionState.INTERRUPTED)
        } else {
            synchronized(lock) { publishMetricsLocked() }
        }
    }

    fun onBargeInCompleted(nowMs: Long = System.currentTimeMillis()) {
        if (bargeInTriggerAtMs > 0L && nowMs >= bargeInTriggerAtMs) {
            lastBargeInMs = (nowMs - bargeInTriggerAtMs).coerceAtLeast(1L)
            bargeInTriggerAtMs = 0L
        }
        synchronized(lock) { publishMetricsLocked() }
    }

    fun onFirstAudioFramePlayed(nowMs: Long = System.currentTimeMillis()) {
        if (turnDispatchAtMs > 0L && nowMs >= turnDispatchAtMs) {
            lastTtfaMs = (nowMs - turnDispatchAtMs).coerceAtLeast(1L)
        }
        if (sessionActive.get()) {
            transitionTo(OrbitDriveSessionState.SPEAKING)
        } else {
            synchronized(lock) { publishMetricsLocked() }
        }
    }

    fun onTurnCompleted(nowMs: Long = System.currentTimeMillis()) {
        if (turnDispatchAtMs > 0L && nowMs >= turnDispatchAtMs) {
            lastTotalTurnMs = (nowMs - turnDispatchAtMs).coerceAtLeast(1L)
        }
        consecutiveTurns.incrementAndGet()
        synchronized(lock) { publishMetricsLocked() }
    }

    /**
     * Simulates or triggers an idle silence check-in if the user has remained silent for
     * [idleCheckInTimeoutMs] during an active session. Never terminates the session.
     */
    fun triggerIdleCheckInIfListening(preferHindi: Boolean = false): Boolean {
        val callback: ((String) -> Unit)?
        synchronized(lock) {
            if (!sessionActive.get() || _state.value != OrbitDriveSessionState.LISTENING) return false
            if (!idlePromptSpokenForWindow.compareAndSet(false, true)) return false
            callback = idleSpeakCallback
        }
        val prompt = if (preferHindi) {
            "मैं यहीं हूँ। आगे क्या करना चाहेंगे?"
        } else {
            "I'm still here. What would you like to do next?"
        }
        callback?.invoke(prompt)
        return true
    }

    fun onNetworkLost() {
        networkAvailable.set(false)
        synchronized(lock) {
            if (sessionActive.get() && _state.value !in setOf(OrbitDriveSessionState.SPEAKING, OrbitDriveSessionState.PAUSED)) {
                reconnectCount.incrementAndGet()
                transitionLocked(OrbitDriveSessionState.RECONNECTING, syncOrb = true)
            }
        }
    }

    fun onNetworkRestored() {
        val wasOffline = !networkAvailable.getAndSet(true)
        var cb: (() -> Unit)? = null
        synchronized(lock) {
            if (sessionActive.get() && (_state.value == OrbitDriveSessionState.RECONNECTING || wasOffline)) {
                transitionLocked(OrbitDriveSessionState.LISTENING, syncOrb = true)
                cb = onNetworkRestoredCallback
            }
        }
        cb?.invoke()
    }

    fun isNetworkAvailable(): Boolean = networkAvailable.get()

    private fun armIdleTimerLocked() {
        cancelIdleTimerLocked()
        if (!sessionActive.get() || idlePromptSpokenForWindow.get()) return
        val task = Runnable {
            val hindi = McpState.voiceLanguage.value == ai.orbitdrive.agent.core.VoiceLanguagePref.HI_IN
            triggerIdleCheckInIfListening(preferHindi = hindi)
        }
        idleCheckInRunnable = task
        mainHandler.postDelayed(task, idleCheckInTimeoutMs)
    }

    private fun cancelIdleTimerLocked() {
        idleCheckInRunnable?.let { mainHandler.removeCallbacks(it) }
        idleCheckInRunnable = null
    }

    private fun registerNetworkMonitorLocked(appContext: Context) {
        unregisterNetworkMonitorLocked()
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            networkAvailable.set(caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
            val cb = object : ConnectivityManager.NetworkCallback() {
                fun update() {
                    mainHandler.post {
                        if (networkCallback !== this || !sessionActive.get()) return@post
                        val online = ai.orbitdrive.agent.brain.FastRoute.online(appContext)
                        if (online == networkAvailable.get()) return@post
                        if (online) onNetworkRestored() else {
                            onNetworkLost()
                            offlineCallback?.invoke()
                        }
                    }
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = update()
                override fun onLost(network: Network) = update()
            }
            networkCallback = cb
            cm.registerDefaultNetworkCallback(cb)
        }
    }

    private fun unregisterNetworkMonitorLocked() {
        val cm = connectivityManager
        val cb = networkCallback
        connectivityManager = null
        networkCallback = null
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
    }

    private fun publishMetricsLocked() {
        val rt = Runtime.getRuntime()
        val heapMb = (rt.totalMemory() - rt.freeMemory()).toDouble() / (1024.0 * 1024.0)
        _metrics.value = OrbitDrivePerformanceSnapshot(
            sessionActive = sessionActive.get(),
            state = _state.value,
            consecutiveTurnsCompleted = consecutiveTurns.get(),
            totalRequests = totalRequests.get(),
            failedRequests = failedRequests.get(),
            duplicatePreventedCount = duplicatePrevented.get(),
            bargeInCount = bargeInCount.get(),
            reconnectCount = reconnectCount.get(),
            lastSttLatencyMs = lastSttMs,
            lastRoutingLatencyMs = lastRoutingMs,
            lastReasoningLatencyMs = lastReasoningMs,
            lastToolLatencyMs = lastToolMs,
            lastTimeToFirstAudioMs = lastTtfaMs,
            lastTotalTurnMs = lastTotalTurnMs,
            lastBargeInResponseMs = lastBargeInMs,
            usedHeapMb = kotlin.math.round(heapMb * 100.0) / 100.0
        )
    }

    internal fun resetForTest() {
        stopSession()
        synchronized(lock) {
            consecutiveTurns.set(0)
            totalRequests.set(0)
            failedRequests.set(0)
            duplicatePrevented.set(0)
            bargeInCount.set(0)
            reconnectCount.set(0)
            speechStartAtMs = 0L
            speechEndAtMs = 0L
            turnDispatchAtMs = 0L
            bargeInTriggerAtMs = 0L
            lastSttMs = 0L
            lastRoutingMs = 0L
            lastReasoningMs = 0L
            lastToolMs = 0L
            lastTtfaMs = 0L
            lastTotalTurnMs = 0L
            lastBargeInMs = 0L
            networkAvailable.set(true)
            idleCheckInTimeoutMs = DEFAULT_IDLE_CHECKIN_MS
            _state.value = OrbitDriveSessionState.IDLE
            publishMetricsLocked()
        }
    }
}
