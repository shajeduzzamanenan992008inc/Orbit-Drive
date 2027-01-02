package ai.orbitdrive.agent

import ai.orbitdrive.agent.capabilities.SideloadFullControlHub
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.UniversalActionRouter
import ai.orbitdrive.agent.overlay.PrismaticCursorRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SideloadFullControlTest {

    @Test
    fun workingInBackground_isDefaultUploadedPointerRole() {
        assertEquals(PrismaticCursorRole.WORKING_IN_BACKGROUND, PrismaticCursorRole.DEFAULT)
        assertEquals("work", PrismaticCursorRole.DEFAULT.infKey)
    }

    @Test
    fun convertedPrismaticPack_isStrictlyIsolatedToSideloadAssets() {
        val sideloadManifest = File("src/sideload/assets/prismatic_cursor_pack/manifest.json").let {
            if (it.exists()) it else File("app/src/sideload/assets/prismatic_cursor_pack/manifest.json")
        }
        assertTrue("Expected converted sideload cursor pack manifest", sideloadManifest.exists())
        val content = sideloadManifest.readText()
        assertTrue("Manifest must include WORKING_IN_BACKGROUND", content.contains("WORKING_IN_BACKGROUND"))
        assertTrue("Manifest must include 46 converted assets", content.contains("\"totalAssetCount\": 46"))

        val mainPack = File("src/main/assets/prismatic_cursor_pack").let {
            if (it.exists()) it else File("app/src/main/assets/prismatic_cursor_pack")
        }
        assertFalse("Play-Safe src/main/assets must NEVER contain prismatic_cursor_pack", mainPack.exists())
    }

    @Test
    fun universalRouter_routesGoogleAccountFactoryResetAccessibilityAndRemoteControl() {
        val acctEn = UniversalActionRouter.route("create google account").single()
        assertEquals(ComputerActionType.OPEN_SETTING, acctEn.actionType)
        assertEquals("add_google_account", acctEn.targetQuery)
        assertTrue(acctEn.requiresConfirmation)
        assertEquals("account_flow", acctEn.riskCategory)

        val acctBn = UniversalActionRouter.route("গুগল অ্যাকাউন্ট তৈরি করো").single()
        assertEquals("add_google_account", acctBn.targetQuery)
        assertTrue(acctBn.requiresConfirmation)

        val resetEn = UniversalActionRouter.route("factory reset").single()
        assertEquals("factory_reset", resetEn.targetQuery)
        assertTrue(resetEn.requiresConfirmation)
        assertEquals("destructive_confirm", resetEn.riskCategory)

        val resetBn = UniversalActionRouter.route("ফ্যাক্টরি রিসেট").single()
        assertEquals("factory_reset", resetBn.targetQuery)
        assertTrue(resetBn.requiresConfirmation)

        val acc = UniversalActionRouter.route("open accessibility settings").single()
        assertEquals("accessibility_control", acc.targetQuery)
        assertFalse(acc.requiresConfirmation)

        val remote = UniversalActionRouter.route("start remote control").single()
        assertEquals("remote_control", remote.targetQuery)
        assertTrue(remote.requiresConfirmation)
    }

    @Test
    fun sideloadFullControlHub_gatesOutEveryActionInPlaySafeBuilds() {
        if (!BuildConfig.ENABLE_SCREEN_CONTROL) {
            val sysOut = SideloadFullControlHub.performSystemAction("home")
            assertFalse(sysOut.ok)
            assertTrue(sysOut.gatedOut)

            val relayOut = SideloadFullControlHub.validateRemoteRelayEndpoint("http://127.0.0.1:8787")
            assertFalse(relayOut.ok)
            assertTrue(relayOut.gatedOut)
        } else {
            val relayOk = SideloadFullControlHub.validateRemoteRelayEndpoint("http://127.0.0.1:8787")
            assertTrue(relayOk.ok)
            assertFalse(relayOk.gatedOut)
            val relayPlainLan = SideloadFullControlHub.validateRemoteRelayEndpoint("http://192.168.1.50:8787")
            assertFalse(relayPlainLan.ok)
        }
    }

    @Test
    fun guideSteps_preserveHumanTakeoverOnCredentialsAndErase() {
        assertTrue(SideloadFullControlHub.GOOGLE_ACCOUNT_GUIDE_STEPS.any { it.contains("OTP") && it.contains("CAPTCHA") })
        assertTrue(SideloadFullControlHub.FACTORY_RESET_GUIDE_STEPS.any { it.contains("never triggers a silent wipe") })
    }
}
