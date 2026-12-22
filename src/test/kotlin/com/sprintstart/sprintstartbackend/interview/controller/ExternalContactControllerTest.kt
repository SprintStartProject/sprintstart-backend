package com.sprintstart.sprintstartbackend.interview.controller

import com.ninjasquad.springmockk.MockkBean
import com.sprintstart.sprintstartbackend.config.SecurityConfig
import com.sprintstart.sprintstartbackend.interview.model.ContactId
import com.sprintstart.sprintstartbackend.interview.model.request.ExternalContactRequest
import com.sprintstart.sprintstartbackend.interview.model.response.ExternalContactResponse
import com.sprintstart.sprintstartbackend.interview.service.ExternalContactService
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@WebMvcTest(controllers = [ExternalContactController::class])
@AutoConfigureMockMvc
@Import(SecurityConfig::class)
class ExternalContactControllerTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean
    private lateinit var service: ExternalContactService

    @MockkBean(name = "projectAuth")
    private lateinit var projectAuthorization: ProjectAuthorization

    private val projectId = UUID.randomUUID()
    private val contactId = UUID.randomUUID()
    private val pmJwt = jwt().jwt { it.subject("pm-id") }.authorities(SimpleGrantedAuthority("ROLE_PM"))
    private val path = "/api/v1/projects/$projectId/offboarding/contacts"
    private val contact = ExternalContactResponse(contactId, "Acme", null, "Billing", emptyList())
    private val request = ExternalContactRequest("Acme", topic = "Billing")
    private val body = """{"name":"Acme","topic":"Billing"}"""

    private fun theCallerManagesTheProject(manages: Boolean = true) {
        every { projectAuthorization.canManageProject(any(), projectId) } returns manages
    }

    @Test
    fun `a manager lists the contacts of the project`() {
        theCallerManagesTheProject()
        every { service.list(ProjectId(projectId)) } returns listOf(contact)

        mockMvc
            .perform(get(path).with(pmJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("Acme"))
    }

    @Test
    fun `adding a contact answers created`() {
        theCallerManagesTheProject()
        every { service.create(ProjectId(projectId), AuthId("pm-id"), request) } returns contact

        mockMvc
            .perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body).with(pmJwt))
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.id").value(contactId.toString()))
    }

    @Test
    fun `a contact is changed by the id in the path`() {
        theCallerManagesTheProject()
        every { service.update(ProjectId(projectId), ContactId(contactId), request) } returns contact

        mockMvc
            .perform(put("$path/$contactId").contentType(MediaType.APPLICATION_JSON).content(body).with(pmJwt))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.topic").value("Billing"))
    }

    @Test
    fun `a contact is removed by the id in the path`() {
        theCallerManagesTheProject()
        every { service.delete(ProjectId(projectId), ContactId(contactId)) } returns Unit

        mockMvc
            .perform(delete("$path/$contactId").with(pmJwt))
            .andExpect(status().isNoContent)

        verify(exactly = 1) { service.delete(ProjectId(projectId), ContactId(contactId)) }
    }

    @Test
    fun `somebody who does not manage the project cannot remove a contact`() {
        theCallerManagesTheProject(false)

        mockMvc
            .perform(delete("$path/$contactId").with(pmJwt))
            .andExpect(status().isForbidden)

        verify(exactly = 0) { service.delete(any(), any()) }
    }
}
