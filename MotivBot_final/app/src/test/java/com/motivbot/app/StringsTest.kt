package com.motivbot.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks the Turkish (values/) and Persian (values-fa/) strings against each other, the way the iOS
 * Localizable.strings files are kept in step.
 */
class StringsTest {

    private fun strings(folder: String): Map<String, String> {
        val file = File("src/main/res/$folder/strings.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as Element
            element.getAttribute("name") to element.textContent
        }
    }

    /** What the user sees: resource escapes resolved, soft hyphens (line-break hints only) removed. */
    private fun visible(text: String) = text
        .replace("\\u00AD", "")
        .replace("­", "")
        .replace("\\'", "'")
        .replace("\\\"", "\"")
        .replace("\\n", "\n")

    private val formatSpecifier = Regex("%(\\d+\\$)?[sdf]")

    private val turkish = strings("values")
    private val persian = strings("values-fa")

    @Test
    fun bothLanguagesHaveTheSameKeys() {
        assertEquals("only in values/", emptySet<String>(), turkish.keys - persian.keys)
        assertEquals("only in values-fa/", emptySet<String>(), persian.keys - turkish.keys)
    }

    @Test
    fun formatArgumentsMatch() {
        for ((key, value) in turkish) {
            val expected = formatSpecifier.findAll(value).map { it.value }.sorted().toList()
            val actual = formatSpecifier.findAll(persian.getValue(key)).map { it.value }.sorted().toList()
            assertEquals(key, expected, actual)
        }
    }

    @Test
    fun noStringIsEmpty() {
        for ((key, value) in turkish + persian.mapKeys { "fa:${it.key}" }) {
            assertTrue(key, value.isNotBlank())
        }
    }

    @Test
    fun theReflectionIsGone() {
        assertTrue(turkish.keys.none { it.startsWith("reflection_") || it == "submit_reflection" })
    }

    /** The consent says what the sheet holds: the questionnaire answers, but never the emotion text. */
    @Test
    fun consentNamesTheQuestionnaireAnswers() {
        val consent = visible(turkish.getValue("consent_body"))
        assertTrue(consent.contains("anket sorularına verdiğiniz yanıtlar"))
        assertTrue(consent.contains("Yazdığınız metin yalnızca analiz için kullanılır ve tabloya kaydedilmez."))
    }

    @Test
    fun demographicsAskOnlyAgeAndGender() {
        // The diagnosis and treatment questions were removed from the questionnaire.
        assertTrue(turkish.keys.none { it == "qa_5" || it == "qa_6" })
    }
}
