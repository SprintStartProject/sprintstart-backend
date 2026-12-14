package com.sprintstart.sprintstartbackend.interview.model.request

import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import java.time.LocalDate
import java.util.UUID

/** Marks a member as leaving on [lastDay]. */
data class MarkDepartureRequest(
    val memberId: UUID,
    val lastDay: LocalDate,
)

/** Changes a departure; what is left out stays as it is. */
data class UpdateDepartureRequest(
    val lastDay: LocalDate? = null,
    val step: DepartureStep? = null,
)
