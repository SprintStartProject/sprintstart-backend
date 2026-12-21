package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.ArtifactIngestionClient
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.DocumentAiIngestResponse
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.UUID
import kotlin.test.assertFailsWith

class DocumentIndexApiServiceTest {
    private val client = mockk<ArtifactIngestionClient>()
    private val service = DocumentIndexApiService(client)
    private val project = UUID.randomUUID()

    @Test
    fun `a document goes to the corpus of its one project`() = runTest {
        coEvery { client.indexDocument(any()) } returns DocumentAiIngestResponse(1)

        service.index(DocumentId("doc-1"), "note.md", "# Note", ProjectId(project))

        coVerify {
            client.indexDocument(
                DocumentAiIngestRequest("doc-1", "note.md", "# Note", listOf(project.toString())),
            )
        }
    }

    @Test
    fun `a refusal of the AI service reaches the caller as a failure to index, with the refusal as cause`() = runTest {
        val refusal = IngestionResponseException("Failed to index the document (HTTP 503): down")
        coEvery { client.indexDocument(any()) } throws refusal

        val error =
            assertFailsWith<DocumentIndexException> {
                service.index(
                    DocumentId("doc-1"),
                    "note.md",
                    "# Note",
                    ProjectId(project),
                )
            }

        assertThat(error.message).isEqualTo("Failed to index the document (HTTP 503): down")
        assertThat(error.cause).isSameAs(refusal)
    }

    @Test
    fun `an AI service that cannot be reached is a failure to index too`() = runTest {
        coEvery { client.indexDocument(any()) } throws IOException("connection refused")

        val error =
            assertFailsWith<DocumentIndexException> {
                service.index(
                    DocumentId("doc-1"),
                    "note.md",
                    "# Note",
                    ProjectId(project),
                )
            }

        assertThat(error.message).isEqualTo("The AI service could not be reached: connection refused")
    }
}
