package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.request.MarkDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.request.UpdateDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import com.sprintstart.sprintstartbackend.user.external.UserApi
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import com.sprintstart.sprintstartbackend.interview.model.mapper.toResponse as answerResponse

/**
 * Which members of a project are leaving, and how far each departure has come.
 *
 * Who may call this is decided by the controller; what this class guards is that a departure names a member
 * of the very project it is marked in.
 */
@Service
class DepartureService(
    private val departures: DepartureRepository,
    private val answers: InterviewAnswerRepository,
    private val sessions: InterviewSessionRepository,
    private val members: ProjectMembershipApi,
    private val users: UserApi,
    private val clock: Clock,
) {
    /** The project's departures, the soonest last day first. */
    @Transactional(readOnly = true)
    fun list(projectId: ProjectId): List<DepartureResponse> {
        val names = members.getProjectMembers(projectId.value).associateBy { it.userId }
        return departures
            .findAllByProjectIdOrderByLastDayAscIdAsc(projectId.value)
            .map { it.toResponse(names[it.memberId]) }
    }

    /**
     * Marks a member as leaving.
     *
     * @throws ResponseStatusException 404 if the manager is unknown or the member is not on the project; 409 if
     *         the member is already marked.
     */
    @Transactional
    fun mark(projectId: ProjectId, manager: AuthId, request: MarkDepartureRequest): DepartureResponse {
        val member = members.getProjectMembers(projectId.value).firstOrNull { it.userId == request.memberId }
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Member ${request.memberId} is not on this project")
        if (departures.findByProjectIdAndMemberId(projectId.value, member.userId) != null) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "${member.displayName} is already marked as leaving")
        }
        val createdBy = users
            .getUserIdByAuthId(manager.value)
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "No user found for the signed-in manager") }
        val departure = Departure(
            projectId = projectId.value,
            memberId = member.userId,
            lastDay = request.lastDay,
            createdAt = clock.instant(),
            createdBy = createdBy,
        )
        return departures.save(departure).toResponse(member)
    }

    /**
     * Changes a departure's last day or step.
     *
     * @throws ResponseStatusException 404 if the project has no such departure.
     */
    @Transactional
    fun update(projectId: ProjectId, departureId: DepartureId, request: UpdateDepartureRequest): DepartureResponse {
        val departure = departures.findByIdAndProjectId(departureId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No departure ${departureId.value} on this project")
        request.lastDay?.let { departure.lastDay = it }
        request.step?.let { departure.step = it }
        val member = members.getProjectMembers(projectId.value).firstOrNull { it.userId == departure.memberId }
        return departure.toResponse(member)
    }

    /**
     * Takes back a marking made by mistake.
     *
     * Refused once the interview has been started: the sittings and confirmed answers hang off the departure
     * and would be lost or left without an owner.
     *
     * @throws ResponseStatusException 404 if the project has no such departure; 409 if its interview was started.
     */
    @Transactional
    fun remove(projectId: ProjectId, departureId: DepartureId) {
        val departure = departures.findByIdAndProjectId(departureId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No departure ${departureId.value} on this project")
        if (sessions.findFirstByDepartureIdOrderByStartedAtDesc(departureId.value) != null) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "The interview has already been started, so the marking cannot be removed",
            )
        }
        departures.delete(departure)
    }

    /**
     * What the leaver confirmed over all the sittings of their interview, without the conversation.
     *
     * @throws ResponseStatusException 404 if the project has no such departure.
     */
    @Transactional(readOnly = true)
    fun answers(projectId: ProjectId, departureId: DepartureId): List<InterviewAnswerResponse> {
        val departure = departures.findByIdAndProjectId(departureId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No departure ${departureId.value} on this project")
        return answers.findAllByDeparture(requireNotNull(departure.id)).map { it.answerResponse() }
    }

    private fun Departure.toResponse(member: ProjectMember?) =
        DepartureResponse(
            id = requireNotNull(id) { "A stored departure has an id" },
            memberId = memberId,
            displayName = member?.displayName ?: "Former member",
            lastDay = lastDay,
            daysLeft = ChronoUnit.DAYS.between(LocalDate.now(clock), lastDay),
            step = step,
            createdAt = createdAt,
        )
}
