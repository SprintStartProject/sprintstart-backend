package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.response.AgentRunResponse
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * Which sessions are putting questions to the leaver's agent right now, and why the last run of a session
 * stopped early.
 *
 * It lives in memory: a run does not survive a restart of the backend, and the leaver starts another.
 */
@Component
class AgentRuns {
    private val states = ConcurrentHashMap<InterviewSessionId, AgentRunResponse>()

    /** Marks [session] as running; false if it already is, and nothing changes. */
    fun begin(session: InterviewSessionId): Boolean {
        var started = false
        states.compute(session) { _, old ->
            if (old?.running == true) {
                old
            } else {
                started = true
                AgentRunResponse(running = true)
            }
        }
        return started
    }

    /** Marks the run of [session] as over, with the reason when it stopped early. */
    fun finish(session: InterviewSessionId, failure: String? = null) {
        states[session] = AgentRunResponse(running = false, failure = failure)
    }

    /** The state of [session]'s run; not running, with no failure, if it never had one. */
    fun stateOf(session: InterviewSessionId): AgentRunResponse = states[session] ?: AgentRunResponse(running = false)
}
