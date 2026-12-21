package com.sprintstart.sprintstartbackend.interview.model.response

import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The map of who knows what together, for a manager.
 *
 * @property unlinkedIdentities Identities in the evidence that carry knowledge but belong to no member; their
 *           knowledge is not on the map until a manager links them.
 */
data class TeamMapResponse(
    val asOf: Instant,
    val nodes: List<TeamMapNodeResponse>,
    val edges: List<TeamMapEdgeResponse>,
    val unlinkedIdentities: Int,
)

/**
 * One person on the map.
 *
 * @property kind `member` today; `contact` is reserved for people outside the team.
 * @property role The member's roles on the project, comma separated; `null` when they hold none.
 * @property files How many files the member knows.
 * @property soleKnowerFiles How many of those nobody else knows.
 * @property departure Set when the member is marked as leaving.
 */
data class TeamMapNodeResponse(
    val id: UUID,
    val kind: String,
    val name: String,
    val role: String?,
    val files: Int,
    val soleKnowerFiles: Int,
    val departure: TeamMapDepartureResponse?,
)

/** The departure of a node. */
data class TeamMapDepartureResponse(
    val id: UUID,
    val lastDay: LocalDate,
    val daysLeft: Long,
    val step: DepartureStep,
)

/**
 * Two people who know the same files.
 *
 * @property strength 0 to 1 relative to the strongest link of this map.
 * @property sharedFiles In how many files both carry knowledge.
 */
data class TeamMapEdgeResponse(
    val a: UUID,
    val b: UUID,
    val strength: Double,
    val sharedFiles: Int,
)
