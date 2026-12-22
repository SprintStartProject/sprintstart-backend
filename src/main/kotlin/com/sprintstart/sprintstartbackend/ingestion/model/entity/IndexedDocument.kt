package com.sprintstart.sprintstartbackend.ingestion.model.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import java.time.Instant
import java.util.UUID

/**
 * A free-standing document that was put into a project's corpus, keyed by the id it is indexed under.
 *
 * The AI service keeps the text; this keeps what a citation of it shows, because such a document is no
 * upload and no connector artifact for the backend to name it by.
 */
@Entity
class IndexedDocument(
    @Id
    val id: UUID,
    @Column(name = "project_id", nullable = false)
    var projectId: UUID,
    @Column(length = 512, nullable = false)
    var title: String,
    @Column(name = "source_url", length = 2048)
    var sourceUrl: String?,
    @Column(name = "indexed_at", nullable = false)
    var indexedAt: Instant,
)
