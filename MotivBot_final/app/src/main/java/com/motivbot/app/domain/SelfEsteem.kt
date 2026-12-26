package com.motivbot.app.domain

import androidx.annotation.StringRes
import com.motivbot.app.R
import kotlinx.serialization.Serializable

/**
 * The six items of the Brief State Self-Esteem Scale (BSSES-6), in the order they are asked. The
 * participant answers them right after the SAM scales, before the emotion text and again after the
 * messages, so the study can see whether the messages changed how they feel about themselves right now.
 *
 * Each item is answered from 1 (strongly disagree) to 7 (strongly agree). Only item 1 is worded
 * positively; items 2 to 6 are worded negatively, so a high answer there means low self-esteem. Their
 * score is therefore 8 − answer, and a higher score always means higher self-esteem (see [score]).
 */
enum class SelfEsteemItem(
    /** 1 to 6, as on the paper form. It names the sheet columns. */
    val number: Int,
    @StringRes val textRes: Int,
    /** True for the negatively worded items 2 to 6. */
    val isReversed: Boolean,
) {
    /** "I am pleased with my appearance right now." */
    PleasedWithAppearance(1, R.string.sse_1, isReversed = false),

    /** "I feel frustrated or rattled about my performance." */
    FrustratedAboutPerformance(2, R.string.sse_2, isReversed = true),

    /** "I am worried about what other people think of me." */
    WorriedAboutOthers(3, R.string.sse_3, isReversed = true),

    /** "I feel unattractive." */
    FeelUnattractive(4, R.string.sse_4, isReversed = true),

    /** "I feel that I am not doing well." */
    NotDoingWell(5, R.string.sse_5, isReversed = true),

    /** "I am worried about looking foolish." */
    WorriedAboutLookingFoolish(6, R.string.sse_6, isReversed = true),
    ;

    /**
     * The score of a 1-7 [answer]: the answer itself for item 1, 8 − answer for items 2 to 6. For example
     * answers 6, 5, 6, 3, 4, 7 score 6, 3, 2, 5, 4, 1.
     */
    fun score(answer: Int): Int {
        require(answer in SCALE) { "answer $answer is outside $SCALE" }
        return if (isReversed) SCALE.last + 1 - answer else answer
    }

    companion object {
        val SCALE = 1..7

        /** The points that have a label on the form: strongly disagree, neither, strongly agree. */
        val ANCHOR_VALUES = listOf(1, 4, 7)

        /** The sum of the six scores. */
        val TOTAL_RANGE = 6..42

        /** The label of an anchored [value]; null for the points between two labels. */
        @StringRes
        fun anchorRes(value: Int): Int? = when (value) {
            1 -> R.string.sse_scale_1
            4 -> R.string.sse_scale_4
            7 -> R.string.sse_scale_7
            else -> null
        }
    }
}

/**
 * One BSSES-6 test: the answer (1 to 7, as tapped) to each item in [SelfEsteemItem] order, null until
 * chosen. [score] and [total] give the scored values.
 */
@Serializable
data class SelfEsteemAnswers(
    val items: List<Int?> = List(SelfEsteemItem.entries.size) { null },
) {
    /** The answer as tapped, 1 to 7. */
    operator fun get(item: SelfEsteemItem): Int? = items.getOrNull(item.ordinal)

    /** The scored value, 1 to 7, with items 2 to 6 reversed; null while unanswered. */
    fun score(item: SelfEsteemItem): Int? = this[item]?.let(item::score)

    /** The sum of the six scores, 6 to 42; null until every item is answered. */
    val total: Int?
        get() = if (isComplete) SelfEsteemItem.entries.sumOf { score(it) ?: 0 } else null

    /** A copy with [value] on [item]; values outside 1-7 are ignored. */
    fun with(item: SelfEsteemItem, value: Int): SelfEsteemAnswers {
        if (value !in SelfEsteemItem.SCALE) return this
        val values = sanitized().items.toMutableList()
        values[item.ordinal] = value
        return SelfEsteemAnswers(values)
    }

    val isComplete: Boolean get() = SelfEsteemItem.entries.all { this[it] in SelfEsteemItem.SCALE }
    val isEmpty: Boolean get() = SelfEsteemItem.entries.all { this[it] == null }

    /** Six values, each 1-7 or null: drops anything else, e.g. from a damaged session file. */
    fun sanitized(): SelfEsteemAnswers =
        SelfEsteemAnswers(SelfEsteemItem.entries.map { item -> this[item]?.takeIf { it in SelfEsteemItem.SCALE } })
}
