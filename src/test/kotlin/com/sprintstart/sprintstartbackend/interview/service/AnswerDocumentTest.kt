package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class AnswerDocumentTest {
    private val project = ProjectId(UUID.randomUUID())

    private fun answer(
        probeRef: String? = "src/main/Retry.kt:12",
        link: String? = "https://example.test/Retry.kt#L12",
    ) =
        InterviewAnswer(
            id = UUID.randomUUID(),
            sessionId = UUID.randomUUID(),
            probeRef = probeRef,
            question = "Why is the limit 7?",
            answer = "The provider allows seven calls a minute",
            confidence = AnswerConfidence.THINK_SO,
            link = link,
            recordedAt = Instant.parse("2026-12-14T09:00:00Z"),
        )

    @Test
    fun `the document is searchable by who said it, where, and what was asked and answered`() {
        val given = answer()

        val document = answerDocument(given, "Mara Keller", project)

        assertThat(document.content).contains(
            "exit interview of Mara Keller",
            "src/main/Retry.kt:12",
            "https://example.test/Retry.kt#L12",
            "Why is the limit 7?",
            "The provider allows seven calls a minute",
            "think so",
        )
    }

    @Test
    fun `the answer's own id is the document's id, so a changed answer takes the place of the old one`() {
        val given = answer()

        assertThat(answerDocument(given, "Mara Keller", project).answer.value).isEqualTo(given.id)
        assertThat(answerDocument(given, "Mara Keller", project).project).isEqualTo(project)
    }

    @Test
    fun `the file name names the line and holds no path separator`() {
        val document = answerDocument(answer(), "Mara Keller", project)

        assertThat(document.filename).isEqualTo("exit-interview-Retry-kt-12.md")
    }

    @Test
    fun `an answer that is about no line is still a document`() {
        val document = answerDocument(answer(probeRef = null, link = null), "Mara Keller", project)

        assertThat(document.filename).isEqualTo("exit-interview-general.md")
        assertThat(document.content).doesNotContain("Place in the code")
    }

    @Test
    fun `a citation of the answer is titled by the line and links to it`() {
        val document = answerDocument(answer(), "Mara Keller", project)

        assertThat(document.title).isEqualTo("Exit interview: src/main/Retry.kt:12")
        assertThat(document.sourceUrl).isEqualTo("https://example.test/Retry.kt#L12")
    }

    @Test
    fun `an answer about no line is titled as general knowledge and has no link`() {
        val document = answerDocument(answer(probeRef = null, link = null), "Mara Keller", project)

        assertThat(document.title).isEqualTo("Exit interview: general knowledge")
        assertThat(document.sourceUrl).isNull()
    }
}
