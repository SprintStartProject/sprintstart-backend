package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.ArtifactIngestionClient
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.external.IndexableDocument
import com.sprintstart.sprintstartbackend.ingestion.external.IndexedDocumentInfo
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.entity.IndexedDocument
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.ingestion.repository.IndexedDocumentRepository
import org.springframework.stereotype.Service
import java.io.IOException
import java.time.Clock

/** Puts free-standing documents into a project's corpus through the AI service, and remembers what names them. */
@Service
internal class DocumentIndexApiService(
    private val client: ArtifactIngestionClient,
    private val documents: IndexedDocumentRepository,
    private val clock: Clock,
) : DocumentIndexApi {
    override suspend fun index(document: IndexableDocument) {
        try {
            client.indexDocument(
                DocumentAiIngestRequest(
                    document.id.value.toString(),
                    document.filename,
                    document.content,
                    listOf(document.project.value.toString()),
                ),
            )
        } catch (e: IngestionResponseException) {
            throw DocumentIndexException(e.message ?: "The AI service refused the document", e)
        } catch (e: IOException) {
            throw DocumentIndexException("The AI service could not be reached: ${e.message}", e)
        }
        remember(document)
    }

    override fun find(id: DocumentId): IndexedDocumentInfo? =
        documents.findById(id.value).map { IndexedDocumentInfo(it.title, it.sourceUrl) }.orElse(null)

    private fun remember(document: IndexableDocument) {
        val stored = documents.findById(document.id.value).orElse(null)
        if (stored == null) {
            documents.save(
                IndexedDocument(
                    id = document.id.value,
                    projectId = document.project.value,
                    title = document.title,
                    sourceUrl = document.sourceUrl,
                    indexedAt = clock.instant(),
                ),
            )
        } else {
            stored.projectId = document.project.value
            stored.title = document.title
            stored.sourceUrl = document.sourceUrl
            stored.indexedAt = clock.instant()
            documents.save(stored)
        }
    }
}
