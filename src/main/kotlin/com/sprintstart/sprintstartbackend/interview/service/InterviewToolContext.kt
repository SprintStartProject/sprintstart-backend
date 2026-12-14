package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId

/**
 * Whose interview a tool runs for, resolved by the server before any tool runs.
 *
 * A model-supplied value is a pointer, never an authorisation: the tools read only what this context names.
 *
 * @property origin Who answers the questions of this interview; what an agent says is only proposed until the leaver
 * confirms it.
 */
data class InterviewToolContext(
    val project: ProjectId,
    val leaver: UserId,
    val session: InterviewSessionId,
    val origin: AnswerOrigin = AnswerOrigin.LEAVER,
)
