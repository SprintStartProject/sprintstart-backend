package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.ExternalContact
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface ExternalContactRepository : JpaRepository<ExternalContact, UUID> {
    /** A project's contacts, by name. */
    fun findAllByProjectIdOrderByNameAscIdAsc(projectId: UUID): List<ExternalContact>

    /** One contact, only when it belongs to the project. */
    fun findByIdAndProjectId(id: UUID, projectId: UUID): ExternalContact?
}
