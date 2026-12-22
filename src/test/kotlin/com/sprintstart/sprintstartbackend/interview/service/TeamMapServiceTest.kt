package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.ContactLink
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.ExternalContact
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapDepartureResponse
import com.sprintstart.sprintstartbackend.interview.model.response.TeamMapEdgeResponse
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.ExternalContactRepository
import com.sprintstart.sprintstartbackend.offboarding.api.KnowledgeLink
import com.sprintstart.sprintstartbackend.offboarding.api.MemberKnowledge
import com.sprintstart.sprintstartbackend.offboarding.api.TeamKnowledge
import com.sprintstart.sprintstartbackend.offboarding.api.TeamKnowledgeApi
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import com.sprintstart.sprintstartbackend.user.external.ProjectRoleApi
import com.sprintstart.sprintstartbackend.user.external.dto.ProjectRoleShortDto
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class TeamMapServiceTest {
    private val project = ProjectId(UUID.randomUUID())
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val knowledge = mockk<TeamKnowledgeApi>()
    private val departures = mockk<DepartureRepository>()
    private val externals = mockk<ExternalContactRepository>()
    private val members = mockk<ProjectMembershipApi>()
    private val roles = mockk<ProjectRoleApi>()
    private val service =
        TeamMapService(knowledge, departures, externals, members, roles, Clock.fixed(now, ZoneOffset.UTC))

    private val anna = member("anna")
    private val hiro = member("Hiro")
    private val zoe = member("Zoe")

    private fun member(name: String) = ProjectMember(UUID.randomUUID(), name, null, null)

    private fun link(a: ProjectMember, b: ProjectMember, weight: Double, shared: Int = 1) =
        KnowledgeLink(UserId(a.userId), UserId(b.userId), shared, weight)

    private fun contact(
        person: String? = null,
        topic: String? = null,
        vararg links: ContactLink,
    ) = ExternalContact(
        id = UUID.randomUUID(),
        projectId = project.value,
        name = "Acme",
        person = person,
        topic = topic,
        links = links.toMutableList(),
        createdAt = now,
        createdBy = UUID.randomUUID(),
    )

    private fun theMembersAre(vararg all: ProjectMember) {
        every { members.getProjectMembers(project.value) } returns all.toList()
    }

    private fun theKnowledgeIs(
        stats: List<MemberKnowledge> = emptyList(),
        links: List<KnowledgeLink> = emptyList(),
        unlinked: Int = 0,
    ) {
        every { knowledge.teamKnowledge(project) } returns TeamKnowledge(stats, links, unlinked)
    }

    private fun theContactsAre(vararg all: ExternalContact) {
        every { externals.findAllByProjectIdOrderByNameAscIdAsc(project.value) } returns all.toList()
    }

    @BeforeEach
    fun emptyProject() {
        theMembersAre()
        theKnowledgeIs()
        theContactsAre()
        every { departures.findAllByProjectIdOrderByLastDayAscIdAsc(project.value) } returns emptyList()
        every { roles.getRolesOnProject(any(), project.value) } returns emptyList()
    }

    @Test
    fun `an empty project gives an empty map as of the server's clock`() {
        theKnowledgeIs(unlinked = 4)

        val map = service.teamMap(project)

        assertThat(map.asOf).isEqualTo(now)
        assertThat(map.nodes).isEmpty()
        assertThat(map.edges).isEmpty()
        assertThat(map.unlinkedIdentities).isEqualTo(4)
    }

    @Test
    fun `every member is a node, sorted regardless of case, with or without evidence`() {
        theMembersAre(zoe, hiro, anna)
        theKnowledgeIs(stats = listOf(MemberKnowledge(UserId(hiro.userId), 12, 5)))

        val nodes = service.teamMap(project).nodes

        assertThat(nodes.map { it.name }).containsExactly("anna", "Hiro", "Zoe")
        assertThat(nodes.map { it.kind }).containsOnly("member")
        assertThat(nodes.map { it.files to it.soleKnowerFiles }).containsExactly(0 to 0, 12 to 5, 0 to 0)
    }

    @Test
    fun `the roles of a member are joined, and missing roles stay empty`() {
        theMembersAre(anna, hiro)
        every { roles.getRolesOnProject(hiro.userId, project.value) } returns
            listOf(
                ProjectRoleShortDto(UUID.randomUUID(), "Backend"),
                ProjectRoleShortDto(UUID.randomUUID(), "DevOps"),
            )

        val nodes = service.teamMap(project).nodes

        assertThat(nodes.map { it.role }).containsExactly(null, "Backend, DevOps")
    }

    @Test
    fun `a leaving member carries the departure with the days left`() {
        theMembersAre(anna, hiro)
        val id = UUID.randomUUID()
        val lastDay = LocalDate.parse("2026-12-31")
        every { departures.findAllByProjectIdOrderByLastDayAscIdAsc(project.value) } returns
            listOf(
                Departure(id, project.value, hiro.userId, lastDay, DepartureStep.MARKED, now, UUID.randomUUID()),
            )

        val nodes = service.teamMap(project).nodes

        assertThat(nodes.map { it.departure })
            .containsExactly(null, TeamMapDepartureResponse(id, lastDay, 17, DepartureStep.MARKED))
    }

    @Test
    fun `the links are scaled to the strongest one and ordered by strength`() {
        theMembersAre(anna, hiro, zoe)
        theKnowledgeIs(links = listOf(link(anna, zoe, 2.0, shared = 3), link(anna, hiro, 8.0, shared = 9)))

        val edges = service.teamMap(project).edges

        assertThat(edges).containsExactly(
            TeamMapEdgeResponse(anna.userId, hiro.userId, 1.0, 9),
            TeamMapEdgeResponse(anna.userId, zoe.userId, 0.25, 3),
        )
    }

    @Test
    fun `links below a tenth of the strongest one are dropped`() {
        theMembersAre(anna, hiro, zoe)
        theKnowledgeIs(
            links = listOf(link(anna, hiro, 10.0), link(anna, zoe, 1.0), link(hiro, zoe, 0.9)),
        )

        val edges = service.teamMap(project).edges

        assertThat(edges.map { it.strength }).containsExactly(1.0, 0.1)
    }

    @Test
    fun `links to people who are not on the project neither show nor set the scale`() {
        theMembersAre(anna, hiro)
        theKnowledgeIs(links = listOf(link(anna, zoe, 100.0), link(zoe, hiro, 50.0), link(anna, hiro, 2.0)))

        val edges = service.teamMap(project).edges

        assertThat(edges).containsExactly(TeamMapEdgeResponse(anna.userId, hiro.userId, 1.0, 1))
    }

    @Test
    fun `an external contact is a node described by its person and topic`() {
        theMembersAre(anna)
        theContactsAre(contact("Mr. Smith", "Billing"), contact(topic = "Hosting"), contact())

        val nodes = service.teamMap(project).nodes

        assertThat(nodes.map { it.kind }).containsExactly("member", "contact", "contact", "contact")
        assertThat(nodes.drop(1).map { it.role }).containsExactly("Mr. Smith \u00b7 Billing", "Hosting", null)
        assertThat(nodes.drop(1)).allSatisfy {
            assertThat(it.files).isZero()
            assertThat(it.departure).isNull()
        }
    }

    @Test
    fun `contact links map the strengths one to three onto zero to one`() {
        theMembersAre(anna, hiro, zoe)
        val acme =
            contact(
                links =
                    arrayOf(
                        ContactLink(anna.userId, 1),
                        ContactLink(hiro.userId, 2),
                        ContactLink(zoe.userId, 3),
                    ),
            )
        theContactsAre(acme)

        val edges = service.teamMap(project).edges

        assertThat(edges.map { it.a to it.strength })
            .containsExactly(anna.userId to 0.0, hiro.userId to 0.5, zoe.userId to 1.0)
        assertThat(edges.map { it.b }).containsOnly(acme.id)
        assertThat(edges.map { it.sharedFiles }).containsOnly(0)
    }

    @Test
    fun `a contact link to somebody who has left the project is not drawn`() {
        theMembersAre(anna)
        theContactsAre(contact(links = arrayOf(ContactLink(hiro.userId, 3))))

        val map = service.teamMap(project)

        assertThat(map.nodes).hasSize(2)
        assertThat(map.edges).isEmpty()
    }
}
