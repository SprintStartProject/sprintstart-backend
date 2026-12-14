package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class InterviewChatServiceTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val caller = AuthId("hiro-sub")
    private val sessions = mockk<InterviewSessionService>()
    private val messages = mockk<InterviewMessageRepository>()
    private val loop = mockk<InterviewAgentLoop>()
    private val service = InterviewChatService(sessions, messages, loop, Clock.fixed(now, ZoneOffset.UTC))

    private val departure = Departure(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        LocalDate.parse("2026-12-31"),
        DepartureStep.INTERVIEW_READY,
        now,
        UUID.randomUUID(),
    )
    private val session = InterviewSession(UUID.randomUUID(), departure.id!!, SessionStatus.OPEN, now)
    private val id = InterviewSessionId(session.id!!)
    private val stored = mutableListOf<InterviewMessage>()

    private fun said(ordinal: Int, role: MessageRole, text: String) =
        InterviewMessage(UUID.randomUUID(), session.id!!, ordinal, role, text, now)

    private fun theSessionIsOpen(vararg earlier: InterviewMessage) {
        every { sessions.sessionOf(caller, id) } returns (departure to session)
        every { messages.findAllBySessionIdOrderByOrdinalAsc(session.id!!) } returns earlier.toList()
        every { messages.countBySessionId(session.id!!) } answers { earlier.size + stored.size }
        every { messages.save(any()) } answers { firstArg<InterviewMessage>().also { stored += it } }
    }

    @Test
    fun `the leaver's message and the agent's reply are both kept, in order`() = runTest {
        theSessionIsOpen(said(0, MessageRole.ASSISTANT, "Hi"))
        coEvery { with(loop) { any<FlowCollector<BuddyStreamEvent>>().run(any(), any(), any()) } } coAnswers {
            arg<StringBuilder>(3).append("First question")
        }

        service.send(caller, id, "Ready").toList()

        assertThat(stored.map { it.role to it.content })
            .containsExactly(MessageRole.USER to "Ready", MessageRole.ASSISTANT to "First question")
        assertThat(stored.map { it.ordinal }).containsExactly(1, 2)
    }

    @Test
    fun `the agent is handed the whole conversation so far and the new message last`() = runTest {
        theSessionIsOpen(said(0, MessageRole.ASSISTANT, "Hi"), said(1, MessageRole.USER, "Ready"))
        val carried = mutableListOf<BuddyAgentMessageDto>()
        coEvery { with(loop) { any<FlowCollector<BuddyStreamEvent>>().run(any(), any(), any()) } } coAnswers {
            carried += arg<List<BuddyAgentMessageDto>>(2)
        }

        service.send(caller, id, "It is 7 because of the provider").toList()

        assertThat(carried.map { it.role to it.content }).containsExactly(
            "assistant" to "Hi",
            "user" to "Ready",
            "user" to "It is 7 because of the provider",
        )
    }

    @Test
    fun `an ended session cannot be talked in`() {
        every { sessions.sessionOf(caller, id) } returns (departure to session.also { it.status = SessionStatus.ENDED })

        assertThatThrownBy { service.send(caller, id, "Hello") }
            .isInstanceOfSatisfying(ResponseStatusException::class.java) {
                assertThat(it.statusCode.value()).isEqualTo(HttpStatus.CONFLICT.value())
            }
    }

    @Test
    fun `what the leaver saw is kept when the turn fails halfway`() = runTest {
        theSessionIsOpen()
        coEvery { with(loop) { any<FlowCollector<BuddyStreamEvent>>().run(any(), any(), any()) } } coAnswers {
            arg<StringBuilder>(3).append("Half an answ")
            error("provider down")
        }

        val events = service.send(caller, id, "Ready").toList()

        assertThat(events.last().type).isEqualTo("error")
        assertThat(stored.last().content).isEqualTo("Half an answ")
    }
}
