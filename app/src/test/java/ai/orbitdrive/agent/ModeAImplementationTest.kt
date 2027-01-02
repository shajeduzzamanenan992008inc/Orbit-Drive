package ai.orbitdrive.agent

import ai.orbitdrive.agent.capabilities.AppControlHub
import ai.orbitdrive.agent.capabilities.AppFilterMode
import ai.orbitdrive.agent.capabilities.CapabilityStatus
import ai.orbitdrive.agent.capabilities.DeviceHardwareHub
import ai.orbitdrive.agent.capabilities.InstalledAppEntry
import ai.orbitdrive.agent.capabilities.ModeACapabilityRegistry
import ai.orbitdrive.agent.computeruse.ComputerActionType
import ai.orbitdrive.agent.computeruse.UniversalActionRouter
import ai.orbitdrive.agent.security.AuditCategory
import ai.orbitdrive.agent.security.AuditOutcome
import ai.orbitdrive.agent.security.ModeAAuditLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class ModeAImplementationTest {

    @Before
    fun setUp() {
        ModeAAuditLog.clear()
    }

    @Test
    fun auditLog_redactsSecretsAndSixDigitCodes() {
        val sample = "key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWx123456 sk-abcdefghijklmnopqrstuvwx Bearer eyJhbGciOiJIUzI1NiJ9 password=MyPass123 otp: 482913"
        val redacted = ModeAAuditLog.redact(sample)
        assertFalse(redacted.contains("AIzaSyAbCdEf"))
        assertFalse(redacted.contains("sk-abcdef"))
        assertFalse(redacted.contains("eyJhbGciOi"))
        assertFalse(redacted.contains("MyPass123"))
        assertFalse(redacted.contains("482913"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun auditLog_isBoundedAtHundredAndSupportsClear() {
        repeat(125) { i ->
            ModeAAuditLog.record(
                category = AuditCategory.SETTINGS,
                action = "action_$i",
                outcome = AuditOutcome.ALLOWED,
                detail = "detail_$i",
                nowMs = 1_000L + i
            )
        }
        val entries = ModeAAuditLog.entries()
        assertEquals(100, entries.size)
        assertEquals("action_124", entries.first().action)
        assertEquals("action_25", entries.last().action)
        ModeAAuditLog.clear()
        assertTrue(ModeAAuditLog.entries().isEmpty())
    }

    @Test
    fun oemGuidance_handlesMajorManufacturersAndAndroid13Tip() {
        val (xiaomiEn, xiaomiBn) = DeviceHardwareHub.resolveOemGuidance("Xiaomi", 34)
        assertTrue(xiaomiEn.contains("MIUI/HyperOS"))
        assertTrue(xiaomiEn.contains("Allow restricted settings"))
        assertTrue(xiaomiBn.contains("MIUI/HyperOS"))

        val (samsungEn, _) = DeviceHardwareHub.resolveOemGuidance("samsung", 33)
        assertTrue(samsungEn.contains("One UI"))
        assertTrue(samsungEn.contains("Never sleeping apps"))

        val (oppoEn, _) = DeviceHardwareHub.resolveOemGuidance("Realme", 31)
        assertTrue(oppoEn.contains("ColorOS/OxygenOS"))
        assertFalse(oppoEn.contains("Android 13+"))

        val (vivoEn, _) = DeviceHardwareHub.resolveOemGuidance("vivo", 34)
        assertTrue(vivoEn.contains("FuntouchOS"))

        val (genericEn, _) = DeviceHardwareHub.resolveOemGuidance("Google", 35)
        assertTrue(genericEn.contains("Standard Android"))
        assertTrue(genericEn.contains("Android 13+"))
    }

    @Test
    fun capabilityRegistry_explicitlyMarksAndroidRestrictedItems() {
        val restricted = ModeACapabilityRegistry.restrictedByAndroidItems()
        assertTrue(restricted.size >= 4)
        assertTrue(restricted.all { it.status == CapabilityStatus.RESTRICTED_BY_ANDROID })
        assertTrue(restricted.all { it.reasonEn.isNotBlank() && it.reasonBn.isNotBlank() })
        val ids = restricted.map { it.id }.toSet()
        assertTrue("restrict_toggles" in ids)
        assertTrue("restrict_credentials" in ids)
        assertTrue("restrict_system_root" in ids)
        assertTrue("restrict_private_data" in ids)
    }

    @Test
    fun universalActionRouter_supportsPart11BanglaAndEnglishCommands() {
        val flashOnBn = UniversalActionRouter.route("Flashlight চালু করো")
        assertEquals(1, flashOnBn.size)
        assertEquals("flashlight_on", flashOnBn.first().targetQuery)

        val flashOffBn = UniversalActionRouter.route("ফ্ল্যাশলাইট বন্ধ করো")
        assertEquals("flashlight_off", flashOffBn.first().targetQuery)

        val flashOnEn = UniversalActionRouter.route("turn on flashlight")
        assertEquals("flashlight_on", flashOnEn.first().targetQuery)

        val flashOffEn = UniversalActionRouter.route("turn off torch")
        assertEquals("flashlight_off", flashOffEn.first().targetQuery)

        val pdfBn = UniversalActionRouter.route("আমার Downloads-এ PDF খুঁজে দাও")
        assertEquals(ComputerActionType.READ_SCREEN, pdfBn.first().actionType)
        assertEquals("downloads_pdf", pdfBn.first().targetQuery)

        val pdfEn = UniversalActionRouter.route("find pdf in downloads")
        assertEquals("downloads_pdf", pdfEn.first().targetQuery)

        val shareBn = UniversalActionRouter.route("এই ছবিটা share করার জন্য প্রস্তুত করো")
        assertEquals("prepare_share_image", shareBn.first().targetQuery)
        assertTrue(shareBn.first().requiresConfirmation)

        val shareEn = UniversalActionRouter.route("prepare image to share")
        assertEquals("prepare_share_image", shareEn.first().targetQuery)
        assertTrue(shareEn.first().requiresConfirmation)

        val previewBn = UniversalActionRouter.route("পাঠানোর আগে আমাকে দেখাও")
        assertEquals("preview_before_send", previewBn.first().targetQuery)
        assertTrue(previewBn.first().requiresConfirmation)

        val previewEn = UniversalActionRouter.route("show me before sending")
        assertEquals("preview_before_send", previewEn.first().targetQuery)
        assertTrue(previewEn.first().requiresConfirmation)
    }

    @Test
    fun appControlHub_filtersSearchesAndPrioritizesFavorites() {
        val sample = listOf(
            InstalledAppEntry("com.android.settings", "Settings", "14", true),
            InstalledAppEntry("com.example.notes", "Quick Notes", "2.1", false),
            InstalledAppEntry("org.example.reader", "PDF Reader", "1.0", false)
        )
        val favs = setOf("org.example.reader")

        val all = AppControlHub.filterApps(sample, "", AppFilterMode.ALL, favs)
        assertEquals("org.example.reader", all.first().packageName)

        val favOnly = AppControlHub.filterApps(sample, "", AppFilterMode.FAVORITES, favs)
        assertEquals(listOf("org.example.reader"), favOnly.map { it.packageName })

        val systemOnly = AppControlHub.filterApps(sample, "", AppFilterMode.SYSTEM, favs)
        assertEquals(listOf("com.android.settings"), systemOnly.map { it.packageName })

        val userSearch = AppControlHub.filterApps(sample, "notes", AppFilterMode.USER, favs)
        assertEquals(listOf("com.example.notes"), userSearch.map { it.packageName })
    }

    @Test
    fun manifests_isolateUsageStatsToSideloadOnly() {
        val mainManifest = sequenceOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
        val sideloadManifest = sequenceOf(
            File("src/sideload/AndroidManifest.xml"),
            File("app/src/sideload/AndroidManifest.xml")
        ).firstOrNull { it.exists() }

        requireNotNull(mainManifest) { "Could not locate src/main/AndroidManifest.xml" }
        requireNotNull(sideloadManifest) { "Could not locate src/sideload/AndroidManifest.xml" }

        val mainText = mainManifest.readText()
        val sideloadText = sideloadManifest.readText()

        assertFalse(
            "Play-Safe manifest must NOT contain PACKAGE_USAGE_STATS",
            mainText.contains("PACKAGE_USAGE_STATS")
        )
        assertFalse(
            "Play-Safe manifest must NOT contain MANAGE_EXTERNAL_STORAGE",
            mainText.contains("MANAGE_EXTERNAL_STORAGE")
        )
        assertFalse(
            "Play-Safe manifest must NOT contain QUERY_ALL_PACKAGES",
            mainText.contains("QUERY_ALL_PACKAGES")
        )
        assertTrue(
            "Sideload manifest MUST contain PACKAGE_USAGE_STATS",
            sideloadText.contains("PACKAGE_USAGE_STATS")
        )
    }
}
