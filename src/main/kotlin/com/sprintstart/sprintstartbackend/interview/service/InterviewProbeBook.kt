package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewProbe
import org.springframework.stereotype.Component

/**
 * The lines of code an interview handed to its agent to ask about.
 *
 * The agent names a probe by its short id and the book resolves it, so an answer can only link to a line the
 * server handed out.
 */
@Component
class InterviewProbeBook(
    private val issued: IssuedProbeRepository,
) {
    /** Every probe of the session in the order they were handed out. */
    fun all(session: InterviewSessionId): List<IssuedProbe> = issued.findAllBySessionIdOrderByNumberAsc(session.value)

    /**
     * Hands out the [found] lines the session has not been given yet, at most [limit], and remembers them.
     */
    fun handOut(session: InterviewSessionId, found: List<InterviewProbe>, limit: Int): List<IssuedProbe> {
        val before = all(session)
        val known = before.map { it.place }.toSet()
        val next = (before.maxOfOrNull { it.number } ?: 0) + 1
        return found
            .filter { "${it.path}:${it.line}" !in known }
            .take(limit)
            .mapIndexed { index, probe ->
                issued.save(
                    IssuedProbe(
                        sessionId = session.value,
                        number = next + index,
                        path = probe.path,
                        line = probe.line,
                        excerpt = probe.excerpt,
                        reason = probe.reason,
                        link = probe.link,
                    ),
                )
            }
    }

    /** The probe a model named by its short id, only when this session handed it out. */
    fun named(session: InterviewSessionId, ref: String): IssuedProbe? =
        ref
            .removePrefix("P")
            .toIntOrNull()
            ?.let { issued.findBySessionIdAndNumber(session.value, it) }
}
