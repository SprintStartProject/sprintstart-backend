package com.sprintstart.sprintstartbackend.interview.controller

import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.interview.agent.LeaverAgentInterview
import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.request.ConfirmAnswerRequest
import com.sprintstart.sprintstartbackend.interview.model.request.SendInterviewMessageRequest
import com.sprintstart.sprintstartbackend.interview.model.request.StartAgentRunRequest
import com.sprintstart.sprintstartbackend.interview.model.response.AgentRunResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewSessionResponse
import com.sprintstart.sprintstartbackend.interview.model.response.MyInterviewResponse
import com.sprintstart.sprintstartbackend.interview.service.AnswerReviewService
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
    private val review: AnswerReviewService,
    private val agentInterview: LeaverAgentInterview,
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
            ApiResponse(responseCode = "409", description = "The session has ended or the agent is answering"),
        ],
    )
    @ResponseStatus(HttpStatus.OK)
    @PostMapping("/sessions/{sessionId}/messages", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    @PreAuthorize("hasRole('USER')")
    fun send(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
        @Valid @RequestBody request: SendInterviewMessageRequest,
    ): Flow<BuddyStreamEvent> {
        val caller = AuthId(jwt.subject)
        sessions.session(caller, sessionId)
        agentInterview.refuseWhileRunning(sessionId)
        return chat.send(caller, sessionId, request.content)
    }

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

    @Operation(
        summary = "Confirm an answer my agent gave",
        description = "An answer the leaver's agent gave is only proposed. Confirming it, with or without " +
            "rewording, makes it count as knowledge taken.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Answer confirmed"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such answer"),
            ApiResponse(responseCode = "409", description = "The answer was rejected"),
        ],
    )
    @PostMapping("/answers/{answerId}/confirm")
    @PreAuthorize("hasRole('USER')")
    fun confirm(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable answerId: InterviewAnswerId,
        @Valid @RequestBody(required = false) body: ConfirmAnswerRequest?,
    ): InterviewAnswerResponse = review.confirm(AuthId(jwt.subject), answerId, body?.answer)

    @Operation(
        summary = "Reject an answer my agent gave",
        description = "A rejected answer counts for nothing and is not shown again.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "Answer rejected"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such answer"),
            ApiResponse(responseCode = "409", description = "The answer was already confirmed"),
        ],
    )
    @PostMapping("/answers/{answerId}/reject")
    @PreAuthorize("hasRole('USER')")
    fun reject(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable answerId: InterviewAnswerId,
    ): InterviewAnswerResponse = review.reject(AuthId(jwt.subject), answerId)

    @Operation(
        summary = "Let the interview ask my agent",
        description = "Starts putting the interview's questions to the leaver's own AI agent, which the caller " +
            "names by the address of its MCP endpoint. The agent's answers are recorded as proposed and count only " +
            "once the leaver confirms them. The token is used for this run and never stored.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "202", description = "The agent is being interviewed"),
            ApiResponse(responseCode = "400", description = "The address may not be called"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
            ApiResponse(responseCode = "409", description = "The session has ended or the agent is answering"),
        ],
    )
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PostMapping("/sessions/{sessionId}/agent-run")
    @PreAuthorize("hasRole('USER')")
    fun startAgentRun(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
        @Valid @RequestBody body: StartAgentRunRequest,
    ): AgentRunResponse {
        val caller = AuthId(jwt.subject)
        sessions.openSession(caller, sessionId)
        agentInterview.start(caller, sessionId, body.toConnection())
        return agentInterview.stateOf(sessionId)
    }

    @Operation(
        summary = "Is my agent being interviewed",
        description = "Whether the interview is putting questions to the leaver's agent, and why the last run " +
            "stopped early.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "State returned"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
        ],
    )
    @GetMapping("/sessions/{sessionId}/agent-run")
    @PreAuthorize("hasRole('USER')")
    fun agentRun(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
    ): AgentRunResponse {
        sessions.session(AuthId(jwt.subject), sessionId)
        return agentInterview.stateOf(sessionId)
    }

    @Operation(
        summary = "Follow the interview of my agent as it happens",
        description = "Streams the state of the run once when the call is made, and again after every turn, until " +
            "the run is over. Each event only says that something changed: read the session again for the words.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "The states of the run, streamed"),
            ApiResponse(responseCode = "401", description = "Authentication required"),
            ApiResponse(responseCode = "404", description = "The caller has no such session"),
        ],
    )
    @GetMapping("/sessions/{sessionId}/agent-run/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    @PreAuthorize("hasRole('USER')")
    fun agentRunEvents(
        @Parameter(hidden = true) @AuthenticationPrincipal jwt: Jwt,
        @PathVariable sessionId: InterviewSessionId,
    ): Flow<AgentRunResponse> {
        sessions.session(AuthId(jwt.subject), sessionId)
        return agentInterview.changes(sessionId)
    }
}
