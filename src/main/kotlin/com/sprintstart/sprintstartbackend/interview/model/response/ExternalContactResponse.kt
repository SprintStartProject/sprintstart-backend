package com.sprintstart.sprintstartbackend.interview.model.response

import java.util.UUID

/** An external contact with the members who know it. */
data class ExternalContactResponse(
    val id: UUID,
    val name: String,
    val person: String?,
    val topic: String?,
    val links: List<ExternalContactLinkResponse>,
)

/** A member who knows a contact; [strength] is 1 to 3. */
data class ExternalContactLinkResponse(
    val memberId: UUID,
    val memberName: String,
    val strength: Int,
)
