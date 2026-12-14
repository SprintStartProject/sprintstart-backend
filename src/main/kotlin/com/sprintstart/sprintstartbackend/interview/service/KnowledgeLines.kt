package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.response.KnowledgeLineResponse

/**
 * The lines a departure's interview is about, each answered or still open.
 *
 * A line is a place the agent was handed in any sitting; asking about it again in a later sitting does not make
 * a second line. A line is answered by the latest answer recorded for its place. An answer about a place the
 * agent was never handed is a line of its own, and an answer that is not about a place comes last.
 *
 * @param probes The probes handed out over all sittings, in the order they were handed out.
 * @param answers The answers over all sittings, in the order they were recorded.
 */
internal fun knowledgeLines(probes: List<IssuedProbe>, answers: List<InterviewAnswer>): List<KnowledgeLineResponse> {
    val latest = answers.filter { it.probeRef != null }.associateBy { it.probeRef }
    val asked = probes.distinctBy { it.place }
    val handedOut = asked.mapTo(mutableSetOf()) { it.place }
    return asked.map { probe -> latest[probe.place]?.answeredLine(probe) ?: probe.openLine() } +
        latest.filterKeys { it !in handedOut }.values.map { it.answeredLine(null) } +
        answers.filter { it.probeRef == null }.map { it.answeredLine(null) }
}

private fun IssuedProbe.openLine() = KnowledgeLineResponse(place, link, excerpt, null, null, null)

private fun InterviewAnswer.answeredLine(probe: IssuedProbe?) =
    KnowledgeLineResponse(
        place = probeRef,
        link = probe?.link ?: link,
        excerpt = probe?.excerpt,
        confidence = confidence.wire,
        question = question,
        answer = answer,
    )
