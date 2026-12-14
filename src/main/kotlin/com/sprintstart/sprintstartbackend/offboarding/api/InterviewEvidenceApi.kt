package com.sprintstart.sprintstartbackend.offboarding.api

import com.sprintstart.sprintstartbackend.shared.ids.ProjectId
import com.sprintstart.sprintstartbackend.shared.ids.UserId

/**
 * What an exit interview may ask the offboarding evidence, for one leaving member.
 *
 * Everything returned is about files, never about people: the interview hands these results to a
 * model, and the leaver's identity must not travel with them.
 */
interface InterviewEvidenceApi {
    /**
     * The files only [member] knows, riskiest first.
     *
     * @param limit At most this many files.
     */
    fun riskFiles(projectId: ProjectId, member: UserId, limit: Int): List<DepartureFile>

    /**
     * The lines of [paths] worth asking about, strongest first.
     *
     * With no [paths] the member's riskiest files are scanned. Lines a file holds in the ingested text only;
     * a file the corpus holds no text for yields nothing.
     *
     * @param limit At most this many probes.
     */
    suspend fun knowledgeProbes(
        projectId: ProjectId,
        member: UserId,
        paths: List<String>,
        limit: Int,
    ): List<InterviewProbe>

    /** Whether the project's records already answer each of [questions], in order. */
    suspend fun checkRecords(projectId: ProjectId, questions: List<RecordsQuestion>): List<RecordsVerdict>
}

/**
 * A file at risk, as an interview reads it.
 *
 * @property level The risk level, e.g. `HIGH`.
 * @property reasons Why the file is at risk, in sentences that name nobody.
 */
data class DepartureFile(
    val repository: String,
    val path: String,
    val level: String,
    val score: Double,
    val kind: String?,
    val reasons: List<String>,
)

/**
 * One line of a file that may hide knowledge that is written nowhere else.
 *
 * @property id Stable for the same place: `path:line`.
 * @property kind What was found, e.g. a magic number or a warning comment without a reason.
 * @property link The line at the revision it was read, when the connector knows where the file lives.
 */
data class InterviewProbe(
    val id: String,
    val repository: String,
    val path: String,
    val line: Int,
    val kind: String,
    val excerpt: String,
    val reason: String,
    val link: String?,
)

/** A question to look up in the project's records, with the place it is about. */
data class RecordsQuestion(
    val question: String,
    val path: String? = null,
    val excerpt: String? = null,
)

/**
 * What the records say about a question.
 *
 * @property coverage `answered`, `partial` or `open`.
 * @property answer What the records say, for `answered` and `partial`.
 * @property sources The files the answer comes from.
 */
data class RecordsVerdict(
    val coverage: String,
    val answer: String?,
    val sources: List<String>,
)
