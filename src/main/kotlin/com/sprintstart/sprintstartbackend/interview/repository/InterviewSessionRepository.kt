package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface InterviewSessionRepository : JpaRepository<InterviewSession, UUID> {
    /** The session of a departure that can still be talked in, if there is one. */
    fun findFirstByDepartureIdAndStatus(departureId: UUID, status: SessionStatus): InterviewSession?

    /** The latest session of a departure, ended or not. */
    fun findFirstByDepartureIdOrderByStartedAtDesc(departureId: UUID): InterviewSession?

    /** One session, only when it belongs to the departure. */
    fun findByIdAndDepartureId(id: UUID, departureId: UUID): InterviewSession?
}
