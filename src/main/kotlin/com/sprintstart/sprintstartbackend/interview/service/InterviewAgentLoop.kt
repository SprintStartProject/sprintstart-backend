package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.AgentAiClient
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentRequest
import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentResponse
import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEventType
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.assistant.external.completeReply
import com.sprintstart.sprintstartbackend.assistant.external.emitCitationsAndDone
import com.sprintstart.sprintstartbackend.assistant.external.relayAgentTurn
import com.sprintstart.sprintstartbackend.assistant.external.toolUseEvent
import com.sprintstart.sprintstartbackend.shared.failure.recovering
import kotlinx.coroutines.flow.FlowCollector
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * The agent loop of one interview reply: asks the AI for a step, runs the interview's tools it asks for, and
 * repeats until it answers or the hop budget is spent.
 *
 * [InterviewChatService] owns the session and the transcript; this class owns the hops.
 */
@Component
class InterviewAgentLoop(
    private val agentAiClient: AgentAiClient,
    private val tools: InterviewTools,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Runs hops over [history] until the agent answers, streaming every word, and returns what was shown.
     *
     * Ends the stream with `done`.
     */
    suspend fun FlowCollector<BuddyStreamEvent>.run(
        context: InterviewToolContext,
        history: List<BuddyAgentMessageDto>,
        shown: StringBuilder,
    ) {
        val watch = InterviewTurnWatch(history)
        var messages = history
        var answer: String? = null
        var hop = 0
        while (answer == null && hop < MAX_HOPS) {
            hop++
            val response = relayAgentTurn(agentAiClient.buddyAgentTurnStream(request(context, messages)), shown)
            val correction = if (response.final) watch.correction(response.text) else null
            if (response.final && correction == null) {
                answer = response.text
            } else {
                emit(BuddyStreamEvent(type = BuddyStreamEventType.RESET))
                shown.setLength(0)
                messages = response.messages + followUp(response, context, watch, correction)
            }
        }
        completeReply(answer, shown)
        emitCitationsAndDone(emptyList())
    }

    private suspend fun FlowCollector<BuddyStreamEvent>.followUp(
        response: BuddyAgentResponse,
        context: InterviewToolContext,
        watch: InterviewTurnWatch,
        correction: String?,
    ): List<BuddyAgentMessageDto> =
        if (correction == null) {
            answerToolCalls(response, context, watch)
        } else {
            listOf(BuddyAgentMessageDto(role = BuddyAgentMessageDto.ROLE_SYSTEM, content = correction))
        }

    private suspend fun FlowCollector<BuddyStreamEvent>.answerToolCalls(
        response: BuddyAgentResponse,
        context: InterviewToolContext,
        watch: InterviewTurnWatch,
    ): List<BuddyAgentMessageDto> =
        response.pendingToolCalls.map { call ->
            emit(toolUseEvent(call.name))
            val result = runTool(call, context)
            watch.saw(call, result)
            BuddyAgentMessageDto(role = BuddyAgentMessageDto.ROLE_TOOL, content = result, toolCallId = call.id)
        }

    private suspend fun runTool(call: BuddyToolCallDto, context: InterviewToolContext): String {
        if (!tools.handles(call.name)) return """{"error":"There is no tool ${call.name}"}"""
        return recovering(
            fallback = { failure ->
                logger.warn("Interview tool {} failed", call.name, failure)
                """{"error":"The tool ${call.name} failed; carry on without it"}"""
            },
        ) { tools.run(call, context) }
    }

    private fun request(context: InterviewToolContext, messages: List<BuddyAgentMessageDto>) =
        BuddyAgentRequest(
            messages = messages,
            backendTools = tools.specs(),
            projectIds = listOf(context.project.value.toString()),
            interviewMode = true,
        )

    private companion object {
        /** A turn may need the risk map, the probes, a records check and a recording before it asks. */
        const val MAX_HOPS = 8
    }
}
