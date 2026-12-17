package com.motivbot.app

import com.motivbot.app.core.AppLanguage
import com.motivbot.app.domain.AnalysisError
import com.motivbot.app.domain.AnswerValue
import com.motivbot.app.domain.AppScreen
import com.motivbot.app.domain.MotivBotApiError
import com.motivbot.app.domain.MotivBotApiException
import com.motivbot.app.domain.SamAnswers
import com.motivbot.app.domain.SamDimension
import com.motivbot.app.domain.SelfEsteemAnswers
import com.motivbot.app.domain.SelfEsteemItem
import com.motivbot.app.domain.TestData
import com.motivbot.app.ui.AnalysisPhase
import com.motivbot.app.ui.EmotionTextStatus
import com.motivbot.app.ui.WellBeingViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// Port of WellBeingViewModelPredictionTests (PredictionTests.swift) and LanguageLockTests (IntegrationTests.swift).

class WellBeingViewModelTest {

    @get:Rule val main = MainDispatcherRule()

    private fun answeredViewModel(service: StubService, phq9: List<Int> = Fixture.phq9, csvSink: MemoryCsvSink = MemoryCsvSink()): WellBeingViewModel =
        makeViewModel(service = service, csvSink = csvSink).apply {
            emotionText = Fixture.TURKISH_TEXT
            answers = Fixture.answers(phq9 = phq9)
        }

    @Test
    fun showsResult() {
        val service = StubService.success(Fixture.response())
        val viewModel = answeredViewModel(service)

        viewModel.submitForAnalysis()

        assertEquals(1, service.sentRequests.size)
        assertEquals(AppScreen.Result, viewModel.currentScreen)
        assertEquals(AnalysisPhase.Idle, viewModel.analysisPhase)
        assertEquals(3, viewModel.prediction?.messages?.size)
        // Depression probability 0.62 is above the presence threshold.
        assertTrue(viewModel.elevatedRisk)
        val csv = viewModel.generateCsv()
        for (line in listOf(
            "PHQ-9 (0-27),10",
            "RSES (0-30),24",
            "RSES sent to model (10-40),34",
            "(0 = male; 0.5 = not specified; 1 = female),0.0",
            "Anxiety_Fear_Worry,0.880,High",
            "elevated_risk,true",
        )) {
            assertTrue(line, csv.contains(line))
        }
    }

    @Test
    fun selfHarmItemRaisesRiskEvenWithLowDepression() {
        val phq9 = List(9) { if (it == 8) 1 else 0 }
        val viewModel = answeredViewModel(StubService.success(Fixture.response(depression = 0.1)), phq9)
        viewModel.submitForAnalysis()
        assertTrue(viewModel.elevatedRisk)
    }

    @Test
    fun noRiskWithoutSignals() {
        val viewModel = answeredViewModel(StubService.success(Fixture.response(depression = 0.1)), List(9) { 0 })
        viewModel.submitForAnalysis()
        assertFalse(viewModel.elevatedRisk)
    }

    @Test
    fun continuingFromTheMessagesOpensThePostTest() {
        val viewModel = answeredViewModel(StubService.success(Fixture.response()))
        // Not before there is a result.
        viewModel.continueToPostTest()
        assertFalse(viewModel.isTakingPostTest)

        viewModel.submitForAnalysis()
        // Rating the messages is optional.
        viewModel.continueToPostTest()
        assertTrue(viewModel.isTakingPostTest)
        assertFalse(viewModel.isCompleted)
    }

    @Test
    fun csvHasNoReflectionBlock() {
        val sink = MemoryCsvSink()
        val viewModel = answeredViewModel(StubService.success(Fixture.response()), csvSink = sink)
        viewModel.submitForAnalysis()
        assertTrue(viewModel.hasCsv)
        assertFalse(sink.csv!!.contains("Reflection"))

        viewModel.restartAssessment()
        assertNull(sink.csv)
        assertFalse(viewModel.hasCsv)
    }

    // SAM test

    @Test
    fun theEmotionTextNeedsTheWholePreTest() {
        val viewModel = makeViewModel()
        assertFalse(viewModel.isPreTestDone)
        viewModel.ratePreTest(SamDimension.Valence, 2)
        viewModel.ratePreTest(SamDimension.Arousal, 8)
        viewModel.finishPreTest()
        assertFalse(viewModel.isPreTestDone)

        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.submitEmotionAndProceed()
        assertEquals(AppScreen.EmotionInput, viewModel.currentScreen)

        viewModel.ratePreTest(SamDimension.Dominance, 5)
        viewModel.finishPreTest()
        // The self-esteem items come after the SAM scales and are needed too.
        assertFalse(viewModel.isPreTestDone)
        SelfEsteemItem.entries.dropLast(1).forEach { viewModel.ratePreSelfEsteem(it, 4) }
        viewModel.finishPreTest()
        assertFalse(viewModel.isPreTestDone)
        viewModel.submitEmotionAndProceed()
        assertEquals(AppScreen.EmotionInput, viewModel.currentScreen)

        viewModel.ratePreSelfEsteem(SelfEsteemItem.WorriedAboutLookingFoolish, 2)
        viewModel.finishPreTest()
        assertTrue(viewModel.isPreTestDone)
        viewModel.submitEmotionAndProceed()
        assertEquals(AppScreen.Questionnaire, viewModel.currentScreen)
        assertEquals(SamAnswers(valence = 2, arousal = 8, dominance = 5), viewModel.preTest)
        assertEquals(SelfEsteemAnswers(listOf(4, 4, 4, 4, 4, 2)), viewModel.preSelfEsteem)
    }

    @Test
    fun selfEsteemTakesOnlyPointsOneToSeven() {
        val viewModel = makeViewModel()
        viewModel.ratePreSelfEsteem(SelfEsteemItem.PleasedWithAppearance, 0)
        viewModel.ratePreSelfEsteem(SelfEsteemItem.FrustratedAboutPerformance, 8)
        viewModel.ratePreSelfEsteem(SelfEsteemItem.FeelUnattractive, 7)
        assertEquals(SelfEsteemAnswers(listOf(null, null, null, 7, null, null)), viewModel.preSelfEsteem)
    }

    @Test
    fun onlyTheFirstSelfEsteemItemScoresAsAnswered() {
        // The scoring notes: Q1 6 -> 6, Q2 8-5 = 3, Q3 8-6 = 2, Q4 8-3 = 5, Q5 8-4 = 4, Q6 8-7 = 1.
        val answers = Fixture.preSelfEsteem
        assertEquals(listOf(6, 3, 2, 5, 4, 1), SelfEsteemItem.entries.map(answers::score))
        assertEquals(21, answers.total)
        assertEquals(listOf(false, true, true, true, true, true), SelfEsteemItem.entries.map { it.isReversed })
        assertEquals((1..6).toList(), SelfEsteemItem.entries.map { it.number })
        // A higher score always means higher self-esteem.
        assertEquals(42, SelfEsteemAnswers(listOf(7, 1, 1, 1, 1, 1)).total)
        assertEquals(6, SelfEsteemAnswers(listOf(1, 7, 7, 7, 7, 7)).total)
        assertNull(SelfEsteemAnswers(listOf(7, 1, 1, 1, 1, null)).total)
    }

    @Test
    fun damagedSelfEsteemAnswersAreCleanedUp() {
        val damaged = SelfEsteemAnswers(listOf(9, 3, 0, 4))
        assertFalse(damaged.isComplete)
        assertEquals(SelfEsteemAnswers(listOf(null, 3, null, 4, null, null)), damaged.sanitized())
        assertEquals(SelfEsteemAnswers(listOf(null, 3, null, 4, null, 5)), damaged.with(SelfEsteemItem.WorriedAboutLookingFoolish, 5))
        assertTrue(SelfEsteemItem.ANCHOR_VALUES.all { SelfEsteemItem.anchorRes(it) != null })
        assertNull(SelfEsteemItem.anchorRes(5))
    }

    @Test
    fun preTestTakesOnlyPointsOneToNine() {
        val viewModel = makeViewModel()
        viewModel.ratePreTest(SamDimension.Valence, 0)
        viewModel.ratePreTest(SamDimension.Arousal, 10)
        viewModel.ratePreTest(SamDimension.Dominance, 9)
        assertEquals(SamAnswers(dominance = 9), viewModel.preTest)
    }

    @Test
    fun goingBackFromTheEmotionTextReopensThePreTestWithItsAnswers() {
        val viewModel = makeViewModel()
        viewModel.completePreTest()
        viewModel.ratePreTest(SamDimension.Valence, 9)
        assertEquals(Fixture.preTest, viewModel.preTest)

        viewModel.reopenPreTest()
        assertFalse(viewModel.isPreTestDone)
        viewModel.ratePreTest(SamDimension.Valence, 9)
        viewModel.finishPreTest()
        assertEquals(Fixture.preTest.copy(valence = 9), viewModel.preTest)

        // Once the questionnaire has started, the pre-test is closed.
        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.submitEmotionAndProceed()
        viewModel.reopenPreTest()
        viewModel.ratePreTest(SamDimension.Valence, 1)
        assertTrue(viewModel.isPreTestDone)
        assertEquals(9, viewModel.preTest.valence)
    }

    @Test
    fun postTestCompletesTheSession() {
        val sink = MemoryCsvSink()
        val viewModel = answeredViewModel(StubService.success(Fixture.response()), csvSink = sink)
        viewModel.completePreTest()
        viewModel.submitForAnalysis()

        // Not while the messages are shown.
        viewModel.ratePostTest(SamDimension.Valence, 7)
        assertTrue(viewModel.postTest.isEmpty)

        viewModel.continueToPostTest()
        assertTrue(viewModel.isTakingPostTest)

        // Back to the messages, then on again.
        viewModel.ratePostTest(SamDimension.Valence, 7)
        viewModel.leavePostTest()
        assertFalse(viewModel.isTakingPostTest)
        viewModel.continueToPostTest()
        assertEquals(7, viewModel.postTest.valence)

        viewModel.finishPostTest()
        assertFalse(viewModel.isCompleted)
        viewModel.ratePostTest(SamDimension.Arousal, 2)
        viewModel.ratePostTest(SamDimension.Dominance, 8)
        viewModel.finishPostTest()
        // The self-esteem items still need answers.
        assertFalse(viewModel.isCompleted)
        SelfEsteemItem.entries.forEach { viewModel.ratePostSelfEsteem(it, Fixture.postSelfEsteem[it]!!) }
        viewModel.finishPostTest()
        assertTrue(viewModel.isCompleted)
        assertFalse(viewModel.isTakingPostTest)
        assertEquals(Fixture.postSelfEsteem, viewModel.postSelfEsteem)

        val csv = sink.csv!!
        assertTrue(csv, csv.contains("Before,After\nvalence,4,7\narousal,6,2\ndominance,3,8\n"))
        assertTrue(csv, csv.contains("\nsse_2,5,3,3,5\n"))
        assertTrue(csv, csv.endsWith("\nsse_total (6-42),,21,,33\n"))
        // The blocks the analysis scripts read are still in place, before the SAM block.
        assertTrue(csv.indexOf("Message category,Relevance,Message") < csv.indexOf("SAM (1-9"))

        viewModel.restartAssessment()
        assertTrue(viewModel.preTest.isEmpty)
        assertTrue(viewModel.postTest.isEmpty)
        assertTrue(viewModel.preSelfEsteem.isEmpty)
        assertTrue(viewModel.postSelfEsteem.isEmpty)
        assertFalse(viewModel.isPreTestDone)
        assertFalse(viewModel.isCompleted)
    }

    @Test
    fun samAnchorsLabelTheFiguresOnly() {
        for (dimension in SamDimension.entries) {
            assertEquals(5, SamDimension.FIGURE_VALUES.mapNotNull(dimension::anchorRes).distinct().size)
            for (even in listOf(2, 4, 6, 8)) assertNull(dimension.anchorRes(even))
            assertNull(dimension.anchorRes(0))
            assertNull(dimension.anchorRes(11))
        }
    }

    @Test
    fun unreachableServerKeepsUserWaitingWithError() {
        val viewModel = answeredViewModel(StubService.failure(MotivBotApiError.Offline))
        val screen = viewModel.currentScreen

        viewModel.submitForAnalysis()

        assertEquals(AnalysisPhase.Failed(AnalysisError.Offline), viewModel.analysisPhase)
        assertNull(viewModel.prediction)
        assertEquals(screen, viewModel.currentScreen)
    }

    @Test
    fun mapsServiceErrorsToUserFacingErrors() {
        val cases = listOf(
            MotivBotApiError.SpaceStarting to AnalysisError.ServiceWakingUp,
            MotivBotApiError.QuotaExceeded to AnalysisError.DailyQuotaReached,
            MotivBotApiError.RateLimited to AnalysisError.ServiceBusy,
            MotivBotApiError.Network(MotivBotApiError.NetworkKind.TimedOut) to AnalysisError.Offline,
            MotivBotApiError.Decoding to AnalysisError.Unexpected,
            MotivBotApiError.InvalidInput("Value 5 is less than minimum value 10.") to AnalysisError.Unexpected,
        )
        for ((error, expected) in cases) {
            val viewModel = answeredViewModel(StubService.failure(error))
            viewModel.submitForAnalysis()
            assertEquals("$error", AnalysisPhase.Failed(expected), viewModel.analysisPhase)
        }
    }

    @Test
    fun retryAfterFailureShowsResult() {
        val service = StubService(
            listOf(Result.failure(MotivBotApiException(MotivBotApiError.Offline)), Result.success(Fixture.response())),
        )
        val viewModel = answeredViewModel(service)
        viewModel.submitForAnalysis()
        assertTrue(viewModel.analysisPhase is AnalysisPhase.Failed)

        viewModel.submitForAnalysis()
        assertEquals(AppScreen.Result, viewModel.currentScreen)
        assertEquals(2, service.sentRequests.size)
    }

    @Test
    fun ageMustBeValidToProceed() {
        val viewModel = makeViewModel()
        assertEquals(1, viewModel.currentQuestion?.id)
        viewModel.freeTextAnswer = "abc"
        assertFalse(viewModel.canProceedQuestion)
        viewModel.freeTextAnswer = "17"
        assertFalse(viewModel.canProceedQuestion)
        viewModel.freeTextAnswer = "۲۵"
        assertTrue(viewModel.canProceedQuestion)
        viewModel.nextQuestion()
        // The age is stored as normalised digits.
        assertEquals(AnswerValue.Text("25"), viewModel.answers.first().answerValue)
    }

    @Test
    fun demographicsAskOnlyAgeAndGender() {
        assertEquals(listOf(1, 2), TestData.sections[0].questions.map { it.id })
    }

    @Test
    fun genderLeadsStraightToPhq9() {
        val viewModel = makeViewModel()
        viewModel.freeTextAnswer = "30"
        viewModel.nextQuestion()
        viewModel.selectOption(2)
        viewModel.nextQuestion()
        assertEquals(1, viewModel.currentSectionIndex)
        assertEquals(7, viewModel.currentQuestion?.id)
        assertEquals(listOf(1, 2), viewModel.answers.map { it.questionId })
        assertEquals(2, viewModel.shownQuestionCount(viewModel.sections[0]))

        viewModel.previousQuestion()
        assertEquals(0, viewModel.currentSectionIndex)
        assertEquals(2, viewModel.currentQuestion?.id)
    }

    @Test
    fun goingBackPutsTheEarlierAnswerBack() {
        val viewModel = makeViewModel()
        viewModel.freeTextAnswer = "30"
        viewModel.nextQuestion()
        viewModel.selectOption(2)
        viewModel.nextQuestion()

        viewModel.goBackRestoringAnswer()
        assertEquals(2, viewModel.currentQuestion?.id)
        assertEquals(2, viewModel.selectedOptionId)
        assertEquals(listOf(1), viewModel.answers.map { it.questionId })

        viewModel.goBackRestoringAnswer()
        assertEquals(1, viewModel.currentQuestion?.id)
        assertEquals("30", viewModel.freeTextAnswer)
        assertTrue(viewModel.answers.isEmpty())
    }

    @Test
    fun answeringEveryQuestionStartsTheAnalysis() {
        val service = StubService.success(Fixture.response())
        val viewModel = makeViewModel(service = service)
        viewModel.completePreTest()
        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.submitEmotionAndProceed()

        viewModel.freeTextAnswer = "25"
        viewModel.nextQuestion()
        while (viewModel.currentScreen == AppScreen.Questionnaire) {
            viewModel.selectOption(viewModel.currentQuestion!!.options!!.first().id)
            viewModel.nextQuestion()
        }

        assertEquals(AppScreen.Result, viewModel.currentScreen)
        assertEquals(viewModel.totalQuestions, viewModel.answers.size)
        assertEquals(1, service.sentRequests.size)
    }

    // Language lock

    @Test
    fun typingLocksLanguageAndClearingUnlocksIt() {
        val viewModel = makeViewModel()
        assertTrue(viewModel.canChangeLanguage)

        viewModel.emotionText = "B"
        assertFalse(viewModel.canChangeLanguage)
        viewModel.localization.setLanguage(AppLanguage.Persian)
        viewModel.localization.toggleLanguage()
        assertEquals(AppLanguage.Turkish, viewModel.localization.currentLanguage)

        viewModel.emotionText = "  "
        assertTrue(viewModel.canChangeLanguage)
    }

    @Test
    fun languageStaysLockedThroughTheQuestionnaireUntilRestart() {
        val viewModel = makeViewModel()
        viewModel.completePreTest()
        viewModel.emotionText = "Bugün kendimi çok yorgun hissediyorum."
        viewModel.submitEmotionAndProceed()
        assertEquals(AppScreen.Questionnaire, viewModel.currentScreen)
        assertTrue(viewModel.localization.isLocked)
        assertFalse(viewModel.canChangeLanguage)

        viewModel.restartAssessment()
        assertFalse(viewModel.localization.isLocked)
        assertTrue(viewModel.canChangeLanguage)
    }

    @Test
    fun refusesTextInAnotherLanguage() {
        val viewModel = makeViewModel()
        viewModel.emotionText = Fixture.PERSIAN_TEXT
        assertEquals(EmotionTextStatus.WrongLanguage, viewModel.emotionTextStatus)
        assertFalse(viewModel.canProceedEmotion)
        viewModel.submitEmotionAndProceed()
        assertEquals(AppScreen.EmotionInput, viewModel.currentScreen)

        viewModel.emotionText = ""
        viewModel.localization.setLanguage(AppLanguage.Persian)
        viewModel.emotionText = Fixture.PERSIAN_TEXT
        assertTrue(viewModel.canProceedEmotion)
        assertTrue(viewModel.localization.currentLanguage.isRtl)
    }

    @Test
    fun flagsTooLongAndTooShortText() {
        val viewModel = makeViewModel()
        viewModel.emotionText = "çok ".repeat(600)
        assertEquals(EmotionTextStatus.TooLong, viewModel.emotionTextStatus)
        viewModel.emotionText = "çok kötü"
        assertEquals(EmotionTextStatus.TooShort, viewModel.emotionTextStatus)
    }

    @Test
    fun submittingTheFeelingWakesTheSpace() {
        val service = StubService.success(Fixture.response())
        val viewModel = makeViewModel(service = service)
        viewModel.completePreTest()
        viewModel.emotionText = Fixture.TURKISH_TEXT
        viewModel.submitEmotionAndProceed()
        assertEquals(1, service.prewarmCount)
    }
}
