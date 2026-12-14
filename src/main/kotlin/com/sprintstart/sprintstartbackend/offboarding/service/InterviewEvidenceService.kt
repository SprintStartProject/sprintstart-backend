package com.sprintstart.sprintstartbackend.offboarding.service

import com.sprintstart.sprintstartbackend.ingestion.external.IngestedFileApi
import com.sprintstart.sprintstartbackend.offboarding.api.DepartureFile
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewEvidenceApi
import com.sprintstart.sprintstartbackend.offboarding.api.InterviewProbe
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsQuestion
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsVerdict
import com.sprintstart.sprintstartbackend.offboarding.external.InterviewAiClient
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeFile
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsItem
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsRequest
import com.sprintstart.sprintstartbackend.offboarding.model.request.RiskRequest
import com.sprintstart.sprintstartbackend.offboarding.scoring.FileRisk
import com.sprintstart.sprintstartbackend.offboarding.scoring.PersonKey
import com.sprintstart.sprintstartbackend.offboarding.scoring.WeightProfile
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import org.springframework.stereotype.Service

/**
 * Serves an exit interview from the offboarding evidence: the files a member alone knows, the lines
 * in them worth asking about, and what the project's records already say.
 *
 * The member is turned into the identities they are known by here and nowhere else; what leaves this
 * class names files, never people.
 */
@Service
class InterviewEvidenceService(
    private val risks: OffboardingRiskService,
    private val members: MemberIdentityService,
    private val ingestion: IngestedFileApi,
    private val ai: InterviewAiClient,
) : InterviewEvidenceApi {
    override fun riskFiles(projectId: ProjectId, member: UserId, limit: Int): List<DepartureFile> =
        atRisk(projectId, member).take(limit).map { it.toDepartureFile() }

    override suspend fun knowledgeProbes(
        projectId: ProjectId,
        member: UserId,
        paths: List<String>,
        limit: Int,
    ): List<InterviewProbe> {
        val files = atRisk(projectId, member).let { all ->
            if (paths.isEmpty()) all.take(SCANNED_FILES) else all.filter { it.path in paths }
        }
        val texts = files
            .groupBy { it.repository }
            .flatMap { (repository, group) -> ingestion.getFileTexts(repository, group.map { it.path }) }
        if (texts.isEmpty()) return emptyList()

        val urls = texts.associate { (it.repository to it.path) to it.sourceUrl }
        val found = ai.findProbes(
            AiProbeRequest(texts.map { AiProbeFile(it.repository, it.path, it.content) }, limit),
        )
        return found.probes.map { probe ->
            InterviewProbe(
                id = "${probe.path}:${probe.line}",
                repository = probe.repository,
                path = probe.path,
                line = probe.line,
                kind = probe.kind,
                excerpt = probe.excerpt,
                reason = probe.reason,
                link = urls[probe.repository to probe.path]?.let { lineLink(it, probe.line) },
            )
        }
    }

    override suspend fun checkRecords(projectId: ProjectId, questions: List<RecordsQuestion>): List<RecordsVerdict> {
        if (questions.isEmpty()) return emptyList()
        val items = questions.map { AiRecordsItem(it.question, it.path, it.excerpt) }
        return ai
            .checkRecords(AiRecordsRequest(projectId.value.toString(), items))
            .verdicts
            .map { RecordsVerdict(it.coverage, it.answer, it.sources) }
    }

    /** The member's files, riskiest first; empty when the evidence holds no trace of them. */
    private fun atRisk(projectId: ProjectId, member: UserId): List<FileRisk> {
        val leaving = identitiesOf(projectId, member)
        if (leaving.isEmpty()) return emptyList()
        return risks.riskMap(projectId, RiskRequest(leaving, null, WeightProfile())).files
    }

    private fun identitiesOf(projectId: ProjectId, member: UserId): Set<PersonKey> {
        val match = members.matches(projectId, null).firstOrNull { it.member == member } ?: return emptySet()
        return (match.identities.map { it.person } + listOfNotNull(match.githubLogin?.let(PersonKey::parse))).toSet()
    }

    private fun FileRisk.toDepartureFile() =
        DepartureFile(repository, path, level.name, score, kind?.name, reasons)

    private companion object {
        /** An interview that asks about files at all asks about the riskiest handful, not hundreds. */
        const val SCANNED_FILES = 25
    }
}

/** [url] pointing at [line]: GitHub counts lines with `#L`, Bitbucket with `#lines-`. */
internal fun lineLink(url: String, line: Int): String =
    if ("bitbucket" in url) "$url#lines-$line" else "$url#L$line"
