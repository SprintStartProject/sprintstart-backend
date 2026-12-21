package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.mapper.requiredId
import com.sprintstart.sprintstartbackend.interview.model.mapper.toResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

/**
 * The leaving member's decision on what their agent answered for them.
 *
 * An answer of the agent is only proposed. It counts as knowledge taken once the leaver confirms it, with or
 * without rewording, and counts for nothing once they reject it. A confirmed answer is announced, so that it is
 * made searchable.
 */
@Service
class AnswerReviewService(
    private val sessions: InterviewSessionService,
    private val answers: InterviewAnswerRepository,
    private val events: ApplicationEventPublisher,
) {
    /**
     * Confirms an answer the agent proposed, with the leaver's rewording when they gave one.
     *
     * Confirming an answer that is already confirmed changes nothing.
     *
     * @throws ResponseStatusException 404 if the caller has no such answer, 409 if they rejected it.
     */
    @Transactional
    fun confirm(caller: AuthId, id: InterviewAnswerId, reworded: String?): InterviewAnswerResponse {
        val answer = ownAnswer(caller, id)
        if (answer.status == AnswerStatus.REJECTED) throw rejected()
        val words = reworded?.trim()?.takeIf { it.isNotEmpty() }
        val changed = answer.status != AnswerStatus.CONFIRMED || (words != null && words != answer.answer)
        words?.let { answer.answer = it }
        answer.status = AnswerStatus.CONFIRMED
        if (changed) events.publishEvent(AnswerConfirmed(id))
        return answer.toResponse()
    }

    /**
     * Turns down an answer the agent proposed, so it counts for nothing.
     *
     * Rejecting an answer that is already rejected changes nothing.
     *
     * @throws ResponseStatusException 404 if the caller has no such answer, 409 if they already confirmed it.
     */
    @Transactional
    fun reject(caller: AuthId, id: InterviewAnswerId): InterviewAnswerResponse {
        val answer = ownAnswer(caller, id)
        if (answer.status == AnswerStatus.CONFIRMED) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "A confirmed answer cannot be rejected")
        }
        answer.status = AnswerStatus.REJECTED
        return answer.toResponse()
    }

    private fun ownAnswer(caller: AuthId, id: InterviewAnswerId): InterviewAnswer {
        val departure = sessions.departureOf(caller)
        return answers.findByIdAndDeparture(id.value, departure.requiredId())
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No answer ${id.value}")
    }

    private fun rejected() = ResponseStatusException(HttpStatus.CONFLICT, "A rejected answer cannot be confirmed")
}
