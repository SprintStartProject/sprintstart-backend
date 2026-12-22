package com.sprintstart.sprintstartbackend.interview.controller

import com.sprintstart.sprintstartbackend.interview.model.ContactId
import com.sprintstart.sprintstartbackend.interview.model.request.ExternalContactRequest
import com.sprintstart.sprintstartbackend.interview.model.response.ExternalContactResponse
import com.sprintstart.sprintstartbackend.interview.service.ExternalContactService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** PM-only upkeep of the external contacts on a project's team map. */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/offboarding/contacts")
@Tag(name = "Interview", description = "Exit interviews of the members leaving a project")
class ExternalContactController(
    private val service: ExternalContactService,
) {
    @Operation(summary = "List the external contacts of a project", description = "PM/Admin of the project only.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Contacts returned"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
        ],
    )
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun list(@PathVariable projectId: ProjectId): List<ExternalContactResponse> = service.list(projectId)

    @Operation(
        summary = "Add an external contact",
        description = "A company or person outside the team and the members who know it. PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "201", description = "Contact added"),
            ApiResponse(responseCode = "400", description = "Invalid input or a linked member is not on the project"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
        ],
    )
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun create(
        @PathVariable projectId: ProjectId,
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody request: ExternalContactRequest,
    ): ExternalContactResponse = service.create(projectId, AuthId(jwt.subject), request)

    @Operation(summary = "Change an external contact", description = "Replaces name, details and links. PM/Admin only.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Contact changed"),
            ApiResponse(responseCode = "400", description = "Invalid input or a linked member is not on the project"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such contact"),
        ],
    )
    @PutMapping("/{contactId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun update(
        @PathVariable projectId: ProjectId,
        @PathVariable contactId: ContactId,
        @Valid @RequestBody request: ExternalContactRequest,
    ): ExternalContactResponse = service.update(projectId, contactId, request)

    @Operation(summary = "Remove an external contact", description = "PM/Admin of the project only.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "Contact removed"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
            ApiResponse(responseCode = "404", description = "The project has no such contact"),
        ],
    )
    @DeleteMapping("/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun delete(@PathVariable projectId: ProjectId, @PathVariable contactId: ContactId) = service.delete(
        projectId,
        contactId,
    )
}
