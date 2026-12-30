package com.gameocr.app.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class PresetCredentialWiringTest {
    @Test
    fun everySwitchEntryUsesRepositoryAndSettingsSavePassesTheLiveForm() {
        listOf(
            "src/main/java/com/gameocr/app/ui/SettingsViewModel.kt" to "repo.applyTranslationPreset(id)",
            "src/main/java/com/gameocr/app/ui/MainScreen.kt" to "repo.applyTranslationPreset(id)",
            "src/main/java/com/gameocr/app/ui/MainScreen.kt" to "repo.applyTranslationPreset(targetId, presetToSave)",
            "src/main/java/com/gameocr/app/service/CaptureService.kt" to "settingsRepository.applyTranslationPreset(preset.id)",
            "src/main/java/com/gameocr/app/ui/SettingsScreen.kt" to "saveTranslationPreset(preset, buildTranslationPresetSnapshot())",
            "src/main/java/com/gameocr/app/gallery/GalleryTranslationRepository.kt" to "settingsRepository.settingsForSnapshot(snapshot)",
        ).forEach { (path, marker) -> assertTrue(path, file(path).readText().contains(marker)) }
    }

    @Test
    fun localCredentialRecordsStayOutsideTransferObjectsAndBackup_tableDriven() {
        listOf("Settings.kt", "TranslationPresetTransfer.kt", "SettingsBundleTransfer.kt").forEach { name ->
            val source = file("src/main/java/com/gameocr/app/data/$name").readText()
            assertFalse(name, source.contains("PresetCredentialRecord"))
            assertFalse(name, source.contains("local_preset_credentials_v1_"))
        }
        // Besides shared preferences, only the token usage history database (Logs > Billing) is backed up.
        listOf("backup_rules.xml" to 1, "data_extraction_rules.xml" to 2).forEach { (name, count) ->
            val root = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }.newDocumentBuilder().parse(file("src/main/res/xml/$name"))
            val nodes = root.getElementsByTagName("include")
            val inclusions = (0 until nodes.length).map { nodes.item(it) as Element }
            val (sharedPrefs, others) = inclusions.partition { it.getAttribute("domain") == "sharedpref" }
            assertEquals(name, count, sharedPrefs.size)
            sharedPrefs.forEach { assertEquals(name, ".", it.getAttribute("path")) }
            assertEquals(name, count, others.size)
            others.forEach {
                assertEquals(name, "database", it.getAttribute("domain"))
                assertEquals(name, "token-usage.db", it.getAttribute("path"))
            }
            // An explicit include list excludes all other domains, including DataStore.
            assertEquals(name, 0, root.getElementsByTagName("exclude").length)
        }
    }

    @Test
    fun keystoreFailureCannotWriteDeviceDerivedCiphertext() {
        val source = file("src/main/java/com/gameocr/app/data/SettingsSecretCipher.kt").readText()
        val encryption = source.substringAfter("override fun encrypt(").substringBefore("override fun decrypt(")
        assertFalse(encryption.contains("fallbackKey"))
        assertFalse(encryption.contains("FALLBACK_PREFIX"))
        assertTrue(encryption.contains("getOrCreateKey()"))
        assertTrue("legacy ciphertext must remain readable", source.contains("decryptWithKey(fallbackKey"))
    }

    private fun file(path: String): File = listOf(File(path), File("app", path)).first(File::isFile)
}
