package com.sprintstart.sprintstartbackend.interview.model

import java.util.UUID

/** A member marked as leaving a project. */
@JvmInline
value class DepartureId(
    val value: UUID,
)
