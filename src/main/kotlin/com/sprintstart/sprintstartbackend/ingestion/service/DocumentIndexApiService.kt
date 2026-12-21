package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.ArtifactIngestionClient
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import org.springframework.stereotype.Service
import java.io.IOException

/** Puts free-standing documents into a project's corpus through the AI service. */
@Service
internal class DocumentIndexApiService(
    private val client: ArtifactIngestionClient,
) : DocumentIndexApi {
    override suspend fun index(id: DocumentId, filename: String, content: String, project: ProjectId) {
        try {
            client.indexDocument(DocumentAiIngestRequest(id.value, filename, content, listOf(project.value.toString())))
        } catch (e: IngestionResponseException) {
            throw DocumentIndexException(e.message ?: "The AI service refused the document", e)
        } catch (e: IOException) {
            throw DocumentIndexException("The AI service could not be reached: ${e.message}", e)
        }
    }
}
