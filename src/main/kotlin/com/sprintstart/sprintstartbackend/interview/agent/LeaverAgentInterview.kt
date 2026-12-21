package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEventType
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.interview.service.InterviewChatService
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException

/**
 * Interviews the leaver's own agent: the interview puts its questions to the agent, and the agent's answers
 * take the place of the leaver's words.
 *
 * It drives the leaver's open session, so the transcript stays one conversation. What the agent says is
 * recorded as proposed, never confirmed; the leaver confirms it afterwards.
 */
@Service
class LeaverAgentInterview(
    private val chat: InterviewChatService,
    private val messages: InterviewMessageRepository,
    private val agent: LeaverAgent,
    private val guard: AgentUrlGuard,
    private val runs: AgentRuns,
    private val applicationScope: CoroutineScope,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /**
     * Starts putting the interview's questions to the leaver's agent in the background.
     *
     * @throws ResponseStatusException 400 if the address may not be called; 409 if a run is already going.
     */
    fun start(caller: AuthId, session: InterviewSessionId, connection: LeaverAgentConnection) {
        guard.check(connection.url)
        if (!runs.begin(session)) throw ResponseStatusException(HttpStatus.CONFLICT, "Your agent is already answering")
        applicationScope.launch { run(caller, session, connection) }
    }

    /** What the run of [session] is doing. */
    fun stateOf(session: InterviewSessionId) = runs.stateOf(session)

    /**
     * Refuses a message of the leaver while their agent is answering in [session], so two speakers do not talk into
     * one interview at the same time.
     *
     * @throws ResponseStatusException 409 while a run goes on.
     */
    fun refuseWhileRunning(session: InterviewSessionId) {
        if (runs.stateOf(session).running) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Your agent is answering the interview")
        }
    }

    /** What the run of [session] is doing now and after every step, until it is over. */
    fun changes(session: InterviewSessionId) = runs.changes(session)

    private suspend fun run(caller: AuthId, session: InterviewSessionId, connection: LeaverAgentConnection) {
        var failure: String? = UNEXPECTED
        try {
            converse(caller, session, connection)
            failure = null
        } catch (e: McpFailure) {
            logger.warn("The leaver's agent could not be asked: {}", e.message)
            failure = "Your agent could not be asked: ${e.message}"
        } catch (e: AgentRunStopped) {
            failure = e.message
        } catch (e: ResponseStatusException) {
            failure = e.reason ?: UNEXPECTED
        } finally {
            runs.finish(session, failure)
        }
    }

    private suspend fun converse(caller: AuthId, session: InterviewSessionId, connection: LeaverAgentConnection) {
        var said = OPENING
        var silent = false
        repeat(MAX_TURNS) { _ ->
            val events = chat.send(caller, session, said, AnswerOrigin.AGENT).toList()
            runs.progressed(session)
            if (events.any { event -> event.type == BuddyStreamEventType.ERROR }) {
                throw AgentRunStopped(
                    "The interviewer failed",
                )
            }
            val question = lastQuestion(session)
            if (question == null && silent) return
            silent = question == null
            said = question?.let { agent.ask(connection, it) } ?: CONTINUE
        }
    }

    /**
     * The interviewer's last message when it asks something; null when it asks nothing.
     *
     * A message without a question is either the close of the interview or only an announcement such as
     * "let me record that", so [converse] says [CONTINUE] once before it takes silence for the end.
     */
    private fun lastQuestion(session: InterviewSessionId): String? =
        messages
            .findAllBySessionIdOrderByOrdinalAsc(session.value)
            .lastOrNull { it.role == MessageRole.ASSISTANT }
            ?.content
            ?.takeIf { '?' in it }

    private companion object {
        /** What the interviewer hears first, in the place of the leaver's greeting. */
        const val OPENING = "Hello. I am ready for your questions."

        /** What the interviewer hears when its last message asked nothing, so an announcement does not end the run. */
        const val CONTINUE = "Please go on with your next question."

        const val UNEXPECTED = "The run stopped unexpectedly"

        /** Enough turns to go through a leaver's riskiest files and no more. */
        const val MAX_TURNS = 40
    }
}
