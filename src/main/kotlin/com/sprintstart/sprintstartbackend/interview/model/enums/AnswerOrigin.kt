package com.sprintstart.sprintstartbackend.interview.model.enums

/** Who an answer came from. */
enum class AnswerOrigin {
    /** The leaving member said it in the interview chat. */
    LEAVER,

    /** The leaving member's own AI agent said it when the interview asked it. */
    AGENT,
}
