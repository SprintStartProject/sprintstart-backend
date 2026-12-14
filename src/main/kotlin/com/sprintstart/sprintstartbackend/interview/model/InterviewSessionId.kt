package com.sprintstart.sprintstartbackend.interview.model

import java.util.UUID

/** One sitting of an exit interview: the conversation of a leaving member with the agent. */
@JvmInline
value class InterviewSessionId(
    val value: UUID,
)
