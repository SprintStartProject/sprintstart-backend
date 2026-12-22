package com.sprintstart.sprintstartbackend.interview.external

import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.external.IndexableDocument
import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.service.AnswerDocument
import com.sprintstart.sprintstartbackend.interview.service.AnswerIndexException
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertFailsWith

class DocumentAnswerIndexTest {
    private val api = mockk<DocumentIndexApi>(relaxed = true)
    private val index = DocumentAnswerIndex(api)
    private val project = ProjectId(UUID.randomUUID())
    private val answerId = UUID.randomUUID()
    private val document = AnswerDocument(
        answer = InterviewAnswerId(answerId),
        title = "Exit interview: Retry.kt:12",
        sourceUrl = "https://example.test/Retry.kt#L12",
        filename = "exit-interview-Retry-kt-12.md",
        content = "# Exit interview",
        project = project,
    )

    @Test
    fun `an answer is indexed as a document of its project, titled and linked for citations`() = runTest {
        index.index(document)

        coVerify {
            api.index(
                IndexableDocument(
                    id = DocumentId(answerId),
                    title = "Exit interview: Retry.kt:12",
                    filename = "exit-interview-Retry-kt-12.md",
                    content = "# Exit interview",
                    project = project,
                    sourceUrl = "https://example.test/Retry.kt#L12",
                ),
            )
        }
    }

    @Test
    fun `a corpus that fails is reported as an answer that could not be indexed`() = runTest {
        val failure = DocumentIndexException("down")
        coEvery { api.index(any()) } throws failure

        val error = assertFailsWith<AnswerIndexException> { index.index(document) }

        assertThat(error.message).isEqualTo("down")
        assertThat(error.cause).isSameAs(failure)
    }
}
