package com.sprintstart.sprintstartbackend.interview.model

import java.util.UUID

/** An external contact on a project's team map. */
@JvmInline
value class ContactId(
    val value: UUID,
)
