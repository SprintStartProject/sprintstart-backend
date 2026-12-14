package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface InterviewAnswerRepository : JpaRepository<InterviewAnswer, UUID> {
    /** A session's answers in the order they were recorded. */
    fun findAllBySessionIdOrderByRecordedAtAsc(sessionId: UUID): List<InterviewAnswer>

    /** Every answer of a departure, over all its sessions, in the order they were recorded. */
    @Query(
        """
            SELECT a
            FROM InterviewAnswer a, InterviewSession s
            WHERE a.sessionId = s.id AND s.departureId = :departureId
            ORDER BY a.recordedAt
        """,
    )
    fun findAllByDeparture(
        @Param("departureId") departureId: UUID,
    ): List<InterviewAnswer>
}
