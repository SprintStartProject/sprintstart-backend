package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureKnowledgeResponse
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

/** How much of a leaver's knowledge has been taken, and which lines are still open. */
@Service
class DepartureKnowledgeService(
    private val departures: DepartureRepository,
    private val probes: IssuedProbeRepository,
    private val answers: InterviewAnswerRepository,
) {
    /**
     * Every line the departure's interview was about, answered or open, over all its sittings.
     *
     * @throws ResponseStatusException 404 if the project has no such departure.
     */
    @Transactional(readOnly = true)
    fun knowledge(projectId: ProjectId, departureId: DepartureId): DepartureKnowledgeResponse {
        val departure = departures.findByIdAndProjectId(departureId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No departure ${departureId.value} on this project")
        val id = requireNotNull(departure.id) { "A stored departure has an id" }
        return DepartureKnowledgeResponse(knowledgeLines(probes.findAllByDeparture(id), answers.findAllByDeparture(id)))
    }
}
