package com.sprintstart.sprintstartbackend.interview.service

/** Where the confirmed answers of a leaver are made searchable for the people who take over. */
interface AnswerIndex {
    /**
     * Stores [document], replacing what was stored under its id.
     *
     * @throws AnswerIndexException if the corpus could not take it.
     */
    suspend fun index(document: AnswerDocument)
}

/** The corpus could not take an answer; the answer itself is kept. */
class AnswerIndexException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
