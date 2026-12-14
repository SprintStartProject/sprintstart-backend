package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto

/**
 * Holds what the agent says in one interview turn against what the turn did.
 *
 * A model sometimes writes "Recorded." or "Let me check what is left" and ends its turn without calling the tool,
 * so the person is told something was saved that was not. The reply is then not shown; the agent gets one chance
 * per turn to do what it said or to take it back. The same goes for an answer the person has just confirmed: it is
 * saved in the turn that follows the confirmation or the person is never asked again.
 *
 * @param history The transcript the turn starts from, ending with the person's message.
 */
internal class InterviewTurnWatch(
    history: List<BuddyAgentMessageDto>,
) {
    private val confirmsReadBack = confirmsReadBack(history)
    private var recorded = false
    private var corrected = false

    /** Notes a tool the turn ran and what it answered. */
    fun saw(call: BuddyToolCallDto, result: String) {
        if (call.name == InterviewToolSpecs.RECORD && RECORDED in result) recorded = true
    }

    /** What to tell the agent when [reply] does not hold up, or null; asked for at most once per turn. */
    fun correction(reply: String): String? {
        if (corrected) return null
        val correction = when {
            confirmsReadBack && !recorded -> UNRECORDED_CONFIRMATION
            RECORDING_CLAIM.containsMatchIn(reply) && !recorded -> UNBACKED_RECORDING
            !reply.trimEnd().endsWith("?") && PROMISE.containsMatchIn(reply) -> UNKEPT_PROMISE
            else -> null
        }
        corrected = correction != null
        return correction
    }

    private fun confirmsReadBack(history: List<BuddyAgentMessageDto>): Boolean {
        val last = history.indexOfLast { it.role == BuddyAgentMessageDto.ROLE_USER }
        if (last < 0) return false
        val asked = history.subList(0, last).lastOrNull { it.role == BuddyAgentMessageDto.ROLE_ASSISTANT }
        return asked != null &&
            READ_BACK.containsMatchIn(asked.content) &&
            CONFIRMATION.containsMatchIn(history[last].content)
    }

    private companion object {
        const val RECORDED = "\"recorded\":true"

        val RECORDING_CLAIM = Regex(
            """(?:^|[.!?:]\s*)(?:recorded|saved|stored)\b|\brecorded (?:as|with)\b|""" +
                """\bi(?:'ve| have)? (?:recorded|saved|stored) (?:it|that|this|your)\b""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
        )

        val PROMISE = Regex(
            """(?:^|[.!:,]\s+)let me (?:check|see|look|pull|find|get|go|scan|review|fetch|load)\b[^?]*$""",
            RegexOption.IGNORE_CASE,
        )

        val READ_BACK = Regex("""(?:right|correct)\s*\?""", RegexOption.IGNORE_CASE)

        val CONFIRMATION = Regex(
            """^\s*(?:yes|yeah|yep|yup|correct|right|exactly|sure|ok|okay|that is (?:right|correct)|""" +
                """that's (?:right|correct))\b""",
            RegexOption.IGNORE_CASE,
        )

        const val UNRECORDED_CONFIRMATION =
            "The person just answered your read-back, and no record_answer call has saved anything in this turn. " +
                "If they confirmed it as you read it back, call record_answer for it now, with their own words " +
                "and how sure they were, and only then ask the next question. If they changed it, read the " +
                "new version back first."

        const val UNBACKED_RECORDING =
            "You told the person something was recorded, but no record_answer call succeeded in this turn, " +
                "so nothing was saved. If they confirmed an answer, call record_answer for it now. If they did " +
                "not, say plainly that it is not recorded yet. Then carry on with the interview."

        const val UNKEPT_PROMISE =
            "You said you would do something and your turn ended without doing it. Do it now with your tools, " +
                "then ask the next question."
    }
}
