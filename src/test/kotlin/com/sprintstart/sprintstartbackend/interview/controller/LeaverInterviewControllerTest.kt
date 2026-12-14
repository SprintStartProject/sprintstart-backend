package com.sprintstart.sprintstartbackend.interview.controller

import com.ninjasquad.springmockk.MockkBean
import com.sprintstart.sprintstartbackend.config.SecurityConfig
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewMessageResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewProgressResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewSessionResponse
import com.sprintstart.sprintstartbackend.interview.service.InterviewChatService
import com.sprintstart.sprintstartbackend.interview.service.InterviewSessionService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.mockk.every
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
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

    private val userJwt = jwt().jwt { it.subject("hiro-sub") }.authorities(SimpleGrantedAuthority("ROLE_USER"))
    private val sessionId = UUID.randomUUID()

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

    @Test
    fun `somebody who is not signed in gets nothing`() {
        mockMvc.perform(post("/api/v1/me/interview/sessions")).andExpect(status().isUnauthorized)
    }
}
