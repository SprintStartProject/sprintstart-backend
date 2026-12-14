package com.sprintstart.sprintstartbackend.interview.model.response

import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * One departure as a manager reads it.
 *
 * @property daysLeft Whole days from today to the last day by the server's clock; negative once the day has passed.
 */
data class DepartureResponse(
    val id: UUID,
    val memberId: UUID,
    val displayName: String,
    val lastDay: LocalDate,
    val daysLeft: Long,
    val step: DepartureStep,
    val createdAt: Instant,
)
