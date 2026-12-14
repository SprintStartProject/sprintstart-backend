package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.external.IngestedFileApi
import com.sprintstart.sprintstartbackend.ingestion.external.model.dto.IngestedFileText
import com.sprintstart.sprintstartbackend.ingestion.model.entity.ArtifactType
import com.sprintstart.sprintstartbackend.ingestion.repository.ArtifactRepository
import com.sprintstart.sprintstartbackend.shared.annotations.Tracked
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
internal class IngestedFileApiService(
    private val artifactRepository: ArtifactRepository,
) : IngestedFileApi {
    @Transactional(readOnly = true)
    @Tracked("Retrieving the text of repository files")
    override fun getFileTexts(repository: String, paths: Collection<String>): List<IngestedFileText> {
        if (paths.isEmpty()) return emptyList()
        val prefix = "$repository:${ArtifactType.FILE}:"
        return artifactRepository
            .findAllBySourceIdIn(paths.map { prefix + it }.toSet())
            .filter { it.artifactType == ArtifactType.FILE }
            .mapNotNull { artifact ->
                artifact.content?.let {
                    IngestedFileText(repository, artifact.sourceId.removePrefix(prefix), it, artifact.sourceUrl)
                }
            }
    }
}
