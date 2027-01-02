package ai.orbitdrive.agent

import ai.orbitdrive.agent.permissions.OrbitDrivePermissionsState
import ai.orbitdrive.agent.permissions.PermissionChecker
import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionsAndBatteryTest {

    @Test
    fun mergedManifestIncludesBatteryAndExpandedPlaySafePermissions() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions.orEmpty().toSet()

        val expected = listOf(
            Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Manifest.permission.WRITE_SETTINGS,
            Manifest.permission.ACCESS_NOTIFICATION_POLICY,
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
            Manifest.permission.SCHEDULE_EXACT_ALARM,
            Manifest.permission.VIBRATE,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
        expected.forEach { perm ->
            assertTrue("Expected permission missing from merged manifest: $perm", requested.contains(perm))
        }
    }

    @Test
    fun openBatteryOptimizationRequestsDirectDialogWhenRestricted() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, false)

        PermissionChecker.openBatteryOptimizationSettings(context)

        val next = shadowOf(context).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, next.action)
        assertEquals("package:${context.packageName}", next.data?.toString())
    }

    @Test
    fun openBatteryOptimizationOpensSettingsListWhenAlreadyUnrestricted() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, true)

        PermissionChecker.openBatteryOptimizationSettings(context)

        val next = shadowOf(context).nextStartedActivity
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, next.action)
    }

    @Test
    fun permissionsStateCountsAllAvailablePermissions() {
        val empty = OrbitDrivePermissionsState()
        assertEquals(0, empty.grantedCount)
        assertEquals(if (BuildConfig.ENABLE_SCREEN_CONTROL) 18 else 10, empty.totalAvailableCount)

        val allSafe = OrbitDrivePermissionsState(
            microphone = true,
            backgroundAlert = true,
            batteryUnrestricted = true,
            writeSettings = true,
            dndPolicy = true,
            camera = true,
            coarseLocation = true,
            bluetoothConnect = true,
            calendar = true,
            exactAlarm = true
        )
        assertEquals(10, allSafe.grantedCount)
    }
}
