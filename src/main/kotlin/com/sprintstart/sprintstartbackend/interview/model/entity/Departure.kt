package com.sprintstart.sprintstartbackend.interview.model.entity

import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * A member a manager has marked as leaving a project.
 *
 * One per member and project: marking somebody again is refused rather than starting a second
 * departure, because the interview and its answers hang off this row.
 *
 * @property id The row's identity, assigned when it is first saved.
 * @property memberId The leaving user.
 * @property lastDay The member's last day on the project.
 * @property step How far the departure has come.
 * @property createdBy The manager who marked the departure.
 */
@Entity
@Table(
    name = "departure",
    uniqueConstraints = [
        UniqueConstraint(name = "uq_departure_project_member", columnNames = ["project_id", "member_id"]),
    ],
)
class Departure(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "project_id", nullable = false)
    val projectId: UUID,
    @Column(name = "member_id", nullable = false)
    val memberId: UUID,
    @Column(name = "last_day", nullable = false)
    var lastDay: LocalDate,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var step: DepartureStep = DepartureStep.MARKED,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
    @Column(name = "created_by", nullable = false)
    val createdBy: UUID,
)
