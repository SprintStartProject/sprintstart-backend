package com.sprintstart.sprintstartbackend.interview.model.enums

/** How sure the leaving member was of an answer they confirmed. */
enum class AnswerConfidence(
    val wire: String,
) {
    SURE("sure"),
    THINK_SO("think-so"),
    GUESS("guess"),
    ;

    companion object {
        /** The confidence a tool call named; the middle one when it named none the agent may use. */
        fun fromWire(text: String): AnswerConfidence =
            entries.firstOrNull { it.wire == text.trim().lowercase() } ?: THINK_SO
    }
}
