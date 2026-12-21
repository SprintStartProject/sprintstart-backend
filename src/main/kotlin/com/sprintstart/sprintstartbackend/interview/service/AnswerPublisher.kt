package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
import com.sprintstart.sprintstartbackend.shared.failure.recovering
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException

/** How many answers of a departure reached the corpus, and how many did not. */
data class PublishResult(
    val published: Int,
    val failed: Int,
)

/**
 * Makes what a leaver confirmed searchable for the people who take over.
 *
 * Only a confirmed answer is ever published: what the leaver's agent merely proposed is not yet knowledge anybody
 * stands behind. Publishing is idempotent, so it may be repeated for a departure to retry what failed.
 */
@Service
class AnswerPublisher(
    private val answers: InterviewAnswerRepository,
    private val sessions: InterviewSessionRepository,
    private val departures: DepartureRepository,
    private val members: ProjectMembershipApi,
    private val index: AnswerIndex,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Publishes one answer when it is confirmed.
     *
     * @return Whether it was published; false for an answer that is gone or that the leaver has not confirmed.
     * @throws AnswerIndexException if the corpus could not take it.
     */
    suspend fun publish(id: InterviewAnswerId): Boolean {
        val answer = answers.findById(id.value).orElse(null) ?: return false
        return publish(answer)
    }

    /**
     * Publishes every confirmed answer of a departure; one that fails does not stop the others.
     *
     * @throws ResponseStatusException 404 if the project has no such departure.
     */
    suspend fun publishDeparture(project: ProjectId, departure: DepartureId): PublishResult {
        val stored = departures.findByIdAndProjectId(departure.value, project.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No departure ${departure.value} on this project")
        var published = 0
        var failed = 0
        answers.findAllByDeparture(requireNotNull(stored.id)).filter { it.status == AnswerStatus.CONFIRMED }.forEach {
            val done =
                recovering(
                    fallback = { e -> logger.error("Answer {} could not be published", it.id, e).let { false } },
                ) {
                    publish(it)
                }
            if (done) published++ else failed++
        }
        return PublishResult(published, failed)
    }

    private suspend fun publish(answer: InterviewAnswer): Boolean {
        if (answer.status != AnswerStatus.CONFIRMED) return false
        val departure = sessions
            .findById(answer.sessionId)
            .orElse(null)
            ?.let { departures.findById(it.departureId).orElse(null) }
            ?: return false
        val leaver = members.getProjectMembers(departure.projectId).firstOrNull { it.userId == departure.memberId }
        index.index(answerDocument(answer, leaver?.displayName ?: FORMER_MEMBER, ProjectId(departure.projectId)))
        return true
    }

    private companion object {
        const val FORMER_MEMBER = "a former member"
    }
}
