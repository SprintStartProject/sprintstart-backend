package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import com.sprintstart.sprintstartbackend.interview.model.enums.LineState
import com.sprintstart.sprintstartbackend.interview.model.response.KnowledgeLineResponse

/**
 * The lines a departure's interview is about, each answered, proposed or still open.
 *
 * A line is a place the agent was handed in any sitting; asking about it again in a later sitting does not make
 * a second line. A line is answered by the latest confirmed answer recorded for its place; with none, the latest
 * answer the leaver's agent proposed shows as proposed, and only a confirmed answer counts as taken. A rejected
 * answer is not there at all. An answer about a place the agent was never handed is a line of its own, and an
 * answer that is not about a place comes last.
 *
 * @param probes The probes handed out over all sittings, in the order they were handed out.
 * @param answers The answers over all sittings, in the order they were recorded.
 */
internal fun knowledgeLines(probes: List<IssuedProbe>, answers: List<InterviewAnswer>): List<KnowledgeLineResponse> {
    val standing = answers.filter { it.status != AnswerStatus.REJECTED }
    val latest = standing.filter { it.probeRef != null }.groupBy { it.probeRef }.mapValues { it.value.leading() }
    val asked = probes.distinctBy { it.place }
    val handedOut = asked.mapTo(mutableSetOf()) { it.place }
    return asked.map { probe -> latest[probe.place]?.answeredLine(probe) ?: probe.openLine() } +
        latest.filterKeys { it !in handedOut }.values.map { it.answeredLine(null) } +
        standing.filter { it.probeRef == null }.map { it.answeredLine(null) }
}

/** The answer that stands for a place: the latest confirmed one, else the latest proposed one. */
private fun List<InterviewAnswer>.leading(): InterviewAnswer =
    lastOrNull { it.status == AnswerStatus.CONFIRMED } ?: last()

private fun IssuedProbe.openLine() = KnowledgeLineResponse(place, link, excerpt, null, null, null, LineState.OPEN)

private fun InterviewAnswer.answeredLine(probe: IssuedProbe?) =
    KnowledgeLineResponse(
        place = probeRef,
        link = probe?.link ?: link,
        excerpt = probe?.excerpt,
        confidence = confidence.wire,
        question = question,
        answer = answer,
        state = if (status == AnswerStatus.CONFIRMED) LineState.CONFIRMED else LineState.PROPOSED,
    )
