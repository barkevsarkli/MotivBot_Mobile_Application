package com.motivbot.app.domain

import androidx.annotation.StringRes
import com.motivbot.app.R
import kotlinx.serialization.Serializable

/**
 * The three scales of the Self-Assessment Manikin (SAM, Bradley & Lang 1994). The participant answers
 * them before writing the emotion text and again after the messages, so the study can see whether the
 * motivational messages changed how they feel. The state self-esteem items ([SelfEsteemItem]) follow
 * them each time.
 *
 * Each scale runs from 1 to 9. A figure stands at 1, 3, 5, 7 and 9; the even points lie between two
 * figures. Every scale shows one thing only: the face for valence, the burst in the belly for arousal,
 * the size of the figure for dominance.
 */
enum class SamDimension(
    val rawValue: String,
    @StringRes val titleRes: Int,
    @StringRes val questionRes: Int,
    /** Labels of the figures at 1, 3, 5, 7 and 9. */
    @StringRes private val anchors: List<Int>,
) {
    /** 1 = very unhappy, 9 = very happy. */
    Valence(
        "valence", R.string.sam_valence_title, R.string.sam_valence_question,
        listOf(R.string.sam_valence_1, R.string.sam_valence_3, R.string.sam_valence_5, R.string.sam_valence_7, R.string.sam_valence_9),
    ),

    /** 1 = very calm / sleepy, 9 = very excited. */
    Arousal(
        "arousal", R.string.sam_arousal_title, R.string.sam_arousal_question,
        listOf(R.string.sam_arousal_1, R.string.sam_arousal_3, R.string.sam_arousal_5, R.string.sam_arousal_7, R.string.sam_arousal_9),
    ),

    /** 1 = no control, 9 = complete control. */
    Dominance(
        "dominance", R.string.sam_dominance_title, R.string.sam_dominance_question,
        listOf(R.string.sam_dominance_1, R.string.sam_dominance_3, R.string.sam_dominance_5, R.string.sam_dominance_7, R.string.sam_dominance_9),
    ),
    ;

    /** The label of the figure at an odd [value]; null for the even points between two figures. */
    @StringRes
    fun anchorRes(value: Int): Int? = if (value in SCALE && value % 2 == 1) anchors[(value - 1) / 2] else null

    companion object {
        val SCALE = 1..9

        /** The points that have a figure. */
        val FIGURE_VALUES = listOf(1, 3, 5, 7, 9)
    }
}

/** One SAM test: a point from 1 to 9 on each scale, null until chosen. */
@Serializable
data class SamAnswers(
    val valence: Int? = null,
    val arousal: Int? = null,
    val dominance: Int? = null,
) {
    operator fun get(dimension: SamDimension): Int? = when (dimension) {
        SamDimension.Valence -> valence
        SamDimension.Arousal -> arousal
        SamDimension.Dominance -> dominance
    }

    /** A copy with [value] on [dimension]; values outside 1-9 are ignored. */
    fun with(dimension: SamDimension, value: Int): SamAnswers {
        if (value !in SamDimension.SCALE) return this
        return when (dimension) {
            SamDimension.Valence -> copy(valence = value)
            SamDimension.Arousal -> copy(arousal = value)
            SamDimension.Dominance -> copy(dominance = value)
        }
    }

    val isComplete: Boolean get() = SamDimension.entries.all { this[it] != null }
    val isEmpty: Boolean get() = SamDimension.entries.all { this[it] == null }

    /** Drops values outside 1-9, e.g. from a damaged session file. */
    fun sanitized(): SamAnswers = SamAnswers(
        valence = valence?.takeIf { it in SamDimension.SCALE },
        arousal = arousal?.takeIf { it in SamDimension.SCALE },
        dominance = dominance?.takeIf { it in SamDimension.SCALE },
    )
}
