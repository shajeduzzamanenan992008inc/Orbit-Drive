package ai.orbitdrive.agent

import ai.orbitdrive.agent.computeruse.AnyDeskGestureMath
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.CrossDeviceRelayClient
import ai.orbitdrive.agent.computeruse.TargetDevice
import ai.orbitdrive.agent.computeruse.UniversalActionRouter
import ai.orbitdrive.agent.permissions.AdbDiagnosticsHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UniversalCrossDeviceUpgradeTest {

    @Test
    fun universalRouter_handlesCompoundEnglishSettingsWorkflow() {
        val steps = UniversalActionRouter.route("Open Settings, then search for Wi-Fi, then tap Network")
        assertEquals(3, steps.size)
        assertEquals(ComputerActionType.OPEN_APP, steps[0].actionType)
        assertEquals("Settings", steps[0].targetAppOrWindow)
        assertEquals(TargetDevice.ANDROID, steps[0].device)

        assertEquals(ComputerActionType.TYPE_TEXT, steps[1].actionType)
        assertEquals("Wi-Fi", steps[1].text)
        assertFalse(steps[1].requiresConfirmation)

        assertEquals(ComputerActionType.TAP, steps[2].actionType)
        assertEquals("Network", steps[2].targetQuery)
    }

    @Test
    fun universalRouter_handlesCrossDevicePcToPhoneClipboardHandoff() {
        val steps = UniversalActionRouter.route("Open Chrome on PC, copy, then paste on phone")
        assertEquals(3, steps.size)
        assertEquals(TargetDevice.DESKTOP, steps[0].device)
        assertEquals("Chrome", steps[0].targetAppOrWindow)

        assertEquals(TargetDevice.DESKTOP, steps[1].device)
        assertEquals("copy_clipboard", steps[1].targetQuery)

        assertEquals(TargetDevice.ANDROID, steps[2].device)
        assertEquals("paste_clipboard", steps[2].targetQuery)
    }

    @Test
    fun universalRouter_handlesBanglaCompoundAndGlobalActions() {
        val steps = UniversalActionRouter.route("সেটিংস খোলো, তারপর নিচে স্ক্রল করো, তারপর ব্যাক")
        assertEquals(3, steps.size)
        assertEquals(ComputerActionType.OPEN_APP, steps[0].actionType)
        assertEquals("সেটিংস", steps[0].targetAppOrWindow)

        assertEquals(ComputerActionType.SCROLL, steps[1].actionType)
        assertEquals("down", steps[1].direction)

        assertEquals(ComputerActionType.PRESS_BACK, steps[2].actionType)
        assertEquals("back", steps[2].globalAction)
    }

    @Test
    fun universalRouter_gatesHighRiskAndSystemConfirmActions() {
        val sendStep = UniversalActionRouter.route("tap Send").single()
        assertTrue(sendStep.requiresConfirmation)
        assertEquals("confirm_required", sendStep.riskCategory)

        val lockStep = UniversalActionRouter.route("lock screen").single()
        assertEquals("lock_screen", lockStep.globalAction)
        assertTrue(lockStep.requiresConfirmation)
        assertEquals("system_confirm", lockStep.riskCategory)

        val bnPay = UniversalActionRouter.route("পেমেন্ট পাঠাও").single()
        assertTrue(bnPay.requiresConfirmation)
    }

    @Test
    fun universalRouter_resolvesPackagesDynamicallyWithoutAllowlist() {
        val installed = mapOf(
            "com.android.settings" to "Settings",
            "org.mozilla.firefox" to "Firefox Browser",
            "com.unity3d.samplegame" to "Galaxy Runner"
        )
        assertEquals("org.mozilla.firefox", UniversalActionRouter.resolveDynamicPackage("firefox", installed))
        assertEquals("com.unity3d.samplegame", UniversalActionRouter.resolveDynamicPackage("Galaxy", installed))
        assertEquals("com.android.settings", UniversalActionRouter.resolveDynamicPackage("com.android.settings", installed))
        assertNull(UniversalActionRouter.resolveDynamicPackage("nonexistent_app_xyz", installed))
    }

    @Test
    fun anyDeskGestureMath_supportsAllEightGlobalActionsAndMultiMonitor() {
        val expected = setOf(
            "back", "home", "recents", "notifications",
            "quick_settings", "split_screen", "lock_screen", "power_dialog"
        )
        assertEquals(expected, AnyDeskGestureMath.SUPPORTED_GLOBAL_ACTIONS)
        expected.forEach { action ->
            assertEquals(action, AnyDeskGestureMath.normalizeGlobalAction("  ${action.uppercase()} "))
        }
        assertNull(AnyDeskGestureMath.normalizeGlobalAction("format_disk"))

        val secondary = AnyDeskGestureMath.MonitorBounds(originX = 1920, originY = 0, width = 2560, height = 1440)
        assertEquals(1920 + 1280 to 720, AnyDeskGestureMath.mapNormalizedToMonitor(500, 500, secondary))
        assertEquals(1920 + 2559 to 0, AnyDeskGestureMath.mapNormalizedToMonitor(1500, -100, secondary))

        assertEquals(75L, AnyDeskGestureMath.computeFlingDurationMs(10L))
        assertEquals(160L, AnyDeskGestureMath.computeFlingDurationMs(500L))
        assertEquals(110L, AnyDeskGestureMath.computeFlingDurationMs(110L))
    }

    @Test
    fun adbDiagnosticsHelper_isReadOnlyAndVersionAware() {
        val api29 = AdbDiagnosticsHelper.buildSnapshot(
            sdkInt = 29,
            developerOptionsEnabled = false,
            usbAdbEnabled = false,
            wirelessAdbEnabled = true
        )
        assertFalse(api29.supportsWirelessDebuggingApi)
        assertFalse(api29.wirelessAdbEnabled)
        assertFalse(api29.anyAdbChannelActive)
        assertTrue(api29.toSummaryLine().contains("core Sideload works without ADB"))

        val api34 = AdbDiagnosticsHelper.buildSnapshot(
            sdkInt = 34,
            developerOptionsEnabled = true,
            usbAdbEnabled = false,
            wirelessAdbEnabled = true
        )
        assertTrue(api34.supportsWirelessDebuggingApi)
        assertTrue(api34.wirelessAdbEnabled)
        assertTrue(api34.anyAdbChannelActive)
        assertTrue(api34.setupSteps.any { it.contains("Allow restricted settings") })
    }

    @Test
    fun crossDeviceRelayClient_enforcesTlsAndMatchesPythonCanonicalFormat() {
        assertTrue(CrossDeviceRelayClient.evaluateEndpoint("http://127.0.0.1:8787").allowed)
        assertTrue(CrossDeviceRelayClient.evaluateEndpoint("http://localhost:8787").allowed)
        assertFalse(CrossDeviceRelayClient.evaluateEndpoint("http://192.168.1.50:8787").allowed)
        assertTrue(CrossDeviceRelayClient.evaluateEndpoint("https://192.168.1.50:8787").allowed)
        assertFalse(CrossDeviceRelayClient.evaluateEndpoint("ftp://127.0.0.1:8787").allowed)

        val canonical = CrossDeviceRelayClient.canonicalMessage(
            timestampSec = 1700000000L,
            nonce = "a1b2c3d4e5f60718",
            method = "post",
            path = "command",
            payloadJson = "{}"
        )
        assertEquals("1700000000|a1b2c3d4e5f60718|POST|/command|{}", canonical)

        val token = "test-pairing-token-not-a-real-secret-0123456789"
        val env = CrossDeviceRelayClient.signEnvelope(
            secretToken = token,
            method = "POST",
            path = "/command",
            payloadJson = CrossDeviceRelayClient.buildCommandPayload(TargetDevice.DESKTOP, "move_cursor", """{"x_norm":500,"y_norm":500}"""),
            timestampSec = 1700000000L
        )
        assertTrue(CrossDeviceRelayClient.verifyEnvelope(token, env, nowSec = 1700000010L))
        assertFalse(CrossDeviceRelayClient.verifyEnvelope(token, env, nowSec = 1700000120L))
        assertFalse(CrossDeviceRelayClient.verifyEnvelope(token, env.copy(payloadJson = "{}"), nowSec = 1700000010L))

        val n1 = CrossDeviceRelayClient.generateNonce()
        val n2 = CrossDeviceRelayClient.generateNonce()
        assertNotEquals(n1, n2)
        assertTrue(n1.length >= 24)
    }

    @Test
    fun playSafeManifest_hasZeroSideloadLeaks() {
        val manifest = File("src/main/AndroidManifest.xml").let {
            if (it.exists()) it else File("app/src/main/AndroidManifest.xml")
        }
        assertTrue("Expected main AndroidManifest.xml to exist", manifest.exists())
        val content = manifest.readText()
        val forbidden = listOf(
            "MANAGE_EXTERNAL_STORAGE",
            "QUERY_ALL_PACKAGES",
            "SYSTEM_ALERT_WINDOW",
            "FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "BIND_ACCESSIBILITY_SERVICE",
            "BIND_NOTIFICATION_LISTENER_SERVICE",
            "SEND_SMS",
            "CALL_PHONE",
            "READ_CONTACTS",
            "OrbitDriveAccessibilityService",
            "OrbitDriveNotificationService",
            "OverlayService",
            "MediaProjectionForegroundService"
        )
        forbidden.forEach { token ->
            assertFalse("Play-Safe manifest leaked forbidden token: $token", content.contains(token))
        }
    }
}
