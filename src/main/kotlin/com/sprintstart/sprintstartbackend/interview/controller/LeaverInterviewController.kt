package com.sprintstart.sprintstartbackend.interview.controller

import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.request.SendInterviewMessageRequest
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewSessionResponse
import com.sprintstart.sprintstartbackend.interview.model.response.MyInterviewResponse
import com.sprintstart.sprintstartbackend.interview.service.InterviewChatService
import com.sprintstart.sprintstartbackend.interview.service.InterviewSessionService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** The exit interview as the leaving member takes it. Everything here is the caller's own. */
@RestController
@RequestMapping("/api/v1/me/interview")
@Tag(name = "Interview", description = "Exit interviews of the members leaving a project")
class LeaverInterviewController(
    private val sessions: InterviewSessionService,
    private val chat: InterviewChatService,
) {
    @Operation(
        summary = "My departure and interview",
        description = "The departure the caller is marked with, and the latest session of its interview if one " +
            "was started.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Departure returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller is not marked as leaving"),
        ],
    )
    @GetMapping
    @PreAuthorize("hasRole('USER')")
    fun mine(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
    ): MyInterviewResponse = sessions.mine(AuthId(jwt.subject))

    @Operation(
        summary = "Start or resume my interview",
        description = "Returns the open session, or starts one with the agent's greeting already in it.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Session returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller is not marked as leaving"),
        ],
    )
    @PostMapping("/sessions")
    @PreAuthorize("hasRole('USER')")
    fun start(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
    ): InterviewSessionResponse = sessions.start(AuthId(jwt.subject))

    @Operation(summary = "Read one of my interview sessions", description = "Its messages and recorded answers.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Session returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
        ],
    )
    @GetMapping("/sessions/{sessionId}")
    @PreAuthorize("hasRole('USER')")
    fun session(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
    ): InterviewSessionResponse = sessions.session(AuthId(jwt.subject), sessionId)

    @Operation(
        summary = "Say something in my interview",
        description = "Stores the message and streams the agent's reply as server-sent events in the buddy's " +
            "event format: `token` for the words, `tool_use` while a tool runs, then `done`, or `error` if the " +
            "turn failed after it began. The AI service keeps nothing between turns; the transcript is carried to " +
            "it each time.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "The reply, streamed"),
            ApiResponse(responseCode = "400", description = "The message is blank or too long"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
            ApiResponse(responseCode = "409", description = "The session has ended"),
        ],
    )
    @ResponseStatus(HttpStatus.OK)
    @PostMapping("/sessions/{sessionId}/messages", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    @PreAuthorize("hasRole('USER')")
    fun send(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
        @Valid @RequestBody request: SendInterviewMessageRequest,
    ): Flow<BuddyStreamEvent> = chat.send(AuthId(jwt.subject), sessionId, request.content)

    @Operation(
        summary = "End one of my interview sessions",
        description = "Closes the session and moves the departure on to `KNOWLEDGE_ADDED`. Ending an ended " +
            "session changes nothing.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Session ended"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
        ],
    )
    @PostMapping("/sessions/{sessionId}/end")
    @PreAuthorize("hasRole('USER')")
    fun end(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
    ): InterviewSessionResponse = sessions.end(AuthId(jwt.subject), sessionId)
}
