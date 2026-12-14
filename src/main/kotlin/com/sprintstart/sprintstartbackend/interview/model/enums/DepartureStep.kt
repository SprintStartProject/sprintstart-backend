package com.sprintstart.sprintstartbackend.interview.model.enums

/** How far a departure has come, in the order a manager walks through it. */
enum class DepartureStep {
    /** Somebody is leaving, and nothing else has happened. */
    MARKED,

    /** The interview can be taken. */
    INTERVIEW_READY,

    /** The interview was taken and its answers are kept. */
    KNOWLEDGE_ADDED,

    /** Nothing is left to do. */
    COMPLETE,
}
