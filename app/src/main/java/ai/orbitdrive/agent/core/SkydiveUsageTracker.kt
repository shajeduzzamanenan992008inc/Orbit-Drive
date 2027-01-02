package ai.orbitdrive.agent.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SkydiveUsageSnapshot(
    val dateKey: String = "",
    val listeningSecondsToday: Long = 0L,
    val backgroundSecondsToday: Long = 0L,
    val taskTurnsToday: Int = 0,
    val thresholdMinutes: Int = 0, // 0 = no auto-pause
    val pausedForThreshold: Boolean = false,
    val thresholdAcknowledgedForBlock: Int = 0,
    val preservedDraft: String = "",
    val lastNotice: String = ""
) {
    val totalMinutesToday: Double get() = listeningSecondsToday / 60.0
    val backgroundMinutesToday: Double get() = backgroundSecondsToday / 60.0
    val progressFraction: Float
        get() = if (thresholdMinutes <= 0) 0f
        else ((totalMinutesToday / thresholdMinutes.toDouble()).toFloat()).coerceIn(0f, 1f)
}

/**
 * Tracks local live-session listening time and task turns against a user-configurable
 * pause threshold so Orbit-Drive warns and pauses before unintended provider usage.
 *
 * Raw audio and video frames are NEVER stored here — only aggregate duration counters
 * and an in-memory/transient paused draft string when the user pauses at a threshold.
 */
object SkydiveUsageTracker {

    private const val PREFS_NAME = "orbitdrive_usage_tracker"
    private const val KEY_DATE = "date_key"
    private const val KEY_LISTEN_SEC = "listen_sec"
    private const val KEY_BG_SEC = "bg_sec"
    private const val KEY_TASK_TURNS = "task_turns"
    private const val KEY_THRESHOLD_MIN = "threshold_min"
    private const val KEY_ACK_BLOCK = "ack_block"

    val THRESHOLD_OPTIONS_MINUTES = listOf(0, 15, 30, 60)

    private val _state = MutableStateFlow(SkydiveUsageSnapshot(dateKey = todayKey()))
    val state: StateFlow<SkydiveUsageSnapshot> = _state.asStateFlow()

    private fun todayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context, nowMs: Long = System.currentTimeMillis()): SkydiveUsageSnapshot {
        val today = todayKey(nowMs)
        val p = prefs(context)
        val savedDate = p.getString(KEY_DATE, "").orEmpty()
        val threshold = p.getInt(KEY_THRESHOLD_MIN, 0).let { if (it in THRESHOLD_OPTIONS_MINUTES) it else 0 }
        val snap = if (savedDate == today) {
            SkydiveUsageSnapshot(
                dateKey = today,
                listeningSecondsToday = p.getLong(KEY_LISTEN_SEC, 0L).coerceAtLeast(0L),
                backgroundSecondsToday = p.getLong(KEY_BG_SEC, 0L).coerceAtLeast(0L),
                taskTurnsToday = p.getInt(KEY_TASK_TURNS, 0).coerceAtLeast(0),
                thresholdMinutes = threshold,
                thresholdAcknowledgedForBlock = p.getInt(KEY_ACK_BLOCK, 0).coerceAtLeast(0),
                preservedDraft = _state.value.preservedDraft,
                pausedForThreshold = _state.value.pausedForThreshold
            )
        } else {
            p.edit()
                .putString(KEY_DATE, today)
                .putLong(KEY_LISTEN_SEC, 0L)
                .putLong(KEY_BG_SEC, 0L)
                .putInt(KEY_TASK_TURNS, 0)
                .putInt(KEY_ACK_BLOCK, 0)
                .apply()
            SkydiveUsageSnapshot(dateKey = today, thresholdMinutes = threshold)
        }
        _state.value = snap
        return snap
    }

    fun setThresholdMinutes(context: Context, minutes: Int) {
        val safe = if (minutes in THRESHOLD_OPTIONS_MINUTES) minutes else 0
        val cur = load(context)
        prefs(context).edit().putInt(KEY_THRESHOLD_MIN, safe).apply()
        val next = cur.copy(
            thresholdMinutes = safe,
            pausedForThreshold = if (safe == 0) false else cur.pausedForThreshold,
            lastNotice = if (safe == 0) "Usage pause threshold turned off." else "Will pause and ask every $safe min of listening."
        )
        _state.value = next
    }

    fun recordListeningSeconds(
        context: Context,
        seconds: Long,
        inBackground: Boolean = false,
        currentDraft: String = ""
    ): Boolean {
        if (seconds <= 0L) return _state.value.pausedForThreshold
        val cur = load(context)
        val newListen = cur.listeningSecondsToday + seconds
        val newBg = cur.backgroundSecondsToday + if (inBackground) seconds else 0L
        val shouldPause = cur.thresholdMinutes > 0 &&
            ((newListen / 60L) / cur.thresholdMinutes).toInt() > cur.thresholdAcknowledgedForBlock
        val savedDraft = if (shouldPause && currentDraft.isNotBlank()) currentDraft else cur.preservedDraft
        prefs(context).edit()
            .putString(KEY_DATE, cur.dateKey)
            .putLong(KEY_LISTEN_SEC, newListen)
            .putLong(KEY_BG_SEC, newBg)
            .apply()
        _state.value = cur.copy(
            listeningSecondsToday = newListen,
            backgroundSecondsToday = newBg,
            pausedForThreshold = shouldPause || cur.pausedForThreshold,
            preservedDraft = savedDraft,
            lastNotice = if (shouldPause) {
                "Paused at ${newListen / 60L} min listening threshold. Your draft is saved — continue or stop."
            } else {
                cur.lastNotice
            }
        )
        return _state.value.pausedForThreshold
    }

    fun recordTaskTurn(context: Context) {
        val cur = load(context)
        val nextTurns = cur.taskTurnsToday + 1
        prefs(context).edit()
            .putString(KEY_DATE, cur.dateKey)
            .putInt(KEY_TASK_TURNS, nextTurns)
            .apply()
        _state.value = cur.copy(taskTurnsToday = nextTurns)
    }

    fun preserveDraft(draft: String) {
        _state.value = _state.value.copy(preservedDraft = draft)
    }

    fun continueAfterThreshold(context: Context): String {
        val cur = load(context)
        val nextBlock = if (cur.thresholdMinutes > 0) {
            ((cur.listeningSecondsToday / 60L) / cur.thresholdMinutes).toInt()
        } else 0
        prefs(context).edit().putInt(KEY_ACK_BLOCK, nextBlock).apply()
        val draft = cur.preservedDraft
        _state.value = cur.copy(
            pausedForThreshold = false,
            thresholdAcknowledgedForBlock = nextBlock,
            lastNotice = "Resumed — draft preserved."
        )
        return draft
    }

    fun stopAtThreshold(context: Context) {
        val cur = load(context)
        _state.value = cur.copy(
            pausedForThreshold = false,
            lastNotice = "Stopped at usage limit."
        )
    }

    fun resetDailyCounters(context: Context) {
        val today = todayKey()
        prefs(context).edit()
            .putString(KEY_DATE, today)
            .putLong(KEY_LISTEN_SEC, 0L)
            .putLong(KEY_BG_SEC, 0L)
            .putInt(KEY_TASK_TURNS, 0)
            .putInt(KEY_ACK_BLOCK, 0)
            .apply()
        _state.value = SkydiveUsageSnapshot(
            dateKey = today,
            thresholdMinutes = _state.value.thresholdMinutes,
            lastNotice = "Daily usage counters reset."
        )
    }

    internal fun resetForTest() {
        _state.value = SkydiveUsageSnapshot(dateKey = todayKey())
    }
}
