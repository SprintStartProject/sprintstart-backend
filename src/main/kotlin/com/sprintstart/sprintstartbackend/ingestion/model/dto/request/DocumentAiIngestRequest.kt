package com.sprintstart.sprintstartbackend.ingestion.model.dto.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One free-standing document handed to the AI service for indexing.
 *
 * @property projectIds The projects that may retrieve it; retrieval is fail-closed on them, so a document sent
 * without any is invisible to every project.
 */
@Serializable
data class DocumentAiIngestRequest(
    @SerialName("artifact_id") val artifactId: String,
    val filename: String,
    val content: String,
    val projectIds: List<String>,
)
