package com.sprintstart.sprintstartbackend.interview.model.response

import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.model.enums.MessageRole
import com.sprintstart.sprintstartbackend.interview.model.enums.SessionStatus
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** One message of an interview. */
data class InterviewMessageResponse(
    val role: MessageRole,
    val content: String,
    val createdAt: Instant,
)

/**
 * One answer of an interview.
 *
 * @property probeRef `path:line` of the place the question was about, when it was about one.
 * @property confidence `sure`, `think-so` or `guess`.
 * @property origin Whether the leaver or the leaver's agent said it.
 * @property status Whether the leaver stands behind it; an answer of the agent waits as `PROPOSED` until they do.
 */
data class InterviewAnswerResponse(
    val id: UUID,
    val probeRef: String?,
    val question: String,
    val answer: String,
    val confidence: String,
    val link: String?,
    val recordedAt: Instant,
    val origin: AnswerOrigin,
    val status: AnswerStatus,
)

/**
 * How far an interview has come through the lines the agent was handed.
 *
 * @property probes How many lines were handed to the agent to ask about.
 * @property answered How many of them the leaver answered.
 * @property open The lines handed out and not answered.
 */
data class InterviewProgressResponse(
    val probes: Int,
    val answered: Int,
    val open: Int,
)

/** A session with what was said and recorded in it. */
data class InterviewSessionResponse(
    val id: UUID,
    val status: SessionStatus,
    val startedAt: Instant,
    val endedAt: Instant?,
    val messages: List<InterviewMessageResponse>,
    val answers: List<InterviewAnswerResponse>,
    val progress: InterviewProgressResponse,
)

/** The leaver's own departure and its latest session, if the interview was started. */
data class MyInterviewResponse(
    val departureId: UUID,
    val projectId: UUID,
    val lastDay: LocalDate,
    val step: DepartureStep,
    val session: InterviewSessionResponse?,
)
