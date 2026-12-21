package com.sprintstart.sprintstartbackend.ingestion.model.dto.response

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the AI service reports of an indexed document. */
@Serializable
data class DocumentAiIngestResponse(
    @SerialName("chunk_count") val chunkCount: Int = 0,
)
