package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.LineState
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class KnowledgeLinesTest {
    private val session = UUID.randomUUID()
    private val now = Instant.parse("2026-12-14T09:00:00Z")

    private fun probe(number: Int, path: String, line: Int, sitting: UUID = session) =
        IssuedProbe(
            sessionId = sitting,
            number = number,
            path = path,
            line = line,
            excerpt = "val x = $line",
            reason = "why",
            link = "https://git.example/$path#L$line",
        )

    private fun answer(
        place: String?,
        text: String,
        confidence: AnswerConfidence = AnswerConfidence.SURE,
        status: AnswerStatus = AnswerStatus.CONFIRMED,
    ) = InterviewAnswer(
        sessionId = session,
        probeRef = place,
        question = "Why?",
        answer = text,
        confidence = confidence,
        link = place?.let { "https://git.example/$it" },
        recordedAt = now,
    ).apply { this.status = status }

    @Test
    fun `a line nobody answered is open and says where it is`() {
        val lines = knowledgeLines(listOf(probe(1, "a/Job.kt", 88)), emptyList())

        with(lines.single()) {
            assertThat(place).isEqualTo("a/Job.kt:88")
            assertThat(excerpt).isEqualTo("val x = 88")
            assertThat(link).isEqualTo("https://git.example/a/Job.kt#L88")
            assertThat(answer).isNull()
            assertThat(confidence).isNull()
        }
    }

    @Test
    fun `an answered line carries the answer and how sure the leaver was`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88)),
            listOf(answer("a/Job.kt:88", "The provider limit", AnswerConfidence.THINK_SO)),
        )

        with(lines.single()) {
            assertThat(answer).isEqualTo("The provider limit")
            assertThat(confidence).isEqualTo("think-so")
            assertThat(excerpt).isEqualTo("val x = 88")
            assertThat(link).isEqualTo("https://git.example/a/Job.kt#L88")
        }
    }

    @Test
    fun `a line asked about in two sittings is one line, answered by the latest answer`() {
        val later = UUID.randomUUID()
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88), probe(3, "a/Job.kt", 88, later)),
            listOf(answer("a/Job.kt:88", "first"), answer("a/Job.kt:88", "second")),
        )

        assertThat(lines.map { it.answer }).containsExactly("second")
    }

    @Test
    fun `an answer about a line the agent was never handed is a line of its own`() {
        val lines = knowledgeLines(listOf(probe(1, "a/Job.kt", 88)), listOf(answer("b/Other.kt:5", "Known")))

        assertThat(lines.map { it.place }).containsExactly("a/Job.kt:88", "b/Other.kt:5")
        assertThat(lines.map { it.answer }).containsExactly(null, "Known")
    }

    @Test
    fun `what is not about a line comes last and has no place`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88)),
            listOf(answer(null, "Call the bank on the 1st"), answer("a/Job.kt:88", "Limit")),
        )

        assertThat(lines.map { it.place }).containsExactly("a/Job.kt:88", null)
        assertThat(lines.last().answer).isEqualTo("Call the bank on the 1st")
        assertThat(lines.last().link).isNull()
    }

    @Test
    fun `without probes or answers there is nothing`() {
        assertThat(knowledgeLines(emptyList(), emptyList())).isEmpty()
    }

    @Test
    fun `an open line is open and a confirmed answer is confirmed`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88), probe(2, "a/Pay.kt", 5)),
            listOf(answer("a/Job.kt:88", "The provider limit")),
        )

        assertThat(lines.map { it.state }).containsExactly(LineState.CONFIRMED, LineState.OPEN)
    }

    @Test
    fun `an answer the agent proposed shows as proposed with its answer`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88)),
            listOf(answer("a/Job.kt:88", "Seen in my notes", status = AnswerStatus.PROPOSED)),
        )

        with(lines.single()) {
            assertThat(state).isEqualTo(LineState.PROPOSED)
            assertThat(answer).isEqualTo("Seen in my notes")
        }
    }

    @Test
    fun `a confirmed answer stands for the line over a later proposed one`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88)),
            listOf(
                answer("a/Job.kt:88", "Said by the leaver"),
                answer("a/Job.kt:88", "Said by the agent", status = AnswerStatus.PROPOSED),
            ),
        )

        with(lines.single()) {
            assertThat(state).isEqualTo(LineState.CONFIRMED)
            assertThat(answer).isEqualTo("Said by the leaver")
        }
    }

    @Test
    fun `a rejected answer leaves the line open`() {
        val lines = knowledgeLines(
            listOf(probe(1, "a/Job.kt", 88)),
            listOf(answer("a/Job.kt:88", "Wrong", status = AnswerStatus.REJECTED)),
        )

        assertThat(lines.single().state).isEqualTo(LineState.OPEN)
        assertThat(lines.single().answer).isNull()
    }

    @Test
    fun `a rejected answer about nothing in particular is not a line`() {
        val lines = knowledgeLines(emptyList(), listOf(answer(null, "Wrong", status = AnswerStatus.REJECTED)))

        assertThat(lines).isEmpty()
    }
}
