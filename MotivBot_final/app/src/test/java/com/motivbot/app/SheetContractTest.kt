package com.motivbot.app

import com.motivbot.app.core.AppLanguage
import com.motivbot.app.domain.BackupReason
import com.motivbot.app.domain.MessageReaction
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.domain.ResultRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The records the app uploads, kept in google-sheets/test/app-records.json. The sheet script's tests
 * (`node --test google-sheets/test/Code.test.js`) check that it accepts every one of them, so a change to
 * [ResultRecord] that the script would refuse shows up in one of the two test suites.
 *
 * After changing [ResultRecord] on purpose, rewrite the file with
 * `UPDATE_SHEET_FIXTURE=1 ./gradlew testDebugUnitTest --tests '*SheetContractTest*'` and run the
 * script's tests.
 */
class SheetContractTest {

    private val file = File("../../google-sheets/test/app-records.json")
    private val json = Json { prettyPrint = true }

    private fun records() = buildJsonObject {
        val id = "3f2b8c1e-9a4d-4e6b-8c2a-1d5e7f9a0b3c"
        put(
            "result",
            ResultRecord.result(
                sessionId = id,
                // Not a whole second, so the timestamp has a fraction as on a phone.
                completedAtMillis = 1_795_000_000_123,
                request = Fixture.validRequest(),
                prediction = Fixture.response(),
                answers = Fixture.answers(),
                preTest = Fixture.preTest,
                preSelfEsteem = Fixture.preSelfEsteem,
                language = AppLanguage.Turkish,
            ),
        )
        put(
            "backupResult",
            ResultRecord.result(
                sessionId = id,
                completedAtMillis = 1_795_000_000_123,
                request = Fixture.validRequest(),
                // Fixed texts, so editing a backup message does not change this file.
                prediction = PredictionResponse(
                    emotions = emptyMap(),
                    messages = listOf(PredictionResponse.Message("Küçük mutluluklar da gerçektir.", "Cognitive Reframing", score = null)),
                    backupReason = BackupReason.Offline,
                ),
                answers = Fixture.answers(),
                preTest = Fixture.preTest,
                preSelfEsteem = Fixture.preSelfEsteem,
                language = AppLanguage.Turkish,
            ),
        )
        put("reactions", ResultRecord.reactions(id, mapOf(0 to MessageReaction.Like, 2 to MessageReaction.Dislike), messageCount = 3, comment = "İlk söz bana iyi geldi."))
        put("postTest", ResultRecord.postTest(id, Fixture.postTest, Fixture.postSelfEsteem))
    }

    @Test
    fun recordsMatchTheOnesTheSheetScriptIsTestedWith() {
        val records = records()
        if (System.getenv("UPDATE_SHEET_FIXTURE") == "1") {
            file.writeText(json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), records) + "\n")
        }
        assertTrue("${file.absolutePath} is missing", file.exists())
        assertEquals(
            "The app's records changed. Rewrite the fixture (see the class comment) and run node --test google-sheets/test/Code.test.js.",
            Json.parseToJsonElement(file.readText()),
            records,
        )
    }
}
