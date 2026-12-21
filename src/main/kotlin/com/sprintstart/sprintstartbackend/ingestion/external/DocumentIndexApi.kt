package com.sprintstart.sprintstartbackend.ingestion.external

import com.sprintstart.sprintstartbackend.shared.ids.ProjectId

/** The stable identity of an indexed document; indexing the same one again replaces the document. */
@JvmInline
value class DocumentId(
    val value: String,
)

/**
 * Exported ingestion-module API for putting a free-standing text document into a project's corpus.
 *
 * For knowledge that does not come from a connected source, such as what a leaver confirmed in an exit interview.
 * Once indexed, the document is found by everything that reads the project's corpus.
 */
interface DocumentIndexApi {
    /**
     * Indexes [content] as the document [id] of [project], replacing what was indexed under that id.
     *
     * @param filename Names the document in citations; it holds no path separator.
     * @throws DocumentIndexException if the AI service refused it or could not be reached.
     */
    suspend fun index(id: DocumentId, filename: String, content: String, project: ProjectId)
}

/** A document could not be indexed. */
class DocumentIndexException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
