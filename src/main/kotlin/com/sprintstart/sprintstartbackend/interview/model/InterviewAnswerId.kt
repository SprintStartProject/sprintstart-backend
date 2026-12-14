package com.sprintstart.sprintstartbackend.interview.model

import java.util.UUID

/** One answer given in an exit interview. */
@JvmInline
value class InterviewAnswerId(
    val value: UUID,
)
