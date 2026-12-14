package com.sprintstart.sprintstartbackend.interview.repository

import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DepartureRepository : JpaRepository<Departure, UUID> {
    /** A project's departures, the soonest last day first. */
    fun findAllByProjectIdOrderByLastDayAscIdAsc(projectId: UUID): List<Departure>

    /** One member's departure from a project, if they were marked. */
    fun findByProjectIdAndMemberId(projectId: UUID, memberId: UUID): Departure?

    /** The departures of a member over all projects, the soonest last day first. */
    fun findAllByMemberIdOrderByLastDayAscIdAsc(memberId: UUID): List<Departure>

    /** One departure, only when it belongs to the project. */
    fun findByIdAndProjectId(id: UUID, projectId: UUID): Departure?
}
