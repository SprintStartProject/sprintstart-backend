package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.shared.web.WebClient
import com.sprintstart.sprintstartbackend.shared.web.WebClientException
import org.springframework.stereotype.Component
import java.io.IOException
import java.time.Duration

/**
 * Asks the leaver's agent over MCP, by calling the tool the agent offers for answering a question.
 *
 * It speaks the streamable HTTP transport to a server that keeps no session between requests: it opens the
 * conversation, says it is ready and calls the tool. The address is checked by [AgentUrlGuard] first.
 */
@Component
class McpLeaverAgent(
    private val web: WebClient,
    private val guard: AgentUrlGuard,
) : LeaverAgent {
    override suspend fun ask(connection: LeaverAgentConnection, question: String): String {
        val uri = guard.check(connection.url)
        try {
            post(uri.toString(), connection, McpMessages.initialize())
            post(uri.toString(), connection, McpMessages.initialized())
            return McpMessages.toolText(
                post(uri.toString(), connection, McpMessages.callTool(connection.tool, QUESTION, question)),
            )
        } catch (e: WebClientException) {
            throw McpFailure("The agent answered with HTTP ${e.statusCode}", e)
        } catch (e: IOException) {
            throw McpFailure("The agent could not be reached: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    private suspend fun post(url: String, connection: LeaverAgentConnection, body: String): String {
        val request = web
            .post()
            .uri(url)
            .headers("Accept" to ACCEPT)
            .rawBody(body)
            .let { builder -> connection.token?.let { builder.header("Authorization", "Bearer $it") } ?: builder }
        return request.sync(TIMEOUT).performRaw()
    }

    private companion object {
        const val QUESTION = "question"
        const val ACCEPT = "application/json, text/event-stream"
        val TIMEOUT: Duration = Duration.ofSeconds(60)
    }
}
