package com.sprintstart.sprintstartbackend.interview.model.entity

import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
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
 * One message of an interview session, in the order it was said.
 *
 * @property ordinal The message's place in its session, counted from 0.
 */
@Entity
@Table(name = "interview_message", indexes = [Index(name = "idx_interview_message_session", columnList = "session_id")])
class InterviewMessage(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    val id: UUID? = null,
    @Column(name = "session_id", nullable = false)
    val sessionId: UUID,
    @Column(nullable = false)
    val ordinal: Int,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val role: MessageRole,
    @Column(nullable = false, columnDefinition = "TEXT")
    val content: String,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant,
)
