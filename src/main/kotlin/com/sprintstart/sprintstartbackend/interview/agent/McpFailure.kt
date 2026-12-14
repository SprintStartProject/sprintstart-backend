package com.sprintstart.sprintstartbackend.interview.agent

/** A server that speaks MCP could not be asked, or answered with an error. */
class McpFailure(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
