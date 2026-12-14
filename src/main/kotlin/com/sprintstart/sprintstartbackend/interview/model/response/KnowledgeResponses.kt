package com.sprintstart.sprintstartbackend.interview.model.response

/**
 * One piece of knowledge wanted from a leaver: a line of code the agent was handed, or something they told that
 * is not about a line.
 *
 * @property place `path:line` of the line, or null for something that is not about one.
 * @property excerpt The line as it reads, when the agent was handed it.
 * @property confidence `sure`, `think-so` or `guess`; null while the line is still open.
 * @property question What was asked; null while the line is still open.
 * @property answer What the leaver confirmed; null while the line is still open.
 */
data class KnowledgeLineResponse(
    val place: String?,
    val link: String?,
    val excerpt: String?,
    val confidence: String?,
    val question: String?,
    val answer: String?,
)

/** What has been taken from a leaver so far and which lines are still open, over all their sittings. */
data class DepartureKnowledgeResponse(
    val lines: List<KnowledgeLineResponse>,
)
