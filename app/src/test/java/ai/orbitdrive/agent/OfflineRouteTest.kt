package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.*
import ai.orbitdrive.agent.control.OneTaskModelOverride.*
import org.junit.Assert.*
import org.junit.Test

class OfflineRouteTest {
    @Test fun autoTracksConnectivity() {
        assertEquals(listOf(false,true,false), listOf(true,false,true).map { FastRoute.offlineTurn(AUTO,it) })
        assertTrue(FastRoute.offlineTurn(QWEN_LOCAL,true))
        assertFalse(FastRoute.offlineTurn(ANTIGEM,false))
    }
    @Test fun cachedBackendKeepsFallbacks() {
        assertEquals(listOf(2,0,1,3),FastRoute.attemptOrder(4,2))
        assertEquals(listOf(0,1,2),FastRoute.attemptOrder(3,8))
    }
    @Test fun creativeRequestsHaveMoreRoom() {
        assertTrue(FastRoute.responseBudget("एक कहानी लिखो") > FastRoute.responseBudget("Hello"))
        assertTrue(FastRoute.responseBudget("Write a poem") > FastRoute.responseBudget("Hi"))
    }
    @Test fun conversationDoesNotRequireScreen() {
        assertFalse(HybridOrbitDriveBrain.needsScreenContext("Where is Kathmandu?"))
        assertFalse(HybridOrbitDriveBrain.needsScreenContext("Gravity kya hai?"))
        assertTrue(HybridOrbitDriveBrain.needsScreenContext("Read this screen"))
    }
}
