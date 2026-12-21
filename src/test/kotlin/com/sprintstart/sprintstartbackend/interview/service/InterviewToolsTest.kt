package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.offboarding.api.DepartureFile
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewEvidenceApi
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewProbe
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsQuestion
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsVerdict
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class InterviewToolsTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val session = UUID.randomUUID()
    private val context =
        InterviewToolContext(ProjectId(UUID.randomUUID()), UserId(UUID.randomUUID()), InterviewSessionId(session))
    private val evidence = mockk<InterviewEvidenceApi>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val issued = mockk<IssuedProbeRepository>()
    private val tools = InterviewTools(evidence, answers, InterviewProbeBook(issued), Clock.fixed(now, ZoneOffset.UTC))

    private val probe = InterviewProbe(
        "src/Retry.kt:12",
        "github:acme/pay",
        "src/Retry.kt",
        12,
        "magic-number",
        "val max = 7",
        "Unexplained 7",
        "https://github.com/acme/pay/blob/abc/src/Retry.kt#L12",
    )

    private fun call(name: String, vararg arguments: Pair<String, String>) =
        BuddyToolCallDto("c1", name, JsonObject(arguments.associate { (k, v) -> k to JsonPrimitive(v) }))

    private fun answer(ref: String?) =
        InterviewAnswer(UUID.randomUUID(), session, ref, "Why?", "Because", AnswerConfidence.SURE, null, now)

    private fun withId(a: InterviewAnswer) =
        InterviewAnswer(
            UUID.randomUUID(),
            a.sessionId,
            a.probeRef,
            a.question,
            a.answer,
            a.confidence,
            a.link,
            a.recordedAt,
        ).also {
            it.origin = a.origin
            it.status = a.status
        }

    @Test
    fun `the five tools of the interview prompt are offered, and only those`() {
        assertThat(tools.specs().map { it.name }).containsExactly(
            "departure_risk",
            "knowledge_probes",
            "check_records",
            "record_answer",
            "interview_progress",
        )
        assertThat(tools.handles("record_answer")).isTrue()
        assertThat(tools.handles("delete_everything")).isFalse()
    }

    @Test
    fun `the risk tool lists files and why without any name`() = runTest {
        every { evidence.riskFiles(context.project, context.leaver, 25) } returns
            listOf(
                DepartureFile("github:acme/pay", "src/Retry.kt", "HOARDED", 0.9, "CODE", listOf("One", "Two", "Three")),
            )

        val result = tools.run(call("departure_risk"), context)

        assertThat(result).contains("src/Retry.kt", "HOARDED", "One", "Two").doesNotContain("Three")
    }

    @Test
    fun `no evidence is said so instead of returning nothing`() = runTest {
        every { evidence.riskFiles(any(), any(), any()) } returns emptyList()

        assertThat(tools.run(call("departure_risk"), context)).contains("ties this person to files")
    }

    private fun issuedProbe(number: Int, line: Int = 12, path: String = "src/Retry.kt") =
        IssuedProbe(
            UUID.randomUUID(),
            session,
            number,
            path,
            line,
            "val max = 7",
            "Unexplained 7",
            probe.link,
        )

    @Test
    fun `the probe tool hands out short ids and stores what it handed out`() = runTest {
        coEvery { evidence.knowledgeProbes(context.project, context.leaver, emptyList(), 40) } returns
            listOf(probe, probe.copy(id = "src/Retry.kt:30", line = 30))
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns listOf(issuedProbe(1, line = 99))
        val saved = mutableListOf<IssuedProbe>()
        every { issued.save(capture(saved)) } answers { firstArg() }

        val result = tools.run(call("knowledge_probes"), context)

        assertThat(saved.map { it.number }).containsExactly(2, 3)
        assertThat(result).contains("\"id\":\"P2\"", "\"id\":\"P3\"", probe.link!!)
    }

    @Test
    fun `a line that was handed out before is not handed out again`() = runTest {
        coEvery { evidence.knowledgeProbes(any(), any(), any(), any()) } returns listOf(probe)
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns listOf(issuedProbe(1))

        val result = tools.run(call("knowledge_probes"), context)

        assertThat(result).contains("No more lines")
        verify(exactly = 0) { issued.save(any()) }
    }

    @Test
    fun `the records check asks about the file and line of the probe`() = runTest {
        every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
        val asked = slot<List<RecordsQuestion>>()
        coEvery { evidence.checkRecords(context.project, capture(asked)) } returns
            listOf(RecordsVerdict("answered", "In the runbook", listOf("docs/runbook.md")))

        val result = tools.run(call("check_records", "question" to "Why 7?", "probe_id" to "P1"), context)

        assertThat(asked.captured.single().path).isEqualTo("src/Retry.kt")
        assertThat(asked.captured.single().excerpt).isEqualTo("val max = 7")
        assertThat(result).contains("answered", "In the runbook", "docs/runbook.md")
    }

    @Test
    fun `a record keeps the answer, the confidence and the link the server handed out`() = runTest {
        every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns listOf(issuedProbe(1))
        val saved = slot<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        tools.run(
            call(
                "record_answer",
                "question" to "Why 7?",
                "answer" to "The provider allows seven",
                "confidence" to "sure",
                "probe_id" to "P1",
            ),
            context,
        )

        with(saved.captured) {
            assertThat(sessionId).isEqualTo(session)
            assertThat(probeRef).isEqualTo("src/Retry.kt:12")
            assertThat(confidence).isEqualTo(AnswerConfidence.SURE)
            assertThat(link).isEqualTo(probe.link)
            assertThat(recordedAt).isEqualTo(now)
        }
    }

    @Test
    fun `an answer filed under a probe in another file than its question is refused and says which probe fits`() =
        runTest {
            every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
            every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns
                listOf(issuedProbe(1), issuedProbe(2, line = 30, path = "src/Export.kt"))

            val result = tools.run(
                call(
                    "record_answer",
                    "question" to "In src/Export.kt, line 30: why 7?",
                    "answer" to "The bank allows seven",
                    "probe_id" to "P1",
                ),
                context,
            )

            assertThat(result).contains("\"error\"", "P1", "src/Retry.kt", "P2")
            verify(exactly = 0) { answers.save(any()) }
        }

    @Test
    fun `a question that names the probe's own file is recorded, also by file name alone`() = runTest {
        every { issued.findBySessionIdAndNumber(session, 2) } returns issuedProbe(2, line = 30, path = "src/Export.kt")
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns
            listOf(issuedProbe(1), issuedProbe(2, line = 30, path = "src/Export.kt"))
        val saved = slot<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        val result = tools.run(
            call(
                "record_answer",
                "question" to "Export.kt line 30: why 7?",
                "answer" to "The bank allows seven",
                "probe_id" to "P2",
            ),
            context,
        )

        assertThat(result).contains("\"recorded\":true")
        assertThat(saved.captured.probeRef).isEqualTo("src/Export.kt:30")
    }

    @Test
    fun `a question that names the probe's file and another file is still recorded`() = runTest {
        every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns
            listOf(issuedProbe(1), issuedProbe(2, line = 30, path = "src/Export.kt"))
        every { answers.save(any()) } answers { withId(firstArg()) }

        val result = tools.run(
            call(
                "record_answer",
                "question" to "Retry.kt line 12 and Export.kt line 30 both use 7: why?",
                "answer" to "One provider limit",
                "probe_id" to "P1",
            ),
            context,
        )

        assertThat(result).contains("\"recorded\":true")
    }

    @Test
    fun `a probe the server never handed out is refused and nothing is stored`() = runTest {
        every { issued.findBySessionIdAndNumber(session, 99) } returns null

        val result = tools.run(call("record_answer", "answer" to "A", "probe_id" to "P99"), context)

        assertThat(result).contains("There is no probe P99")
        verify(exactly = 0) { answers.save(any()) }
    }

    @Test
    fun `an answer without a probe is kept as a general one`() = runTest {
        val saved = slot<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        tools.run(call("record_answer", "question" to "Anything else?", "answer" to "Call Nordbank"), context)

        assertThat(saved.captured.probeRef).isNull()
        assertThat(saved.captured.link).isNull()
    }

    @Test
    fun `what the leaver says is confirmed and what their agent says is only proposed`() = runTest {
        val saved = mutableListOf<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }
        val byAgent = context.copy(origin = AnswerOrigin.AGENT)

        tools.run(call("record_answer", "answer" to "A"), context)
        tools.run(call("record_answer", "answer" to "A"), byAgent)

        assertThat(saved.map { it.origin to it.status }).containsExactly(
            AnswerOrigin.LEAVER to AnswerStatus.CONFIRMED,
            AnswerOrigin.AGENT to AnswerStatus.PROPOSED,
        )
    }

    @Test
    fun `an unknown confidence counts as think-so`() = runTest {
        val saved = slot<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        tools.run(call("record_answer", "answer" to "A", "confidence" to "absolutely"), context)

        assertThat(saved.captured.confidence).isEqualTo(AnswerConfidence.THINK_SO)
    }

    @Test
    fun `an empty answer is refused and nothing is stored`() = runTest {
        val result = tools.run(call("record_answer", "answer" to "  "), context)

        assertThat(result).contains("error")
        verify(exactly = 0) { answers.save(any()) }
    }

    @Test
    fun `progress lists the probes still open`() = runTest {
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns listOf(answer("src/Retry.kt:12"))
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns
            listOf(issuedProbe(1), issuedProbe(2, line = 40))

        val result = tools.run(call("interview_progress"), context)

        assertThat(result).contains("\"recorded\":1", "\"probesHandedOut\":2", "\"id\":\"P2\"")
        assertThat(result.substringAfter("openProbes")).doesNotContain("\"id\":\"P1\"")
    }
}
