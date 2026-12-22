package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.ContactId
import com.sprintstart.sprintstartbackend.interview.model.entity.ContactLink
import com.sprintstart.sprintstartbackend.interview.model.entity.ExternalContact
import com.sprintstart.sprintstartbackend.interview.model.request.ExternalContactLinkRequest
import com.sprintstart.sprintstartbackend.interview.model.request.ExternalContactRequest
import com.sprintstart.sprintstartbackend.interview.model.response.ExternalContactLinkResponse
import com.sprintstart.sprintstartbackend.interview.repository.ExternalContactRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import com.sprintstart.sprintstartbackend.user.external.UserApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class ExternalContactServiceTest {
    private val project = ProjectId(UUID.randomUUID())
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val contacts = mockk<ExternalContactRepository>()
    private val members = mockk<ProjectMembershipApi>()
    private val users = mockk<UserApi>()
    private val service = ExternalContactService(contacts, members, users, Clock.fixed(now, ZoneOffset.UTC))

    private val hiro = member("Hiro")
    private val anna = member("anna")
    private val manager = AuthId("manager-auth-id")
    private val managerId = UUID.randomUUID()

    private fun member(name: String) = ProjectMember(UUID.randomUUID(), name, null, null)

    private fun link(of: ProjectMember, strength: Int = 2) = ExternalContactLinkRequest(of.userId, strength)

    private fun contact(vararg links: ContactLink) =
        ExternalContact(
            id = UUID.randomUUID(),
            projectId = project.value,
            name = "Acme",
            person = "Mr. Smith",
            topic = "Billing",
            links = links.toMutableList(),
            createdAt = now,
            createdBy = managerId,
        )

    private fun theMembersAre(vararg all: ProjectMember) {
        every { members.getProjectMembers(project.value) } returns all.toList()
    }

    private fun theManagerIsKnown() {
        every { users.getUserIdByAuthId(manager.value) } returns Optional.of(managerId)
    }

    private fun assertStatus(status: HttpStatus, call: () -> Unit) {
        assertThatThrownBy { call() }
            .isInstanceOfSatisfying(ResponseStatusException::class.java) {
                assertThat(it.statusCode).isEqualTo(status)
            }
    }

    @Test
    fun `the contacts come with the names of their members, sorted regardless of case`() {
        theMembersAre(hiro, anna)
        every { contacts.findAllByProjectIdOrderByNameAscIdAsc(project.value) } returns
            listOf(contact(ContactLink(hiro.userId, 3), ContactLink(anna.userId, 1)))

        val listed = service.list(project).single()

        assertThat(listed.name).isEqualTo("Acme")
        assertThat(listed.links).containsExactly(
            ExternalContactLinkResponse(anna.userId, "anna", 1),
            ExternalContactLinkResponse(hiro.userId, "Hiro", 3),
        )
    }

    @Test
    fun `a link to somebody who has left the project is not listed`() {
        theMembersAre(hiro)
        every { contacts.findAllByProjectIdOrderByNameAscIdAsc(project.value) } returns
            listOf(contact(ContactLink(hiro.userId, 2), ContactLink(anna.userId, 3)))

        val links = service.list(project).single().links

        assertThat(links.map { it.memberId }).containsExactly(hiro.userId)
    }

    @Test
    fun `a new contact is trimmed and remembers who entered it and when`() {
        theMembersAre(hiro)
        theManagerIsKnown()
        val saved = slot<ExternalContact>()
        every { contacts.save(capture(saved)) } answers { contact() }
        val request = ExternalContactRequest("  Globex ", " Ms. Jones ", "   ", listOf(link(hiro, 3)))

        service.create(project, manager, request)

        with(saved.captured) {
            assertThat(projectId).isEqualTo(project.value)
            assertThat(name).isEqualTo("Globex")
            assertThat(person).isEqualTo("Ms. Jones")
            assertThat(topic).isNull()
            assertThat(createdAt).isEqualTo(now)
            assertThat(createdBy).isEqualTo(managerId)
            assertThat(links.map { it.memberId to it.strength }).containsExactly(hiro.userId to 3)
        }
    }

    @Test
    fun `a member cannot be linked to a contact twice`() {
        theMembersAre(hiro)
        val request = ExternalContactRequest("Acme", links = listOf(link(hiro, 1), link(hiro, 2)))

        assertStatus(HttpStatus.BAD_REQUEST) { service.create(project, manager, request) }

        verify(exactly = 0) { contacts.save(any()) }
    }

    @Test
    fun `only members of the project can be linked`() {
        theMembersAre(hiro)
        val request = ExternalContactRequest("Acme", links = listOf(link(anna)))

        assertStatus(HttpStatus.BAD_REQUEST) { service.create(project, manager, request) }

        verify(exactly = 0) { contacts.save(any()) }
    }

    @Test
    fun `an unknown manager cannot add a contact`() {
        theMembersAre(hiro)
        every { users.getUserIdByAuthId(manager.value) } returns Optional.empty()

        assertStatus(HttpStatus.NOT_FOUND) { service.create(project, manager, ExternalContactRequest("Acme")) }

        verify(exactly = 0) { contacts.save(any()) }
    }

    @Test
    fun `an update replaces the details and the links`() {
        theMembersAre(hiro, anna)
        val stored = contact(ContactLink(hiro.userId, 3))
        val id = requireNotNull(stored.id)
        every { contacts.findByIdAndProjectId(id, project.value) } returns stored
        val request = ExternalContactRequest(" Initech ", "", " Support ", listOf(link(anna, 1)))

        val updated = service.update(project, ContactId(id), request)

        assertThat(updated.name).isEqualTo("Initech")
        assertThat(updated.person).isNull()
        assertThat(updated.topic).isEqualTo("Support")
        assertThat(updated.links).containsExactly(ExternalContactLinkResponse(anna.userId, "anna", 1))
        assertThat(stored.links.map { it.memberId }).containsExactly(anna.userId)
    }

    @Test
    fun `a refused update leaves the contact as it was`() {
        theMembersAre(hiro)
        val stored = contact(ContactLink(hiro.userId, 3))
        val id = requireNotNull(stored.id)
        every { contacts.findByIdAndProjectId(id, project.value) } returns stored
        val request = ExternalContactRequest("Initech", links = listOf(link(anna)))

        assertStatus(HttpStatus.BAD_REQUEST) { service.update(project, ContactId(id), request) }

        assertThat(stored.name).isEqualTo("Acme")
        assertThat(stored.links.map { it.memberId }).containsExactly(hiro.userId)
    }

    @Test
    fun `a contact of another project cannot be updated`() {
        val id = UUID.randomUUID()
        every { contacts.findByIdAndProjectId(id, project.value) } returns null

        assertStatus(HttpStatus.NOT_FOUND) { service.update(project, ContactId(id), ExternalContactRequest("Acme")) }
    }

    @Test
    fun `a contact of the project can be deleted`() {
        val stored = contact()
        val id = requireNotNull(stored.id)
        every { contacts.findByIdAndProjectId(id, project.value) } returns stored
        every { contacts.delete(stored) } returns Unit

        service.delete(project, ContactId(id))

        verify(exactly = 1) { contacts.delete(stored) }
    }

    @Test
    fun `a contact of another project cannot be deleted`() {
        val id = UUID.randomUUID()
        every { contacts.findByIdAndProjectId(id, project.value) } returns null

        assertStatus(HttpStatus.NOT_FOUND) { service.delete(project, ContactId(id)) }

        verify(exactly = 0) { contacts.delete(any()) }
    }
}
