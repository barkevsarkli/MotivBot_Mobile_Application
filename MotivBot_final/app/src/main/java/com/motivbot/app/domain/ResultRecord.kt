package com.motivbot.app.domain

import com.motivbot.app.core.AppLanguage
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant

/**
 * One assessment as a row of the study's Google Sheet: the SAM test and the state self-esteem scale
 * (BSSES-6) before and after the messages first, then gender, age, the text in which the participant
 * describes themselves (written before the questionnaires), every questionnaire answer as its score, the
 * five estimated dimensions, the suggested messages, each with its category, the pipeline's score for it
 * and the participant's like or dislike, and last the language the assessment was taken in (`tr` or `fa`).
 *
 * A result (with the pre-test and the questionnaire) is uploaded when it is shown, the likes and the
 * optional comment on the messages when the participant moves on to the post-test, and the post-test when it completes the session. All
 * three carry [SESSION_ID], and the sheet script (google-sheets/Code.gs) merges them into one row. Null
 * values only reserve a column, so an upload never clears values that arrived first.
 *
 * The script refuses a whole record if one value is outside its range, so nothing from the pipeline is
 * sent unchecked: an estimate outside 0-1 or a message score beyond [MAX_MESSAGE_SCORE] is left empty,
 * and only the first [MAX_MESSAGES] messages, cut to [MAX_MESSAGE_LENGTH] characters (categories to
 * [MAX_CATEGORY_LENGTH]), are sent. The emotion text is cut to [MAX_EMOTION_TEXT_LENGTH] characters,
 * which a text within the app's limit of 2000 graphemes almost never reaches. The app's own answers are
 * in range by construction.
 */
object ResultRecord {
    const val SESSION_ID = "session_id"

    /** The optional comment on the messages as a whole. */
    const val MESSAGE_COMMENT = "message_comment"

    /** The same limits as RULES in google-sheets/Code.gs. */
    const val MAX_MESSAGES = 50
    const val MAX_MESSAGE_LENGTH = 2000
    const val MAX_CATEGORY_LENGTH = 100
    /** UTF-16 characters. A Persian text of 2000 graphemes is longer than 2000 characters (ZWNJ, diacritics). */
    const val MAX_EMOTION_TEXT_LENGTH = 5000
    /** UTF-16 characters. The comment field stops at this length, so nothing typed is lost on upload. */
    const val MAX_COMMENT_LENGTH = 2000
    /** The pipeline's score for a message is a small number (about 2 to 4); anything beyond this is not sent. */
    const val MAX_MESSAGE_SCORE = 100.0

    /** Section C, the GAD-7 anxiety scale (qc_1 ... qc_7). */
    val GAD7_QUESTION_IDS = (17..23).toList()

    fun result(
        sessionId: String,
        completedAtMillis: Long,
        request: PredictionRequest,
        prediction: PredictionResponse,
        answers: List<UserAnswer>,
        preTest: SamAnswers,
        preSelfEsteem: SelfEsteemAnswers,
        language: AppLanguage,
    ): JsonObject {
        val row = LinkedHashMap<String, JsonElement>()
        row[SESSION_ID] = JsonPrimitive(sessionId)
        row["completed_at"] = JsonPrimitive(iso(completedAtMillis))

        // The SAM test first, then the state self-esteem scale, each before and after side by side. The
        // post-test upload fills the second half of each.
        putSam(row, TestPhase.Pre, preTest)
        putSam(row, TestPhase.Post, SamAnswers())
        putSelfEsteem(row, TestPhase.Pre, preSelfEsteem)
        putSelfEsteem(row, TestPhase.Post, SelfEsteemAnswers())

        row["gender"] = JsonPrimitive(genderLabel(request.gender))
        row["age"] = JsonPrimitive(request.age)
        // The text the participant wrote about themselves before the questionnaires, as sent to the pipeline.
        row["emotion_text"] = JsonPrimitive(request.text.take(MAX_EMOTION_TEXT_LENGTH))

        // Each answer as the score of the chosen option, then the scale's total.
        putItems(row, "phq9", PredictionRequestBuilder.PHQ9_QUESTION_IDS, answers)
        row["phq9_total"] = JsonPrimitive(request.phq9Score)
        row["attention_check"] = itemScore(PredictionRequestBuilder.ATTENTION_CHECK_QUESTION_ID, answers)?.let(::JsonPrimitive) ?: JsonNull
        putItems(row, "gad7", GAD7_QUESTION_IDS, answers)
        row["gad7_total"] = gad7Total(answers)?.let(::JsonPrimitive) ?: JsonNull
        // Raw option values (3 = strongly agree ... 0 = strongly disagree); the total reverses items 3, 5, 8, 9, 10.
        putItems(row, "rses", PredictionRequestBuilder.RSES_QUESTION_IDS, answers)
        row["rses_total"] = JsonPrimitive(request.rsesScore)

        // Model scores 0-1 and their levels (No < 0.25 <= Low < 0.5 <= High).
        for (dimension in WellBeingDimension.entries) {
            // NaN is outside the range too.
            val probability = prediction.probability(dimension)?.takeIf { it in 0.0..1.0 }
            row[dimension.rawValue] = probability?.let(::JsonPrimitive) ?: JsonNull
            row["${dimension.rawValue}_level"] = probability?.let { prediction.level(dimension)?.rawValue }?.let(::JsonPrimitive) ?: JsonNull
        }

        // Where the messages come from. Backup messages have no model scores, so the columns above are empty.
        row["message_source"] = JsonPrimitive(if (prediction.backupReason == null) "model" else "backup")
        row["backup_reason"] = prediction.backupReason?.rawValue?.let(::JsonPrimitive) ?: JsonNull

        // After the scores, because the number of messages varies. Each message is followed by its category,
        // the pipeline's score for it and the column for its like or dislike, which the reactions upload fills.
        prediction.messages.take(MAX_MESSAGES).forEachIndexed { index, message ->
            row[messageKey(index)] = JsonPrimitive(message.text.take(MAX_MESSAGE_LENGTH))
            row[messageCategoryKey(index)] = JsonPrimitive(message.category.take(MAX_CATEGORY_LENGTH))
            // NaN and infinity are outside the range too.
            row[messageScoreKey(index)] = message.score?.takeIf { it in -MAX_MESSAGE_SCORE..MAX_MESSAGE_SCORE }
                ?.let(::JsonPrimitive) ?: JsonNull
            row[messageFeedbackKey(index)] = JsonNull
        }
        // The very last column: the language the assessment was taken in.
        row["language"] = JsonPrimitive(language.tag)
        return JsonObject(row)
    }

    /**
     * `like` or `dislike` for each message, keyed by its place in the pipeline's list (the `message_N`
     * columns). Unrated messages stay empty. Then the participant's comment on the messages: null leaves
     * the column as it is, an empty text clears a comment uploaded earlier.
     */
    fun reactions(
        sessionId: String,
        reactions: Map<Int, MessageReaction>,
        messageCount: Int,
        comment: String? = null,
    ): JsonObject {
        val row = LinkedHashMap<String, JsonElement>()
        row[SESSION_ID] = JsonPrimitive(sessionId)
        for (index in 0 until minOf(messageCount, MAX_MESSAGES)) {
            row[messageFeedbackKey(index)] = reactions[index]?.rawValue?.let(::JsonPrimitive) ?: JsonNull
        }
        row[MESSAGE_COMMENT] = comment?.take(MAX_COMMENT_LENGTH)?.let(::JsonPrimitive) ?: JsonNull
        return JsonObject(row)
    }

    /** The post-test: SAM 1 to 9 on each scale, then the state self-esteem scores. */
    fun postTest(sessionId: String, answers: SamAnswers, selfEsteem: SelfEsteemAnswers): JsonObject {
        val row = LinkedHashMap<String, JsonElement>()
        row[SESSION_ID] = JsonPrimitive(sessionId)
        putSam(row, TestPhase.Post, answers)
        putSelfEsteem(row, TestPhase.Post, selfEsteem)
        return JsonObject(row)
    }

    /** `sam_pre_valence`, `sam_post_dominance`, ... */
    fun samKey(phase: TestPhase, dimension: SamDimension): String = "sam_${phase.rawValue}_${dimension.rawValue}"

    /** `sse_pre_1` ... `sse_post_6`: the score of one state self-esteem item. */
    fun selfEsteemKey(phase: TestPhase, item: SelfEsteemItem): String = "sse_${phase.rawValue}_${item.number}"

    /** `sse_pre_total`, `sse_post_total`: the sum of the six scores. */
    fun selfEsteemTotalKey(phase: TestPhase): String = "sse_${phase.rawValue}_total"

    private fun putSam(row: MutableMap<String, JsonElement>, phase: TestPhase, answers: SamAnswers) {
        for (dimension in SamDimension.entries) {
            row[samKey(phase, dimension)] = answers[dimension]?.let(::JsonPrimitive) ?: JsonNull
        }
    }

    /**
     * Each item as its score, 1 to 7 (the answer for item 1, 8 − answer for items 2 to 6, so a higher
     * score always means higher self-esteem), then the total, 6 to 42, once all six are answered.
     */
    private fun putSelfEsteem(row: MutableMap<String, JsonElement>, phase: TestPhase, answers: SelfEsteemAnswers) {
        val checked = answers.sanitized()
        for (item in SelfEsteemItem.entries) {
            row[selfEsteemKey(phase, item)] = checked.score(item)?.let(::JsonPrimitive) ?: JsonNull
        }
        row[selfEsteemTotalKey(phase)] = checked.total?.let(::JsonPrimitive) ?: JsonNull
    }

    /** `phq9_1` ... `phq9_9` for the questions [ids], in order. */
    private fun putItems(row: MutableMap<String, JsonElement>, prefix: String, ids: List<Int>, answers: List<UserAnswer>) {
        ids.forEachIndexed { index, id ->
            row["${prefix}_${index + 1}"] = itemScore(id, answers)?.let(::JsonPrimitive) ?: JsonNull
        }
    }

    /** The GAD-7 total, 0 to 21, or null unless all seven items were answered. */
    fun gad7Total(answers: List<UserAnswer>): Int? {
        val scores = GAD7_QUESTION_IDS.mapNotNull { itemScore(it, answers) }
        return if (scores.size == GAD7_QUESTION_IDS.size) scores.sum() else null
    }

    /** The score of the option chosen for question [id], or null if it was not answered. */
    private fun itemScore(id: Int, answers: List<UserAnswer>): Int? =
        (answers.lastOrNull { it.questionId == id }?.answerValue as? AnswerValue.Option)?.option?.value

    /** `message_1` for the first message of the pipeline's list. */
    fun messageKey(index: Int): String = "message_${index + 1}"

    /** `message_1_category`: the pipeline's category of the first message, e.g. Emotional Validation. */
    fun messageCategoryKey(index: Int): String = "${messageKey(index)}_category"

    /** `message_1_relevance`: the pipeline's score for the first message (the column app 2.1 also filled). */
    fun messageScoreKey(index: Int): String = "${messageKey(index)}_relevance"

    /** `message_1_feedback`: `like` or `dislike` for the first message. */
    fun messageFeedbackKey(index: Int): String = "${messageKey(index)}_feedback"

    /** In English, the same for Turkish and Persian participants. */
    fun genderLabel(gender: PredictionRequest.Gender): String = when (gender) {
        PredictionRequest.Gender.Male -> "Male"
        PredictionRequest.Gender.Female -> "Female"
        PredictionRequest.Gender.Unspecified -> "Not specified"
    }

    /** UTC, e.g. 2026-11-28T09:30:00Z. The sheet script turns `*_at` columns into dates. */
    private fun iso(millis: Long): String = Instant.ofEpochMilli(millis).toString()
}
