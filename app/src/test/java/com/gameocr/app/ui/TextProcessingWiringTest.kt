package com.gameocr.app.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextProcessingWiringTest {
    @Test fun textProcessingHasMatchingEnglishAndChineseResources() {
        fun keys(directory: String): Set<String> {
            val xml = File("src/main/res/$directory/strings.xml")
            val entries = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml)
                .getElementsByTagName("string")
            return (0 until entries.length).map { entries.item(it).attributes.getNamedItem("name").nodeValue }
                .filter { it.removePrefix("settings_").startsWith("text_processing") }.toSet()
        }
        val english = keys("values")
        assertTrue(english.isNotEmpty())
        assertEquals(english, keys("values-zh-rCN"))
    }
}
