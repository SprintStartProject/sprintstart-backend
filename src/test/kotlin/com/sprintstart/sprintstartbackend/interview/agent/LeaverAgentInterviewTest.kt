package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEventType
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.interview.service.InterviewChatService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.UUID

class LeaverAgentInterviewTest {
    private val caller = AuthId("hiro-sub")
    private val session = InterviewSessionId(UUID.randomUUID())
    private val connection = LeaverAgentConnection("https://agent.example/mcp")
    private val chat = mockk<InterviewChatService>()
    private val messages = mockk<InterviewMessageRepository>()
    private val agent = mockk<LeaverAgent>()
    private val guard = mockk<AgentUrlGuard>()
    private val runs = spyk(AgentRuns())
    private val interview = LeaverAgentInterview(
        chat,
        messages,
        agent,
        guard,
        runs,
        CoroutineScope(Dispatchers.Unconfined + CoroutineExceptionHandler { _, _ -> }),
    )

    private val done = flowOf(BuddyStreamEvent(type = BuddyStreamEventType.DONE))

    private fun said(role: MessageRole, text: String) =
        InterviewMessage(
            sessionId = session.value,
            ordinal = 0,
            role = role,
            content = text,
            createdAt = Instant.parse("2026-12-14T09:00:00Z"),
        )

    private fun theInterviewerSays(vararg replies: String) {
        val queue = replies.toMutableList()
        every { chat.send(caller, session, any(), AnswerOrigin.AGENT) } answers {
            every { messages.findAllBySessionIdOrderByOrdinalAsc(session.value) } returns
                listOf(said(MessageRole.ASSISTANT, queue.removeFirst()))
            done
        }
    }

    init {
        every { guard.check(any()) } returns java.net.URI.create("https://agent.example/mcp")
    }

    @Test
    fun `the agent's answer goes back to the interviewer as the next thing the leaver says`() {
        theInterviewerSays("Why is maxBatch 640?", "Thank you, that is everything.", "Thank you, that is everything.")
        coEvery { agent.ask(connection, "Why is maxBatch 640?") } returns "The provider endpoint limit"

        interview.start(caller, session, connection)

        verify { chat.send(caller, session, "The provider endpoint limit", AnswerOrigin.AGENT) }
        assertThat(interview.stateOf(session).running).isFalse()
        assertThat(interview.stateOf(session).failure).isNull()
    }

    @Test
    fun `every turn is announced to whoever follows the run`() {
        theInterviewerSays("Why A?", "Why B?", "Thank you.", "Thank you.")
        coEvery { agent.ask(any(), any()) } returns "Because"

        interview.start(caller, session, connection)

        verify(exactly = 4) { runs.progressed(session) }
    }

    @Test
    fun `the first thing the interviewer hears is that the leaver is ready`() {
        theInterviewerSays("Thank you, that is everything.", "Thank you, that is everything.")

        interview.start(caller, session, connection)

        verify(exactly = 1) { chat.send(caller, session, match { "ready" in it }, AnswerOrigin.AGENT) }
        coVerifyNoAsk()
    }

    private fun coVerifyNoAsk() = coVerify(exactly = 0) { agent.ask(any(), any()) }

    @Test
    fun `a message that only announces what comes next gets a nudge and the interview goes on`() {
        theInterviewerSays("Let me record that.", "Why is the limit 7?", "Thank you.", "Thank you.")
        coEvery { agent.ask(connection, "Why is the limit 7?") } returns "The provider allows seven"

        interview.start(caller, session, connection)

        verifyOrder {
            chat.send(caller, session, match { "go on" in it }, AnswerOrigin.AGENT)
            chat.send(caller, session, "The provider allows seven", AnswerOrigin.AGENT)
        }
        coVerify(exactly = 1) { agent.ask(connection, "Why is the limit 7?") }
        assertThat(interview.stateOf(session).failure).isNull()
    }

    @Test
    fun `two messages in a row without a question end the run`() {
        theInterviewerSays("Thank you, that is everything.", "Thank you again.")

        interview.start(caller, session, connection)

        verify(exactly = 2) { chat.send(caller, session, any(), AnswerOrigin.AGENT) }
        coVerifyNoAsk()
        assertThat(interview.stateOf(session).running).isFalse()
    }

    @Test
    fun `a question gives the next silent message its own nudge`() {
        theInterviewerSays("Why A?", "Noted.", "Why B?", "Noted.", "Noted.")
        coEvery { agent.ask(any(), any()) } returns "Because"

        interview.start(caller, session, connection)

        verify(exactly = 2) { chat.send(caller, session, match { "go on" in it }, AnswerOrigin.AGENT) }
        coVerify(exactly = 2) { agent.ask(any(), any()) }
    }

    @Test
    fun `the run stops after a fixed number of turns`() {
        every { chat.send(caller, session, any(), AnswerOrigin.AGENT) } answers {
            every { messages.findAllBySessionIdOrderByOrdinalAsc(session.value) } returns
                listOf(said(MessageRole.ASSISTANT, "And this one?"))
            done
        }
        coEvery { agent.ask(any(), any()) } returns "Same"

        interview.start(caller, session, connection)

        verify(exactly = 40) { chat.send(caller, session, any(), AnswerOrigin.AGENT) }
        assertThat(interview.stateOf(session).running).isFalse()
    }

    @Test
    fun `an agent that cannot be asked ends the run with the reason`() {
        theInterviewerSays("Why?")
        coEvery { agent.ask(any(), any()) } throws McpFailure("The agent answered with HTTP 503")

        interview.start(caller, session, connection)

        assertThat(interview.stateOf(session).running).isFalse()
        assertThat(interview.stateOf(session).failure).contains("could not be asked", "503")
    }

    @Test
    fun `an interviewer that fails ends the run`() {
        every { chat.send(caller, session, any(), AnswerOrigin.AGENT) } returns
            flowOf(BuddyStreamEvent(type = BuddyStreamEventType.ERROR))

        interview.start(caller, session, connection)

        assertThat(interview.stateOf(session).failure).isEqualTo("The interviewer failed")
    }

    @Test
    fun `a session that cannot be talked in ends the run with what the server said`() {
        every { chat.send(caller, session, any(), AnswerOrigin.AGENT) } throws
            ResponseStatusException(HttpStatus.CONFLICT, "This interview session has ended")

        interview.start(caller, session, connection)

        assertThat(interview.stateOf(session).failure).isEqualTo("This interview session has ended")
    }

    @Test
    fun `an unexpected failure is still recorded as the end of the run`() {
        every { chat.send(caller, session, any(), AnswerOrigin.AGENT) } throws IllegalStateException("boom")

        runCatching { interview.start(caller, session, connection) }

        assertThat(interview.stateOf(session).running).isFalse()
        assertThat(interview.stateOf(session).failure).isEqualTo("The run stopped unexpectedly")
    }

    @Test
    fun `an address the guard refuses starts nothing`() {
        every { guard.check(any()) } throws ResponseStatusException(HttpStatus.BAD_REQUEST, "Only https")

        assertThatThrownBy { interview.start(caller, session, connection) }
            .isInstanceOf(ResponseStatusException::class.java)
        assertThat(interview.stateOf(session).running).isFalse()
        verify(exactly = 0) { chat.send(any(), any(), any(), any()) }
    }

    @Test
    fun `the leaver is refused while their agent answers`() {
        runs.begin(session)

        assertThatThrownBy { interview.refuseWhileRunning(session) }
            .isInstanceOf(ResponseStatusException::class.java)
            .extracting { (it as ResponseStatusException).statusCode }
            .isEqualTo(HttpStatus.CONFLICT)
    }

    @Test
    fun `the leaver is not refused when no run goes on`() {
        runs.begin(session)
        runs.finish(session)

        interview.refuseWhileRunning(session)
    }

    @Test
    fun `a second run cannot start while one goes on`() {
        runs.begin(session)

        assertThatThrownBy { interview.start(caller, session, connection) }
            .isInstanceOf(ResponseStatusException::class.java)
            .extracting { (it as ResponseStatusException).statusCode }
            .isEqualTo(HttpStatus.CONFLICT)
    }
}
