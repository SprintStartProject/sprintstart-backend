package com.sprintstart.sprintstartbackend.assistant.external

import com.sprintstart.sprintstartbackend.ingestion.external.ArtifactIngestionApi
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentId
import com.sprintstart.sprintstartbackend.ingestion.external.DocumentIndexApi
import com.sprintstart.sprintstartbackend.ingestion.external.IndexedDocumentInfo
import com.sprintstart.sprintstartbackend.upload.external.api.UploadApi
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class ArtifactLookupServiceTest {
    private val uploads = mockk<UploadApi>()
    private val artifacts = mockk<ArtifactIngestionApi>()
    private val documents = mockk<DocumentIndexApi>()
    private val service = ArtifactLookupService(uploads, artifacts, documents)
    private val id = UUID.randomUUID()

    @Test
    fun `a free-standing document, such as a confirmed exit-interview answer, is named by its title and linked`() {
        every { uploads.findByArtifactId(id) } returns null
        every { artifacts.findArtifactById(id) } returns null
        every { documents.find(DocumentId(id)) } returns
            IndexedDocumentInfo("Exit interview: Retry.kt:12", "https://git.example/Retry.kt#L12")

        val resolved = service.resolve(id)

        assertThat(resolved?.filename).isEqualTo("Exit interview: Retry.kt:12")
        assertThat(resolved?.sourceUrl).isEqualTo("https://git.example/Retry.kt#L12")
    }

    @Test
    fun `an id that is nothing we hold resolves to nothing`() {
        every { uploads.findByArtifactId(id) } returns null
        every { artifacts.findArtifactById(id) } returns null
        every { documents.find(DocumentId(id)) } returns null

        assertThat(service.resolve(id)).isNull()
    }
}
