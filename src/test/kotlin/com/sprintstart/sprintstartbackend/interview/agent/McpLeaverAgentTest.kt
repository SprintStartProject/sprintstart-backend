package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.shared.web.WebClient
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.http.HttpClient

class McpLeaverAgentTest {
    private val received = mutableListOf<Pair<String, String?>>()
    private var reply: (String) -> Pair<Int, String> = { body -> 200 to textResult(body) }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/mcp") { exchange -> handle(exchange) }
        start()
    }
    private val agent = McpLeaverAgent(
        WebClient(HttpClient.newHttpClient(), Json),
        AgentUrlGuard(allowLocal = true),
    )

    @AfterEach
    fun stop() = server.stop(0)

    private fun url() = "http://127.0.0.1:${server.address.port}/mcp"

    private fun textResult(request: String): String =
        if ("tools/call" in request) {
            """{"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"The provider allows 640"}]}}"""
        } else {
            """{"jsonrpc":"2.0","id":1,"result":{}}"""
        }

    private fun handle(exchange: HttpExchange) {
        val body = exchange.requestBody.readAllBytes().decodeToString()
        received += body to exchange.requestHeaders.getFirst("Authorization")
        val (status, answer) = reply(body)
        val bytes = answer.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }

    @Test
    fun `it opens the conversation, says it is ready and calls the tool with the question`() = runTest {
        val answer = agent.ask(LeaverAgentConnection(url()), "Why 640?")

        assertThat(answer).isEqualTo("The provider allows 640")
        assertThat(received.map { it.first }).hasSize(3)
        assertThat(received[0].first).contains("initialize")
        assertThat(received[1].first).contains("notifications/initialized")
        assertThat(received[2].first).contains("tools/call", "answer_question", "Why 640?")
    }

    @Test
    fun `it sends the token as a bearer token and calls the tool the leaver named`() = runTest {
        agent.ask(LeaverAgentConnection(url(), token = "secret", tool = "ask_me"), "Why?")

        assertThat(received.map { it.second }).containsOnly("Bearer secret")
        assertThat(received.last().first).contains("ask_me")
    }

    @Test
    fun `without a token it sends no authorization`() = runTest {
        agent.ask(LeaverAgentConnection(url()), "Why?")

        assertThat(received.map { it.second }).containsOnlyNulls()
    }

    @Test
    fun `an answer that arrives as an event stream is read`() = runTest {
        reply = { body ->
            200 to if ("tools/call" in body) {
                "event: message\ndata: {\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"Streamed\"}]}}\n\n"
            } else {
                "{}"
            }
        }

        assertThat(agent.ask(LeaverAgentConnection(url()), "Why?")).isEqualTo("Streamed")
    }

    @Test
    fun `a server that answers with an error status is a failure naming the status`() = runTest {
        reply = { 401 to "no" }

        assertThatThrownBy { kotlinx.coroutines.runBlocking { agent.ask(LeaverAgentConnection(url()), "Why?") } }
            .isInstanceOf(McpFailure::class.java)
            .hasMessageContaining("401")
    }

    @Test
    fun `an agent that cannot be reached is a failure that says so`() = runTest {
        val address = url()
        server.stop(0)

        assertThatThrownBy { runBlocking { agent.ask(LeaverAgentConnection(address), "Why?") } }
            .isInstanceOf(McpFailure::class.java)
            .hasMessageContaining("could not be reached")
    }

    @Test
    fun `an address the guard refuses is never called`() {
        val strict = McpLeaverAgent(WebClient(HttpClient.newHttpClient(), Json), AgentUrlGuard(allowLocal = false))

        assertThatThrownBy { runBlocking { strict.ask(LeaverAgentConnection(url()), "Why?") } }
            .isInstanceOf(org.springframework.web.server.ResponseStatusException::class.java)
        assertThat(received).isEmpty()
    }
}
