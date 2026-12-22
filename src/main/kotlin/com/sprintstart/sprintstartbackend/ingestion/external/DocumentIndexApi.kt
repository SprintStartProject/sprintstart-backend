package com.sprintstart.sprintstartbackend.ingestion.external

import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import java.util.UUID

/** The stable identity of an indexed document; indexing the same one again replaces the document. */
@JvmInline
value class DocumentId(
    val value: UUID,
)

/**
 * A free-standing text document for a project's corpus.
 *
 * @property title Names the document where a citation shows it.
 * @property filename Names the document in the corpus; it holds no path separator.
 * @property sourceUrl Where a citation of the document leads, if anywhere.
 */
data class IndexableDocument(
    val id: DocumentId,
    val title: String,
    val filename: String,
    val content: String,
    val project: ProjectId,
    val sourceUrl: String? = null,
)

/** What a citation of an indexed document shows. */
data class IndexedDocumentInfo(
    val title: String,
    val sourceUrl: String?,
)

/**
 * Exported ingestion-module API for putting a free-standing text document into a project's corpus.
 *
 * For knowledge that does not come from a connected source, such as what a leaver confirmed in an exit interview.
 * Once indexed, the document is found by everything that reads the project's corpus, and a citation of it can be
 * named with [find].
 */
interface DocumentIndexApi {
    /**
     * Indexes [document], replacing what was indexed under its id, and remembers its title and link.
     *
     * @throws DocumentIndexException if the AI service refused it or could not be reached; nothing is remembered then.
     */
    suspend fun index(document: IndexableDocument)

    /** What a citation of the document [id] shows, or null if no such document was ever indexed. */
    fun find(id: DocumentId): IndexedDocumentInfo?
}

/** A document could not be indexed. */
class DocumentIndexException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
