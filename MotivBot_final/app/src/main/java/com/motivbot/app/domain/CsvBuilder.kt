package com.motivbot.app.domain

import java.util.Locale

/**
 * Port of `WellBeingViewModel.generateCSV()`. Same layout as the iOS export so both apps produce
 * files the analysis scripts read the same way: commas in text become ";" and newlines spaces. Text
 * that a spreadsheet would run as a formula also opens as plain text (see [cell]).
 */
object CsvBuilder {

    fun build(
        sections: List<TestSection>,
        answers: List<UserAnswer>,
        prediction: PredictionResponse?,
        request: PredictionRequest?,
        elevatedRisk: Boolean,
        preTest: SamAnswers,
        postTest: SamAnswers,
        preSelfEsteem: SelfEsteemAnswers,
        postSelfEsteem: SelfEsteemAnswers,
        string: (Int) -> String,
    ): String = buildString {
        appendAnswers(sections, answers, string)
        if (prediction != null && request != null) appendResult(prediction, request, elevatedRisk)
        // Last, so the blocks above stay where the analysis scripts expect them.
        appendSam(preTest, postTest)
        appendSelfEsteem(preSelfEsteem.sanitized(), postSelfEsteem.sanitized())
    }

    private fun StringBuilder.appendAnswers(sections: List<TestSection>, answers: List<UserAnswer>, string: (Int) -> String) {
        append("Section,Question,Answer,Score\n")
        for (section in sections) {
            val sectionTitle = cell(string(section.titleRes))
            for (question in section.questions) {
                val answer = answers.firstOrNull { it.questionId == question.id } ?: continue
                val questionText = cell(string(question.textRes))
                val (answerText, scoreText) = when (val value = answer.answerValue) {
                    is AnswerValue.Option -> cell(string(value.option.textRes)) to "${value.option.value}"
                    is AnswerValue.Scale -> "${value.value}" to "${value.value}"
                    is AnswerValue.Text -> cell(value.text) to "N/A"
                }
                append("$sectionTitle,$questionText,$answerText,$scoreText\n")
            }
        }
    }

    private fun StringBuilder.appendResult(
        prediction: PredictionResponse,
        request: PredictionRequest,
        elevatedRisk: Boolean,
    ) {
        append("\nModel input,Value\n")
        append("Age,${request.age}\n")
        append("Gender,${request.gender.rawValue}\n")
        append("Gender (0 = male; 0.5 = not specified; 1 = female),${request.gender.numericValue}\n")
        append("PHQ-9 (0-27),${request.phq9Score}\n")
        append("RSES (0-30),${request.rsesScore}\n")
        append("RSES sent to model (10-40),${request.pipelineRsesScore}\n")

        append("\nDimension,Score,Level\n")
        for (dimension in WellBeingDimension.entries) {
            val probability = prediction.probability(dimension) ?: continue
            val level = prediction.level(dimension) ?: continue
            append("${dimension.rawValue},${String.format(Locale.ROOT, "%.3f", probability)},${level.rawValue}\n")
        }
        append("elevated_risk,$elevatedRisk\n")
        // Only for backup messages, so the file of an analysed session keeps the iOS layout.
        prediction.backupReason?.let { append("message_source,backup\nbackup_reason,${it.rawValue}\n") }

        append("\nMessage category,Relevance,Message\n")
        for (message in prediction.messages) {
            append("${cell(message.category)},${message.score ?: ""},${cell(message.text)}\n")
        }
    }

    /** One row per scale, before the emotion text and after the messages. Unanswered cells stay empty. */
    private fun StringBuilder.appendSam(preTest: SamAnswers, postTest: SamAnswers) {
        append("\nSAM (1-9; valence 1 = very unhappy; arousal 1 = very calm; dominance 1 = no control),Before,After\n")
        for (dimension in SamDimension.entries) {
            append("${dimension.rawValue},${preTest[dimension]?.toString() ?: ""},${postTest[dimension]?.toString() ?: ""}\n")
        }
    }

    /**
     * One row per state self-esteem item: the answer as tapped and its score, before and after, then the
     * totals. Item 1 scores as answered, items 2 to 6 as 8 - answer. Unanswered cells stay empty.
     */
    private fun StringBuilder.appendSelfEsteem(pre: SelfEsteemAnswers, post: SelfEsteemAnswers) {
        append(
            "\nState self-esteem (BSSES-6; answer 1 = strongly disagree; 4 = neither; 7 = strongly agree; " +
                "score = answer for item 1 and 8 - answer for items 2-6),Before answer,Before score,After answer,After score\n",
        )
        fun value(number: Int?) = number?.toString() ?: ""
        for (item in SelfEsteemItem.entries) {
            append("sse_${item.number},${value(pre[item])},${value(pre.score(item))},${value(post[item])},${value(post.score(item))}\n")
        }
        append("sse_total (6-42),,${value(pre.total)},,${value(post.total)}\n")
    }

    /**
     * One cell of free text: line breaks become spaces and commas ";", so the text stays in its cell.
     * Excel, Numbers and Google Sheets run a cell that starts with =, +, - or @ (or a tab) as a formula,
     * which could fetch a web page or run a command when a researcher opens the file. Such a cell gets a
     * leading apostrophe and opens as the text it is.
     */
    fun cell(text: String): String {
        val flat = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace(",", ";")
        return if (flat.firstOrNull() in FORMULA_STARTS) "'$flat" else flat
    }

    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t')
}
