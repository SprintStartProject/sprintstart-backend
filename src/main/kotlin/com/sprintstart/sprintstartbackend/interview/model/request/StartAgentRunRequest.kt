package com.sprintstart.sprintstartbackend.interview.model.request

import com.sprintstart.sprintstartbackend.interview.agent.LeaverAgentConnection
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * Where the leaver's agent is and how to ask it.
 *
 * @property url The https address of the agent's MCP endpoint.
 * @property token The bearer token the endpoint wants, if any. It is used for this run only and never stored.
 * @property tool The tool of the endpoint that answers a question; `answer_question` when left out.
 */
data class StartAgentRunRequest(
    @field:NotBlank
    @field:Size(max = MAX_URL)
    val url: String,
    @field:Size(max = MAX_TOKEN)
    val token: String? = null,
    @field:Size(max = MAX_TOOL)
    val tool: String? = null,
) {
    /** The connection this request describes: blank tokens and tools count as left out. */
    fun toConnection(): LeaverAgentConnection =
        LeaverAgentConnection(
            url = url,
            token = token?.takeIf { it.isNotBlank() },
            tool = tool?.takeIf { it.isNotBlank() } ?: LeaverAgentConnection.DEFAULT_TOOL,
        )

    companion object {
        const val MAX_URL = 2048
        const val MAX_TOKEN = 4096
        const val MAX_TOOL = 128
    }
}
