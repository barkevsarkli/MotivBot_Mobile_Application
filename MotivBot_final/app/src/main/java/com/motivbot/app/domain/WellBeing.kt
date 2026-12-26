package com.motivbot.app.domain

import androidx.annotation.StringRes
import com.motivbot.app.R

/** The five heads of the XLM-R classifier, in model order. Port of `WellBeingDimension`. */
enum class WellBeingDimension(
    val rawValue: String,
    @StringRes val titleRes: Int,
    @StringRes private val noRes: Int,
    @StringRes private val lowRes: Int,
    @StringRes private val highRes: Int,
) {
    Anxiety(
        "Anxiety_Fear_Worry", R.string.dim_anxiety_title,
        R.string.dim_anxiety_no, R.string.dim_anxiety_low, R.string.dim_anxiety_high,
    ),
    Depression(
        "Depression_Hopelessness_Sadness", R.string.dim_mood_title,
        R.string.dim_mood_no, R.string.dim_mood_low, R.string.dim_mood_high,
    ),
    SelfEsteem(
        "Self_Esteem_Issue", R.string.dim_self_esteem_title,
        R.string.dim_self_esteem_no, R.string.dim_self_esteem_low, R.string.dim_self_esteem_high,
    ),
    PositiveAffect(
        "Positive_Affect", R.string.dim_positive_title,
        R.string.dim_positive_no, R.string.dim_positive_low, R.string.dim_positive_high,
    ),
    NegativeAffect(
        "Negative_Affect", R.string.dim_tension_title,
        R.string.dim_tension_no, R.string.dim_tension_low, R.string.dim_tension_high,
    ),
    ;

    /** Positive affect is a strength (High = good). The other four are concerns (High = more difficulty). */
    val isPositiveTrait: Boolean get() = this == PositiveAffect

    @StringRes
    fun messageRes(level: Level): Int = when (level) {
        Level.No -> noRes
        Level.Low -> lowRes
        Level.High -> highRes
    }

    /** How the level should feel to the user, independent of the dimension's direction. */
    enum class Tone { Steady, Gentle, Care }

    fun tone(level: Level): Tone = when {
        level == Level.Low -> Tone.Gentle
        isPositiveTrait == (level == Level.High) -> Tone.Steady
        else -> Tone.Care
    }
}

/** Pipeline probability buckets. */
enum class Level(val rawValue: String, val filledSteps: Int) {
    No("No", 1),
    Low("Low", 2),
    High("High", 3),
}

/** Message categories returned by the pipeline, in the order the deck shows them. */
enum class MessageCategoryStyle(@StringRes val titleRes: Int) {
    Validation(R.string.message_category_validation),
    Reframing(R.string.message_category_reframing),
    Action(R.string.message_category_action),
    Other(R.string.message_category_other),
    ;

    companion object {
        fun of(category: String): MessageCategoryStyle = when (category) {
            "Emotional Validation" -> Validation
            "Cognitive Reframing" -> Reframing
            "Action-Oriented Encouragement" -> Action
            else -> Other
        }

        /** Validation, reframing, action, then anything else; pipeline order within a category. */
        fun ordered(messages: List<PredictionResponse.Message>): List<PredictionResponse.Message> =
            orderedIndices(messages).map { messages[it] }

        /** The positions in [messages] in the order of [ordered], so the deck can report which message was rated. */
        fun orderedIndices(messages: List<PredictionResponse.Message>): List<Int> =
            messages.indices.sortedWith(compareBy({ of(messages[it].category).ordinal }, { it }))
    }
}

/** How the participant took one motivational message: a swipe right is a like, a swipe left a dislike. */
enum class MessageReaction(val rawValue: String) {
    Like("like"),
    Dislike("dislike"),
}

/**
 * Shown in place of a failed analysis. Port of `AnalysisError`. [isOverForToday] errors cannot be retried
 * until tomorrow; the answers stay saved, so the participant continues from the loading screen then.
 */
enum class AnalysisError(@StringRes val messageRes: Int, val isOverForToday: Boolean = false) {
    Offline(R.string.error_server_unreachable),
    ServiceWakingUp(R.string.error_model_loading),
    ServiceBusy(R.string.error_service_busy),
    Unexpected(R.string.error_generic),

    /** This phone already ran [DailyLimit.ANALYSES_PER_DAY] analyses today. */
    DailyLimitReached(R.string.error_daily_limit, isOverForToday = true),

    /** The Space's daily GPU quota (Hugging Face ZeroGPU) is used up. */
    DailyQuotaReached(R.string.error_daily_quota, isOverForToday = true),
}
