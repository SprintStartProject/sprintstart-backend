package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.ArtifactIngestionClient
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.external.IndexableDocument
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.DocumentAiIngestResponse
import com.sprintstart.sprintstartbackend.ingestion.model.entity.IndexedDocument
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.ingestion.repository.IndexedDocumentRepository
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID
import kotlin.test.assertFailsWith

class DocumentIndexApiServiceTest {
    private val client = mockk<ArtifactIngestionClient>()
    private val documents = mockk<IndexedDocumentRepository>(relaxed = true)
    private val now = Instant.parse("2026-12-22T10:00:00Z")
    private val service = DocumentIndexApiService(client, documents, Clock.fixed(now, ZoneOffset.UTC))
    private val project = UUID.randomUUID()
    private val id = UUID.randomUUID()
    private val note = IndexableDocument(
        id = DocumentId(id),
        title = "Exit interview: Retry.kt:12",
        filename = "note.md",
        content = "# Note",
        project = ProjectId(project),
        sourceUrl = "https://git.example/Retry.kt#L12",
    )

    @Test
    fun `a document goes to the corpus of its one project`() = runTest {
        coEvery { client.indexDocument(any()) } returns DocumentAiIngestResponse(1)
        every { documents.findById(id) } returns Optional.empty()
        every { documents.save(any()) } answers { firstArg() }

        service.index(note)

        coVerify {
            client.indexDocument(
                DocumentAiIngestRequest(id.toString(), "note.md", "# Note", listOf(project.toString())),
            )
        }
    }

    @Test
    fun `an indexed document is remembered with its title and link so a citation can name it`() = runTest {
        coEvery { client.indexDocument(any()) } returns DocumentAiIngestResponse(1)
        every { documents.findById(id) } returns Optional.empty()
        val saved = slot<IndexedDocument>()
        every { documents.save(capture(saved)) } answers { saved.captured }

        service.index(note)

        assertThat(saved.captured.id).isEqualTo(id)
        assertThat(saved.captured.projectId).isEqualTo(project)
        assertThat(saved.captured.title).isEqualTo("Exit interview: Retry.kt:12")
        assertThat(saved.captured.sourceUrl).isEqualTo("https://git.example/Retry.kt#L12")
        assertThat(saved.captured.indexedAt).isEqualTo(now)
    }

    @Test
    fun `indexing a document again updates what is remembered of it instead of adding a second row`() = runTest {
        coEvery { client.indexDocument(any()) } returns DocumentAiIngestResponse(1)
        val earlier = IndexedDocument(id, project, "Old title", null, now.minusSeconds(60))
        every { documents.findById(id) } returns Optional.of(earlier)
        every { documents.save(any()) } answers { firstArg() }

        service.index(note)

        verify { documents.save(match { it === earlier }) }
        assertThat(earlier.title).isEqualTo("Exit interview: Retry.kt:12")
        assertThat(earlier.sourceUrl).isEqualTo("https://git.example/Retry.kt#L12")
        assertThat(earlier.indexedAt).isEqualTo(now)
    }

    @Test
    fun `a document the AI service refused is not remembered, and the refusal is the cause`() = runTest {
        val refusal = IngestionResponseException("Failed to index the document (HTTP 503): down")
        coEvery { client.indexDocument(any()) } throws refusal

        val error = assertFailsWith<DocumentIndexException> { service.index(note) }

        assertThat(error.message).isEqualTo("Failed to index the document (HTTP 503): down")
        assertThat(error.cause).isSameAs(refusal)
        verify(exactly = 0) { documents.save(any()) }
    }

    @Test
    fun `an AI service that cannot be reached is a failure to index too, and nothing is remembered`() = runTest {
        coEvery { client.indexDocument(any()) } throws IOException("connection refused")

        val error = assertFailsWith<DocumentIndexException> { service.index(note) }

        assertThat(error.message).isEqualTo("The AI service could not be reached: connection refused")
        verify(exactly = 0) { documents.save(any()) }
    }

    @Test
    fun `a remembered document is found by its id`() {
        every { documents.findById(id) } returns
            Optional.of(IndexedDocument(id, project, "Exit interview: Retry.kt:12", "https://x", now))

        val found = service.find(DocumentId(id))

        assertThat(found?.title).isEqualTo("Exit interview: Retry.kt:12")
        assertThat(found?.sourceUrl).isEqualTo("https://x")
    }

    @Test
    fun `a document that was never indexed is not found`() {
        every { documents.findById(id) } returns Optional.empty()

        assertThat(service.find(DocumentId(id))).isNull()
    }
}
