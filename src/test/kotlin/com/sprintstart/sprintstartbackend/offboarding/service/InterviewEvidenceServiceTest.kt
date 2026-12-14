package com.sprintstart.sprintstartbackend.offboarding.service

import com.sprintstart.sprintstartbackend.ingestion.external.IngestedFileApi
import com.sprintstart.sprintstartbackend.ingestion.external.model.dto.IngestedFileText
import com.sprintstart.sprintstartbackend.offboarding.api.RecordsQuestion
import com.sprintstart.sprintstartbackend.offboarding.external.InterviewAiClient
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbe
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeResponse
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsResponse
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsVerdict
import com.sprintstart.sprintstartbackend.offboarding.model.request.RiskRequest
import com.sprintstart.sprintstartbackend.offboarding.scoring.AliasLink
import com.sprintstart.sprintstartbackend.offboarding.scoring.Concentration
import com.sprintstart.sprintstartbackend.offboarding.scoring.FileRisk
import com.sprintstart.sprintstartbackend.offboarding.scoring.MemberMatch
import com.sprintstart.sprintstartbackend.offboarding.scoring.PersonKey
import com.sprintstart.sprintstartbackend.offboarding.scoring.RiskLevel
import com.sprintstart.sprintstartbackend.offboarding.scoring.RiskMap
import com.sprintstart.sprintstartbackend.offboarding.scoring.RiskSummary
import com.sprintstart.sprintstartbackend.offboarding.scoring.SeenIdentity
import com.sprintstart.sprintstartbackend.offboarding.scoring.SourceId
import com.sprintstart.sprintstartbackend.offboarding.scoring.WeightProfile
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class InterviewEvidenceServiceTest {
    private val project = ProjectId(UUID.randomUUID())
    private val leaver = UserId(UUID.randomUUID())
    private val asOf = Instant.parse("2026-12-01T12:00:00Z")
    private val repository = "github:acme/app"

    private val risks = mockk<OffboardingRiskService>()
    private val members = mockk<MemberIdentityService>()
    private val ingestion = mockk<IngestedFileApi>()
    private val ai = mockk<InterviewAiClient>()
    private val service = InterviewEvidenceService(risks, members, ingestion, ai)

    private fun risk(path: String) = FileRisk(
        repository = repository,
        path = path,
        level = RiskLevel.HOARDED,
        score = 0.8,
        departingShare = 1.0,
        sourceBreakdown = mapOf(SourceId.COMMITS to 1.0),
        recentActivity = 0.4,
        fragmentation = 0.0,
        concentration = Concentration(1.0, PersonKey("ada@acme.io")),
        remainingKnowers = listOf(PersonKey("ben")),
        lastChangedAt = asOf,
        reasons = listOf("Only one person who knows it is left."),
    )

    private fun leaverMatch(login: String? = "ada-l") = MemberMatch(
        member = leaver,
        displayName = "Ada",
        githubLogin = login,
        identities = listOf(SeenIdentity(PersonKey("ada@acme.io"), PersonKey("ada@acme.io"), emptyMap(), asOf)),
        suggestions = emptyList<AliasLink>(),
    )

    private fun mapOf(vararg files: FileRisk) =
        RiskMap(asOf, WeightProfile(), emptySet(), emptySet(), RiskSummary(files.size, 0, 0, 0), files.toList())

    private fun thePersonsRiskMap(vararg files: FileRisk, asked: (RiskRequest) -> Unit = {}) {
        every { members.matches(project, null) } returns listOf(leaverMatch())
        every { risks.riskMap(project, any()) } answers {
            asked(secondArg())
            mapOf(*files)
        }
    }

    @Test
    fun `the risk files are those of every identity the member is known by, without any name`() {
        var asked: RiskRequest? = null
        thePersonsRiskMap(risk("src/a.kt"), risk("src/b.kt")) { asked = it }

        val files = service.riskFiles(project, leaver, 1)

        assertThat(asked?.departing).containsExactlyInAnyOrder(PersonKey("ada@acme.io"), PersonKey("ada-l"))
        assertThat(files.map { it.path }).containsExactly("src/a.kt")
        assertThat(files.single().level).isEqualTo("HOARDED")
        assertThat(files.toString()).doesNotContain("ada", "ben")
    }

    @Test
    fun `a member the evidence knows nothing about has no files`() {
        every { members.matches(project, null) } returns emptyList()

        assertThat(service.riskFiles(project, leaver, 5)).isEmpty()
    }

    @Test
    fun `probes are looked for in the ingested text of the named files and link to their line`() = runTest {
        thePersonsRiskMap(risk("src/a.kt"), risk("src/b.kt"))
        every { ingestion.getFileTexts(repository, listOf("src/a.kt")) } returns
            listOf(IngestedFileText(repository, "src/a.kt", "val max = 640", "https://github.com/acme/app/a.kt"))
        val sent = slot<AiProbeRequest>()
        coEvery { ai.findProbes(capture(sent)) } returns
            AiProbeResponse(listOf(AiProbe("magic", repository, "src/a.kt", 88, "val max = 640", "Odd 640", 0.9)))

        val probes = service.knowledgeProbes(project, leaver, listOf("src/a.kt"), 10)

        assertThat(sent.captured.files.map { it.content }).containsExactly("val max = 640")
        assertThat(sent.captured.limit).isEqualTo(10)
        val probe = probes.single()
        assertThat(probe.id).isEqualTo("src/a.kt:88")
        assertThat(probe.link).isEqualTo("https://github.com/acme/app/a.kt#L88")
    }

    @Test
    fun `with no paths the riskiest files are scanned, and no text means no call to the AI service`() = runTest {
        thePersonsRiskMap(risk("src/a.kt"))
        every { ingestion.getFileTexts(repository, listOf("src/a.kt")) } returns emptyList()

        assertThat(service.knowledgeProbes(project, leaver, emptyList(), 10)).isEmpty()

        coVerify(exactly = 0) { ai.findProbes(any()) }
    }

    @Test
    fun `a Bitbucket file links to its line the Bitbucket way`() {
        assertThat(lineLink("https://bitbucket.org/acme/app/src/abc/a.kt", 7))
            .isEqualTo("https://bitbucket.org/acme/app/src/abc/a.kt#lines-7")
    }

    @Test
    fun `the records are asked in the project and answer in order`() = runTest {
        val sent = slot<AiRecordsRequest>()
        coEvery { ai.checkRecords(capture(sent)) } returns
            AiRecordsResponse(listOf(AiRecordsVerdict("answered", "Because of the contract.", listOf("docs/pay.md"))))

        val verdicts = service.checkRecords(project, listOf(RecordsQuestion("Why 640?", "src/a.kt", "val max = 640")))

        assertThat(sent.captured.projectId).isEqualTo(project.value.toString())
        assertThat(
            sent.captured.items
                .single()
                .question,
        ).isEqualTo("Why 640?")
        assertThat(verdicts.single().coverage).isEqualTo("answered")
        assertThat(verdicts.single().sources).containsExactly("docs/pay.md")
    }

    @Test
    fun `no questions means no call`() = runTest {
        assertThat(service.checkRecords(project, emptyList())).isEmpty()

        coVerify(exactly = 0) { ai.checkRecords(any()) }
    }
}
