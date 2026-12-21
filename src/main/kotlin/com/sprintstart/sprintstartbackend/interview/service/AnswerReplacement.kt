package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerOrigin
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerStatus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The state an answer from [origin] starts in: the leaver's own words stand, their agent's wait for review. */
internal fun startingStatus(origin: AnswerOrigin): AnswerStatus =
    if (origin == AnswerOrigin.AGENT) AnswerStatus.PROPOSED else AnswerStatus.CONFIRMED

/**
 * The answer already kept for [probe] by the same speaker and still in the state a new one starts in.
 *
 * A model that carries only text from turn to turn records the same probe again and again; the later words take
 * the place of the earlier ones. An answer the leaver already confirmed or rejected is left alone.
 *
 * @param kept The answers of the session that were not rejected.
 */
internal fun earlierAnswer(kept: List<InterviewAnswer>, probe: IssuedProbe, origin: AnswerOrigin): InterviewAnswer? =
    kept.lastOrNull { it.probeRef == probe.place && it.origin == origin && it.status == startingStatus(origin) }

/** What `record_answer` tells the agent once [kept] is stored, and whether it took the place of an earlier one. */
internal fun recordedResult(kept: InterviewAnswer, replaced: Boolean): JsonObject =
    buildJsonObject {
        put("recorded", true)
        put("replacedEarlierAnswer", replaced)
        put("id", requireNotNull(kept.id).toString())
    }

/** Whether the leaver already confirmed an answer for [probe], so that no proposal from their agent is needed. */
internal fun confirmedFor(kept: List<InterviewAnswer>, probe: IssuedProbe): Boolean =
    kept.any { it.probeRef == probe.place && it.status == AnswerStatus.CONFIRMED }

/**
 * What `record_answer` answers instead of storing a proposal from the leaver's agent for a probe the leaver already
 * confirmed; null when the answer is to be stored.
 */
internal fun proposalNotNeeded(kept: List<InterviewAnswer>, probe: IssuedProbe?, origin: AnswerOrigin): JsonObject? =
    probe?.takeIf { origin == AnswerOrigin.AGENT && confirmedFor(kept, it) }?.let { confirmed ->
        buildJsonObject {
            put("recorded", false)
            put("alreadyConfirmed", true)
            put("note", "${confirmed.place} is confirmed already, so nothing was stored. Go on with the next probe.")
        }
    }
