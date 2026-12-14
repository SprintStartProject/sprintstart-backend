package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.model.mapper.requiredId
import com.sprintstart.sprintstartbackend.interview.model.mapper.toResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewProgressResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewSessionResponse
import com.sprintstart.sprintstartbackend.interview.model.response.MyInterviewResponse
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.user.external.UserApi
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Clock

/**
 * The leaving member's side of their exit interview: finding it, starting or resuming it, reading it and
 * ending it.
 *
 * Every entry point resolves the caller to the member marked as leaving, so a leaver only ever reaches their
 * own departure and sessions.
 */
@Service
class InterviewSessionService(
    private val departures: DepartureRepository,
    private val sessions: InterviewSessionRepository,
    private val messages: InterviewMessageRepository,
    private val answers: InterviewAnswerRepository,
    private val probes: IssuedProbeRepository,
    private val users: UserApi,
    private val clock: Clock,
) {
    /**
     * The caller's departure and its latest session.
     *
     * @throws ResponseStatusException 404 if the caller is not marked as leaving anywhere.
     */
    @Transactional(readOnly = true)
    fun mine(caller: AuthId): MyInterviewResponse {
        val departure = departureOf(caller)
        val latest = sessions.findFirstByDepartureIdOrderByStartedAtDesc(departure.requiredId())
        return MyInterviewResponse(
            departureId = departure.requiredId(),
            projectId = departure.projectId,
            lastDay = departure.lastDay,
            step = departure.step,
            session = latest?.let(::response),
        )
    }

    /**
     * Starts the interview, or resumes the session that is still open.
     *
     * A new session opens with the fixed greeting already in it.
     *
     * @throws ResponseStatusException 404 if the caller is not marked as leaving anywhere.
     */
    @Transactional
    fun start(caller: AuthId): InterviewSessionResponse {
        val departure = departureOf(caller)
        val open = sessions.findFirstByDepartureIdAndStatus(departure.requiredId(), SessionStatus.OPEN)
        if (open != null) return response(open)

        val session = sessions.save(InterviewSession(departureId = departure.requiredId(), startedAt = clock.instant()))
        messages.save(
            InterviewMessage(
                sessionId = session.requiredId(),
                ordinal = 0,
                role = MessageRole.ASSISTANT,
                content = INTERVIEW_GREETING,
                createdAt = clock.instant(),
            ),
        )
        if (departure.step == DepartureStep.MARKED) departure.step = DepartureStep.INTERVIEW_READY
        return response(session)
    }

    /**
     * One of the caller's sessions with what was said and recorded.
     *
     * @throws ResponseStatusException 404 if the caller has no such session.
     */
    @Transactional(readOnly = true)
    fun session(caller: AuthId, id: InterviewSessionId): InterviewSessionResponse = response(
        sessionOf(caller, id).second,
    )

    /**
     * The caller's session, when it can still be talked in.
     *
     * @throws ResponseStatusException 404 if the caller has no such session; 409 if it was ended.
     */
    @Transactional(readOnly = true)
    fun openSession(caller: AuthId, id: InterviewSessionId): InterviewSessionId {
        if (sessionOf(caller, id).second.status != SessionStatus.OPEN) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "This interview session has ended")
        }
        return id
    }

    /**
     * Ends a session and moves the departure on to `KNOWLEDGE_ADDED`.
     *
     * Ending a session that is already ended changes nothing.
     *
     * @throws ResponseStatusException 404 if the caller has no such session.
     */
    @Transactional
    fun end(caller: AuthId, id: InterviewSessionId): InterviewSessionResponse {
        val (departure, session) = sessionOf(caller, id)
        if (session.status == SessionStatus.OPEN) {
            session.status = SessionStatus.ENDED
            session.endedAt = clock.instant()
            if (departure.step <= DepartureStep.INTERVIEW_READY) departure.step = DepartureStep.KNOWLEDGE_ADDED
        }
        return response(session)
    }

    /**
     * The caller's departure and the session of it, for work that goes on inside the session.
     *
     * @throws ResponseStatusException 404 if the caller has no such session.
     */
    internal fun sessionOf(caller: AuthId, id: InterviewSessionId): Pair<Departure, InterviewSession> {
        val departure = departureOf(caller)
        val session = sessions.findByIdAndDepartureId(id.value, departure.requiredId())
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No interview session ${id.value}")
        return departure to session
    }

    internal fun departureOf(caller: AuthId): Departure {
        val member = users
            .getUserIdByAuthId(caller.value)
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "No user found for the signed-in account") }
        return departures
            .findAllByMemberIdOrderByLastDayAscIdAsc(member)
            .firstOrNull { it.step != DepartureStep.COMPLETE }
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "You are not marked as leaving a project")
    }

    private fun response(session: InterviewSession): InterviewSessionResponse {
        val recorded = answers
            .findAllBySessionIdOrderByRecordedAtAsc(session.requiredId())
            .filter { it.status != AnswerStatus.REJECTED }
        val handedOut = probes.findAllBySessionIdOrderByNumberAsc(session.requiredId())
        val confirmed = recorded.filter { it.status == AnswerStatus.CONFIRMED }
        val answered = handedOut.count { probe -> confirmed.any { it.probeRef == probe.place } }
        return InterviewSessionResponse(
            id = session.requiredId(),
            status = session.status,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            messages = messages.findAllBySessionIdOrderByOrdinalAsc(session.requiredId()).map { it.toResponse() },
            answers = recorded.map { it.toResponse() },
            progress = InterviewProgressResponse(handedOut.size, answered, handedOut.size - answered),
        )
    }
}
