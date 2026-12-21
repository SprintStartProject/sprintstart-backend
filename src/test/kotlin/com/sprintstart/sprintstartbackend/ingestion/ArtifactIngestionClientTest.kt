package com.sprintstart.sprintstartbackend.ingestion

import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.AiArtifactSummaryRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.ArtifactProjectsAiSyncRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.DocumentAiIngestRequest
import com.sprintstart.sprintstartbackend.ingestion.model.dto.request.RunArtifactsAiSyncRequest
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.ArtifactSummaryAiException
import com.sprintstart.sprintstartbackend.ingestion.model.exceptions.IngestionResponseException
import com.sprintstart.sprintstartbackend.shared.config.AiConfig
import com.sprintstart.sprintstartbackend.shared.config.ApplicationConfig
import com.sprintstart.sprintstartbackend.shared.config.BitbucketConfig
import com.sprintstart.sprintstartbackend.shared.config.CryptoConfig
import com.sprintstart.sprintstartbackend.shared.config.GithubConfig
import com.sprintstart.sprintstartbackend.shared.config.UploadConfig
import com.sprintstart.sprintstartbackend.shared.web.WebClient
import com.sprintstart.sprintstartbackend.shared.web.WebClientException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpTimeoutException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtifactIngestionClientTest {
    private val mockWebServer = MockWebServer()
    private lateinit var client: ArtifactIngestionClient

    @BeforeEach
    fun setUp() {
        mockWebServer.start()
        val webClient = WebClient(HttpClient.newBuilder().build(), Json { ignoreUnknownKeys = true })
        val applicationConfig = ApplicationConfig(
            ai = AiConfig(baseUrl = mockWebServer.url("/").toString().removeSuffix("/")),
            github = GithubConfig(baseUrl = "https://github.example.com"),
            crypto = CryptoConfig(masterKey = "test-master-key", salt = "test-salt"),
            upload = UploadConfig(directory = "/tmp/uploads", maxFileSizeBytes = 100),
            bitbucket = BitbucketConfig(baseUrl = "https://bitbucket.org"),
        )
        client = ArtifactIngestionClient(webClient, applicationConfig)
    }

    @AfterEach
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `fetchIngestStatus sends a GET with repeated artifact_ids and parses the snake_case body`() = runTest {
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[""" +
                    """{"artifact_id":"$first","status":"indexed","updated_at":"2026-09-20""" +
                    """T10:00:00+00:00","chunk_count":3,"extra":1},""" +
                    """{"artifact_id":"$second","status":"unknown","updated_at":null,"chunk_count":null}]}""",
            ),
        )

        val response = client.fetchIngestStatus(listOf(first, second))

        val request = mockWebServer.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/ingest/status?artifact_ids=$first&artifact_ids=$second", request.path)
        assertEquals(listOf(first.toString(), second.toString()), response.items.map { it.artifactId })
        assertEquals("indexed", response.items[0].status)
        assertEquals("2026-09-20T10:00:00+00:00", response.items[0].updatedAt)
        assertEquals(3, response.items[0].chunkCount)
        assertNull(response.items[1].updatedAt)
        assertNull(response.items[1].chunkCount)
    }

    @Test
    fun `fetchIngestStatus turns a non-2xx answer into IngestionResponseException`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(503).setBody("down"))

        val error = assertFailsWith<IngestionResponseException> {
            client.fetchIngestStatus(listOf(UUID.randomUUID()))
        }

        assertEquals("Failed to read ingest status (HTTP 503): down", error.message)
    }

    @Test
    fun `ingest turns a refusal into IngestionResponseException`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(502).setBody("bad gateway"))

        val error = assertFailsWith<IngestionResponseException> {
            client.ingest(RunArtifactsAiSyncRequest(artifactsToIngest = emptyList(), artifactsToDeindex = emptyList()))
        }

        assertEquals("Failed to ingest artifact (HTTP 502): bad gateway", error.message)
    }

    @Test
    fun `syncProjectMemberships turns a refusal into IngestionResponseException`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500).setBody("oops"))

        val error = assertFailsWith<IngestionResponseException> {
            client.syncProjectMemberships(ArtifactProjectsAiSyncRequest(artifacts = emptyList()))
        }

        assertEquals("Failed to sync project memberships (HTTP 500): oops", error.message)
    }

    @Test
    fun `deleteProjectMemberships turns a refusal into IngestionResponseException`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("no such project"))

        val error = assertFailsWith<IngestionResponseException> { client.deleteProjectMemberships(UUID.randomUUID()) }

        assertEquals("Failed to purge project memberships (HTTP 404): no such project", error.message)
    }

    @Test
    fun `summarizeStream passes stage, token and citation chunks through`() = runTest {
        mockWebServer.enqueue(
            sse(
                """data: {"type":"stage","name":"retrieve"}""",
                """data: {"type":"token","content":"Hello"}""",
                """data: {"type":"citation","artifact_id":"a1","filename":"guide.md"}""",
                "data: [DONE]",
            ),
        )

        val chunks = client.summarizeStream(UUID.randomUUID(), AiArtifactSummaryRequest()).toList()

        assertEquals(listOf("stage", "token", "citation"), chunks.map { it.type })
        assertEquals("Hello", chunks[1].content)
        assertEquals("guide.md", chunks[2].filename)
    }

    @Test
    fun `summarizeStream says the artifact is still being indexed on a 404`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(404).setBody("not indexed"))

        val error = assertFailsWith<ResponseStatusException> {
            client.summarizeStream(UUID.randomUUID(), AiArtifactSummaryRequest()).toList()
        }

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.statusCode)
        assertEquals("Artifact is still being indexed by the AI service", error.reason)
    }

    @Test
    fun `summarizeStream lets any other refusal through unchanged`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val error = assertFailsWith<WebClientException> {
            client.summarizeStream(UUID.randomUUID(), AiArtifactSummaryRequest()).toList()
        }

        assertEquals(500, error.statusCode)
    }

    @Test
    fun `summarizeStream turns an error chunk from the AI service into an exception`() = runTest {
        mockWebServer.enqueue(
            sse("""data: {"type":"token","content":"partial"}""", """data: {"type":"error","message":"model down"}"""),
        )

        val error = assertFailsWith<ArtifactSummaryAiException> {
            client.summarizeStream(UUID.randomUUID(), AiArtifactSummaryRequest()).toList()
        }

        assertEquals("AI responded with error: model down", error.message)
    }

    private fun sse(vararg lines: String) = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "text/event-stream")
        .setBody(lines.joinToString("\n", postfix = "\n"))

    @Test
    fun `fetchIngestStatus rejects a body that is not the status shape`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"artifacts":[]}"""))

        assertFailsWith<SerializationException> { client.fetchIngestStatus(listOf(UUID.randomUUID())) }
    }

    @Test
    fun `fetchIngestStatus surfaces an unreachable AI service as IOException`() = runTest {
        mockWebServer.shutdown()

        assertFailsWith<IOException> { client.fetchIngestStatus(listOf(UUID.randomUUID())) }
    }

    @Test
    fun `fetchIngestStatus gives up on a hung AI service after the status timeout`() = runTest {
        mockWebServer.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertFailsWith<HttpTimeoutException> { client.fetchIngestStatus(listOf(UUID.randomUUID())) }
    }

    @Test
    fun `indexDocument sends the document under its id and project to the ingest endpoint`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"artifact_id":"doc-1","chunk_count":1}"""),
        )
        val project = UUID.randomUUID()

        client.indexDocument(DocumentAiIngestRequest("doc-1", "note.md", "# Note", listOf(project.toString())))

        val request = mockWebServer.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/ingest", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains(""""artifact_id":"doc-1""""), body)
        assertTrue(body.contains(""""filename":"note.md""""), body)
        assertTrue(body.contains(""""content":"# Note""""), body)
        assertTrue(body.contains(""""projectIds":["$project"]"""), body)
    }

    @Test
    fun `indexDocument turns a refusal into IngestionResponseException`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(503).setBody("model down"))

        val error = assertFailsWith<IngestionResponseException> {
            client.indexDocument(DocumentAiIngestRequest("doc-1", "note.md", "# Note", emptyList()))
        }

        assertEquals("Failed to index the document (HTTP 503): model down", error.message)
    }
}
