package com.sprintstart.sprintstartbackend.ingestion.external.model.dto

/**
 * The text of one repository file as the last ingestion read it.
 *
 * @property repository The repository key the file belongs to, e.g. `github:acme/payments`.
 * @property path The path inside the repository.
 * @property content The file's text at the revision that was ingested.
 * @property sourceUrl Where the file lives on its host, pinned to that revision, when the connector knows.
 */
data class IngestedFileText(
    val repository: String,
    val path: String,
    val content: String,
    val sourceUrl: String?,
)
