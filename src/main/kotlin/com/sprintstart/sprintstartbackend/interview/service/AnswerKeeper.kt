package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores what `record_answer` is given, keeping one answer per probe.
 *
 * Reading the answers kept so far and saving the new one happen under one lock per session, so two calls for the
 * same probe at the same moment cannot both find nothing and both add a row. The lock is in this process only,
 * which is how the backend runs; a second instance would need a unique constraint in the database.
 *
 * [onConfirmed] hears of every answer stored as confirmed, which is the leaver's own.
 */
internal class AnswerKeeper(
    private val answers: InterviewAnswerRepository,
    private val clock: Clock,
    private val onConfirmed: (UUID) -> Unit,
) {
    private val locks = ConcurrentHashMap<InterviewSessionId, Any>()

    /** The answers of [session] that were not rejected, oldest first. */
    fun answered(session: InterviewSessionId): List<InterviewAnswer> =
        answers.findAllBySessionIdOrderByRecordedAtAsc(session.value).filter { it.status != AnswerStatus.REJECTED }

    /** Stores the answer of [call] for [probe], or says why it was not needed. */
    fun keep(call: BuddyToolCallDto, probe: IssuedProbe?, context: InterviewToolContext): JsonObject =
        synchronized(locks.computeIfAbsent(context.session) { Any() }) {
            val kept = probe?.let { answered(context.session) }.orEmpty()
            proposalNotNeeded(kept, probe, context.origin) ?: store(call, probe, context, kept)
        }

    private fun store(
        call: BuddyToolCallDto,
        probe: IssuedProbe?,
        context: InterviewToolContext,
        kept: List<InterviewAnswer>,
    ): JsonObject {
        val replaced = probe?.let { earlierAnswer(kept, it, context.origin) }
        val stored = answers.save(
            InterviewAnswer(
                id = replaced?.id,
                sessionId = context.session.value,
                probeRef = probe?.place,
                question = call.textArgument(InterviewToolSpecs.QUESTION),
                answer = call.textArgument(InterviewToolSpecs.ANSWER),
                confidence = AnswerConfidence.fromWire(call.textArgument(InterviewToolSpecs.CONFIDENCE)),
                link = probe?.link,
                recordedAt = clock.instant(),
            ).apply {
                origin = context.origin
                status = startingStatus(context.origin)
            },
        )
        if (stored.status == AnswerStatus.CONFIRMED) onConfirmed(requireNotNull(stored.id))
        return recordedResult(stored, replaced != null)
    }
}
