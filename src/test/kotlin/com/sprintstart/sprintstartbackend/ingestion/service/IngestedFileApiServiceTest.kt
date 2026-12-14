package com.sprintstart.sprintstartbackend.ingestion.service

import com.sprintstart.sprintstartbackend.ingestion.external.model.dto.IngestedFileText
import com.sprintstart.sprintstartbackend.ingestion.model.entity.Artifact
import com.sprintstart.sprintstartbackend.ingestion.model.entity.ArtifactType
import com.sprintstart.sprintstartbackend.ingestion.repository.ArtifactRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class IngestedFileApiServiceTest {
    private val artifacts = mockk<ArtifactRepository>()
    private val service = IngestedFileApiService(artifacts)

    private fun file(path: String, text: String?, url: String? = null) =
        mockk<Artifact> {
            every { sourceId } returns "github:acme/pay:FILE:$path"
            every { artifactType } returns ArtifactType.FILE
            every { content } returns text
            every { sourceUrl } returns url
        }

    @Test
    fun `it returns the text of the files the corpus holds, by path`() {
        val url = "https://github.com/acme/pay/blob/abc/src/Retry.kt"
        val notAFile = mockk<Artifact> {
            every { sourceId } returns "github:acme/pay:FILE:odd"
            every { artifactType } returns ArtifactType.ISSUE
        }
        every { artifacts.findAllBySourceIdIn(any()) } returns
            listOf(file("src/Retry.kt", "val max = 7", url), file("img.kt", null), notAFile)

        val result = service.getFileTexts("github:acme/pay", listOf("src/Retry.kt", "img.kt", "odd", "gone.kt"))

        assertThat(result).containsExactly(IngestedFileText("github:acme/pay", "src/Retry.kt", "val max = 7", url))
    }

    @Test
    fun `it looks the files up by repository, type and path`() {
        val asked = slot<Set<String>>()
        every { artifacts.findAllBySourceIdIn(capture(asked)) } returns emptyList()

        service.getFileTexts("github:acme/pay", listOf("a.kt", "b/c.kt"))

        assertThat(asked.captured)
            .containsExactlyInAnyOrder("github:acme/pay:FILE:a.kt", "github:acme/pay:FILE:b/c.kt")
    }

    @Test
    fun `it keeps a file without a source url`() {
        every { artifacts.findAllBySourceIdIn(any()) } returns listOf(file("a.kt", "x"))

        val result = service.getFileTexts("github:acme/pay", listOf("a.kt"))

        assertThat(result.single().sourceUrl).isNull()
    }

    @Test
    fun `it reads nothing for no paths`() {
        assertThat(service.getFileTexts("github:acme/pay", emptyList())).isEmpty()

        verify(exactly = 0) { artifacts.findAllBySourceIdIn(any()) }
    }
}
