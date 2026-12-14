package com.sprintstart.sprintstartbackend.interview.controller

import com.ninjasquad.springmockk.MockkBean
import com.sprintstart.sprintstartbackend.config.SecurityConfig
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.request.MarkDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.response.DepartureResponse
import com.sprintstart.sprintstartbackend.interview.service.DepartureService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.security.ProjectAuthorization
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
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
}
