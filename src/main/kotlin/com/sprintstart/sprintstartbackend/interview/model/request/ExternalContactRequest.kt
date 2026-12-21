package com.sprintstart.sprintstartbackend.interview.model.request

import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

/**
 * An external contact as a manager enters it.
 *
 * @property links The members who know the contact; a member may appear once.
 */
data class ExternalContactRequest(
    @field:NotBlank
    @field:Size(max = MAX_LENGTH)
    val name: String,
    @field:Size(max = MAX_LENGTH)
    val person: String? = null,
    @field:Size(max = MAX_LENGTH)
    val topic: String? = null,
    @field:Valid
    val links: List<ExternalContactLinkRequest> = emptyList(),
) {
    companion object {
        const val MAX_LENGTH = 120
    }
}

/** A member who knows the contact, and how well: 1 (acquainted) to 3 (the one to ask). */
data class ExternalContactLinkRequest(
    val memberId: UUID,
    @field:Min(1)
    @field:Max(3)
    val strength: Int,
)
