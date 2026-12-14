package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolSpecDto
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewEvidenceApi
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsQuestion
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.springframework.stereotype.Component
import java.time.Clock

/**
 * The five tools an interviewing agent has: the files only the leaver knows, the lines worth asking about,
 * whether the records already answer a question, the answer the leaver confirmed, and what is left.
 *
 * Every result is about files, never about the leaver, and every tool reads only what its
 * [InterviewToolContext] names.
 */
@Component
class InterviewTools(
    private val evidence: InterviewEvidenceApi,
    private val answers: InterviewAnswerRepository,
    private val clock: Clock,
) {
    /** The tools to mount on every hop of an interview turn. */
    fun specs(): List<BuddyToolSpecDto> = InterviewToolSpecs.all

    /** Whether [name] is one of the interview's tools. */
    fun handles(name: String): Boolean = name in NAMES

    /** Runs one tool call and returns what the model reads. */
    suspend fun run(call: BuddyToolCallDto, context: InterviewToolContext): String =
        when (call.name) {
            InterviewToolSpecs.RISK -> risk(context)
            InterviewToolSpecs.PROBES -> probes(call, context)
            InterviewToolSpecs.RECORDS -> records(call, context)
            InterviewToolSpecs.RECORD -> record(call, context)
            InterviewToolSpecs.PROGRESS -> progress(context)
            else -> error("Unknown interview tool ${call.name}")
        }.toString()

    private fun risk(context: InterviewToolContext): JsonObject {
        val files = evidence.riskFiles(context.project, context.leaver, RISK_FILES)
        return buildJsonObject {
            putJsonArray("files") {
                files.forEach { file ->
                    add(
                        buildJsonObject {
                            put("path", file.path)
                            put("level", file.level)
                            put("why", JsonArray(file.reasons.take(WHY_LINES).map(::JsonPrimitive)))
                        },
                    )
                }
            }
            if (files.isEmpty()) put("note", NO_EVIDENCE)
        }
    }

    private suspend fun probes(call: BuddyToolCallDto, context: InterviewToolContext): JsonObject {
        val done = answered(context).mapNotNull { it.probeRef }.toSet()
        val found = evidence
            .knowledgeProbes(
                context.project,
                context.leaver,
                call.textListArgument(InterviewToolSpecs.PATHS),
                MAX_PROBES,
            ).filter { it.id !in done }
        return buildJsonObject {
            putJsonArray("probes") {
                found.forEach { probe ->
                    add(
                        buildJsonObject {
                            put("id", probe.id)
                            put("path", probe.path)
                            put("line", probe.line)
                            put("excerpt", probe.excerpt)
                            put("reason", probe.reason)
                            probe.link?.let { put("link", it) }
                        },
                    )
                }
            }
            if (found.isEmpty()) put("note", NO_PROBES)
        }
    }

    private suspend fun records(call: BuddyToolCallDto, context: InterviewToolContext): JsonObject {
        val question = call.textArgument(InterviewToolSpecs.QUESTION)
        if (question.isEmpty()) return failure("A question is required")
        val path = call.textArgument(InterviewToolSpecs.PROBE_ID).substringBeforeLast(':', "").ifEmpty { null }
        val verdict = evidence.checkRecords(context.project, listOf(RecordsQuestion(question, path))).firstOrNull()
            ?: return failure("The records could not be checked")
        return buildJsonObject {
            put("coverage", verdict.coverage)
            verdict.answer?.let { put("answer", it) }
            put("sources", JsonArray(verdict.sources.map(::JsonPrimitive)))
        }
    }

    private fun record(call: BuddyToolCallDto, context: InterviewToolContext): JsonObject {
        val answer = call.textArgument(InterviewToolSpecs.ANSWER)
        if (answer.isEmpty()) return failure("An answer is required")
        val probe = call.textArgument(InterviewToolSpecs.PROBE_ID).ifEmpty { null }
        val stored = answers.save(
            InterviewAnswer(
                sessionId = context.session.value,
                probeRef = probe,
                question = call.textArgument(InterviewToolSpecs.QUESTION),
                answer = answer,
                confidence = AnswerConfidence.fromWire(call.textArgument(InterviewToolSpecs.CONFIDENCE)),
                link = call.textArgument(InterviewToolSpecs.LINK).takeIf { probe != null && pointsAt(it, probe) },
                recordedAt = clock.instant(),
            ),
        )
        return buildJsonObject {
            put("recorded", true)
            put("id", requireNotNull(stored.id).toString())
        }
    }

    private fun progress(context: InterviewToolContext): JsonObject {
        val done = answered(context)
        return buildJsonObject {
            put("recorded", done.size)
            putJsonArray("answers") {
                done.forEach { add(JsonPrimitive(it.probeRef ?: it.question)) }
            }
        }
    }

    private fun answered(context: InterviewToolContext) = answers.findAllBySessionIdOrderByRecordedAtAsc(
        context.session.value,
    )

    private fun failure(message: String) = buildJsonObject { put("error", message) }

    private companion object {
        const val RISK_FILES = 25
        const val WHY_LINES = 2
        const val MAX_PROBES = 40
        const val NO_EVIDENCE = "Nothing in the project's history ties this person to files."
        const val NO_PROBES = "No more lines worth asking about in these files."
        val NAMES = InterviewToolSpecs.all.map { it.name }.toSet()

        /** A link the model passes back counts only when it is the probe's own: its file and its line. */
        fun pointsAt(link: String, probe: String): Boolean {
            val path = probe.substringBeforeLast(':')
            val line = probe.substringAfterLast(':')
            return link.startsWith("http") &&
                path in link &&
                (link.endsWith("#L$line") || link.endsWith("#lines-$line"))
        }
    }
}
