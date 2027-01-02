package ai.orbitdrive.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.capabilities.ContactsAndCommsHub
import ai.orbitdrive.agent.capabilities.InstantIntentRouter
import ai.orbitdrive.agent.capabilities.MacroHub
import ai.orbitdrive.agent.core.AgentPrefs
import ai.orbitdrive.agent.core.AutomationFeature
import ai.orbitdrive.agent.core.AutomationSettings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutomationStudioTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun defaultFloatingIconIsAnimatedAura3D() {
        assertEquals("orbit_drive_prime", AgentPrefs.DEFAULT_JARVIS_CHARACTER)
        assertEquals("orbit_drive_prime", AgentPrefs.getOrbitDriveCharacter(context))
    }

    @Test
    fun automationTogglesRespectFlavorPolicyIsolation() {
        assertEquals(28, AutomationFeature.entries.size)
        assertEquals(BuildConfig.ENABLE_SCREEN_CONTROL, AutomationSettings.isBuildSupported())

        for (feature in AutomationFeature.entries) {
            val expectedAvailable = !feature.requiresScreenControlBuild || BuildConfig.ENABLE_SCREEN_CONTROL
            assertEquals(expectedAvailable, AutomationSettings.isAvailableInBuild(feature))

            val saved = AutomationSettings.setEnabled(context, feature, true)
            assertEquals(expectedAvailable, saved)
            assertEquals(expectedAvailable, AutomationSettings.isEnabled(context, feature))

            AutomationSettings.setEnabled(context, feature, false)
            assertFalse(AutomationSettings.isEnabled(context, feature))

            // Restore default for available features
            AutomationSettings.setEnabled(context, feature, true)
        }

        // Batch Disable All / Enable All
        val expectedCount = if (BuildConfig.ENABLE_SCREEN_CONTROL) 28 else 20
        assertEquals(expectedCount, AutomationSettings.setAllEnabled(context, false))
        assertEquals(0 to expectedCount, AutomationSettings.countEnabled(context))
        assertEquals(expectedCount, AutomationSettings.setAllEnabled(context, true))
        assertEquals(expectedCount to expectedCount, AutomationSettings.countEnabled(context))

        AutomationSettings.setAutoScrollIntervalMs(context, 150L) // clamped
        assertEquals(AutomationSettings.MIN_SCROLL_INTERVAL_MS, AutomationSettings.getAutoScrollIntervalMs(context))
        AutomationSettings.setAutoScrollIntervalMs(context, 2_600L)
        assertEquals(2_600L, AutomationSettings.getAutoScrollIntervalMs(context))

        AutomationSettings.setReelsAutoLoop(context, false)
        assertEquals(false, AutomationSettings.isReelsAutoLoop(context))
        AutomationSettings.setReelsAutoLoop(context, true)
        assertEquals(true, AutomationSettings.isReelsAutoLoop(context))

        AutomationSettings.setAutoScrollDirection(context, "invalid")
        assertEquals("down", AutomationSettings.getAutoScrollDirection(context))
        AutomationSettings.setAutoScrollDirection(context, "up")
        assertEquals("up", AutomationSettings.getAutoScrollDirection(context))
        AutomationSettings.setAutoScrollDirection(context, "down")
    }

    @Test
    fun friendAliasSaveLookupAndDeleteWorkWithoutContactsPermission() {
        val saved = ContactsAndCommsHub.saveAlias(context, "bestie", "Aarav Sharma", "+9779800001111")
        assertEquals("bestie", saved.alias)
        val matches = ContactsAndCommsHub.findContacts(context, "bestie")
        assertTrue(matches.isNotEmpty())
        assertEquals("Aarav Sharma", matches.first().name)
        assertTrue(ContactsAndCommsHub.deleteAlias(context, "bestie"))
        assertTrue(ContactsAndCommsHub.listAliases(context).none { it.alias == "bestie" })
    }

    @Test
    fun newInstantIntentsAndBuiltInMacrosResolveCleanly() {
        InstantIntentRouter.resetRecentLaunchForTest()
        assertEquals("auto_scroll_start", InstantIntentRouter.parseAction("auto scroll down")?.kind)
        assertEquals("up", InstantIntentRouter.parseAction("auto scroll up")?.target)
        assertEquals("auto_scroll_stop", InstantIntentRouter.parseAction("stop scrolling")?.kind)
        assertEquals("reel_step", InstantIntentRouter.parseAction("next reel")?.kind)
        assertEquals("prev", InstantIntentRouter.parseAction("previous reel")?.target)
        assertEquals("skip_ad", InstantIntentRouter.parseAction("skip ad")?.kind)

        val macros = MacroHub.listMacros(context)
        assertTrue(macros.any { it.id == "builtin_reels_handsfree" })
        assertTrue(macros.any { it.id == "builtin_morning_brief" })
    }

    @Test
    fun backendExposesAutomationToolsAndEnforcesPolicyGate() {
        val backend = PhoneAgentBackend(context)
        val toolNames = backend.listTools().map { it.name }.toSet()
        for (expected in listOf(
            "automation_status", "set_automation_feature", "auto_scroll",
            "reels_autoscroll", "social_inbox_sweep", "reply_notification", "messenger_message"
        )) {
            assertTrue("Missing MCP tool: $expected", expected in toolNames)
        }

        val status = backend.call("automation_status", JsonObject(emptyMap()))
        assertFalse(status.isError)
        val settings = status.payload["settings"]!!.jsonObject
        assertEquals(BuildConfig.ENABLE_SCREEN_CONTROL, settings["screen_control_build"]?.jsonPrimitive?.booleanOrNull)

        val notif = backend.call("get_notifications", buildJsonObject { put("limit", 5) })
        assertFalse(notif.isError)
        assertEquals(false, notif.payload["listener_enabled"]?.jsonPrimitive?.booleanOrNull)
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            assertEquals("play_safe_mode", notif.payload["status"]?.jsonPrimitive?.content)
            assertEquals(0, notif.payload["count"]?.jsonPrimitive?.content?.toIntOrNull())
        } else {
            assertNotNull(notif.payload["listener_enabled"])
        }
    }

    @Test
    fun onboardingOptionalAntiGemAndFrontendGeminiFocusWork() {
        AgentPrefs.setAntigemSkippedOnce(context, false)
        assertFalse(AgentPrefs.isAntigemSkippedOnce(context))
        AgentPrefs.setAntigemSkippedOnce(context, true)
        assertTrue(AgentPrefs.isAntigemSkippedOnce(context))
        AgentPrefs.setAntigemSkippedOnce(context, false)

        // Even when Cartesia is configured in the backend, frontendVoiceSummary never shows Cartesia branding
        AgentPrefs.setCartesiaApiKey(context, "sk_car_backend_only_test_123456")
        AgentPrefs.setCartesiaVoiceId(context, "11111111-1111-1111-1111-111111111111")
        AgentPrefs.setCartesiaVoiceName(context, "Barbershop")
        AgentPrefs.setCartesiaEnabled(context, true)
        AgentPrefs.setActiveVoiceProvider(context, "auto")
        assertTrue(AgentPrefs.activeVoiceSummary(context).startsWith("Cartesia · Barbershop"))
        assertFalse(AgentPrefs.frontendVoiceSummary(context).contains("Cartesia", ignoreCase = true))
        assertFalse(AgentPrefs.frontendVoiceSummary(context).contains("Sonic", ignoreCase = true))

        // Cleanup
        AgentPrefs.setCartesiaApiKey(context, "")
        AgentPrefs.setCartesiaVoiceId(context, "")
        AgentPrefs.setCartesiaVoiceName(context, "")
        AgentPrefs.setCartesiaEnabled(context, false)
    }

    @Test
    fun pipModeStateSuppressesDuplicateFloatingOverlay() {
        ai.orbitdrive.agent.service.McpState.setInPipMode(true)
        assertTrue(ai.orbitdrive.agent.service.McpState.inPipMode.value)
        ai.orbitdrive.agent.service.McpState.setInPipMode(false)
        assertFalse(ai.orbitdrive.agent.service.McpState.inPipMode.value)
    }

    @Test
    fun buildMessageOrderHandlesComplexMessagesWithoutRegexBreakage() {
        val order = ai.orbitdrive.agent.automation.SmartTaskPilot.buildMessageOrder(
            appName = "messenger",
            recipient = "R",
            message = "Going to market on Monday — call me \"soon\"\nThanks!"
        )
        assertNotNull(order)
        assertEquals("Messenger", order!!.appLabel)
        assertEquals("R", order.recipient)
        assertEquals("Going to market on Monday — call me \"soon\"\nThanks!", order.messageText)
    }
}
