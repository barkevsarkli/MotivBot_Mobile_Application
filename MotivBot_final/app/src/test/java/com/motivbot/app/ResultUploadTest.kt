package com.motivbot.app

import com.motivbot.app.core.AppLanguage
import com.motivbot.app.data.remote.HttpRequest
import com.motivbot.app.data.remote.HttpResponse
import com.motivbot.app.data.remote.HttpTransport
import com.motivbot.app.data.remote.LineStream
import com.motivbot.app.data.upload.ResultSheetClient
import com.motivbot.app.domain.AppScreen
import com.motivbot.app.domain.MessageReaction
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.domain.ResultRecord
import com.motivbot.app.domain.SamAnswers
import com.motivbot.app.domain.SelfEsteemAnswers
import com.motivbot.app.ui.WellBeingViewModel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class ResultRecordTest {

    private fun record(): JsonObject = ResultRecord.result(
        sessionId = "id-1",
        completedAtMillis = 1_795_000_000_000,
        request = Fixture.validRequest(),
        prediction = Fixture.response(),
        answers = Fixture.answers(),
        preTest = Fixture.preTest,
        preSelfEsteem = Fixture.preSelfEsteem,
        language = AppLanguage.Turkish,
    )

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun holdsOnlyTheStudyColumns() {
        val record = record()
        assertEquals(
            listOf(
                "session_id", "completed_at",
                "sam_pre_valence", "sam_pre_arousal", "sam_pre_dominance",
                "sam_post_valence", "sam_post_arousal", "sam_post_dominance",
                "sse_pre_1", "sse_pre_2", "sse_pre_3", "sse_pre_4", "sse_pre_5", "sse_pre_6", "sse_pre_total",
                "sse_post_1", "sse_post_2", "sse_post_3", "sse_post_4", "sse_post_5", "sse_post_6", "sse_post_total",
                "gender", "age", "emotion_text",
                "phq9_1", "phq9_2", "phq9_3", "phq9_4", "phq9_5", "phq9_6", "phq9_7", "phq9_8", "phq9_9", "phq9_total",
                "attention_check",
                "gad7_1", "gad7_2", "gad7_3", "gad7_4", "gad7_5", "gad7_6", "gad7_7", "gad7_total",
                "rses_1", "rses_2", "rses_3", "rses_4", "rses_5", "rses_6", "rses_7", "rses_8", "rses_9", "rses_10", "rses_total",
                "Anxiety_Fear_Worry", "Anxiety_Fear_Worry_level",
                "Depression_Hopelessness_Sadness", "Depression_Hopelessness_Sadness_level",
                "Self_Esteem_Issue", "Self_Esteem_Issue_level",
                "Positive_Affect", "Positive_Affect_level",
                "Negative_Affect", "Negative_Affect_level",
                "message_source", "backup_reason",
                "message_1", "message_1_category", "message_1_relevance", "message_1_feedback",
                "message_2", "message_2_category", "message_2_relevance", "message_2_feedback",
                "message_3", "message_3_category", "message_3_relevance", "message_3_feedback",
                "language",
            ),
            record.keys.toList(),
        )
        assertEquals("id-1", record.text("session_id"))
        assertEquals("2026-11-18T11:06:40Z", record.text("completed_at"))
        assertEquals("Female", record.text("gender"))
        assertEquals("25", record.text("age"))
        assertEquals("Bugün çok yorgun ve endişeli hissediyorum.", record.text("emotion_text"))
        assertEquals("tr", record.text("language"))
        assertEquals("0.88", record.text("Anxiety_Fear_Worry"))
        assertEquals("High", record.text("Anxiety_Fear_Worry_level"))
        assertEquals("No", record.text("Self_Esteem_Issue_level"))
        assertEquals("model", record.text("message_source"))
        assertEquals(JsonNull, record["backup_reason"])
        assertEquals(JsonPrimitive(4), record["sam_pre_valence"])
        assertEquals(JsonPrimitive(6), record["sam_pre_arousal"])
        assertEquals(JsonPrimitive(3), record["sam_pre_dominance"])
        assertEquals(JsonNull, record["sam_post_valence"])
        // Self-esteem answers 6 5 6 3 4 7 are sent as their scores: item 1 as answered, items 2-6 as 8 - answer.
        assertEquals(listOf(6, 3, 2, 5, 4, 1).map(::JsonPrimitive), (1..6).map { record["sse_pre_$it"] })
        assertEquals(JsonPrimitive(21), record["sse_pre_total"])
        assertEquals(List(6) { JsonNull }, (1..6).map { record["sse_post_$it"] })
        assertEquals(JsonNull, record["sse_post_total"])
        // Fixture answers: PHQ-9 1 2 1 0 2 1 1 2 0, attention check 0, GAD-7 all 2, RSES 3 2 1 2 0 3 2 1 1 0.
        assertEquals(
            listOf(1, 2, 1, 0, 2, 1, 1, 2, 0).map(::JsonPrimitive),
            (1..9).map { record["phq9_$it"] },
        )
        assertEquals(JsonPrimitive(10), record["phq9_total"])
        assertEquals(JsonPrimitive(0), record["attention_check"])
        assertEquals(List(7) { JsonPrimitive(2) }, (1..7).map { record["gad7_$it"] })
        assertEquals(JsonPrimitive(14), record["gad7_total"])
        assertEquals(
            listOf(3, 2, 1, 2, 0, 3, 2, 1, 1, 0).map(::JsonPrimitive),
            (1..10).map { record["rses_$it"] },
        )
        // Items 3, 5, 8, 9 and 10 are reversed: 3+2+2+2+3+3+2+2+2+3 = 24.
        assertEquals(JsonPrimitive(24), record["rses_total"])
        assertEquals("Korkunun üstesinden gelebilirsin.", record.text("message_3"))
        assertEquals("Action-Oriented Encouragement", record.text("message_3_category"))
        assertEquals(JsonPrimitive(2.501), record["message_3_relevance"])
        assertEquals(JsonNull, record["message_3_feedback"])
    }

    @Test
    fun aMessageScoreOutsideTheSheetRangeIsLeftEmpty() {
        val messages = listOf(Double.NaN, Double.POSITIVE_INFINITY, 150.0, -3.5).map {
            PredictionResponse.Message(text = "m", category = "c".repeat(ResultRecord.MAX_CATEGORY_LENGTH + 20), score = it)
        }
        val record = ResultRecord.result(
            "id-1", 0, Fixture.validRequest(), Fixture.response().copy(messages = messages), Fixture.answers(), Fixture.preTest, Fixture.preSelfEsteem,
            AppLanguage.Turkish,
        )
        assertEquals(listOf(JsonNull, JsonNull, JsonNull, JsonPrimitive(-3.5)), (1..4).map { record["message_${it}_relevance"] })
        assertEquals(ResultRecord.MAX_CATEGORY_LENGTH, record.text("message_1_category").length)
    }

    @Test
    fun holdsTheEmotionTextAndTheLanguageOfThePersianAssessment() {
        val request = Fixture.validRequest(text = Fixture.PERSIAN_TEXT)
        val record = ResultRecord.result(
            "id-1", 0, request, Fixture.response(), Fixture.answers(), Fixture.preTest, Fixture.preSelfEsteem, AppLanguage.Persian,
        )
        assertEquals(Fixture.PERSIAN_TEXT, record.text("emotion_text"))
        assertEquals("fa", record.text("language"))
        assertEquals("language", record.keys.last())
    }

    @Test
    fun emotionTextStaysWithinTheSheetLimit() {
        val request = Fixture.validRequest(text = "a".repeat(ResultRecord.MAX_EMOTION_TEXT_LENGTH + 100))
        val record = ResultRecord.result(
            "id-1", 0, request, Fixture.response(), Fixture.answers(), Fixture.preTest, Fixture.preSelfEsteem, AppLanguage.Turkish,
        )
        assertEquals(ResultRecord.MAX_EMOTION_TEXT_LENGTH, record.text("emotion_text").length)
    }

    @Test
    fun unansweredItemsStayEmpty() {
        val answers = Fixture.answers().filterNot { it.questionId == 19 }
        val selfEsteem = SelfEsteemAnswers(listOf(6, 5, null, 3, 4, 7))
        val record = ResultRecord.result("id-1", 0, Fixture.validRequest(), Fixture.response(), answers, SamAnswers(), selfEsteem, AppLanguage.Turkish)
        assertEquals(JsonNull, record["gad7_3"])
        assertEquals(JsonNull, record["gad7_total"])
        assertEquals(JsonNull, record["sam_pre_valence"])
        assertEquals(JsonPrimitive(3), record["sse_pre_2"])
        assertEquals(JsonNull, record["sse_pre_3"])
        assertEquals(JsonNull, record["sse_pre_total"])
    }

    @Test
    fun estimateOutsideTheRangeIsLeftEmpty() {
        // The sheet refuses a whole record with a value outside 0-1, so such an estimate is not sent.
        val prediction = Fixture.response().copy(
            emotions = mapOf("Anxiety_Fear_Worry" to 1.2, "Depression_Hopelessness_Sadness" to Double.NaN, "Positive_Affect" to 0.4),
        )
        val record = ResultRecord.result("id-1", 0, Fixture.validRequest(), prediction, Fixture.answers(), Fixture.preTest, Fixture.preSelfEsteem, AppLanguage.Turkish)
        assertEquals(JsonNull, record["Anxiety_Fear_Worry"])
        assertEquals(JsonNull, record["Anxiety_Fear_Worry_level"])
        assertEquals(JsonNull, record["Depression_Hopelessness_Sadness"])
        assertEquals(JsonNull, record["Depression_Hopelessness_Sadness_level"])
        assertEquals(JsonPrimitive(0.4), record["Positive_Affect"])
        assertEquals("Low", record.text("Positive_Affect_level"))
    }

    @Test
    fun messagesStayWithinTheSheetLimits() {
        val long = "a".repeat(ResultRecord.MAX_MESSAGE_LENGTH + 500)
        val messages = List(60) { PredictionResponse.Message(text = if (it == 0) long else "m$it", category = "Emotional Validation", score = 1.0) }
        val record = ResultRecord.result(
            "id-1", 0, Fixture.validRequest(), Fixture.response().copy(messages = messages), Fixture.answers(), Fixture.preTest, Fixture.preSelfEsteem,
            AppLanguage.Turkish,
        )
        assertEquals(ResultRecord.MAX_MESSAGE_LENGTH, record.text("message_1").length)
        assertTrue(record.containsKey("message_50_feedback"))
        assertFalse(record.containsKey("message_51"))

        val reactions = ResultRecord.reactions("id-1", mapOf(55 to MessageReaction.Like), messageCount = 60)
        // The session ID, one column per message and the comment.
        assertEquals(ResultRecord.MAX_MESSAGES + 2, reactions.size)
    }

    @Test
    fun genderIsInEnglish() {
        assertEquals("Male", ResultRecord.genderLabel(com.motivbot.app.domain.PredictionRequest.Gender.Male))
        assertEquals("Not specified", ResultRecord.genderLabel(com.motivbot.app.domain.PredictionRequest.Gender.Unspecified))
    }

    @Test
    fun postTestCarriesTheThreeScalesAndTheSelfEsteemScores() {
        val record = ResultRecord.postTest("id-1", SamAnswers(valence = 8, arousal = 2, dominance = 5), Fixture.postSelfEsteem)
        assertEquals(
            listOf(
                "session_id", "sam_post_valence", "sam_post_arousal", "sam_post_dominance",
                "sse_post_1", "sse_post_2", "sse_post_3", "sse_post_4", "sse_post_5", "sse_post_6", "sse_post_total",
            ),
            record.keys.toList(),
        )
        assertEquals(JsonPrimitive(8), record["sam_post_valence"])
        assertEquals(JsonPrimitive(2), record["sam_post_arousal"])
        assertEquals(JsonPrimitive(5), record["sam_post_dominance"])
        // Answers 7 3 4 2 2 3 score 7 5 4 6 6 5.
        assertEquals(listOf(7, 5, 4, 6, 6, 5).map(::JsonPrimitive), (1..6).map { record["sse_post_$it"] })
        assertEquals(JsonPrimitive(33), record["sse_post_total"])
    }

    @Test
    fun reactionsCarryALikeOrDislikePerMessage() {
        val record = ResultRecord.reactions(
            "id-1",
            reactions = mapOf(0 to MessageReaction.Like, 2 to MessageReaction.Dislike),
            messageCount = 3,
        )
        assertEquals(
            listOf("session_id", "message_1_feedback", "message_2_feedback", "message_3_feedback", "message_comment"),
            record.keys.toList(),
        )
        assertEquals(JsonPrimitive("like"), record["message_1_feedback"])
        assertEquals(JsonNull, record["message_2_feedback"])
        assertEquals(JsonPrimitive("dislike"), record["message_3_feedback"])
    }
}

class ResultSheetClientTest {

    private class Transport(private val reply: () -> HttpResponse) : HttpTransport {
        var last: HttpRequest? = null

        override suspend fun data(request: HttpRequest): HttpResponse {
            last = request
            return reply()
        }

        override suspend fun lines(request: HttpRequest): Pair<Int, LineStream> = error("not used")
    }

    private val record = ResultRecord.reactions("id-1", emptyMap(), messageCount = 0)

    private suspend fun send(reply: () -> HttpResponse) = ResultSheetClient("https://example.test/exec", "secret", Transport(reply)).send(record)

    private fun json(status: Int, body: String) = HttpResponse(status, body.toByteArray())

    @Test
    fun postsTheTokenAndRecord() = runTest {
        val transport = Transport { json(200, """{"ok":true}""") }
        val outcome = ResultSheetClient("https://example.test/exec", "secret", transport).send(record)

        assertEquals(ResultSheetClient.Outcome.Stored, outcome)
        val request = transport.last!!
        assertEquals("POST", request.method)
        assertEquals("https://example.test/exec", request.url)
        val body = Json.parseToJsonElement(request.body!!.toString(Charsets.UTF_8)).jsonObject
        assertEquals("secret", body.getValue("token").jsonPrimitive.content)
        assertEquals(record, body.getValue("record"))
    }

    @Test
    fun refusedRowIsRejected() = runTest {
        assertEquals(ResultSheetClient.Outcome.Rejected, send { json(200, """{"ok":false,"error":"unauthorized"}""") })
    }

    @Test
    fun anythingElseIsRetried() = runTest {
        // Google's own error page (quota, lock timeout) comes back as HTML with status 200.
        assertEquals(ResultSheetClient.Outcome.RetryLater, send { json(200, "<!DOCTYPE html><html>Error</html>") })
        assertEquals(ResultSheetClient.Outcome.RetryLater, send { json(500, "") })
        assertEquals(ResultSheetClient.Outcome.RetryLater, send { json(404, """{"ok":true}""") })
        assertEquals(ResultSheetClient.Outcome.RetryLater, send { throw IOException("offline") })
    }
}

class ResultUploadViewModelTest {

    @get:Rule val main = MainDispatcherRule()

    private fun finishedViewModel(
        uploader: RecordingUploader,
        store: InMemorySessionStore = InMemorySessionStore(),
        consent: Boolean = true,
    ): WellBeingViewModel = makeViewModel(service = StubService.success(Fixture.response()), store = store, uploader = uploader).apply {
        if (consent) setConsent(true)
        completePreTest()
        emotionText = Fixture.TURKISH_TEXT
        answers = Fixture.answers()
        submitForAnalysis()
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun uploadsTheResultAndThenTheLikesUnderOneSession() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader)

        assertEquals(AppScreen.Result, viewModel.currentScreen)
        assertEquals(1, uploader.records.size)
        val result = uploader.records[0]
        assertEquals("Male", result.text("gender"))
        // The text as written on the first screen, and the language the assessment was taken in.
        assertEquals(Fixture.TURKISH_TEXT, result.text("emotion_text"))
        assertEquals("tr", result.text("language"))
        // The questionnaire answers go with the result.
        assertEquals("2", result.text("phq9_2"))
        assertEquals("2", result.text("gad7_7"))
        assertEquals("3", result.text("rses_1"))

        viewModel.continueToPostTest()
        viewModel.continueToPostTest()

        assertEquals(2, uploader.records.size)
        val likes = uploader.records[1]
        assertEquals(result.text("session_id"), likes.text("session_id"))
        assertTrue(likes.containsKey("message_1_feedback"))
    }

    @Test
    fun theSamAndSelfEsteemTestsAreUploadedBeforeAndAfterUnderTheSameSession() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader)
        val result = uploader.records[0]
        assertEquals("4", result.text("sam_pre_valence"))
        assertEquals("6", result.text("sam_pre_arousal"))
        assertEquals("3", result.text("sam_pre_dominance"))

        viewModel.continueToPostTest()
        assertEquals(2, uploader.records.size)
        assertFalse(viewModel.isCompleted)

        viewModel.completePostTest(SamAnswers(valence = 7, arousal = 5, dominance = 6))
        assertTrue(viewModel.isCompleted)
        assertEquals(3, uploader.records.size)
        val postTest = uploader.records[2]
        assertEquals(result.text("session_id"), postTest.text("session_id"))
        assertEquals("7", postTest.text("sam_post_valence"))
        assertEquals("5", postTest.text("sam_post_arousal"))
        assertEquals("6", postTest.text("sam_post_dominance"))
        assertFalse(postTest.containsKey("sam_pre_valence"))
        // The self-esteem scores before and after, under the same session.
        assertEquals("21", result.text("sse_pre_total"))
        assertEquals("33", postTest.text("sse_post_total"))
        assertFalse(postTest.containsKey("sse_pre_total"))
    }

    @Test
    fun likesAreUploadedUnderTheMessageColumns() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader)

        // Indices are the pipeline's: message_1 is the first message of the response.
        viewModel.reactToMessage(0, MessageReaction.Dislike)
        viewModel.reactToMessage(2, MessageReaction.Dislike)
        viewModel.reactToMessage(0, MessageReaction.Like) // Seeing the messages again replaces the choice.
        viewModel.reactToMessage(3, MessageReaction.Like) // There is no fourth message.
        viewModel.continueToPostTest()

        val feedback = uploader.records[1]
        assertEquals("like", feedback.text("message_1_feedback"))
        assertEquals(JsonNull, feedback["message_2_feedback"])
        assertEquals("dislike", feedback.text("message_3_feedback"))
        assertFalse(feedback.containsKey("message_4_feedback"))

        viewModel.reactToMessage(1, MessageReaction.Like)
        assertNull(viewModel.messageReactions[1])
        viewModel.restartAssessment()
        assertTrue(viewModel.messageReactions.isEmpty())
    }

    @Test
    fun theCommentIsUploadedWithTheLikesAndCanBeDeletedAgain() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader)

        // Optional: without a comment the column stays empty.
        viewModel.continueToPostTest()
        assertEquals(JsonNull, uploader.records.last()["message_comment"])
        viewModel.messageComment = "too late" // Fixed while the post-test is open.
        assertEquals("", viewModel.messageComment)

        viewModel.leavePostTest()
        viewModel.messageComment = "  İkinci söz iyi geldi.\n"
        viewModel.continueToPostTest()
        assertEquals("İkinci söz iyi geldi.", uploader.records.last().text("message_comment"))
        assertEquals(uploader.records[0].text("session_id"), uploader.records.last().text("session_id"))

        viewModel.leavePostTest()
        viewModel.messageComment = ""
        viewModel.continueToPostTest()
        assertEquals(JsonPrimitive(""), uploader.records.last()["message_comment"])

        viewModel.leavePostTest()
        viewModel.messageComment = "a".repeat(ResultRecord.MAX_COMMENT_LENGTH - 1) + "😀"
        assertEquals(ResultRecord.MAX_COMMENT_LENGTH - 1, viewModel.messageComment.length)
        viewModel.restartAssessment()
        assertEquals("", viewModel.messageComment)
    }

    @Test
    fun sessionSavedUnderTheOldConsentTextStartsOver() {
        val store = InMemorySessionStore()
        val first = makeViewModel(store = store)
        first.setConsent(true)
        first.emotionText = Fixture.TURKISH_TEXT
        first.flushPendingSave()
        // The old text said the emotion text is not stored.
        store.session = store.session!!.copy(consentVersion = 1)

        val second = makeViewModel(store = store)
        assertNull(second.resumableSession)
        assertNull(store.session)
    }

    @Test
    fun nothingIsUploadedWithoutConsent() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader, consent = false)
        viewModel.continueToPostTest()
        viewModel.completePostTest()

        assertTrue(viewModel.isCompleted)
        assertTrue(uploader.records.isEmpty())
    }

    @Test
    fun consentIsGivenOnlyBeforeTheAssessmentAndClearedOnRestart() {
        val viewModel = makeViewModel()
        viewModel.setConsent(true)
        assertTrue(viewModel.hasConsented)
        viewModel.setConsent(false)
        assertFalse(viewModel.hasConsented)
        viewModel.setConsent(true)

        viewModel.completePreTest()
        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.submitEmotionAndProceed()
        viewModel.setConsent(false)
        assertTrue(viewModel.hasConsented)

        viewModel.restartAssessment()
        assertFalse(viewModel.hasConsented)
    }

    @Test
    fun consentIsResumedWithTheSession() {
        val store = InMemorySessionStore()
        val first = makeViewModel(store = store)
        first.setConsent(true)
        first.emotionText = Fixture.TURKISH_TEXT
        first.flushPendingSave()
        assertNotNull(store.session?.consentedAt)

        val second = makeViewModel(store = store)
        assertFalse(second.hasConsented)
        assertNotNull(second.resumableSession)
        second.continueSession()
        assertEquals(store.session?.consentedAt, second.consentedAt)
    }

    @Test
    fun sessionSavedWithoutConsentStartsOver() {
        val store = InMemorySessionStore()
        val first = makeViewModel(store = store)
        first.setConsent(true)
        first.emotionText = Fixture.TURKISH_TEXT
        first.flushPendingSave()
        store.session = store.session!!.copy(consentedAt = null)

        val second = makeViewModel(store = store)
        assertNull(second.resumableSession)
        assertNull(store.session)
        assertEquals(AppScreen.EmotionInput, second.currentScreen)
    }

    @Test
    fun postTestAfterRelaunchJoinsTheSavedResult() {
        val store = InMemorySessionStore()
        val firstUploader = RecordingUploader()
        finishedViewModel(firstUploader, store)
        val sessionId = firstUploader.records[0].text("session_id")
        assertEquals(sessionId, store.result?.sessionId)

        val uploader = RecordingUploader()
        val relaunched = makeViewModel(store = store, uploader = uploader)
        assertEquals(1, uploader.retryCount)
        assertEquals(AppScreen.Result, relaunched.currentScreen)
        relaunched.continueToPostTest()
        relaunched.completePostTest()

        assertEquals(2, uploader.records.size)
        assertTrue(uploader.records.all { it.text("session_id") == sessionId })
        assertEquals("7", uploader.records[1].text("sam_post_valence"))
    }

    @Test
    fun restartStartsANewSession() {
        val uploader = RecordingUploader()
        val viewModel = finishedViewModel(uploader)
        viewModel.restartAssessment()
        assertNull(viewModel.consentedAt)

        viewModel.setConsent(true)
        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.answers = Fixture.answers()
        viewModel.submitForAnalysis()

        assertEquals(2, uploader.records.size)
        assertFalse(uploader.records[0].text("session_id") == uploader.records[1].text("session_id"))
    }
}
