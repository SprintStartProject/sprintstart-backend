package com.sprintstart.sprintstartbackend.interview.model.response

/**
 * Whether the leaver's agent is being interviewed in a session.
 *
 * @property running True while the interview is still putting questions to the agent.
 * @property failure Why the last run stopped early, or null if it did not.
 */
data class AgentRunResponse(
    val running: Boolean,
    val failure: String? = null,
)
