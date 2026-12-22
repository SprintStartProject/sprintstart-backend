package com.sprintstart.sprintstartbackend.interview.agent

/**
 * Where the leaver's own agent can be asked: an MCP endpoint and, if it wants one, a bearer token.
 *
 * It is held for one run and never stored.
 *
 * @property url The endpoint of the agent's MCP server.
 * @property token The bearer token the server wants, or null.
 * @property tool The name of the tool that answers a question; `answer_question` unless the leaver names another.
 */
data class LeaverAgentConnection(
    val url: String,
    val token: String? = null,
    val tool: String = DEFAULT_TOOL,
) {
    companion object {
        const val DEFAULT_TOOL = "answer_question"
    }
}
