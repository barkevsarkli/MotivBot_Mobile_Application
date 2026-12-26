package com.motivbot.app.domain

/** Before the emotion text, or after the messages. The raw value names the sheet columns. */
enum class TestPhase(val rawValue: String) {
    Pre("pre"),
    Post("post"),
}

/**
 * One page of the test taken before the emotion text and again after the messages: the three SAM
 * scales, then the six items of the state self-esteem scale.
 */
sealed interface StateTestStep {
    data class Sam(val dimension: SamDimension) : StateTestStep
    data class SelfEsteem(val item: SelfEsteemItem) : StateTestStep

    companion object {
        /** Every page, in the order they are shown. */
        val ALL: List<StateTestStep> = SamDimension.entries.map(::Sam) + SelfEsteemItem.entries.map(::SelfEsteem)
    }
}
