package com.sprintstart.sprintstartbackend.interview.model.entity

import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * One sitting of a departure's exit interview.
 *
 * A leaver can pause and come back: the open session is resumed, and a new one starts only when the last
 * was ended.
 *
 * @property id The row's identity, assigned when it is first saved.
 * @property departureId The departure the interview belongs to.
 * @property endedAt When the leaver ended the session, while it is [SessionStatus.ENDED].
 */
@Entity
@Table(
    name = "interview_session",
    indexes = [Index(name = "idx_interview_session_departure", columnList = "departure_id")],
)
class InterviewSession(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "departure_id", nullable = false)
    val departureId: UUID,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: SessionStatus = SessionStatus.OPEN,
    @Column(name = "started_at", nullable = false)
    val startedAt: Instant,
    @Column(name = "ended_at")
    var endedAt: Instant? = null,
)
