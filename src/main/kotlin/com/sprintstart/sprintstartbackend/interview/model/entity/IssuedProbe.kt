package com.sprintstart.sprintstartbackend.interview.model.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.util.UUID

/**
 * A line of code the agent was handed to ask about, with the short id it is known by in the interview.
 *
 * The agent names a probe by [number] (`P1`, `P2`, ...) and never by file and line, so what an answer links to
 * is what the server handed out, not what the model remembers.
 *
 * @property number The probe's place among the session's probes, counted from 1.
 * @property link The line at the revision it was read, when the connector knows where the file lives.
 */
@Entity
@Table(
    name = "interview_probe",
    uniqueConstraints = [UniqueConstraint(name = "uq_interview_probe_number", columnNames = ["session_id", "number"])],
    indexes = [Index(name = "idx_interview_probe_session", columnList = "session_id")],
)
class IssuedProbe(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "session_id", nullable = false)
    val sessionId: UUID,
    @Column(nullable = false)
    val number: Int,
    @Column(nullable = false)
    val path: String,
    @Column(nullable = false)
    val line: Int,
    @Column(nullable = false, columnDefinition = "TEXT")
    val excerpt: String,
    @Column(nullable = false, columnDefinition = "TEXT")
    val reason: String,
    @Column(length = 2048)
    val link: String?,
) {
    /** The id the agent uses. */
    val ref: String get() = "P$number"

    /** Where the probe is, as a manager reads it. */
    val place: String get() = "$path:$line"
}
