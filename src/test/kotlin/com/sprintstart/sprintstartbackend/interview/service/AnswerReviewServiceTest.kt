package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class AnswerReviewServiceTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val caller = AuthId("hiro-sub")
    private val sessions = mockk<InterviewSessionService>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val events = mockk<ApplicationEventPublisher>(relaxed = true)
    private val service = AnswerReviewService(sessions, answers, events)

    private val departure = Departure(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        LocalDate.parse("2026-12-31"),
        DepartureStep.MARKED,
        now,
        UUID.randomUUID(),
    )

    private fun stored(status: AnswerStatus) =
        InterviewAnswer(
            id = UUID.randomUUID(),
            sessionId = UUID.randomUUID(),
            probeRef = "src/Retry.kt:12",
            question = "Why 7?",
            answer = "From my notes",
            confidence = AnswerConfidence.THINK_SO,
            link = null,
            recordedAt = now,
        ).also {
            it.origin = AnswerOrigin.AGENT
            it.status = status
            every { sessions.departureOf(caller) } returns departure
            every { answers.findByIdAndDeparture(it.id!!, departure.id!!) } returns it
        }

    private fun id(answer: InterviewAnswer) = InterviewAnswerId(answer.id!!)

    private fun statusOf(block: () -> Unit): HttpStatus =
        assertThatThrownBy(block)
            .isInstanceOf(ResponseStatusException::class.java)
            .let { (it.actual() as ResponseStatusException).statusCode as HttpStatus }

    @Test
    fun `confirming a proposed answer makes it count as it stands`() {
        val answer = stored(AnswerStatus.PROPOSED)

        val confirmed = service.confirm(caller, id(answer), null)

        assertThat(answer.status).isEqualTo(AnswerStatus.CONFIRMED)
        assertThat(confirmed.status).isEqualTo(AnswerStatus.CONFIRMED)
        assertThat(answer.answer).isEqualTo("From my notes")
    }

    @Test
    fun `the leaver may reword an answer while confirming it`() {
        val answer = stored(AnswerStatus.PROPOSED)

        service.confirm(caller, id(answer), "  The provider allows seven  ")

        assertThat(answer.answer).isEqualTo("The provider allows seven")
        assertThat(answer.status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `a blank rewording keeps the answer as it is`() {
        val answer = stored(AnswerStatus.PROPOSED)

        service.confirm(caller, id(answer), "   ")

        assertThat(answer.answer).isEqualTo("From my notes")
    }

    @Test
    fun `confirming an answer twice changes nothing`() {
        val answer = stored(AnswerStatus.CONFIRMED)

        service.confirm(caller, id(answer), null)

        assertThat(answer.status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `a rejected answer cannot be confirmed`() {
        val answer = stored(AnswerStatus.REJECTED)

        assertThat(statusOf { service.confirm(caller, id(answer), null) }).isEqualTo(HttpStatus.CONFLICT)
        assertThat(answer.status).isEqualTo(AnswerStatus.REJECTED)
    }

    @Test
    fun `rejecting a proposed answer makes it count for nothing`() {
        val answer = stored(AnswerStatus.PROPOSED)

        val rejected = service.reject(caller, id(answer))

        assertThat(answer.status).isEqualTo(AnswerStatus.REJECTED)
        assertThat(rejected.status).isEqualTo(AnswerStatus.REJECTED)
    }

    @Test
    fun `rejecting an answer twice changes nothing`() {
        val answer = stored(AnswerStatus.REJECTED)

        service.reject(caller, id(answer))

        assertThat(answer.status).isEqualTo(AnswerStatus.REJECTED)
    }

    @Test
    fun `an answer the leaver already confirmed cannot be rejected`() {
        val answer = stored(AnswerStatus.CONFIRMED)

        assertThat(statusOf { service.reject(caller, id(answer)) }).isEqualTo(HttpStatus.CONFLICT)
        assertThat(answer.status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `an answer that is not the caller's is not found`() {
        every { sessions.departureOf(caller) } returns departure
        val other = UUID.randomUUID()
        every { answers.findByIdAndDeparture(other, departure.id!!) } returns null

        assertThat(statusOf { service.confirm(caller, InterviewAnswerId(other), null) })
            .isEqualTo(HttpStatus.NOT_FOUND)
        assertThat(statusOf { service.reject(caller, InterviewAnswerId(other)) }).isEqualTo(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `confirming a proposal tells the corpus there is a confirmed answer to publish`() {
        val answer = stored(AnswerStatus.PROPOSED)

        service.confirm(caller, id(answer), null)

        verify(exactly = 1) { events.publishEvent(AnswerConfirmed(InterviewAnswerId(answer.id!!))) }
    }

    @Test
    fun `rewording an answer that was confirmed already publishes the new words`() {
        val answer = stored(AnswerStatus.CONFIRMED)

        service.confirm(caller, id(answer), "Better words")

        verify(exactly = 1) { events.publishEvent(AnswerConfirmed(InterviewAnswerId(answer.id!!))) }
    }

    @Test
    fun `confirming what is confirmed already, as it stands, publishes nothing again`() {
        val answer = stored(AnswerStatus.CONFIRMED)

        service.confirm(caller, id(answer), null)

        verify(exactly = 0) { events.publishEvent(any<Any>()) }
    }

    @Test
    fun `rejecting an answer publishes nothing`() {
        val answer = stored(AnswerStatus.PROPOSED)

        service.reject(caller, id(answer))

        verify(exactly = 0) { events.publishEvent(any<Any>()) }
    }
}
