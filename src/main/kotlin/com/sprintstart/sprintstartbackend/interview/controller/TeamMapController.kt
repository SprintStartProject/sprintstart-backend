package com.sprintstart.sprintstartbackend.interview.controller

import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapResponse
import com.sprintstart.sprintstartbackend.interview.service.TeamMapService
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** PM-only map of which members know the same files. */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/offboarding/team-map")
@Tag(name = "Interview", description = "Exit interviews of the members leaving a project")
class TeamMapController(
    private val teamMapService: TeamMapService,
) {
    @Operation(
        summary = "The team map of a project",
        description = "Every member as a node, with their departure if marked, and an edge for each pair of " +
            "members who know the same files. PM/Admin of the project only.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Map returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "403", description = "Not a manager of this project"),
        ],
    )
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PM') and @projectAuth.canManageProject(authentication, #projectId)")
    fun teamMap(
        @PathVariable projectId: ProjectId,
    ): TeamMapResponse = teamMapService.teamMap(projectId)
}
