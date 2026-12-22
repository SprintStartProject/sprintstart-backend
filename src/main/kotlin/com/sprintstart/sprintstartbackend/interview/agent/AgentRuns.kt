package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import com.sprintstart.sprintstartbackend.interview.model.response.AgentRunResponse
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.transformWhile
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * Which sessions are putting questions to the leaver's agent right now, and why the last run of a session
 * stopped early.
 *
 * It lives in memory: a run does not survive a restart of the backend, and the leaver starts another. Whoever
 * follows a run through [changes] hears every step of it as it happens.
 */
@Component
class AgentRuns {
    private val states = ConcurrentHashMap<InterviewSessionId, AgentRunResponse>()
    private val feeds = ConcurrentHashMap<InterviewSessionId, MutableSharedFlow<AgentRunResponse>>()

    private fun feed(session: InterviewSessionId) =
        feeds.computeIfAbsent(session) {
            MutableSharedFlow(extraBufferCapacity = FEED_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        }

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
        if (started) announce(session)
        return started
    }

    /** Marks the run of [session] as over, with the reason when it stopped early. */
    fun finish(session: InterviewSessionId, failure: String? = null) {
        states[session] = AgentRunResponse(running = false, failure = failure)
        announce(session)
    }

    /** Tells whoever follows [session]'s run that something happened in it: a turn is over and its words are saved. */
    fun progressed(session: InterviewSessionId) = announce(session)

    private fun announce(session: InterviewSessionId) {
        feed(session).tryEmit(stateOf(session))
    }

    /**
     * The state of [session]'s run as it is now, then once more at every step, ending with the state in which the
     * run is over; a run that is over already gives only that state.
     */
    fun changes(session: InterviewSessionId): Flow<AgentRunResponse> =
        feed(session)
            .onSubscription { emit(stateOf(session)) }
            .transformWhile { state ->
                emit(state)
                state.running
            }

    /** The state of [session]'s run; not running, with no failure, if it never had one. */
    fun stateOf(session: InterviewSessionId): AgentRunResponse = states[session] ?: AgentRunResponse(running = false)

    private companion object {
        /** Steps a slow follower may fall behind before it misses the oldest; each one only says "look again". */
        const val FEED_BUFFER = 64
    }
}
