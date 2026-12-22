package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.ContactId
import com.sprintstart.sprintstartbackend.interview.model.entity.ContactLink
import com.sprintstart.sprintstartbackend.interview.model.entity.ExternalContact
import com.sprintstart.sprintstartbackend.interview.model.request.ExternalContactRequest
import com.sprintstart.sprintstartbackend.interview.model.response.ExternalContactLinkResponse
import com.sprintstart.sprintstartbackend.interview.model.response.ExternalContactResponse
import com.sprintstart.sprintstartbackend.interview.repository.ExternalContactRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import com.sprintstart.sprintstartbackend.user.external.UserApi
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.util.UUID

/**
 * The external contacts a manager keeps for a project.
 *
 * Who may call this is decided by the controller; what this class guards is that a contact is only linked to
 * members of its own project.
 */
@Service
class ExternalContactService(
    private val contacts: ExternalContactRepository,
    private val members: ProjectMembershipApi,
    private val users: UserApi,
    private val clock: Clock,
) {
    /** The project's contacts, by name. */
    @Transactional(readOnly = true)
    fun list(projectId: ProjectId): List<ExternalContactResponse> {
        val team = members.getProjectMembers(projectId.value).associateBy { it.userId }
        return contacts.findAllByProjectIdOrderByNameAscIdAsc(projectId.value).map { it.toResponse(team) }
    }

    /**
     * Adds a contact.
     *
     * @throws ResponseStatusException 400 if a link names somebody who is not on the project, or names a member
     *         twice; 404 if the manager is unknown.
     */
    @Transactional
    fun create(projectId: ProjectId, manager: AuthId, request: ExternalContactRequest): ExternalContactResponse {
        val team = members.getProjectMembers(projectId.value).associateBy { it.userId }
        val links = checkedLinks(request, team)
        val createdBy = users
            .getUserIdByAuthId(manager.value)
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "No user found for the signed-in manager") }
        val contact = ExternalContact(
            projectId = projectId.value,
            name = request.name.trim(),
            person = request.person.clean(),
            topic = request.topic.clean(),
            links = links,
            createdAt = clock.instant(),
            createdBy = createdBy,
        )
        return contacts.save(contact).toResponse(team)
    }

    /**
     * Replaces what is known of a contact.
     *
     * @throws ResponseStatusException 404 if the project has no such contact; 400 as for [create].
     */
    @Transactional
    fun update(projectId: ProjectId, contactId: ContactId, request: ExternalContactRequest): ExternalContactResponse {
        val contact = contacts.findByIdAndProjectId(contactId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No contact ${contactId.value} on this project")
        val team = members.getProjectMembers(projectId.value).associateBy { it.userId }
        val links = checkedLinks(request, team)
        contact.name = request.name.trim()
        contact.person = request.person.clean()
        contact.topic = request.topic.clean()
        contact.links.clear()
        contact.links.addAll(links)
        return contact.toResponse(team)
    }

    /** @throws ResponseStatusException 404 if the project has no such contact. */
    @Transactional
    fun delete(projectId: ProjectId, contactId: ContactId) {
        val contact = contacts.findByIdAndProjectId(contactId.value, projectId.value)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No contact ${contactId.value} on this project")
        contacts.delete(contact)
    }

    private fun checkedLinks(
        request: ExternalContactRequest,
        team: Map<UUID, ProjectMember>,
    ): MutableList<ContactLink> {
        val ids = request.links.map { it.memberId }
        if (ids.toSet().size != ids.size) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "A member can be linked to a contact only once")
        }
        ids.firstOrNull { it !in team }?.let {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Member $it is not on this project")
        }
        return request.links.map { ContactLink(it.memberId, it.strength) }.toMutableList()
    }

    private fun String?.clean(): String? = this?.trim()?.ifBlank { null }

    private fun ExternalContact.toResponse(team: Map<UUID, ProjectMember>) = ExternalContactResponse(
        id = requireNotNull(id) { "A stored contact has an id" },
        name = name,
        person = person,
        topic = topic,
        links = links
            .filter { it.memberId in team }
            .map { ExternalContactLinkResponse(it.memberId, team.getValue(it.memberId).displayName, it.strength) }
            .sortedBy { it.memberName.lowercase() },
    )
}
