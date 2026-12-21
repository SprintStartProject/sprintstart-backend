package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewSession
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.DepartureStep
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewSessionRepository
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.user.external.ProjectMember
import com.sprintstart.sprintstartbackend.user.external.ProjectMembershipApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.util.Optional
import java.util.UUID
import kotlin.test.assertFailsWith

class AnswerPublisherTest {
    private val now = Instant.parse("2026-12-14T09:00:00Z")
    private val answers = mockk<InterviewAnswerRepository>()
    private val sessions = mockk<InterviewSessionRepository>()
    private val departures = mockk<DepartureRepository>()
    private val members = mockk<ProjectMembershipApi>()
    private val index = mockk<AnswerIndex>(relaxed = true)
    private val publisher = AnswerPublisher(answers, sessions, departures, members, index)

    private val project = UUID.randomUUID()
    private val leaver = ProjectMember(UUID.randomUUID(), "Mara Keller", null, null)
    private val departure = Departure(
        UUID.randomUUID(),
        project,
        leaver.userId,
        LocalDate.parse("2026-12-31"),
        DepartureStep.MARKED,
        now,
        UUID.randomUUID(),
    )
    private val session =
        InterviewSession(id = UUID.randomUUID(), departureId = requireNotNull(departure.id), startedAt = now)

    init {
        every { sessions.findById(session.id!!) } returns Optional.of(session)
        every { departures.findById(departure.id!!) } returns Optional.of(departure)
        every { departures.findByIdAndProjectId(departure.id!!, project) } returns departure
        every { members.getProjectMembers(project) } returns listOf(leaver)
    }

    private fun stored(status: AnswerStatus, text: String = "Seven") =
        InterviewAnswer(
            id = UUID.randomUUID(),
            sessionId = session.id!!,
            probeRef = "src/Retry.kt:12",
            question = "Why 7?",
            answer = text,
            confidence = AnswerConfidence.SURE,
            link = null,
            recordedAt = now,
        ).also {
            it.status = status
            every { answers.findById(it.id!!) } returns Optional.of(it)
        }

    @Test
    fun `a confirmed answer reaches the corpus in the leaver's project, with the leaver's name`() = runTest {
        val answer = stored(AnswerStatus.CONFIRMED)

        val published = publisher.publish(InterviewAnswerId(answer.id!!))

        assertThat(published).isTrue()
        coVerify {
            index.index(
                match {
                    it.artifactId == answer.id.toString() &&
                        it.project == ProjectId(project) &&
                        "Mara Keller" in it.content
                },
            )
        }
    }

    @Test
    fun `an answer the leaver has not confirmed never reaches the corpus`() = runTest {
        val proposed = stored(AnswerStatus.PROPOSED)
        val rejected = stored(AnswerStatus.REJECTED)

        assertThat(publisher.publish(InterviewAnswerId(proposed.id!!))).isFalse()
        assertThat(publisher.publish(InterviewAnswerId(rejected.id!!))).isFalse()

        coVerify(exactly = 0) { index.index(any()) }
    }

    @Test
    fun `an answer that is gone is skipped`() = runTest {
        val unknown = UUID.randomUUID()
        every { answers.findById(unknown) } returns Optional.empty()

        assertThat(publisher.publish(InterviewAnswerId(unknown))).isFalse()
    }

    @Test
    fun `a failure of the corpus is not hidden from the caller`() = runTest {
        val answer = stored(AnswerStatus.CONFIRMED)
        coEvery { index.index(any()) } throws AnswerIndexException("down")

        assertFailsWith<AnswerIndexException> { publisher.publish(InterviewAnswerId(answer.id!!)) }
    }

    @Test
    fun `a whole departure is published, only what is confirmed, and one failure does not stop the rest`() = runTest {
        val first = stored(AnswerStatus.CONFIRMED, "First")
        val broken = stored(AnswerStatus.CONFIRMED, "Broken")
        val last = stored(AnswerStatus.CONFIRMED, "Last")
        val waiting = stored(AnswerStatus.PROPOSED)
        every { answers.findAllByDeparture(departure.id!!) } returns listOf(first, waiting, broken, last)
        coEvery { index.index(match { it.artifactId == broken.id.toString() }) } throws AnswerIndexException("down")

        val result = publisher.publishDeparture(ProjectId(project), DepartureId(departure.id!!))

        assertThat(result.published).isEqualTo(2)
        assertThat(result.failed).isEqualTo(1)
        coVerify(exactly = 0) { index.index(match { it.artifactId == waiting.id.toString() }) }
    }

    @Test
    fun `a departure of another project cannot be published`() = runTest {
        val other = UUID.randomUUID()
        every { departures.findByIdAndProjectId(departure.id!!, other) } returns null

        assertFailsWith<ResponseStatusException> {
            publisher.publishDeparture(ProjectId(other), DepartureId(departure.id!!))
        }
    }
}
