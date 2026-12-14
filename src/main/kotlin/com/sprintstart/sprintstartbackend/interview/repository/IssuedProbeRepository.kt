package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface IssuedProbeRepository : JpaRepository<IssuedProbe, UUID> {
    /** A session's probes in the order they were handed out. */
    fun findAllBySessionIdOrderByNumberAsc(sessionId: UUID): List<IssuedProbe>

    /** One probe of a session, by its number. */
    fun findBySessionIdAndNumber(sessionId: UUID, number: Int): IssuedProbe?

    /** Every probe of a departure, over all its sittings, in the order they were handed out. */
    @Query(
        """
            SELECT p
            FROM IssuedProbe p, InterviewSession s
            WHERE p.sessionId = s.id AND s.departureId = :departureId
            ORDER BY s.startedAt, p.number
        """,
    )
    fun findAllByDeparture(
        @Param("departureId") departureId: UUID,
    ): List<IssuedProbe>
}
