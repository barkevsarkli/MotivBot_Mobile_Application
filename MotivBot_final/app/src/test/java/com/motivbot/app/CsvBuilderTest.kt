package com.motivbot.app

import com.motivbot.app.domain.CsvBuilder
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.domain.SamAnswers
import com.motivbot.app.domain.SelfEsteemAnswers
import com.motivbot.app.domain.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvBuilderTest {

    @Test
    fun cellsThatWouldRunAsFormulasOpenAsText() {
        assertEquals("'=HYPERLINK(\"https://example.test\")", CsvBuilder.cell("=HYPERLINK(\"https://example.test\")"))
        assertEquals("'+1+1", CsvBuilder.cell("+1+1"))
        assertEquals("'-2+3", CsvBuilder.cell("-2+3"))
        assertEquals("'@SUM(A1)", CsvBuilder.cell("@SUM(A1)"))
        assertEquals("'\t=1", CsvBuilder.cell("\t=1"))
        // A line break at the start becomes a space, which a spreadsheet does not run.
        assertEquals(" =1", CsvBuilder.cell("\r\n=1"))
    }

    @Test
    fun ordinaryTextIsOnlyFlattened() {
        assertEquals("Kaygı sen değilsin.", CsvBuilder.cell("Kaygı sen değilsin."))
        assertEquals("bir; iki üç", CsvBuilder.cell("bir, iki\nüç"))
        assertEquals("a b c", CsvBuilder.cell("a\r\nb\rc"))
        assertEquals("2 = 2", CsvBuilder.cell("2 = 2"))
        assertEquals("", CsvBuilder.cell(""))
    }

    @Test
    fun messagesFromThePipelineAreEscaped() {
        val prediction = Fixture.response().copy(
            messages = listOf(PredictionResponse.Message(text = "=cmd|' /C calc'!A0", category = "@Validation", score = 2.0)),
        )
        val csv = CsvBuilder.build(
            sections = TestData.sections,
            answers = Fixture.answers(),
            prediction = prediction,
            request = Fixture.validRequest(),
            elevatedRisk = false,
            preTest = SamAnswers(),
            postTest = SamAnswers(),
            preSelfEsteem = SelfEsteemAnswers(),
            postSelfEsteem = SelfEsteemAnswers(),
            string = { "Metin" },
        )
        assertTrue(csv, csv.contains("\n'@Validation,2.0,'=cmd|' /C calc'!A0\n"))
        assertFalse(csv.lines().any { it.startsWith("=") || it.startsWith("@") })
    }

    @Test
    fun selfEsteemShowsEachAnswerAndItsScore() {
        val csv = CsvBuilder.build(
            sections = TestData.sections,
            answers = Fixture.answers(),
            prediction = null,
            request = null,
            elevatedRisk = false,
            preTest = Fixture.preTest,
            postTest = SamAnswers(),
            preSelfEsteem = Fixture.preSelfEsteem,
            postSelfEsteem = SelfEsteemAnswers(listOf(7, null, null, null, null, null)),
            string = { "Metin" },
        )
        // Last, after the SAM block. Item 1 scores as answered, items 2-6 as 8 - answer.
        assertTrue(csv.indexOf("SAM (1-9") < csv.indexOf("State self-esteem (BSSES-6"))
        assertTrue(
            csv,
            csv.endsWith(
                "Before answer,Before score,After answer,After score\n" +
                    "sse_1,6,6,7,7\n" +
                    "sse_2,5,3,,\n" +
                    "sse_3,6,2,,\n" +
                    "sse_4,3,5,,\n" +
                    "sse_5,4,4,,\n" +
                    "sse_6,7,1,,\n" +
                    "sse_total (6-42),,21,,\n",
            ),
        )
    }
}
