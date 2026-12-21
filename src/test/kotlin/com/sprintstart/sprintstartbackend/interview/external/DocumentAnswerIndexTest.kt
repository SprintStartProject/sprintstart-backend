package com.sprintstart.sprintstartbackend.interview.external

import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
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
    private val project = UUID.randomUUID()
    private val document =
        AnswerDocument("answer-1", "exit-interview-Retry-kt-12.md", "# Exit interview", ProjectId(project))

    @Test
    fun `an answer is indexed as a document of its project`() = runTest {
        index.index(document)

        coVerify {
            api.index(
                DocumentId("answer-1"),
                "exit-interview-Retry-kt-12.md",
                "# Exit interview",
                ProjectId(project),
            )
        }
    }

    @Test
    fun `a corpus that fails is reported as an answer that could not be indexed`() = runTest {
        val failure = DocumentIndexException("down")
        coEvery { api.index(any(), any(), any(), any()) } throws failure

        val error = assertFailsWith<AnswerIndexException> { index.index(document) }

        assertThat(error.message).isEqualTo("down")
        assertThat(error.cause).isSameAs(failure)
    }
}
