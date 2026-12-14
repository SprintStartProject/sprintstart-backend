package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.AgentAiClient
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentRequest
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentStreamEvent
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolSpecDto
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class InterviewAgentLoopTest {
    private val context =
        InterviewToolContext(
            ProjectId(UUID.randomUUID()),
            UserId(UUID.randomUUID()),
            InterviewSessionId(UUID.randomUUID()),
        )
    private val ai = mockk<AgentAiClient>()
    private val tools = mockk<InterviewTools>()
    private val loop = InterviewAgentLoop(ai, tools)
    private val history = listOf(BuddyAgentMessageDto(role = "user", content = "Ready"))
    private val spec = BuddyToolSpecDto("departure_risk", "Risk", JsonObject(emptyMap()))

    private fun final(text: String) =
        flowOf(
            BuddyAgentStreamEvent(type = BuddyAgentStreamEvent.TOKEN, content = text),
            BuddyAgentStreamEvent(type = BuddyAgentStreamEvent.RESULT, final = true, text = text),
        )

    private fun asking(name: String) =
        flowOf(
            BuddyAgentStreamEvent(
                type = BuddyAgentStreamEvent.RESULT,
                final = false,
                messages = history,
                pendingToolCalls = listOf(BuddyToolCallDto("t1", name)),
            ),
        )

    private suspend fun runLoop(shown: StringBuilder = StringBuilder()) =
        flow { with(loop) { run(context, history, shown) } }.toList()

    @Test
    fun `every hop runs in interview mode with the interview's tools and only this project`() = runTest {
        val sent = mutableListOf<BuddyAgentRequest>()
        every { tools.specs() } returns listOf(spec)
        every { ai.buddyAgentTurnStream(capture(sent)) } returns final("Hello")

        runLoop()

        with(sent.single()) {
            assertThat(interviewMode).isTrue()
            assertThat(teamMode).isFalse()
            assertThat(backendTools).containsExactly(spec)
            assertThat(projectIds).containsExactly(context.project.value.toString())
        }
    }

    @Test
    fun `a tool the agent asks for is run and its result goes into the next hop`() = runTest {
        val sent = mutableListOf<BuddyAgentRequest>()
        every { tools.specs() } returns listOf(spec)
        every { tools.handles("departure_risk") } returns true
        coEvery { tools.run(any(), context) } returns """{"files":[]}"""
        every { ai.buddyAgentTurnStream(capture(sent)) } returnsMany
            listOf(asking("departure_risk"), final("Let us begin"))

        val events = runLoop()

        assertThat(events.map { it.type }).containsExactly("reset", "tool_use", "token", "done")
        val toolMessage = sent.last().messages.last()
        assertThat(toolMessage.role).isEqualTo("tool")
        assertThat(toolMessage.content).isEqualTo("""{"files":[]}""")
        assertThat(toolMessage.toolCallId).isEqualTo("t1")
    }

    @Test
    fun `a tool that fails does not end the interview`() = runTest {
        every { tools.specs() } returns listOf(spec)
        every { tools.handles("departure_risk") } returns true
        coEvery { tools.run(any(), context) } throws IllegalStateException("boom")
        val sent = mutableListOf<BuddyAgentRequest>()
        every { ai.buddyAgentTurnStream(capture(sent)) } returnsMany
            listOf(asking("departure_risk"), final("Carrying on"))

        runLoop()

        assertThat(
            sent
                .last()
                .messages
                .last()
                .content,
        ).contains("failed")
    }

    @Test
    fun `a tool that does not exist is answered with an error, not run`() = runTest {
        every { tools.specs() } returns listOf(spec)
        every { tools.handles("rm_rf") } returns false
        val sent = mutableListOf<BuddyAgentRequest>()
        every { ai.buddyAgentTurnStream(capture(sent)) } returnsMany listOf(asking("rm_rf"), final("Ok"))

        runLoop()

        assertThat(
            sent
                .last()
                .messages
                .last()
                .content,
        ).contains("no tool rm_rf")
    }

    @Test
    fun `an agent that never answers is cut off and the leaver still gets a reply`() = runTest {
        every { tools.specs() } returns listOf(spec)
        every { tools.handles(any()) } returns true
        coEvery { tools.run(any(), context) } returns "{}"
        every { ai.buddyAgentTurnStream(any()) } answers { asking("departure_risk") }
        val shown = StringBuilder()

        val events = runLoop(shown)

        assertThat(events.last().type).isEqualTo("done")
        assertThat(shown).isNotBlank()
    }
}
