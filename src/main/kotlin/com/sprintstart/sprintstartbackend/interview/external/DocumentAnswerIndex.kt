package com.sprintstart.sprintstartbackend.interview.external

import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexException
import com.sprintstart.sprintstartbackend.ingestion.external.IndexableDocument
import com.sprintstart.sprintstartbackend.interview.service.AnswerDocument
import com.sprintstart.sprintstartbackend.interview.service.AnswerIndex
import com.sprintstart.sprintstartbackend.interview.service.AnswerIndexException
import org.springframework.stereotype.Component

/**
 * Makes an answer searchable by indexing it as a document of the leaver's project, in the corpus that Buddy,
 * onboarding and the interview's own record check read from.
 */
@Component
class DocumentAnswerIndex(
    private val documents: DocumentIndexApi,
) : AnswerIndex {
    override suspend fun index(document: AnswerDocument) {
        try {
            documents.index(
                IndexableDocument(
                    id = DocumentId(document.answer.value),
                    title = document.title,
                    filename = document.filename,
                    content = document.content,
                    project = document.project,
                    sourceUrl = document.sourceUrl,
                ),
            )
        } catch (e: DocumentIndexException) {
            throw AnswerIndexException(e.message ?: "The answer could not be indexed", e)
        }
    }
}
