package com.sprintstart.sprintstartbackend.ingestion

import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.AiArtifactSummaryRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.ArtifactProjectsAiSyncRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.RunArtifactsAiSyncRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.AiArtifactSummaryStreamMessage
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.ArtifactIngestStatusAiResponse
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.ArtifactProjectsAiSyncResponse
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.DocumentAiIngestResponse
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.ProjectMembershipsDeletedAiResponse
import com.sprintstart.sprintstartbackend.ingestion.model.dto.response.RunArtifactsIngestResponse
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.ArtifactSummaryAiException
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.shared.config.ApplicationConfig
import com.sprintstart.sprintstartbackend.shared.web.WebClient
import com.sprintstart.sprintstartbackend.shared.web.WebClientException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.net.URI
import java.time.Duration
import java.util.UUID

/**
 * HTTP wrapper for the AI artifact ingestion endpoint.
 *
 * Responsibilities:
 * - Build URIs from the configured base URL
 * - Send the batched ingest/deindex request to AI
 *
 * Not responsible for:
 * - Any HTTP mechanics (that's [WebClient])
 * - Any business logic (that's the service layer above)
 */
@Component
class ArtifactIngestionClient(
    private val webClient: WebClient,
    private val applicationConfig: ApplicationConfig,
) {
    /**
     * Sends a batched artifact sync request to the AI ingestion service.
     *
     * @param body The artifacts to ingest and artifact ids to remove from the AI index.
     * @return The AI ingestion result for the synchronized artifacts.
     * @throws IngestionResponseException when the AI service returns a non-successful HTTP response.
     */
    suspend fun ingest(
        body: RunArtifactsAiSyncRequest,
    ): RunArtifactsIngestResponse =
        try {
            webClient
                .post()
                .uri(uri("/api/v1/ingest/sync"))
                .body(body)
                .sync()
                .perform<RunArtifactsIngestResponse>()
        } catch (@Suppress("SwallowedException") e: WebClientException) {
            throw IngestionResponseException("Failed to ingest artifact (HTTP ${e.statusCode}): ${e.body}")
        }

    /**
     * Indexes one free-standing document, outside the connector pipeline.
     *
     * @param body The document, its id and the projects that may retrieve it.
     * @throws IngestionResponseException when the AI service returns a non-successful HTTP response.
     */
    suspend fun indexDocument(body: DocumentAiIngestRequest): DocumentAiIngestResponse =
        try {
            webClient
                .post()
                .uri(uri("/api/v1/ingest"))
                .body(body)
                .sync()
                .perform<DocumentAiIngestResponse>()
        } catch (e: WebClientException) {
            throw IngestionResponseException("Failed to index the document (HTTP ${e.statusCode}): ${e.body}", e)
        }

    /**
     * Rewrites the project membership of already-indexed artifacts.
     *
     * Used when a source is linked to or unlinked from a project: no content is re-sent and nothing
     * is re-embedded, only the membership the AI service filters retrieval on.
     *
     * @param body The resulting membership of every artifact of the affected source.
     * @return The AI service's per-artifact result.
     * @throws IngestionResponseException when the AI service returns a non-successful HTTP response.
     */
    suspend fun syncProjectMemberships(
        body: ArtifactProjectsAiSyncRequest,
    ): ArtifactProjectsAiSyncResponse =
        try {
            webClient
                .post()
                .uri(uri("/api/v1/artifacts/projects/sync"))
                .body(body)
                .sync()
                .perform<ArtifactProjectsAiSyncResponse>()
        } catch (@Suppress("SwallowedException") e: WebClientException) {
            throw IngestionResponseException(
                "Failed to sync project memberships (HTTP ${e.statusCode}): ${e.body}",
            )
        }

    /**
     * Drops a deleted project from every indexed chunk that carries it.
     *
     * @param projectId The project that was deleted.
     * @return How much of the index was rewritten.
     * @throws IngestionResponseException when the AI service returns a non-successful HTTP response.
     */
    suspend fun deleteProjectMemberships(projectId: UUID): ProjectMembershipsDeletedAiResponse =
        try {
            webClient
                .delete()
                .uri(uri("/api/v1/projects/$projectId/memberships"))
                .sync()
                .perform<ProjectMembershipsDeletedAiResponse>()
        } catch (@Suppress("SwallowedException") e: WebClientException) {
            throw IngestionResponseException(
                "Failed to purge project memberships (HTTP ${e.statusCode}): ${e.body}",
            )
        }

    /**
     * Reads the AI index state of artifacts. Read-only on the AI side.
     *
     * Bounded by [INGEST_STATUS_TIMEOUT]: the Knowledge Base asks on every page view, so a hung AI
     * service must cost the user a short wait, not a request that never returns. The shared
     * client only has a connect timeout.
     *
     * @param artifactIds Ids to look up (the AI accepts at most 100), sent as repeated
     *   `artifact_ids` query parameters.
     * @return One item per distinct requested id, in request order; `unknown` for ids without record.
     * @throws IngestionResponseException when the AI service returns a non-successful HTTP response.
     * @throws java.io.IOException when the AI service is unreachable or does not answer in time.
     * @throws kotlinx.serialization.SerializationException when the body has an unexpected shape.
     */
    suspend fun fetchIngestStatus(artifactIds: Collection<UUID>): ArtifactIngestStatusAiResponse {
        val query = artifactIds.joinToString("&") { "artifact_ids=$it" }
        return try {
            webClient
                .get()
                .uri(uri("/api/v1/ingest/status?$query"))
                .sync(timeout = INGEST_STATUS_TIMEOUT)
                .perform<ArtifactIngestStatusAiResponse>()
        } catch (@Suppress("SwallowedException") e: WebClientException) {
            throw IngestionResponseException("Failed to read ingest status (HTTP ${e.statusCode}): ${e.body}")
        }
    }

    /**
     * Opens an SSE stream for a summary of [artifactId].
     *
     * The returned [Flow] is cold; the connection is not opened until collection begins.
     *
     * Each emitted [AiArtifactSummaryStreamMessage] has already been filtered for type:
     * - `stage`, `token` and `citation` chunks pass through.
     * - `done` terminates the stream normally.
     * - `error` chunks terminate the stream with [ArtifactSummaryAiException].
     *
     * @throws ArtifactSummaryAiException if the AI service returns a non-2xx status at stream
     *   open, or if an `error` chunk arrives mid-stream.
     */
    fun summarizeStream(
        artifactId: UUID,
        request: AiArtifactSummaryRequest,
    ): Flow<AiArtifactSummaryStreamMessage> =
        webClient
            .post()
            .uri(uri("/api/v1/artifacts/$artifactId/summary"))
            .body(request)
            .stream()
            .perform<AiArtifactSummaryStreamMessage>()
            .catch { cause ->
                if (cause is WebClientException && cause.statusCode == 404) {
                    throw ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Artifact is still being indexed by the AI service",
                    )
                }
                throw cause
            }.map { chunk ->
                when (chunk.type) {
                    "error" -> throw ArtifactSummaryAiException("AI responded with error: ${chunk.message}")
                    else -> chunk // stage, token, citation — pass through
                }
            }

    private fun uri(path: String): URI = URI.create("${applicationConfig.ai.baseUrl}$path")

    companion object {
        /** Upper bound for one AI status lookup; the metadata read behind it is a keyed select. */
        val INGEST_STATUS_TIMEOUT: Duration = Duration.ofSeconds(3)
    }
}
