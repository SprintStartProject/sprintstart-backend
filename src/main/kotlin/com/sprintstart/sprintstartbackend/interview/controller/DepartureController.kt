package com.sprintstart.sprintstartbackend.interview.controller

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.request.MarkDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.request.UpdateDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureKnowledgeResponse
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.service.DepartureKnowledgeService
import com.sprintstart.sprintstartbackend.interview.service.DepartureService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** PM-only list of the members leaving a project, and the way to mark one. */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/offboarding/departures")
@Tag(name = "Interview", description = "Exit interviews of the members leaving a project")
class DepartureController(
    private val departureService: DepartureService,
    private val knowledgeService: DepartureKnowledgeService,
) {
    @Operation(
        summary = "List the departures of a project",
        description = "The members marked as leaving, the soonest last day first, each with the step it has " +
            "come to. PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Departures returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
        ],
    )
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun list(
        @PathVariable projectId: ProjectId,
    ): List<DepartureResponse> = departureService.list(projectId)

    @Operation(
        summary = "Mark a member as leaving",
        description = "Records that a member of the project leaves on a given day. A member can be marked once. " +
            "PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "201", description = "Departure created"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The member is not on this project"),
            ApiResponse(responseCode = "409", description = "The member is already marked as leaving"),
        ],
    )
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun mark(
        @PathVariable projectId: ProjectId,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody request: MarkDepartureRequest,
    ): DepartureResponse = departureService.mark(projectId, AuthId(jwt.subject), request)

    @Operation(
        summary = "The answers a leaver confirmed",
        description = "What the leaving member confirmed in their interview, each with the place it is about, " +
            "without the conversation itself. PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Answers returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such departure"),
        ],
    )
    @GetMapping("/{departureId}/answers")
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun answers(
        @PathVariable projectId: ProjectId,
        @PathVariable departureId: DepartureId,
    ): List<InterviewAnswerResponse> = departureService.answers(projectId, departureId)

    @Operation(
        summary = "How much of a leaver's knowledge has been taken",
        description = "Every line of code the leaver's interview was about, answered or still open, and what " +
            "they told that is not about a line, over all their sittings. PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Knowledge returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such departure"),
        ],
    )
    @GetMapping("/{departureId}/knowledge")
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun knowledge(
        @PathVariable projectId: ProjectId,
        @PathVariable departureId: DepartureId,
    ): DepartureKnowledgeResponse = knowledgeService.knowledge(projectId, departureId)

    @Operation(
        summary = "Change a departure",
        description = "Moves the last day or the step of a departure; what is left out stays as it is. " +
            "PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Departure changed"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such departure"),
        ],
    )
    @PatchMapping("/{departureId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun update(
        @PathVariable projectId: ProjectId,
        @PathVariable departureId: DepartureId,
        @RequestBody request: UpdateDepartureRequest,
    ): DepartureResponse = departureService.update(projectId, departureId, request)

    @Operation(
        summary = "Take back a departure",
        description = "Removes a marking made by mistake, as long as the interview has not been started. " +
            "PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "Departure removed"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such departure"),
            ApiResponse(responseCode = "409", description = "The interview has already been started"),
        ],
    )
    @DeleteMapping("/{departureId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun remove(
        @PathVariable projectId: ProjectId,
        @PathVariable departureId: DepartureId,
    ) = departureService.remove(projectId, departureId)
}
