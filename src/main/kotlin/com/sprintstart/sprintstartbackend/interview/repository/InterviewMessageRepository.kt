package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface InterviewMessageRepository : JpaRepository<InterviewMessage, UUID> {
    /** A session's messages in the order they were said. */
    fun findAllBySessionIdOrderByOrdinalAsc(sessionId: UUID): List<InterviewMessage>

    /** How many messages a session holds, which is the ordinal of the next one. */
    fun countBySessionId(sessionId: UUID): Int
}
