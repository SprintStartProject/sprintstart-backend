package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.ExternalContact
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapDepartureResponse
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapEdgeResponse
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapNodeResponse
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapResponse
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.ExternalContactRepository
import com.sprintstart.sprintstartbackend.offboarding.api.KnowledgeLink
import com.sprintstart.sprintstartbackend.offboarding.api.MemberKnowledge
import com.sprintstart.sprintstartbackend.offboarding.api.TeamKnowledgeApi
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import com.sprintstart.sprintstartbackend.user.external.ProjectRoleApi
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Puts the members, their departures and the knowledge they share onto one map. */
@Service
class TeamMapService(
    private val knowledge: TeamKnowledgeApi,
    private val departures: DepartureRepository,
    private val externals: ExternalContactRepository,
    private val members: ProjectMembershipApi,
    private val roles: ProjectRoleApi,
    private val clock: Clock,
) {
    /** The map of a project; every member is a node, whether or not the evidence names them. */
    @Transactional(readOnly = true)
    fun teamMap(projectId: ProjectId): TeamMapResponse {
        val team = knowledge.teamKnowledge(projectId)
        val nodes = memberNodes(projectId, team.members)
        val onMap = nodes.map { it.id }.toSet()
        val contacts = externals.findAllByProjectIdOrderByNameAscIdAsc(projectId.value)

        return TeamMapResponse(
            clock.instant(),
            nodes + contacts.map(::contactNode),
            knowledgeEdges(team.links, onMap) + contactEdges(contacts, onMap),
            team.unlinkedIdentities,
        )
    }

    private fun memberNodes(projectId: ProjectId, knowledge: List<MemberKnowledge>): List<TeamMapNodeResponse> {
        val stats = knowledge.associateBy { it.member.value }
        val leaving = departures.findAllByProjectIdOrderByLastDayAscIdAsc(projectId.value).associateBy { it.memberId }

        return members.getProjectMembers(projectId.value).sortedBy { it.displayName.lowercase() }.map { person ->
            val own = stats[person.userId]
            TeamMapNodeResponse(
                id = person.userId,
                kind = "member",
                name = person.displayName,
                role = rolesOf(person, projectId),
                files = own?.files ?: 0,
                soleKnowerFiles = own?.soleKnowerFiles ?: 0,
                departure = leaving[person.userId]?.let(::departureOf),
            )
        }
    }

    private fun rolesOf(person: ProjectMember, projectId: ProjectId): String? =
        roles
            .getRolesOnProject(person.userId, projectId.value)
            .joinToString(", ") { it.name }
            .ifBlank { null }

    private fun departureOf(departure: Departure) =
        TeamMapDepartureResponse(
            requireNotNull(departure.id) { "A stored departure has an id" },
            departure.lastDay,
            ChronoUnit.DAYS.between(LocalDate.now(clock), departure.lastDay),
            departure.step,
        )

    private fun knowledgeEdges(links: List<KnowledgeLink>, onMap: Set<UUID>): List<TeamMapEdgeResponse> {
        val usable = links.filter { it.a.value in onMap && it.b.value in onMap }
        val strongest = usable.maxOfOrNull { it.weight } ?: 0.0
        return usable
            .map { TeamMapEdgeResponse(it.a.value, it.b.value, it.weight / strongest, it.sharedFiles) }
            .filter { it.strength >= MIN_STRENGTH }
            .sortedByDescending { it.strength }
    }

    private fun contactNode(contact: ExternalContact) =
        TeamMapNodeResponse(
            id = requireNotNull(contact.id) { "A stored contact has an id" },
            kind = "contact",
            name = contact.name,
            role = listOfNotNull(contact.person, contact.topic).joinToString(" \u00b7 ").ifBlank { null },
            files = 0,
            soleKnowerFiles = 0,
            departure = null,
        )

    private fun contactEdges(contacts: List<ExternalContact>, onMap: Set<UUID>): List<TeamMapEdgeResponse> =
        contacts.flatMap { contact ->
            contact.links.filter { it.memberId in onMap }.map {
                TeamMapEdgeResponse(it.memberId, requireNotNull(contact.id), (it.strength - 1) / 2.0, 0)
            }
        }

    private companion object {
        /** Links weaker than this share of the strongest one are noise and would turn the map into a mesh. */
        const val MIN_STRENGTH = 0.1
    }
}
