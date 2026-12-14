package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.DepartureId
import com.sprintstart.sprintstartbackend.interview.model.entity.Departure
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.repository.DepartureRepository
import com.sprintstart.sprintstartbackend.interview.repository.InterviewAnswerRepository
import com.sprintstart.sprintstartbackend.interview.repository.IssuedProbeRepository
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class DepartureKnowledgeServiceTest {
    private val departures = mockk<DepartureRepository>()
    private val probes = mockk<IssuedProbeRepository>()
    private val answers = mockk<InterviewAnswerRepository>()
    private val service = DepartureKnowledgeService(departures, probes, answers)
    private val project = ProjectId(UUID.randomUUID())

    @Test
    fun `the knowledge of a departure is read over all its sittings`() {
        val stored = Departure(
            id = UUID.randomUUID(),
            projectId = project.value,
            memberId = UUID.randomUUID(),
            lastDay = LocalDate.parse("2026-12-31"),
            createdAt = Instant.parse("2026-12-14T09:00:00Z"),
            createdBy = UUID.randomUUID(),
        )
        every { departures.findByIdAndProjectId(stored.id!!, project.value) } returns stored
        every { probes.findAllByDeparture(stored.id!!) } returns
            listOf(
                IssuedProbe(
                    sessionId = UUID.randomUUID(),
                    number = 1,
                    path = "a.kt",
                    line = 3,
                    excerpt = "x",
                    reason = "r",
                    link = null,
                ),
            )
        every { answers.findAllByDeparture(stored.id!!) } returns emptyList()

        val knowledge = service.knowledge(project, DepartureId(stored.id!!))

        assertThat(knowledge.lines.map { it.place }).containsExactly("a.kt:3")
    }

    @Test
    fun `the knowledge of a departure of another project is not readable`() {
        val id = UUID.randomUUID()
        every { departures.findByIdAndProjectId(id, project.value) } returns null

        assertThatThrownBy { service.knowledge(project, DepartureId(id)) }
            .isInstanceOf(ResponseStatusException::class.java)
            .extracting { (it as ResponseStatusException).statusCode.value() }
            .isEqualTo(HttpStatus.NOT_FOUND.value())
    }
}
