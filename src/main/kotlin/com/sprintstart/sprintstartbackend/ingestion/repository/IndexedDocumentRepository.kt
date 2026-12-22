package com.sprintstart.sprintstartbackend.ingestion.repository

import com.sprintstart.sprintstartbackend.ingestion.model.entity.IndexedDocument
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface IndexedDocumentRepository : JpaRepository<IndexedDocument, UUID>
