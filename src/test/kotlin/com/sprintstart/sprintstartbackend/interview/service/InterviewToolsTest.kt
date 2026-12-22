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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class InterviewToolsTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val session = UUID.randomUUID()
    private val context =
        InterviewToolContext(ProjectId(UUID.randomUUID()), UserId(UUID.randomUUID()), InterviewSessionId(session))
    private val evidence = mockk<InterviewEvidenceApi>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val issued = mockk<IssuedProbeRepository>()
    private val events = mockk<ApplicationEventPublisher>(relaxed = true)
    private val tools =
        InterviewTools(evidence, answers, InterviewProbeBook(issued), Clock.fixed(now, ZoneOffset.UTC), events)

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
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns emptyList()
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
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns emptyList()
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
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns emptyList()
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

    private fun earlier(ref: String, origin: AnswerOrigin, status: AnswerStatus) =
        answer(ref).also {
            it.origin = origin
            it.status = status
        }

    private suspend fun recordP1(text: String, byAgent: Boolean) {
        val who = if (byAgent) context.copy(origin = AnswerOrigin.AGENT) else context
        tools.run(
            call("record_answer", "question" to "Why 7?", "answer" to text, "confidence" to "sure", "probe_id" to "P1"),
            who,
        )
    }

    private fun stubRecording(vararg existing: InterviewAnswer): MutableList<InterviewAnswer> {
        every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns listOf(issuedProbe(1))
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns existing.toList()
        val saved = mutableListOf<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }
        return saved
    }

    @Test
    fun `recording a probe the leaver already answered replaces that answer instead of adding another`() = runTest {
        val before = earlier("src/Retry.kt:12", AnswerOrigin.LEAVER, AnswerStatus.CONFIRMED)
        val saved = stubRecording(before)

        recordP1("A better answer", byAgent = false)

        assertThat(saved).hasSize(1)
        assertThat(saved.single().id).isEqualTo(before.id)
        assertThat(saved.single().answer).isEqualTo("A better answer")
        assertThat(saved.single().status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `an agent's second proposal for a probe replaces its first proposal`() = runTest {
        val before = earlier("src/Retry.kt:12", AnswerOrigin.AGENT, AnswerStatus.PROPOSED)
        val saved = stubRecording(before)

        recordP1("Reworded proposal", byAgent = true)

        assertThat(saved.single().id).isEqualTo(before.id)
        assertThat(saved.single().answer).isEqualTo("Reworded proposal")
        assertThat(saved.single().status).isEqualTo(AnswerStatus.PROPOSED)
        assertThat(saved.single().origin).isEqualTo(AnswerOrigin.AGENT)
    }

    @Test
    fun `an agent's proposal for a probe the leaver already confirmed is not stored`() = runTest {
        val confirmed = earlier("src/Retry.kt:12", AnswerOrigin.LEAVER, AnswerStatus.CONFIRMED)
        val saved = stubRecording(confirmed)

        val proposal = call(
            "record_answer",
            "question" to "Why 7?",
            "answer" to "A new proposal",
            "confidence" to "sure",
            "probe_id" to "P1",
        )
        val result = tools.run(proposal, context.copy(origin = AnswerOrigin.AGENT))

        assertThat(saved).isEmpty()
        assertThat(result.toString()).contains("\"recorded\":false", "alreadyConfirmed")
    }

    @Test
    fun `a proposal the leaver confirmed stays the only answer even when the agent proposes again`() = runTest {
        val confirmed = earlier("src/Retry.kt:12", AnswerOrigin.AGENT, AnswerStatus.CONFIRMED)
        val saved = stubRecording(confirmed)

        recordP1("A new proposal", byAgent = true)

        assertThat(saved).isEmpty()
    }

    @Test
    fun `the leaver can still correct an answer they confirmed`() = runTest {
        val saved = stubRecording(earlier("src/Retry.kt:12", AnswerOrigin.LEAVER, AnswerStatus.CONFIRMED))

        recordP1("A corrected answer", byAgent = false)

        assertThat(saved.single().status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `the leaver's own answer replaces a proposal of their agent that they confirmed`() = runTest {
        val confirmed = earlier("src/Retry.kt:12", AnswerOrigin.AGENT, AnswerStatus.CONFIRMED)
        val saved = stubRecording(confirmed)

        recordP1("In my own words", byAgent = false)

        assertThat(saved.single().id).isEqualTo(confirmed.id)
        assertThat(saved.single().origin).isEqualTo(AnswerOrigin.LEAVER)
        assertThat(saved.single().status).isEqualTo(AnswerStatus.CONFIRMED)
    }

    @Test
    fun `two proposals for one probe at the same moment end up as one answer`() {
        every { issued.findBySessionIdAndNumber(session, 1) } returns issuedProbe(1)
        every { issued.findAllBySessionIdOrderByNumberAsc(session) } returns listOf(issuedProbe(1))
        val stored = CopyOnWriteArrayList<InterviewAnswer>()
        val secondRead = CountDownLatch(1)
        val reads = AtomicInteger()
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } answers {
            if (reads.incrementAndGet() == 2) secondRead.countDown()
            stored.toList()
        }
        every { answers.save(any()) } answers {
            secondRead.await(1, TimeUnit.SECONDS)
            firstArg<InterviewAnswer>().let { given -> if (given.id == null) withId(given) else given }.also { saved ->
                stored.removeIf { it.id == saved.id }
                stored += saved
            }
        }

        runBlocking {
            listOf("First", "Second")
                .map { text -> async(Dispatchers.Default) { recordP1(text, byAgent = true) } }
                .awaitAll()
        }

        assertThat(stored).hasSize(1)
    }

    @Test
    fun `an answer the leaver gives is confirmed and announced for the corpus`() = runTest {
        stubRecording()

        recordP1("Seven", byAgent = false)

        verify(exactly = 1) { events.publishEvent(match<Any> { it is AnswerConfirmed }) }
    }

    @Test
    fun `an answer of the leaver's agent is only proposed and not announced`() = runTest {
        stubRecording()

        recordP1("Seven", byAgent = true)

        verify(exactly = 0) { events.publishEvent(any<Any>()) }
    }

    @Test
    fun `a rejected answer does not stop the probe from being answered again`() = runTest {
        val saved = stubRecording(earlier("src/Retry.kt:12", AnswerOrigin.AGENT, AnswerStatus.REJECTED))

        recordP1("Another try", byAgent = true)

        assertThat(saved.single().id).isNull()
    }

    @Test
    fun `an answer to another probe is kept as its own`() = runTest {
        val saved = stubRecording(earlier("src/Export.kt:30", AnswerOrigin.LEAVER, AnswerStatus.CONFIRMED))

        recordP1("About the retry", byAgent = false)

        assertThat(saved.single().id).isNull()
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
