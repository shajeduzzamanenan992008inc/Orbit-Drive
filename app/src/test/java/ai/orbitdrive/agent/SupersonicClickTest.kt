package ai.orbitdrive.agent

import ai.orbitdrive.agent.accessibility.OrbitDriveAccessibilityService
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupersonicClickTest {

    @Test
    fun degenerateZeroLengthTapPathGetsNonDegenerateStroke() {
        val (ex, ey) = OrbitDriveAccessibilityService.normalizeTapEndpoint(540f, 1200f, 0f)
        assertEquals(540.5f, ex, 0.001f)
        assertEquals(1200.5f, ey, 0.001f)
        val dist = hypot((ex - 540f).toDouble(), (ey - 1200f).toDouble())
        assertTrue("Expected non-degenerate stroke >= 0.25px, got $dist", dist >= 0.25)

        val (nx, ny) = OrbitDriveAccessibilityService.normalizeTapEndpoint(540f, 1200f, 1.5f)
        assertEquals(540f, nx, 0.001f)
        assertEquals(1200f, ny, 0.001f)
    }

    @Test
    fun sendMustDescribeItsCurrentAction() {
        val commands = ai.orbitdrive.agent.automation.ScreenCommands
        assertTrue(commands.isSend("click on send button"))
        assertTrue(commands.sendControl("app:id/send", "", "Send message"))
        assertTrue(commands.sendControl("app:id/send_button", "", ""))
        assertEquals(false, commands.sendControl("app:id/send", "", "Record voice"))
        assertEquals(false, commands.sendControl("voice_or_send_button", "", ""))
        assertEquals(false, commands.sendControl("send", "Send", "Share"))
        assertEquals(false, commands.sendControl("send_money", "", "Send money"))
    }
}
