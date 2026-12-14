package com.sprintstart.sprintstartbackend.ingestion.external

import com.sprintstart.sprintstartbackend.ingestion.external.model.dto.IngestedFileText

/** Reads repository files from the corpus the last ingestion built. */
interface IngestedFileApi {
    /**
     * The text of repository files as the last ingestion read them.
     *
     * Paths the corpus does not hold as a file, or holds without text, are absent from the result.
     *
     * @param repository The repository key, as the offboarding evidence names it (`github:owner/repo`).
     * @param paths Repository-relative paths.
     */
    fun getFileTexts(repository: String, paths: Collection<String>): List<IngestedFileText>
}
