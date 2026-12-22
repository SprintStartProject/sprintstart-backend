package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import kotlinx.serialization.json.JsonObject

/**
 * The probe an answer belongs to when its [question] is about a different file than [named].
 *
 * A model that carries a conversation from one turn to the next can file an answer under the wrong short id.
 * The server cannot tell what the answer means, but it can see which of the handed-out files the question
 * names: a question that names the file of [named] is taken at its word, as is one that names no handed-out
 * file at all. Only a question that names another probe's file and not this one's is caught.
 *
 * @param question The question the answer is recorded for.
 * @param named The probe the agent filed the answer under.
 * @param handedOut Every probe of the session.
 * @return The first other probe whose file the question names, or `null` when the answer fits [named].
 */
internal fun probeFittingQuestion(question: String, named: IssuedProbe, handedOut: List<IssuedProbe>): IssuedProbe? {
    if (question.names(named.path)) return null
    return handedOut.firstOrNull { it.path != named.path && question.names(it.path) }
}

/** Whether the words give [path] in full or just its file name. */
private fun String.names(path: String): Boolean = contains(path) || contains(path.substringAfterLast('/'))

/** The failure for an answer filed under the probe of one file while its question is about [fitting]'s. */
internal fun misfiledAnswer(named: IssuedProbe, fitting: IssuedProbe): String =
    "Probe ${named.ref} is ${named.place}, but the question is about ${fitting.path}. " +
        "File this answer under ${fitting.ref}, or ask about ${named.path} first."

/** The refusal `record_answer` gives when [question] belongs to another of the [handedOut] probes than [named]. */
internal fun misfiledRefusal(question: String, named: IssuedProbe, handedOut: List<IssuedProbe>): JsonObject? =
    probeFittingQuestion(question, named, handedOut)?.let { toolFailure(misfiledAnswer(named, it)) }
