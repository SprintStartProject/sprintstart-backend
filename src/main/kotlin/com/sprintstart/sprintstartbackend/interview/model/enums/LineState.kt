package com.sprintstart.sprintstartbackend.interview.model.enums

/** How far one line of a leaver's knowledge is taken. */
enum class LineState {
    /** Nobody has answered it. */
    OPEN,

    /** The leaver's agent answered it and the leaver has not confirmed that yet. */
    PROPOSED,

    /** The leaver said or confirmed the answer. */
    CONFIRMED,
}
