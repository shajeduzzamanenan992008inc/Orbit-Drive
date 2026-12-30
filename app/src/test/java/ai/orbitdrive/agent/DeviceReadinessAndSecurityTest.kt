package ai.orbitdrive.agent

import ai.orbitdrive.agent.brain.LocalModelManager
import ai.orbitdrive.agent.brain.OnDeviceReadiness
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.control.ExecutionOwner
import ai.orbitdrive.agent.control.ExecutionRoute
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests covering ABI compatibility guards, ExecutionControlGate authorization interlocks,
 * and SafetyFloorAndTaintGuard single-use approval semantics.
 */
class DeviceReadinessAndSecurityTest {

    @Before
    fun setUp() {
        ExecutionControlGate.resetForTest()
    }

    @Test
    fun resolveSupportedAbi_acceptsOnly64BitAbis() {
        assertEquals("arm64-v8a", LocalModelManager.resolveSupportedAbi(arrayOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("x86_64", LocalModelManager.resolveSupportedAbi(arrayOf("x86_64", "x86")))
        assertNull(LocalModelManager.resolveSupportedAbi(arrayOf("armeabi-v7a", "armeabi")))
        assertNull(LocalModelManager.resolveSupportedAbi(arrayOf("x86")))
        assertNull(LocalModelManager.resolveSupportedAbi(emptyArray()))
        assertNull(LocalModelManager.resolveSupportedAbi(null))
    }

    @Test
    fun unsupportedAbiReadiness_carriesDetectedAbis() {
        val st = OnDeviceReadiness.UnsupportedAbi("armeabi-v7a, armeabi")
        assertEquals("armeabi-v7a, armeabi", st.deviceAbis)
    }

    @Test
    fun executionControlGate_enforcesSingleFlightAndUnresolvedLatch() {
        val first = ExecutionControlGate.beginRun(ExecutionOwner.VOICE_TASK, ExecutionRoute.MULTI_REFLEX)
        assertNotNull(first)
        // Second concurrent run cannot steal an active lease when preemptPrevious = false.
        assertNull(ExecutionControlGate.beginRun(ExecutionOwner.MCP_TOOL, ExecutionRoute.MCP_DIRECT, preemptPrevious = false))

        // Unresolved outcome blocks subsequent runs and requires explicit acknowledgement to clear.
        assertTrue(ExecutionControlGate.markUnresolved(first!!, "network_dropped"))
        assertEquals(1, ExecutionControlGate.unresolvedCount())
        assertNull(ExecutionControlGate.beginRun(ExecutionOwner.MCP_TOOL, ExecutionRoute.MCP_DIRECT))

        assertFalse(ExecutionControlGate.resumeAfterUserConfirmation(userConfirmed = true, acknowledgeUnresolved = false))
        assertEquals(1, ExecutionControlGate.unresolvedCount())

        assertFalse(ExecutionControlGate.resumeAfterUserConfirmation(userConfirmed = false, acknowledgeUnresolved = true))
        assertEquals(1, ExecutionControlGate.unresolvedCount())

        assertTrue(ExecutionControlGate.resumeAfterUserConfirmation(userConfirmed = true, acknowledgeUnresolved = true))
        assertEquals(0, ExecutionControlGate.unresolvedCount())
        assertFalse(ExecutionControlGate.isUserPaused())

        val next = ExecutionControlGate.beginRun(ExecutionOwner.MCP_TOOL, ExecutionRoute.MCP_DIRECT)
        assertNotNull(next)
        assertTrue(ExecutionControlGate.finishCompleted(next!!, "ok"))
    }

    @Test
    fun executionControlGate_windowSwitchInvalidatesOnlyMcpLease() {
        val mcpLease = ExecutionControlGate.beginRun(ExecutionOwner.MCP_TOOL, ExecutionRoute.MCP_DIRECT)!!
        assertTrue(ExecutionControlGate.noteHumanWindowSwitch())
        assertFalse(ExecutionControlGate.markAttempt(mcpLease))
        assertFalse(ExecutionControlGate.isUserPaused())

        val voiceLease = ExecutionControlGate.beginRun(ExecutionOwner.VOICE_TASK, ExecutionRoute.MULTI_REFLEX)!!
        assertFalse(ExecutionControlGate.noteHumanWindowSwitch())
        assertTrue(ExecutionControlGate.markAttempt(voiceLease))
        assertTrue(ExecutionControlGate.finishCompleted(voiceLease))
    }

    @Test
    fun safetyFloor_hardDeniesPasswordFieldsAndRequiresSingleUseApproval() {
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            SafetyFloorAndTaintGuard.evaluateAction("type_text", targetLabel = "Enter password", typedText = "secret123").decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.HARD_DENY,
            SafetyFloorAndTaintGuard.evaluateAction("type_text", targetLabel = "পাসওয়ার্ড", typedText = "1234").decision
        )
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
            SafetyFloorAndTaintGuard.evaluateAction("send_sms", targetLabel = "Send").decision
        )
        val token = SafetyFloorAndTaintGuard.mintHumanApprovalToken()
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.ALLOW,
            SafetyFloorAndTaintGuard.evaluateAction("send_sms", targetLabel = "Send", humanApprovalToken = token).decision
        )
        // Single-use token must be exhausted immediately.
        assertEquals(
            SafetyFloorAndTaintGuard.GateDecision.REQUIRE_HUMAN_CONFIRMATION,
            SafetyFloorAndTaintGuard.evaluateAction("send_sms", targetLabel = "Send", humanApprovalToken = token).decision
        )
    }
}
