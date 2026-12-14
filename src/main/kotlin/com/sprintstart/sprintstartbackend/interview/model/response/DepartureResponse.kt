package com.sprintstart.sprintstartbackend.interview.model.response

import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** One departure as a manager reads it. */
data class DepartureResponse(
    val id: UUID,
    val memberId: UUID,
    val displayName: String,
    val lastDay: LocalDate,
    val step: DepartureStep,
    val createdAt: Instant,
)
