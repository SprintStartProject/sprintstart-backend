package com.sprintstart.sprintstartbackend.interview.model.entity

import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * Something the leaver said and confirmed, kept for the people who take over.
 *
 * @property probeRef The place in the code the question was about, as `path:line`, when it was about one.
 * @property question The question as it was asked.
 * @property answer The answer in the leaver's own words; the leaver may reword an answer their agent gave.
 * @property link The place at its revision, when the question had a probe with one.
 * @property origin Whether the leaver or the leaver's agent said it.
 * @property status Whether the leaver stands behind it. Only a confirmed answer counts as knowledge taken.
 */
@Entity
@Table(name = "interview_answer", indexes = [Index(name = "idx_interview_answer_session", columnList = "session_id")])
class InterviewAnswer(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "session_id", nullable = false)
    val sessionId: UUID,
    @Column(name = "probe_ref", length = 1024)
    val probeRef: String?,
    @Column(nullable = false, columnDefinition = "TEXT")
    val question: String,
    @Column(nullable = false, columnDefinition = "TEXT")
    var answer: String,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val confidence: AnswerConfidence,
    @Column(length = 2048)
    val link: String?,
    @Column(name = "recorded_at", nullable = false)
    val recordedAt: Instant,
) {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(16) NOT NULL DEFAULT 'LEAVER'")
    var origin: AnswerOrigin = AnswerOrigin.LEAVER

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(16) NOT NULL DEFAULT 'CONFIRMED'")
    var status: AnswerStatus = AnswerStatus.CONFIRMED
}
