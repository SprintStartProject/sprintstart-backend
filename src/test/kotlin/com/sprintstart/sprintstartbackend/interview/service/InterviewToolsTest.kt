package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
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
    private val tools = InterviewTools(evidence, answers, Clock.fixed(now, ZoneOffset.UTC))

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
        )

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

    @Test
    fun `the probe tool leaves out what the leaver already answered`() = runTest {
        val other = probe.copy(id = "src/Retry.kt:30", line = 30)
        coEvery { evidence.knowledgeProbes(context.project, context.leaver, emptyList(), 40) } returns
            listOf(probe, other)
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns listOf(answer("src/Retry.kt:12"))

        val result = tools.run(call("knowledge_probes"), context)

        assertThat(result).contains("src/Retry.kt:30").doesNotContain("src/Retry.kt:12")
    }

    @Test
    fun `the records check asks about the file of the probe`() = runTest {
        val asked = slot<List<RecordsQuestion>>()
        coEvery { evidence.checkRecords(context.project, capture(asked)) } returns
            listOf(RecordsVerdict("answered", "In the runbook", listOf("docs/runbook.md")))

        val result = tools.run(call("check_records", "question" to "Why 7?", "probe_id" to "src/Retry.kt:12"), context)

        assertThat(asked.captured.single().path).isEqualTo("src/Retry.kt")
        assertThat(result).contains("answered", "In the runbook", "docs/runbook.md")
    }

    @Test
    fun `a record keeps the answer, the confidence and the probe's own link`() = runTest {
        val saved = slot<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        tools.run(
            call(
                "record_answer",
                "question" to "Why 7?",
                "answer" to "The provider allows seven",
                "confidence" to "sure",
                "probe_id" to "src/Retry.kt:12",
                "link" to probe.link!!,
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
    fun `a link that is not the probe's is dropped, and so is one without a probe`() = runTest {
        val saved = mutableListOf<InterviewAnswer>()
        every { answers.save(capture(saved)) } answers { withId(firstArg()) }

        tools.run(
            call(
                "record_answer",
                "answer" to "A",
                "probe_id" to "src/Retry.kt:12",
                "link" to "https://evil.example/x#L12",
            ),
            context,
        )
        tools.run(call("record_answer", "answer" to "B", "link" to probe.link!!), context)

        assertThat(saved.map { it.link }).containsExactly(null, null)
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
    fun `progress counts what was recorded in this session`() = runTest {
        every { answers.findAllBySessionIdOrderByRecordedAtAsc(session) } returns listOf(answer("a.kt:1"), answer(null))

        val result = tools.run(call("interview_progress"), context)

        assertThat(result).contains("\"recorded\":2", "a.kt:1", "Why?")
    }
}
