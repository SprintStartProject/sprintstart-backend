package com.sprintstart.sprintstartbackend.offboarding.api

import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId

/**
 * Who of a project's members knows the same files.
 *
 * For a manager's overview only. Unlike [InterviewEvidenceApi] this is about people, so its result must never
 * be handed to a model.
 */
interface TeamKnowledgeApi {
    /** The knowledge the members share, read from the evidence as of now. */
    fun teamKnowledge(projectId: ProjectId): TeamKnowledge
}

/**
 * @property members Every member with a trace in the evidence; one without any is absent.
 * @property links Pairs of members who both know at least one file.
 * @property unlinkedIdentities How many identities carry knowledge yet belong to no member.
 */
data class TeamKnowledge(
    val members: List<MemberKnowledge>,
    val links: List<KnowledgeLink>,
    val unlinkedIdentities: Int,
)

/** One member's reach: files they know, and files only they know. */
data class MemberKnowledge(
    val member: UserId,
    val files: Int,
    val soleKnowerFiles: Int,
)

/** The knowledge two members share; [weight] is only comparable within one result. */
data class KnowledgeLink(
    val a: UserId,
    val b: UserId,
    val sharedFiles: Int,
    val weight: Double,
)
