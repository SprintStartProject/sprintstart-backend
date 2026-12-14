package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyStreamEvent
import com.sprintstart.sprintstartbackend.assistant.external.endFailureWithErrorEvent
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import com.sprintstart.sprintstartbackend.interview.repository.InterviewMessageRepository
import com.sprintstart.sprintstartbackend.shared.failure.afterFailure
import com.sprintstart.sprintstartbackend.shared.ids.AuthId
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.Clock

/**
 * One reply of an exit interview: the leaver's message is stored, the agent loop answers, and what the leaver
 * saw is stored as the agent's message, also when the turn was stopped halfway.
 *
 * The AI service keeps nothing between turns, so the transcript is carried to it on every turn.
 */
@Service
class InterviewChatService(
    private val sessions: InterviewSessionService,
    private val messages: InterviewMessageRepository,
    private val loop: InterviewAgentLoop,
    private val clock: Clock,
) {
    /**
     * Stores [content] as the leaver's next message and streams the agent's reply.
     *
     * @param origin Who is saying [content]; what the interview records from it is proposed rather than confirmed
     * when it is the leaver's agent.
     *
     * @throws ResponseStatusException 404 if the caller has no such session; 409 if it was ended.
     */
    fun send(
        caller: AuthId,
        id: InterviewSessionId,
        content: String,
        origin: AnswerOrigin = AnswerOrigin.LEAVER,
    ): Flow<BuddyStreamEvent> {
        val (departure, session) = sessions.sessionOf(caller, id)
        if (session.status != SessionStatus.OPEN) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "This interview session has ended")
        }
        val history = messages.findAllBySessionIdOrderByOrdinalAsc(id.value).takeLast(WINDOW)
        save(id, MessageRole.USER, content)

        val context = InterviewToolContext(ProjectId(departure.projectId), UserId(departure.memberId), id, origin)
        val carried = history.map { BuddyAgentMessageDto(role = it.role.agentRole(), content = it.content) } +
            BuddyAgentMessageDto(role = BuddyAgentMessageDto.ROLE_USER, content = content)
        return flow {
            val shown = StringBuilder()
            afterFailure(cleanup = { keep(id, shown) }) {
                with(loop) { run(context, carried, shown) }
            }
            keep(id, shown)
        }.endFailureWithErrorEvent()
    }

    private fun keep(session: InterviewSessionId, shown: StringBuilder) {
        if (shown.isNotBlank()) save(session, MessageRole.ASSISTANT, shown.toString())
    }

    private fun save(session: InterviewSessionId, role: MessageRole, content: String) {
        messages.save(
            InterviewMessage(
                sessionId = session.value,
                ordinal = messages.countBySessionId(session.value),
                role = role,
                content = content,
                createdAt = clock.instant(),
            ),
        )
    }

    private fun MessageRole.agentRole() =
        if (this == MessageRole.USER) BuddyAgentMessageDto.ROLE_USER else BuddyAgentMessageDto.ROLE_ASSISTANT

    private companion object {
        /** The newest messages carried to the agent; an interview runs long and the oldest only repeat. */
        const val WINDOW = 60
    }
}
