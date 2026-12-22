package com.sprintstart.sprintstartbackend.offboarding.service

import com.sprintstart.sprintstartbackend.offboarding.api.KnowledgeLink
import com.sprintstart.sprintstartbackend.offboarding.api.MemberKnowledge
import com.sprintstart.sprintstartbackend.offboarding.api.TeamKnowledge
import com.sprintstart.sprintstartbackend.offboarding.api.TeamKnowledgeApi
import com.sprintstart.sprintstartbackend.offboarding.scoring.EvidenceSource
import com.sprintstart.sprintstartbackend.offboarding.scoring.FileHistories
import com.sprintstart.sprintstartbackend.offboarding.scoring.Knowledge
import com.sprintstart.sprintstartbackend.offboarding.scoring.PersonKey
import com.sprintstart.sprintstartbackend.offboarding.scoring.SharedKnowledgeCalculator
import com.sprintstart.sprintstartbackend.offboarding.scoring.WeightProfile
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import org.springframework.stereotype.Service
import java.time.Clock

/** Reads the shared knowledge of a project's members from the evidence ingestion stored. */
@Service
class TeamKnowledgeService(
    private val sources: List<EvidenceSource>,
    private val links: IdentityLinkService,
    private val members: MemberIdentityService,
    private val clock: Clock,
) : TeamKnowledgeApi {
    override fun teamKnowledge(projectId: ProjectId): TeamKnowledge {
        val asOf = clock.instant()
        val profile = WeightProfile()
        val identities = links.identities(projectId)
        val weighed = sources.filter { profile.weightOf(it.id) > 0 }
        val histories = FileHistories
            .merge(weighed.map { it.histories(projectId, asOf) })
            .map(identities::resolve)
            .mapNotNull { it.seenBy(profile, asOf) }

        val owners = mutableMapOf<PersonKey, UserId>()
        members.matches(projectId, asOf).forEach { match ->
            match.identities.forEach { owners.putIfAbsent(it.person, match.member) }
        }

        val shared = SharedKnowledgeCalculator.calculate(histories, Knowledge.of(profile, asOf), owners::get)
        return TeamKnowledge(
            members = shared.members.values.map { MemberKnowledge(it.member, it.files, it.soleKnowerFiles) },
            links = shared.links.map { KnowledgeLink(it.a, it.b, it.sharedFiles, it.weight) },
            unlinkedIdentities = shared.strangers.size,
        )
    }
}
