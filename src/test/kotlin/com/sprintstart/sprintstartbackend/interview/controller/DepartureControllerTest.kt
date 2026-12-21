package com.sprintstart.sprintstartbackend.interview.controller

import com.ninjasquad.springmockk.MockkBean
import com.sprintstart.sprintstartbackend.config.SecurityConfig
import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.enums.LineState
import com.sprintstart.sprintstartbackend.interview.model.request.MarkDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureKnowledgeResponse
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureResponse
import com.sprintstart.sprintstartbackend.interview.model.response.KnowledgeLineResponse
import com.sprintstart.sprintstartbackend.interview.service.AnswerPublisher
import com.sprintstart.sprintstartbackend.interview.service.DepartureKnowledgeService
import com.sprintstart.sprintstartbackend.interview.service.DepartureService
import com.sprintstart.sprintstartbackend.interview.service.PublishResult
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.security.ProjectAuthorization
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@WebMvcTest(controllers = [DepartureController::class])
@AutoConfigureMockMvc
@Import(SecurityConfig::class)
class DepartureControllerTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var service: DepartureService

    @MockkBean
    private lateinit var knowledge: DepartureKnowledgeService

    @MockkBean
    private lateinit var publisher: AnswerPublisher

    @MockkBean(name = "projectAuth")
    private lateinit var projectAuthorization: ProjectAuthorization

    private val projectId = UUID.randomUUID()
    private val memberId = UUID.randomUUID()
    private val lastDay = LocalDate.parse("2026-12-31")
    private val pmJwt = jwt().jwt { it.subject("pm-id") }.authorities(SimpleGrantedAuthority("ROLE_PM"))

    private val departure = DepartureResponse(
        UUID.randomUUID(),
        memberId,
        "Hiro",
        lastDay,
        17,
        DepartureStep.MARKED,
        Instant.parse("2026-12-14T09:00:00Z"),
    )

    @Test
    fun `a manager lists the departures of the project`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns true
        every { service.list(ProjectId(projectId)) } returns listOf(departure)

        mockMvc
            .perform(get("/api/v1/projects/$projectId/offboarding/departures").with(pmJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].displayName").value("Hiro"))
            .andExpect(jsonPath("$[0].step").value("MARKED"))
            .andExpect(jsonPath("$[0].lastDay").value("2026-12-31"))
    }

    @Test
    fun `marking a member answers created with the departure`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns true
        val request = MarkDepartureRequest(memberId, lastDay)
        every { service.mark(ProjectId(projectId), AuthId("pm-id"), request) } returns departure

        mockMvc
            .perform(
                post("/api/v1/projects/$projectId/offboarding/departures")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"memberId":"$memberId","lastDay":"2026-12-31"}""")
                    .with(pmJwt),
            ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.memberId").value(memberId.toString()))
    }

    @Test
    fun `somebody who does not manage the project is turned away and nothing is marked`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns false

        mockMvc
            .perform(
                post("/api/v1/projects/$projectId/offboarding/departures")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"memberId":"$memberId","lastDay":"2026-12-31"}""")
                    .with(pmJwt),
            ).andExpect(status().isForbidden)

        verify(exactly = 0) { service.mark(any(), any(), any()) }
    }

    @Test
    fun `a manager reads which lines of a leaver are answered and which are open`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns true
        every { knowledge.knowledge(ProjectId(projectId), DepartureId(departure.id)) } returns
            DepartureKnowledgeResponse(
                listOf(
                    KnowledgeLineResponse(
                        "a/Job.kt:88",
                        "https://git.example/a",
                        "val x",
                        "sure",
                        "Why?",
                        "Limit",
                        LineState.CONFIRMED,
                    ),
                    KnowledgeLineResponse("a/Job.kt:92", null, "val y", null, null, null, LineState.OPEN),
                ),
            )

        mockMvc
            .perform(get("/api/v1/projects/$projectId/offboarding/departures/${departure.id}/knowledge").with(pmJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.lines[0].answer").value("Limit"))
            .andExpect(jsonPath("$.lines[0].confidence").value("sure"))
            .andExpect(jsonPath("$.lines[1].place").value("a/Job.kt:92"))
            .andExpect(jsonPath("$.lines[1].answer").doesNotExist())
    }

    @Test
    fun `somebody who does not manage the project cannot read a leaver's knowledge`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns false

        mockMvc
            .perform(get("/api/v1/projects/$projectId/offboarding/departures/${departure.id}/knowledge").with(pmJwt))
            .andExpect(status().isForbidden)

        verify(exactly = 0) { knowledge.knowledge(any(), any()) }
    }

    private val publishPath
        get() = "/api/v1/projects/$projectId/offboarding/departures/${departure.id}/knowledge/publish"

    @Test
    fun `a manager makes the confirmed lines of a leaver searchable`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns true
        coEvery { publisher.publishDeparture(ProjectId(projectId), DepartureId(departure.id)) } returns
            PublishResult(published = 3, failed = 1)

        val started = mockMvc.perform(post(publishPath).with(pmJwt)).andExpect(request().asyncStarted()).andReturn()

        mockMvc
            .perform(asyncDispatch(started))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.published").value(3))
            .andExpect(jsonPath("$.failed").value(1))
    }

    @Test
    fun `somebody who does not manage the project cannot publish a leaver's knowledge`() {
        every { projectAuthorization.canManageProject(any(), projectId) } returns false

        val started = mockMvc.perform(post(publishPath).with(pmJwt)).andExpect(request().asyncStarted()).andReturn()

        mockMvc.perform(asyncDispatch(started)).andExpect(status().isForbidden)
        coVerify(exactly = 0) { publisher.publishDeparture(any(), any()) }
    }
}
