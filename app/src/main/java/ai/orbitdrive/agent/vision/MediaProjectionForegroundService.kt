package ai.orbitdrive.agent.vision

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ai.orbitdrive.agent.BuildConfig
import ai.orbitdrive.agent.MainActivity

/**
 * Opt-in foreground service (`foregroundServiceType="mediaProjection"`) registered EXCLUSIVELY in
 * `app/src/sideload/AndroidManifest.xml` (NEVER in the default Play-safe `AndroidManifest.xml`).
 *
 * Satisfies Android 14–16 (API 34–36) requirements:
 * 1. Promotes itself with `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` **before** calling
 *    `MediaProjectionManager.getMediaProjection(resultCode, data)`.
 * 2. Consumes the single-use consent `Intent` immediately and strips it from the incoming `Intent`
 *    so it can never be reused across sessions.
 * 3. Uses `START_NOT_STICKY` so Android never restarts the service with stale/missing consent data
 *    after process death.
 * 4. Exposes a persistent notification with an explicit 1-tap "Stop Sharing" action.
 */
class MediaProjectionForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            MediaProjectionSessionController.shared.onServiceStartFailed(
                "MediaProjection service is disabled in Play-safe builds."
            )
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val action = intent?.action.orEmpty()
        if (action == ACTION_STOP) {
            MediaProjectionSessionController.shared.stopAndRelease("Stopped from notification.")
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        if (intent == null || action != ACTION_START) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        val requestId = intent.getLongExtra(EXTRA_REQUEST_ID, 0L)
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        // Strip single-use consent token from the delivered intent immediately.
        intent.removeExtra(EXTRA_RESULT_DATA)

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            MediaProjectionSessionController.shared.onServiceStartFailed(
                reason = "Missing or invalid MediaProjection consent token.",
                requestId = requestId
            )
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        ensureChannel()
        val promoted = runCatching {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgsType)
            true
        }.getOrElse { err ->
            MediaProjectionSessionController.shared.onServiceStartFailed(
                reason = "Foreground mediaProjection start rejected: ${err.javaClass.simpleName}",
                requestId = requestId
            )
            false
        }

        if (!promoted) {
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        val projection = runCatching {
            projectionManager?.getMediaProjection(resultCode, resultData)
        }.getOrElse { err ->
            MediaProjectionSessionController.shared.onServiceStartFailed(
                reason = "getMediaProjection failed: ${err.javaClass.simpleName}",
                requestId = requestId
            )
            null
        }

        if (projection == null) {
            MediaProjectionSessionController.shared.onServiceStartFailed(
                reason = "Android returned no MediaProjection session.",
                requestId = requestId
            )
            stopForegroundAndSelf(startId)
            return START_NOT_STICKY
        }

        val accepted = MediaProjectionSessionController.shared.onProjectionAcquired(projection, requestId)
        if (!accepted) {
            stopForegroundAndSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        MediaProjectionSessionController.shared.stopAndRelease("MediaProjection service destroyed.")
        super.onDestroy()
    }

    private fun stopForegroundAndSelf(startId: Int? = null) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        if (startId != null) stopSelf(startId) else stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen Sharing",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shown while OrbitDrive shares your screen with your explicit consent."
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MediaProjectionForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("OrbitDrive screen sharing active")
            .setContentText("Tap Stop to end live capture immediately.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                stopPending
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "orbitdrive_screen_capture"
        private const val NOTIFICATION_ID = 4108
        private const val ACTION_START = "ai.orbitdrive.agent.action.START_MEDIA_PROJECTION"
        private const val ACTION_STOP = "ai.orbitdrive.agent.action.STOP_MEDIA_PROJECTION"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_REQUEST_ID = "request_id"

        fun start(context: Context, resultCode: Int, data: Intent, requestId: Long) {
            if (!BuildConfig.ENABLE_SCREEN_CONTROL) return
            val intent = Intent(context.applicationContext, MediaProjectionForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_REQUEST_ID, requestId)
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching {
                app.stopService(Intent(app, MediaProjectionForegroundService::class.java))
            }
        }
    }
}
