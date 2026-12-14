package com.sprintstart.sprintstartbackend.interview.model.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** What the leaver says next. */
data class SendInterviewMessageRequest(
    @field:NotBlank
    @field:Size(max = MAX_LENGTH)
    val content: String,
) {
    companion object {
        /** An answer is a few paragraphs at most; more is a pasted file. */
        const val MAX_LENGTH = 8000
    }
}
