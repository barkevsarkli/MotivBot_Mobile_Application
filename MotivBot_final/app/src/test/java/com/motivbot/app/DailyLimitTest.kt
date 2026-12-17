package com.motivbot.app

import com.motivbot.app.data.remote.GradioResultReader
import com.motivbot.app.data.session.FileSessionStore
import com.motivbot.app.domain.AnalysisError
import com.motivbot.app.domain.DailyLimit
import com.motivbot.app.domain.MotivBotApiError
import com.motivbot.app.domain.TestData
import com.motivbot.app.ui.AnalysisPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneId

class DailyLimitTest {

    @get:Rule val main = MainDispatcherRule()

    private val istanbul = ZoneId.of("Europe/Istanbul")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(istanbul).toInstant().toEpochMilli()

    private fun viewModel(store: InMemorySessionStore, service: StubService, clock: () -> Long) =
        makeViewModel(service = service, store = store, now = clock, zone = istanbul).apply {
            emotionText = Fixture.TURKISH_TEXT
            answers = Fixture.answers()
        }

    @Test
    fun aDayEndsAtMidnightOnThePhonesClock() {
        val times = listOf(at("2026-12-17T08:00"), at("2026-12-17T23:59"))
        assertEquals(1, DailyLimit.remainingToday(times, at("2026-12-17T23:59:30"), istanbul))
        assertEquals(3, DailyLimit.remainingToday(times, at("2026-12-18T00:00"), istanbul))
        assertEquals(emptyList<Long>(), DailyLimit.pruned(times, at("2026-12-18T00:00"), istanbul))
        // Never below zero, even with more analyses than the limit (a clock set back).
        assertEquals(0, DailyLimit.remainingToday(List(5) { at("2026-12-17T10:00") }, at("2026-12-17T11:00"), istanbul))
    }

    @Test
    fun threeAnalysesADayThenTheAnswersWaitForTomorrow() {
        var clock = at("2026-12-17T10:00")
        val store = InMemorySessionStore()
        val service = StubService.success(Fixture.response())
        val viewModel = viewModel(store, service) { clock }
        assertEquals(3, viewModel.analysesLeftToday)

        repeat(3) {
            viewModel.submitForAnalysis()
            clock += 60_000
        }
        assertEquals(0, viewModel.analysesLeftToday)
        assertEquals(3, store.analysisTimes.size)

        viewModel.submitForAnalysis()
        assertEquals(AnalysisPhase.Failed(AnalysisError.DailyLimitReached), viewModel.analysisPhase)
        assertEquals(3, service.sentRequests.size)

        clock = at("2026-12-18T07:00")
        viewModel.refreshDailyLimit()
        assertEquals(3, viewModel.analysesLeftToday)
        viewModel.submitForAnalysis()
        assertEquals(AnalysisPhase.Idle, viewModel.analysisPhase)
        assertEquals(4, service.sentRequests.size)
        assertEquals(listOf(at("2026-12-18T07:00")), store.analysisTimes)
    }

    @Test
    fun aFailedAnalysisDoesNotUseUpATurn() {
        val store = InMemorySessionStore()
        val viewModel = viewModel(store, StubService.failure(MotivBotApiError.Offline)) { at("2026-12-17T10:00") }
        viewModel.submitForAnalysis()
        assertTrue(viewModel.analysisPhase is AnalysisPhase.Failed)
        assertEquals(3, viewModel.analysesLeftToday)
        assertTrue(store.analysisTimes.isEmpty())
    }

    @Test
    fun theCountSurvivesARestartOfTheApp() {
        val store = InMemorySessionStore()
        val now = at("2026-12-17T10:00")
        viewModel(store, StubService.success(Fixture.response())) { now }.submitForAnalysis()
        assertEquals(2, viewModel(store, StubService.success(Fixture.response())) { now }.analysesLeftToday)
        // Starting over keeps it too.
        val again = viewModel(store, StubService.success(Fixture.response())) { now }
        again.restartAssessment()
        assertEquals(2, again.analysesLeftToday)
    }

    @Test
    fun theFileStoreKeepsTheTimes() {
        val directory = Files.createTempDirectory("usage").toFile()
        try {
            val store = FileSessionStore(directory)
            assertEquals(emptyList<Long>(), store.loadAnalysisTimes())
            store.saveAnalysisTimes(listOf(1L, 2L))
            store.deleteSession()
            store.deleteResult()
            assertEquals(listOf(1L, 2L), FileSessionStore(directory).loadAnalysisTimes())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun theServicesDailyQuotaEndsTheDayWithoutRetrying() {
        val quotaErrors = listOf(
            """{"error": "You have exceeded your GPU quota (30s requested vs. 12s left). Try again in 5:10:00", "title": "ZeroGPU quota exceeded"}""",
            """{"error": "You have exceeded your free GPU quota", "title": "Error"}""",
            "\"You have exceeded your GPU quota (60s requested vs. 0s left)\"",
        )
        for (payload in quotaErrors) {
            assertEquals(payload, MotivBotApiError.QuotaExceeded, GradioResultReader.classifyError(payload))
        }
        assertFalse(MotivBotApiError.QuotaExceeded.isRetryable)
        assertTrue(AnalysisError.DailyQuotaReached.isOverForToday)
        assertFalse(AnalysisError.ServiceBusy.isOverForToday)

        val store = InMemorySessionStore()
        val viewModel = viewModel(store, StubService.failure(MotivBotApiError.QuotaExceeded)) { at("2026-12-17T10:00") }
        viewModel.submitForAnalysis()
        assertEquals(AnalysisPhase.Failed(AnalysisError.DailyQuotaReached), viewModel.analysisPhase)
        assertEquals(3, viewModel.analysesLeftToday)
    }

    @Test
    fun genderIsShownAsFemaleMaleNotSaid() {
        val options = TestData.sections[0].questions.first { it.id == 2 }.options!!
        assertEquals(listOf(R.string.qa_2_opt2, R.string.qa_2_opt1, R.string.qa_2_opt3), options.map { it.textRes })
        // Ids and values are unchanged, so saved sessions and uploads mean the same as before.
        assertEquals(listOf(2, 1, 3), options.map { it.id })
        assertEquals(listOf(2, 1, 3), options.map { it.value })
    }
}
