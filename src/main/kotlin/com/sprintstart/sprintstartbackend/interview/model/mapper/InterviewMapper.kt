package com.sprintstart.sprintstartbackend.interview.model.mapper

import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewMessage
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewAnswerResponse
import com.sprintstart.sprintstartbackend.interview.model.response.InterviewMessageResponse
import java.util.UUID

/** The id of a stored row. */
internal fun Departure.requiredId(): UUID = requireNotNull(id) { "A stored departure has an id" }

/** The id of a stored row. */
internal fun InterviewSession.requiredId(): UUID = requireNotNull(id) { "A stored session has an id" }

internal fun InterviewMessage.toResponse() = InterviewMessageResponse(role, content, createdAt)

internal fun InterviewAnswer.toResponse() =
    InterviewAnswerResponse(
        id = requireNotNull(id) { "A stored answer has an id" },
        probeRef = probeRef,
        question = question,
        answer = answer,
        confidence = confidence.wire,
        link = link,
        recordedAt = recordedAt,
        origin = origin,
        status = status,
    )
