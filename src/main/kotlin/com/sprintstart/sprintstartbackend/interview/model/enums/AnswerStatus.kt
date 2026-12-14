package com.sprintstart.sprintstartbackend.interview.model.enums

/** Whether the leaving member stands behind an answer. Only a confirmed answer counts as knowledge taken. */
enum class AnswerStatus {
    /** The leaving member said it or confirmed it. */
    CONFIRMED,

    /** Said by the leaving member's agent; waiting for the leaving member to confirm, edit or reject it. */
    PROPOSED,

    /** The leaving member turned it down. It counts for nothing and is not shown again. */
    REJECTED,
}
