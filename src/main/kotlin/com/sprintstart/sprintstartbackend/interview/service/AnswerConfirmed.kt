package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId

/** The leaver stands behind [answer] now, or has changed its words; it is due to be made searchable. */
data class AnswerConfirmed(
    val answer: InterviewAnswerId,
)
