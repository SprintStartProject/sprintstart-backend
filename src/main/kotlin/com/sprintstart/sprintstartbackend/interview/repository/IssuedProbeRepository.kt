package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface IssuedProbeRepository : JpaRepository<IssuedProbe, UUID> {
    /** A session's probes in the order they were handed out. */
    fun findAllBySessionIdOrderByNumberAsc(sessionId: UUID): List<IssuedProbe>

    /** One probe of a session, by its number. */
    fun findBySessionIdAndNumber(sessionId: UUID, number: Int): IssuedProbe?
}
