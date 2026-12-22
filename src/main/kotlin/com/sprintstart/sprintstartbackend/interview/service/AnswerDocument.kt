package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import com.sprintstart.sprintstartbackend.interview.model.entity.InterviewAnswer
import com.sprintstart.sprintstartbackend.shared.ids.ProjectId

/**
 * What the project's corpus is given of one confirmed answer.
 *
 * @property answer The answer's own id, so that publishing the answer again replaces what was stored.
 * @property title Names the document where a citation shows it, e.g. in Buddy's sources.
 * @property sourceUrl Where the citation leads, the line of code the answer is about; null for a general answer.
 * @property filename Names the document in the corpus; it holds no path separator.
 * @property project The only project whose people may find the answer.
 */
data class AnswerDocument(
    val answer: InterviewAnswerId,
    val title: String,
    val sourceUrl: String?,
    val filename: String,
    val content: String,
    val project: ProjectId,
)

/** The document that carries [answer] of [leaver]'s exit interview into the corpus of [project]. */
internal fun answerDocument(answer: InterviewAnswer, leaver: String, project: ProjectId): AnswerDocument {
    val place = answer.probeRef
    val title = "Exit interview: ${place ?: "general knowledge"}"
    val text = buildString {
        appendLine("# $title")
        appendLine()
        appendLine(
            "From the exit interview of $leaver, confirmed by them. " +
                "Confidence: ${answer.confidence.wire.replace('-', ' ')}.",
        )
        if (place != null) {
            appendLine()
            appendLine("Place in the code: $place${answer.link?.let { " ($it)" }.orEmpty()}")
        }
        appendLine()
        appendLine("Question: ${answer.question}")
        appendLine()
        appendLine("Answer: ${answer.answer}")
    }
    return AnswerDocument(
        answer = InterviewAnswerId(requireNotNull(answer.id) { "A stored answer has an id" }),
        title = title,
        sourceUrl = answer.link,
        filename = "exit-interview-${place?.let(::slug) ?: "general"}.md",
        content = text,
        project = project,
    )
}

private fun slug(place: String): String =
    place
        .substringAfterLast('/')
        .replace(Regex("[^A-Za-z0-9]+"), "-")
        .trim('-')
        .ifEmpty { "general" }
