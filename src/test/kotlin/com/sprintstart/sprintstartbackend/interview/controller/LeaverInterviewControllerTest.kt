package com.sprintstart.sprintstartbackend.interview.controller

import com.ninjasquad.springmockk.MockkBean
import com.sprintstart.sprintstartbackend.config.SecurityConfig
import com.sprintstart.sprintstartbackend.interview.agent.LeaverAgentConnection
import com.sprintstart.sprintstartbackend.interview.agent.LeaverAgentInterview
import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.model.response.AgentRunResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewMessageResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewProgressResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewSessionResponse
import com.sprintstart.sprintstartbackend.interview.service.AnswerReviewService
import com.sprintstart.sprintstartbackend.interview.service.InterviewChatService
import com.sprintstart.sprintstartbackend.interview.service.InterviewSessionService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.UUID

@WebMvcTest(controllers = [LeaverInterviewController::class])
@AutoConfigureMockMvc
@Import(SecurityConfig::class)
class LeaverInterviewControllerTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var service: InterviewSessionService

    @MockkBean
    private lateinit var chat: InterviewChatService

    @MockkBean
    private lateinit var review: AnswerReviewService

    @MockkBean
    private lateinit var agentInterview: LeaverAgentInterview

    private val userJwt = jwt().jwt { it.subject("hiro-sub") }.authorities(SimpleGrantedAuthority("ROLE_USER"))
    private val sessionId = UUID.randomUUID()
    private val answerId = UUID.randomUUID()

    private val session = InterviewSessionResponse(
        id = sessionId,
        status = SessionStatus.OPEN,
        startedAt = Instant.parse("2026-12-14T09:00:00Z"),
        endedAt = null,
        messages = listOf(InterviewMessageResponse(MessageRole.ASSISTANT, "Hi", Instant.parse("2026-12-14T09:00:00Z"))),
        answers = emptyList(),
        progress = InterviewProgressResponse(0, 0, 0),
    )

    @Test
    fun `a leaver starts their interview and reads the greeting`() {
        every { service.start(AuthId("hiro-sub")) } returns session

        mockMvc
            .perform(post("/api/v1/me/interview/sessions").with(userJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(sessionId.toString()))
            .andExpect(jsonPath("$.messages[0].role").value("ASSISTANT"))
    }

    @Test
    fun `a leaver ends their session`() {
        every { service.end(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } returns
            session.copy(status = SessionStatus.ENDED)

        mockMvc
            .perform(post("/api/v1/me/interview/sessions/$sessionId/end").with(userJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("ENDED"))
    }

    private fun answered(status: AnswerStatus) =
        InterviewAnswerResponse(
            id = answerId,
            probeRef = "src/Retry.kt:12",
            question = "Why 7?",
            answer = "The provider allows seven",
            confidence = "sure",
            link = null,
            recordedAt = Instant.parse("2026-12-14T09:00:00Z"),
            origin = AnswerOrigin.AGENT,
            status = status,
        )

    @Test
    fun `a leaver confirms an answer their agent gave, with their own wording`() {
        every { review.confirm(AuthId("hiro-sub"), InterviewAnswerId(answerId), "Reworded") } returns
            answered(AnswerStatus.CONFIRMED)

        mockMvc
            .perform(
                post("/api/v1/me/interview/answers/$answerId/confirm")
                    .with(userJwt)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"answer":"Reworded"}"""),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.origin").value("AGENT"))
    }

    @Test
    fun `a leaver confirms an answer as it stands without sending a body`() {
        every { review.confirm(AuthId("hiro-sub"), InterviewAnswerId(answerId), null) } returns
            answered(AnswerStatus.CONFIRMED)

        mockMvc
            .perform(post("/api/v1/me/interview/answers/$answerId/confirm").with(userJwt))
            .andExpect(status().isOk)
    }

    @Test
    fun `a leaver rejects an answer their agent gave`() {
        every { review.reject(AuthId("hiro-sub"), InterviewAnswerId(answerId)) } returns
            answered(AnswerStatus.REJECTED)

        mockMvc
            .perform(post("/api/v1/me/interview/answers/$answerId/reject").with(userJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REJECTED"))
    }

    @Test
    fun `a leaver lets the interview ask their agent`() {
        every { service.openSession(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } returns
            InterviewSessionId(sessionId)
        every { agentInterview.start(any(), any(), any()) } returns Unit
        every { agentInterview.stateOf(InterviewSessionId(sessionId)) } returns AgentRunResponse(running = true)

        mockMvc
            .perform(
                post("/api/v1/me/interview/sessions/$sessionId/agent-run")
                    .with(userJwt)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"url":"https://agent.example/mcp","token":"t","tool":""}"""),
            ).andExpect(status().isAccepted)
            .andExpect(jsonPath("$.running").value(true))

        verify {
            agentInterview.start(
                AuthId("hiro-sub"),
                InterviewSessionId(sessionId),
                LeaverAgentConnection("https://agent.example/mcp", "t", LeaverAgentConnection.DEFAULT_TOOL),
            )
        }
    }

    @Test
    fun `an agent address is required`() {
        mockMvc
            .perform(
                post("/api/v1/me/interview/sessions/$sessionId/agent-run")
                    .with(userJwt)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"url":" "}"""),
            ).andExpect(status().isBadRequest)
    }

    @Test
    fun `a leaver reads whether their agent is being interviewed`() {
        every { service.session(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } returns session
        every { agentInterview.stateOf(InterviewSessionId(sessionId)) } returns
            AgentRunResponse(running = false, failure = "Your agent could not be asked")

        mockMvc
            .perform(get("/api/v1/me/interview/sessions/$sessionId/agent-run").with(userJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.running").value(false))
            .andExpect(jsonPath("$.failure").value("Your agent could not be asked"))
    }

    @Test
    fun `a leaver follows the run of their agent as events until it is over`() {
        every { service.session(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } returns session
        every { agentInterview.changes(InterviewSessionId(sessionId)) } returns
            flowOf(AgentRunResponse(running = true), AgentRunResponse(running = false, failure = "stopped"))

        val started = mockMvc
            .perform(get("/api/v1/me/interview/sessions/$sessionId/agent-run/events").with(userJwt))
            .andExpect(request().asyncStarted())
            .andReturn()

        mockMvc
            .perform(asyncDispatch(started))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
            .andExpect(content().string(containsString("\"running\":true")))
            .andExpect(content().string(containsString("\"failure\":\"stopped\"")))
    }

    @Test
    fun `nobody follows the run of a session that is not theirs`() {
        every { service.session(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } throws
            ResponseStatusException(HttpStatus.NOT_FOUND)

        mockMvc
            .perform(get("/api/v1/me/interview/sessions/$sessionId/agent-run/events").with(userJwt))
            .andExpect(status().isNotFound)

        verify(exactly = 0) { agentInterview.changes(any()) }
    }

    @Test
    fun `the leaver cannot write while their agent answers`() {
        every { service.session(AuthId("hiro-sub"), InterviewSessionId(sessionId)) } returns session
        every { agentInterview.refuseWhileRunning(InterviewSessionId(sessionId)) } throws
            ResponseStatusException(HttpStatus.CONFLICT, "Your agent is answering")

        mockMvc
            .perform(
                post("/api/v1/me/interview/sessions/$sessionId/messages")
                    .with(userJwt)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"content":"hello"}"""),
            ).andExpect(status().isConflict)

        verify(exactly = 0) { chat.send(any(), any(), any(), any()) }
    }

    @Test
    fun `somebody who is not signed in gets nothing`() {
        mockMvc.perform(post("/api/v1/me/interview/sessions")).andExpect(status().isUnauthorized)
    }
}
