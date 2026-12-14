package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.user.external.UserApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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

class InterviewSessionServiceTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val caller = AuthId("hiro-sub")
    private val member = UUID.randomUUID()
    private val departures = mockk<DepartureRepository>()
    private val sessions = mockk<InterviewSessionRepository>()
    private val messages = mockk<InterviewMessageRepository>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val probes = mockk<IssuedProbeRepository>()
    private val users = mockk<UserApi>()
    private val service =
        InterviewSessionService(
            departures,
            sessions,
            messages,
            answers,
            probes,
            users,
            Clock.fixed(now, ZoneOffset.UTC),
        )

    private val departure = Departure(
        UUID.randomUUID(),
        UUID.randomUUID(),
        member,
        LocalDate.parse("2026-12-31"),
        DepartureStep.MARKED,
        now,
        UUID.randomUUID(),
    )

    private fun stored(status: SessionStatus = SessionStatus.OPEN) =
        InterviewSession(UUID.randomUUID(), departure.id!!, status, now)

    private fun hiroIsLeaving(vararg others: Departure) {
        every { users.getUserIdByAuthId("hiro-sub") } returns Optional.of(member)
        every { departures.findAllByMemberIdOrderByLastDayAscIdAsc(member) } returns listOf(*others, departure)
        every { messages.findAllBySessionIdOrderByOrdinalAsc(any()) } returns emptyList()
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(any()) } returns emptyList()
        every { probes.findAllBySessionIdOrderByNumberAsc(any()) } returns emptyList()
    }

    @Test
    fun `starting opens a session with the greeting in it and makes the interview ready`() {
        hiroIsLeaving()
        every { sessions.findFirstByDepartureIdAndStatus(departure.id!!, SessionStatus.OPEN) } returns null
        every { sessions.save(any()) } answers {
            with(firstArg<InterviewSession>()) { InterviewSession(UUID.randomUUID(), departureId, status, startedAt) }
        }
        val greeting = slot<InterviewMessage>()
        every { messages.save(capture(greeting)) } answers { firstArg() }

        service.start(caller)

        assertThat(greeting.captured.role).isEqualTo(MessageRole.ASSISTANT)
        assertThat(greeting.captured.ordinal).isEqualTo(0)
        assertThat(greeting.captured.content).contains("AI model provider")
        assertThat(departure.step).isEqualTo(DepartureStep.INTERVIEW_READY)
    }

    @Test
    fun `starting again resumes the open session instead of opening another`() {
        hiroIsLeaving()
        val open = stored()
        every { sessions.findFirstByDepartureIdAndStatus(departure.id!!, SessionStatus.OPEN) } returns open

        assertThat(service.start(caller).id).isEqualTo(open.id)
    }

    @Test
    fun `ending a session closes it and records that the knowledge was added`() {
        hiroIsLeaving()
        val open = stored()
        every { sessions.findByIdAndDepartureId(open.id!!, departure.id!!) } returns open

        val ended = service.end(caller, InterviewSessionId(open.id!!))

        assertThat(ended.status).isEqualTo(SessionStatus.ENDED)
        assertThat(open.endedAt).isEqualTo(now)
        assertThat(departure.step).isEqualTo(DepartureStep.KNOWLEDGE_ADDED)
    }

    @Test
    fun `ending an ended session changes nothing`() {
        hiroIsLeaving()
        val ended = stored(SessionStatus.ENDED)
        departure.step = DepartureStep.COMPLETE
        every { sessions.findByIdAndDepartureId(ended.id!!, departure.id!!) } returns ended
        every { departures.findAllByMemberIdOrderByLastDayAscIdAsc(member) } returns
            listOf(departure.also { it.step = DepartureStep.KNOWLEDGE_ADDED })

        service.end(caller, InterviewSessionId(ended.id!!))

        assertThat(ended.endedAt).isNull()
        assertThat(departure.step).isEqualTo(DepartureStep.KNOWLEDGE_ADDED)
    }

    @Test
    fun `somebody else's session is not found`() {
        hiroIsLeaving()
        val foreign = UUID.randomUUID()
        every { sessions.findByIdAndDepartureId(foreign, departure.id!!) } returns null

        assertThat(statusOf { service.session(caller, InterviewSessionId(foreign)) }).isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `somebody who is not leaving has no interview`() {
        every { users.getUserIdByAuthId("hiro-sub") } returns Optional.of(member)
        every { departures.findAllByMemberIdOrderByLastDayAscIdAsc(member) } returns emptyList()

        assertThat(statusOf { service.mine(caller) }).isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `a completed departure is skipped for the next one`() {
        val done = Departure(
            UUID.randomUUID(),
            UUID.randomUUID(),
            member,
            LocalDate.parse("2026-06-30"),
            DepartureStep.COMPLETE,
            now,
            member,
        )
        hiroIsLeaving(done)
        every { sessions.findFirstByDepartureIdOrderByStartedAtDesc(departure.id!!) } returns null

        assertThat(service.mine(caller).departureId).isEqualTo(departure.id)
    }

    private fun statusOf(call: () -> Unit): HttpStatus {
        val failure = assertThatThrownBy { call() }.isInstanceOf(ResponseStatusException::class.java)
        return HttpStatus.valueOf((failure.actual() as ResponseStatusException).statusCode.value())
    }
}
