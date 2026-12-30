package ai.orbitdrive.agent
import ai.orbitdrive.agent.core.OrbitDrivePolicy
import ai.orbitdrive.agent.brain.OrbitDriveCommandRouter
import ai.orbitdrive.agent.ui.*
import org.junit.Assert.*
import org.junit.Test
class Session319Test {
    @Test fun sleepIsExplicit() {
        for (s in listOf("पूरी ऐप सो जाओ","पूरी app को quit","बंद हो जाओ","good night Jarvis","quit the whole app"))
            assertTrue(s,OrbitDrivePolicy.exits(s))
        for (s in listOf("close YouTube","stop scrolling","send good night to Mom","don't quit Jarvis","close the floating video"))
            assertFalse(s,OrbitDrivePolicy.exits(s))
    }
    @Test fun videoTaskIsNotPlayback() {
        assertEquals("video_gen",OrbitDriveCommandRouter.classifyHeavyAntiGemTask("Generate a short video of Nepal"))
        assertEquals("video_gen",OrbitDriveCommandRouter.classifyHeavyAntiGemTask("वीडियो बना दो"))
        assertNull(OrbitDriveCommandRouter.classifyHeavyAntiGemTask("Play the next video"))
    }
    @Test fun minimalSettings() {
        assertTrue(mainPages.contains(PrefPage.ACCESS))
        assertTrue(mainPages.contains(PrefPage.PHONE))
        assertEquals(PrefPage.GUIDE,mainPages.last())
        assertEquals("Listening",mcpLabel(true,true,true,null))
        assertNotEquals("Listening",mcpLabel(true,false,true,null))
    }
}
