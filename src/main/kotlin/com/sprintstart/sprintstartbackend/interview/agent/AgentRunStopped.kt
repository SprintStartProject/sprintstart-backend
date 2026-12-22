package com.sprintstart.sprintstartbackend.interview.agent

/** A run that put the interview's questions to the leaver's agent had to stop. */
class AgentRunStopped(
    message: String,
) : RuntimeException(message)
