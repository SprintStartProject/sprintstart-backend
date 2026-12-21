package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.request.MarkDepartureRequest
import com.sprintstart.sprintstartbackend.interview.model.request.UpdateDepartureRequest
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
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
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class DepartureServiceTest {
    private val project = ProjectId(UUID.randomUUID())
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val departures = mockk<DepartureRepository>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val sessions = mockk<InterviewSessionRepository>()
    private val members = mockk<ProjectMembershipApi>()
    private val users = mockk<UserApi>()
    private val service =
        DepartureService(departures, answers, sessions, members, users, Clock.fixed(now, ZoneOffset.UTC))

    private val hiro = member("Hiro")
    private val manager = UUID.randomUUID()
    private val lastDay = LocalDate.parse("2026-12-31")

    private fun member(name: String) = ProjectMember(UUID.randomUUID(), name, null, null)

    private fun departure(of: ProjectMember) =
        Departure(UUID.randomUUID(), project.value, of.userId, lastDay, DepartureStep.MARKED, now, manager)

    private fun theMembersAre(vararg all: ProjectMember) {
        every { members.getProjectMembers(project.value) } returns all.toList()
    }

    @Test
    fun `the departures come with the names of the members`() {
        theMembersAre(hiro)
        every { departures.findAllByProjectIdOrderByLastDayAscIdAsc(project.value) } returns listOf(departure(hiro))

        val listed = service.list(project)

        assertThat(listed.single().displayName).isEqualTo("Hiro")
        assertThat(listed.single().step).isEqualTo(DepartureStep.MARKED)
    }

    @Test
    fun `the days left count from today to the last day by the server's clock`() {
        theMembersAre(hiro)
        val gone =
            Departure(
                UUID.randomUUID(),
                project.value,
                hiro.userId,
                LocalDate.parse("2026-12-13"),
                DepartureStep.MARKED,
                now,
                manager,
            )
        every { departures.findAllByProjectIdOrderByLastDayAscIdAsc(project.value) } returns
            listOf(gone, departure(hiro))

        assertThat(service.list(project).map { it.daysLeft }).containsExactly(-1L, 17L)
    }

    @Test
    fun `a member who has left the project is still listed`() {
        theMembersAre()
        every { departures.findAllByProjectIdOrderByLastDayAscIdAsc(project.value) } returns listOf(departure(hiro))

        assertThat(service.list(project).single().displayName).isEqualTo("Former member")
    }

    @Test
    fun `marking a member stores who marked them and when`() {
        theMembersAre(hiro)
        every { departures.findByProjectIdAndMemberId(project.value, hiro.userId) } returns null
        every { users.getUserIdByAuthId("pm-sub") } returns Optional.of(manager)
        val saved = slot<Departure>()
        every { departures.save(capture(saved)) } answers {
            with(saved.captured) {
                Departure(UUID.randomUUID(), projectId, memberId, lastDay, step, createdAt, createdBy)
            }
        }

        service.mark(project, AuthId("pm-sub"), MarkDepartureRequest(hiro.userId, lastDay))

        assertThat(saved.captured.createdBy).isEqualTo(manager)
        assertThat(saved.captured.createdAt).isEqualTo(now)
        assertThat(saved.captured.lastDay).isEqualTo(lastDay)
        assertThat(saved.captured.step).isEqualTo(DepartureStep.MARKED)
    }

    @Test
    fun `somebody who is not on the project cannot be marked`() {
        theMembersAre(hiro)

        val stranger = MarkDepartureRequest(UUID.randomUUID(), lastDay)

        assertThat(statusOf { service.mark(project, AuthId("pm-sub"), stranger) }).isEqualTo(HttpStatus.NOT_FOUND)
        verify(exactly = 0) { departures.save(any()) }
    }

    @Test
    fun `a member cannot be marked twice`() {
        theMembersAre(hiro)
        every { departures.findByProjectIdAndMemberId(project.value, hiro.userId) } returns departure(hiro)

        assertThat(statusOf { service.mark(project, AuthId("pm-sub"), MarkDepartureRequest(hiro.userId, lastDay)) })
            .isEqualTo(HttpStatus.CONFLICT)
    }

    @Test
    fun `a manager nobody knows cannot mark`() {
        theMembersAre(hiro)
        every { departures.findByProjectIdAndMemberId(project.value, hiro.userId) } returns null
        every { users.getUserIdByAuthId("ghost") } returns Optional.empty()

        assertThat(statusOf { service.mark(project, AuthId("ghost"), MarkDepartureRequest(hiro.userId, lastDay)) })
            .isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `an update changes only what it names`() {
        theMembersAre(hiro)
        val stored = departure(hiro)
        every { departures.findByIdAndProjectId(stored.id!!, project.value) } returns stored

        val moved = service.update(
            project,
            DepartureId(stored.id!!),
            UpdateDepartureRequest(step = DepartureStep.INTERVIEW_READY),
        )

        assertThat(moved.step).isEqualTo(DepartureStep.INTERVIEW_READY)
        assertThat(moved.lastDay).isEqualTo(lastDay)

        val later = service.update(
            project,
            DepartureId(stored.id!!),
            UpdateDepartureRequest(lastDay = lastDay.plusDays(7)),
        )

        assertThat(later.lastDay).isEqualTo(lastDay.plusDays(7))
        assertThat(later.step).isEqualTo(DepartureStep.INTERVIEW_READY)
    }

    @Test
    fun `a departure of another project cannot be changed`() {
        val id = UUID.randomUUID()
        every { departures.findByIdAndProjectId(id, project.value) } returns null

        assertThat(
            statusOf {
                service.update(
                    project,
                    DepartureId(id),
                    UpdateDepartureRequest(step = DepartureStep.COMPLETE),
                )
            },
        ).isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `the answers of a departure are read over all its sittings`() {
        val stored = departure(hiro)
        every { departures.findByIdAndProjectId(stored.id!!, project.value) } returns stored
        every { answers.findAllByDeparture(stored.id!!) } returns
            listOf(
                InterviewAnswer(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "a.kt:3",
                    "Why 640?",
                    "Contract",
                    AnswerConfidence.SURE,
                    null,
                    now,
                ),
            )

        val read = service.answers(project, DepartureId(stored.id!!))

        assertThat(read.single().answer).isEqualTo("Contract")
        assertThat(read.single().confidence).isEqualTo("sure")
    }

    @Test
    fun `the answers of a departure of another project are not readable`() {
        val id = UUID.randomUUID()
        every { departures.findByIdAndProjectId(id, project.value) } returns null

        assertThat(statusOf { service.answers(project, DepartureId(id)) }).isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `a marking without an interview can be taken back`() {
        val stored = departure(hiro)
        every { departures.findByIdAndProjectId(stored.id!!, project.value) } returns stored
        every { sessions.findFirstByDepartureIdOrderByStartedAtDesc(stored.id!!) } returns null
        every { departures.delete(stored) } returns Unit

        service.remove(project, DepartureId(stored.id!!))

        verify { departures.delete(stored) }
    }

    @Test
    fun `a departure whose interview was started stays`() {
        val stored = departure(hiro)
        every { departures.findByIdAndProjectId(stored.id!!, project.value) } returns stored
        every { sessions.findFirstByDepartureIdOrderByStartedAtDesc(stored.id!!) } returns mockk<InterviewSession>()

        assertThat(statusOf { service.remove(project, DepartureId(stored.id!!)) }).isEqualTo(HttpStatus.CONFLICT)
        verify(exactly = 0) { departures.delete(any()) }
    }

    private fun statusOf(call: () -> Unit): HttpStatus {
        val failure = assertThatThrownBy { call() }.isInstanceOf(ResponseStatusException::class.java)
        return HttpStatus.valueOf((failure.actual() as ResponseStatusException).statusCode.value())
    }
}
