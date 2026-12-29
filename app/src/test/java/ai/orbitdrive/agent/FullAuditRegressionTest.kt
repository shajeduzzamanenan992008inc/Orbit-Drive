package ai.orbitdrive.agent

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import ai.orbitdrive.agent.agent.PhoneAgentBackend
import ai.orbitdrive.agent.brain.OrbitDriveCommandRouter
import ai.orbitdrive.agent.computeruse.AndroidComputerUseEngine
import ai.orbitdrive.agent.control.ExecutionControlGate
import ai.orbitdrive.agent.core.AgentMode
import ai.orbitdrive.agent.core.ExplicitVaultStore
import ai.orbitdrive.agent.core.OrbitDriveBrainMemoryDb
import ai.orbitdrive.agent.core.OrbitDrivePolicy
import ai.orbitdrive.agent.mcp.AntiGemLinkState
import ai.orbitdrive.agent.mcp.AntiGemSuperBridge
import ai.orbitdrive.agent.service.McpState
import ai.orbitdrive.agent.vision.ScreenVisionStreamer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Cross-module regression suite from the independent full-repository audit:
 *  - Non-destructive SQLite migrations in ExplicitVaultStore and OrbitDriveBrainMemoryDb
 *  - AntiGemSuperBridge endpoint validation aligned with network_security_config.xml
 *  - Custom boundary enforcement across voice & text in OrbitDriveCommandRouter (stops/resume still win)
 *  - ScreenVisionStreamer capture guard and release hygiene
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullAuditRegressionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ExecutionControlGate.resetForTest()
        AndroidComputerUseEngine.resetForTest()
        OrbitDrivePolicy.wake(context)
        McpState.setMode(AgentMode.ACT)
    }

    @After
    fun tearDown() {
        AndroidComputerUseEngine.resetForTest()
        ExecutionControlGate.resetForTest()
        OrbitDrivePolicy.wake(context)
        McpState.setMode(AgentMode.ACT)
        AntiGemSuperBridge.setDirectHttpUrl(context, "")
    }

    @Test
    fun explicitVaultStoreUpgradePreservesUserData() {
        val store = ExplicitVaultStore(context)
        val db = store.writableDatabase
        try {
            // Seed user rows before simulated schema upgrade.
            db.execSQL("UPDATE user_meta SET user_name = 'Enan', vibe = 'FOCUS' WHERE id = 1")
            db.insert("explicit_notes", null, ContentValues().apply {
                put("note_key", "pinned_goal")
                put("content", "Ship Orbit-Drive cleanly")
                put("updated_at", 1_700_000_000_000L)
            })
            db.insert("explicit_reminders", null, ContentValues().apply {
                put("task", "Verify device probe")
                put("due_date_iso", "2026-12-30")
            })

            // Trigger upgrade — must NOT drop existing user data!
            store.onUpgrade(db, oldVersion = 1, newVersion = 2)

            db.rawQuery("SELECT user_name, vibe FROM user_meta WHERE id = 1", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Enan", c.getString(0))
                assertEquals("FOCUS", c.getString(1))
            }
            db.rawQuery("SELECT content FROM explicit_notes WHERE note_key = 'pinned_goal'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ship Orbit-Drive cleanly", c.getString(0))
            }
            db.rawQuery("SELECT task FROM explicit_reminders", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Verify device probe", c.getString(0))
            }
        } finally {
            store.close()
        }
    }

    @Test
    fun brainMemoryDbUpgradeV1ToV2PreservesFactsAndHistory() {
        val memDb = OrbitDriveBrainMemoryDb(context)
        val db = SQLiteDatabase.create(null)
        try {
            // Simulate v1 schema without importance column or v2 tables.
            db.execSQL(
                "CREATE TABLE user_memory (id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, mem_key TEXT NOT NULL UNIQUE, mem_value TEXT NOT NULL, updated_at INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE chat_history (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, role TEXT NOT NULL, message TEXT NOT NULL, timestamp INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO user_memory (category, mem_key, mem_value, updated_at) VALUES ('pref', 'lang', 'bn', 12345)"
            )
            db.execSQL(
                "INSERT INTO chat_history (session_id, role, message, timestamp) VALUES ('s1', 'user', 'hello', 12345)"
            )

            memDb.onUpgrade(db, oldVersion = 1, newVersion = 2)

            db.rawQuery("SELECT mem_value, importance FROM user_memory WHERE mem_key = 'lang'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("bn", c.getString(0))
                assertEquals(3, c.getInt(1))
            }
            db.rawQuery("SELECT message FROM chat_history WHERE session_id = 's1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("hello", c.getString(0))
            }
        } finally {
            db.close()
            memDb.close()
        }
    }

    @Test
    fun antiGemSuperBridgeValidatesEndpointsStrictly() {
        // Allowed: https with host & no userInfo, plus loopback http.
        assertTrue(AntiGemSuperBridge.isAllowedEndpoint("https://api.example.com:8443"))
        assertTrue(AntiGemSuperBridge.isAllowedEndpoint("http://127.0.0.1:8765"))
        assertTrue(AntiGemSuperBridge.isAllowedEndpoint("http://localhost:8765/v1/chat/completions"))

        // Rejected: remote cleartext http, non-web schemes, missing host, embedded credentials.
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("http://evil.example.com:8765"))
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("file:///etc/passwd"))
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("javascript:alert(1)"))
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("content://com.android.contacts/contacts"))
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("https://user:pass@api.example.com"))
        assertFalse(AntiGemSuperBridge.isAllowedEndpoint("https://"))

        AntiGemSuperBridge.setDirectHttpUrl(context, "http://evil.example.com:8765")
        assertEquals("", AntiGemSuperBridge.getDirectHttpUrl(context))
        assertEquals(AntiGemLinkState.STANDALONE_CLOUD, AntiGemSuperBridge.currentLinkState(context))

        AntiGemSuperBridge.setDirectHttpUrl(context, "http://127.0.0.1:8765")
        assertEquals("http://127.0.0.1:8765", AntiGemSuperBridge.getDirectHttpUrl(context))
        assertEquals(AntiGemLinkState.DIRECT_HTTP, AntiGemSuperBridge.currentLinkState(context))
    }

    @Test
    fun commandRouterEnforcesCustomBoundaryAcrossVoiceAndTextButAllowsStop() = runBlocking {
        val replies = mutableListOf<String>()
        var bargeIns = 0
        val callbacks = object : OrbitDriveCommandRouter.Callbacks {
            override val speakReply: Boolean = false
            override fun onBargeIn() { bargeIns++ }
            override fun onSpeak(text: String, fastLocal: Boolean) { replies.add(text) }
            override fun onEnqueueSpeak(text: String, fastLocal: Boolean) { replies.add(text) }
        }
        val backend = PhoneAgentBackend(context)
        AndroidComputerUseEngine.setCustomInstructions("block: secretvault")

        OrbitDriveCommandRouter.handle(context, backend, "open secretvault", "voice", callbacks)
        assertTrue(
            "Expected voice boundary block reply, got: ${OrbitDriveCommandRouter.lastAssistantReply}",
            OrbitDriveCommandRouter.lastAssistantReply.contains("custom rule boundary")
        )
        assertEquals(1, bargeIns)

        OrbitDriveCommandRouter.handle(context, backend, "open secretvault now", "chat", callbacks)
        assertTrue(
            "Expected chat boundary block reply, got: ${OrbitDriveCommandRouter.lastAssistantReply}",
            OrbitDriveCommandRouter.lastAssistantReply.contains("custom rule boundary")
        )
        assertEquals(2, bargeIns)

        // Emergency stop must never be blocked by a custom boundary even if keyword overlaps.
        OrbitDriveCommandRouter.handle(context, backend, "stop", "voice", callbacks)
        assertFalse(
            "Stop must never be blocked by boundary",
            OrbitDriveCommandRouter.lastAssistantReply.contains("custom rule boundary")
        )
    }

    @Test
    fun screenVisionStreamerFailsClosedAndReleasesCleanly() {
        val streamer = ScreenVisionStreamer(
            mediaProjection = null,
            canCapture = { false },
            onFrameCaptured = {}
        )
        assertNull(streamer.captureNow(force = true))
        assertEquals(ScreenVisionStreamer.StreamHealthState.PAUSED_PROTECTED, streamer.currentState())
        streamer.release()
        assertTrue(streamer.isReleased())
        assertNull(streamer.captureNow(force = true))
    }
}
