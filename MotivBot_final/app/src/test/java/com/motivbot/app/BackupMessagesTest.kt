package com.motivbot.app

import com.motivbot.app.core.AppLanguage
import com.motivbot.app.data.session.FileSessionStore
import com.motivbot.app.domain.AnalysisError
import com.motivbot.app.domain.AppScreen
import com.motivbot.app.domain.BackupMessages
import com.motivbot.app.domain.BackupMessages.Group
import com.motivbot.app.domain.BackupReason
import com.motivbot.app.domain.MessageCategoryStyle
import com.motivbot.app.domain.MotivBotApiError
import com.motivbot.app.domain.PipelineLanguage
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.ui.AnalysisPhase
import com.motivbot.app.ui.WellBeingViewModel
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/** The messages shown when the model cannot be reached. */
class BackupMessagesTest {

    @get:Rule val main = MainDispatcherRule()

    private val calm = List(9) { 0 }

    private fun viewModel(
        error: MotivBotApiError,
        phq9: List<Int> = Fixture.phq9,
        uploader: RecordingUploader = RecordingUploader(),
        store: InMemorySessionStore = InMemorySessionStore(),
    ): WellBeingViewModel = makeViewModel(service = StubService.failure(error), uploader = uploader, store = store).apply {
        setConsent(true)
        completePreTest()
        emotionText = Fixture.TURKISH_TEXT
        answers = Fixture.answers(phq9 = phq9)
        submitForAnalysis()
    }

    private fun texts(group: Group) = BackupMessages.texts.getValue(group).values.flatten()

    @Test
    fun thereAreFiveTextsPerGroupAndCategoryInBothLanguages() {
        assertEquals(Group.entries.toSet(), BackupMessages.texts.keys)
        val all = Group.entries.flatMap { group ->
            val categories = BackupMessages.texts.getValue(group)
            assertEquals(
                listOf(MessageCategoryStyle.Validation, MessageCategoryStyle.Reframing, MessageCategoryStyle.Action),
                categories.keys.map(MessageCategoryStyle::of),
            )
            categories.values.forEach { assertEquals(5, it.size) }
            texts(group)
        }
        assertEquals(75, all.size)
        assertEquals(75, all.map { it.turkish }.toSet().size)
        assertEquals(75, all.map { it.persian }.toSet().size)
        for (text in all) {
            assertEquals(text.persian, PipelineLanguage.Persian, PipelineLanguage.detect(text.persian))
            assertFalse(text.turkish, text.turkish.any { it in '\u0600'..'\u06FF' })
            // Arabic yeh and kaf look like the Persian letters but are different characters.
            assertFalse(text.persian, text.persian.any { it == 'ي' || it == 'ك' })
        }
    }

    @Test
    fun theFirstMatchingRuleDecidesTheGroup() {
        assertEquals(Group.Safety, BackupMessages.group(selfHarmItem = 1, phq9Total = 1, gad7Total = 0, rsesTotal = 30))
        assertEquals(Group.LowMood, BackupMessages.group(0, 10, 21, 0))
        assertEquals(Group.Anxiety, BackupMessages.group(0, 9, 10, 0))
        assertEquals(Group.LowSelfEsteem, BackupMessages.group(0, 9, 9, 14))
        assertEquals(Group.DoingWell, BackupMessages.group(0, 9, 9, 15))
    }

    @Test
    fun picksDifferentMessagesWithinTheGroup() {
        val picks = List(50) { BackupMessages.prediction(Group.Anxiety, AppLanguage.Persian, BackupReason.Offline, Random(it)) }
        val allowed = texts(Group.Anxiety).map { it.persian }
        assertTrue(picks.all { pick -> pick.messages.size == 3 && pick.messages.all { it.text in allowed && it.score == null } })
        assertEquals(15, picks.flatMap { it.messages }.map { it.text }.toSet().size)
    }

    @Test
    fun anUnreachableModelShowsBackupMessages() {
        val cases = mapOf(
            MotivBotApiError.Offline to BackupReason.Offline,
            MotivBotApiError.Network(MotivBotApiError.NetworkKind.TimedOut) to BackupReason.Network,
            MotivBotApiError.SpaceStarting to BackupReason.ServiceStarting,
            MotivBotApiError.DeadlineExceeded to BackupReason.ServiceStarting,
            MotivBotApiError.RateLimited to BackupReason.ServiceBusy,
            MotivBotApiError.QuotaExceeded to BackupReason.Quota,
            MotivBotApiError.StreamEnded to BackupReason.ServerError,
            MotivBotApiError.Http(500) to BackupReason.ServerError,
        )
        for ((error, reason) in cases) {
            val viewModel = viewModel(error)
            assertEquals("$error", AppScreen.Result, viewModel.currentScreen)
            assertEquals("$error", AnalysisPhase.Idle, viewModel.analysisPhase)
            assertEquals("$error", reason, viewModel.prediction?.backupReason)
        }
    }

    @Test
    fun aRejectedRequestStaysAnError() {
        for (error in listOf(MotivBotApiError.InvalidInput("Non-binary is not in the list of choices"), MotivBotApiError.Decoding)) {
            val uploader = RecordingUploader()
            val viewModel = viewModel(error, uploader = uploader)
            assertEquals(AnalysisPhase.Failed(AnalysisError.Unexpected), viewModel.analysisPhase)
            assertNull(viewModel.prediction)
            assertTrue(uploader.records.isEmpty())
        }
    }

    @Test
    fun theUploadSaysBackupAndLeavesTheEstimatesEmpty() {
        val uploader = RecordingUploader()
        val viewModel = viewModel(MotivBotApiError.Offline, uploader = uploader)
        val record = uploader.records.single()
        assertEquals("backup", record.getValue("message_source").jsonPrimitive.content)
        assertEquals("offline", record.getValue("backup_reason").jsonPrimitive.content)
        assertEquals(JsonNull, record["Anxiety_Fear_Worry"])
        assertEquals(JsonNull, record["Anxiety_Fear_Worry_level"])
        assertEquals(JsonNull, record["message_1_relevance"])
        // PHQ-9 is 10 in the fixture.
        assertTrue(record.getValue("message_1").jsonPrimitive.content in texts(Group.LowMood).map { it.turkish })

        val csv = viewModel.generateCsv()
        assertTrue(csv, csv.contains("message_source,backup\nbackup_reason,offline\n"))
        assertFalse(csv, csv.contains("null"))
        assertTrue(viewModel.resultSummary!!.dimensions.isEmpty())
    }

    @Test
    fun theQuestionnaireDecidesTheSupportCardWithoutTheModel() {
        assertTrue(viewModel(MotivBotApiError.Offline).elevatedRisk)
        assertTrue(viewModel(MotivBotApiError.Offline, phq9 = calm.dropLast(1) + 1).elevatedRisk)
        assertFalse(viewModel(MotivBotApiError.Offline, phq9 = calm).elevatedRisk)
    }

    @Test
    fun theSavedResultKeepsTheBackup() {
        val directory = Files.createTempDirectory("backup").toFile()
        try {
            val store = InMemorySessionStore()
            val shown: PredictionResponse = viewModel(MotivBotApiError.QuotaExceeded, store = store).prediction!!
            FileSessionStore(directory).saveResult(store.result!!)
            assertEquals(shown, FileSessionStore(directory).loadResult()?.prediction)
        } finally {
            directory.deleteRecursively()
        }
    }

    /** Rewrite with `UPDATE_BACKUP_DOC=1 ./gradlew testDebugUnitTest --tests '*BackupMessagesTest*'`. */
    @Test
    fun theReviewDocumentListsTheCurrentTexts() {
        val file = File("../../docs/backup-messages.md")
        val document = buildString {
            append("# Backup messages\n\n")
            append("**Draft: not yet reviewed by native speakers.** The Android app shows these when it cannot reach\n")
            append("the model: one message per category, picked at random within the first group that applies.\n\n")
            append("This file is generated from `BackupMessages.kt`. Change the texts there, then rewrite it with\n")
            append("`UPDATE_BACKUP_DOC=1 ./gradlew testDebugUnitTest --tests '*BackupMessagesTest*'`.\n")
            val rules = mapOf(
                Group.Safety to "PHQ-9 item 9 above 0",
                Group.LowMood to "PHQ-9 total ${BackupMessages.PHQ9_CUTOFF} or more",
                Group.Anxiety to "GAD-7 total ${BackupMessages.GAD7_CUTOFF} or more",
                Group.LowSelfEsteem to "RSES total below ${BackupMessages.RSES_LOW_BELOW}",
                Group.DoingWell to "none of the above",
            )
            for ((group, categories) in BackupMessages.texts) {
                append("\n## ${group.name} (${rules.getValue(group)})\n")
                for ((category, options) in categories) {
                    append("\n### $category\n\n| | Turkish | Persian |\n| --- | --- | --- |\n")
                    options.forEachIndexed { index, text -> append("| ${index + 1} | ${text.turkish} | ${text.persian} |\n") }
                }
            }
        }
        if (System.getenv("UPDATE_BACKUP_DOC") == "1") file.writeText(document)
        assertEquals("Rewrite the file, see the comment on this test.", document, file.takeIf { it.exists() }?.readText())
    }
}
