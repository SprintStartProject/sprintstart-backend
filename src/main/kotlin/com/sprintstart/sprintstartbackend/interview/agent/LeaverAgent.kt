package com.sprintstart.sprintstartbackend.interview.agent

/** The leaving member's own AI agent, as the interview can put a question to it. */
fun interface LeaverAgent {
    /**
     * Asks [question] and returns what the agent answers.
     *
     * @throws McpFailure if the agent could not be reached or answered with an error.
     */
    suspend fun ask(connection: LeaverAgentConnection, question: String): String
}
