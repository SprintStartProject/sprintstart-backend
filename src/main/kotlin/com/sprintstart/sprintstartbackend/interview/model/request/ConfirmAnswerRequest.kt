package com.sprintstart.sprintstartbackend.interview.model.request

import jakarta.validation.constraints.Size

/**
 * What the leaver confirms of an answer their agent gave.
 *
 * @property answer The answer reworded, or null to confirm it as it stands.
 */
data class ConfirmAnswerRequest(
    @field:Size(max = SendInterviewMessageRequest.MAX_LENGTH)
    val answer: String? = null,
)
