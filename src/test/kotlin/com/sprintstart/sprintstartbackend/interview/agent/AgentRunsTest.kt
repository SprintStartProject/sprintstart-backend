package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class AgentRunsTest {
    private val runs = AgentRuns()
    private val session = InterviewSessionId(UUID.randomUUID())

    @Test
    fun `a session that never ran is not running and has no failure`() {
        assertThat(runs.stateOf(session).running).isFalse()
        assertThat(runs.stateOf(session).failure).isNull()
    }

    @Test
    fun `a run can begin once while it goes on`() {
        assertThat(runs.begin(session)).isTrue()
        assertThat(runs.stateOf(session).running).isTrue()
        assertThat(runs.begin(session)).isFalse()
    }

    @Test
    fun `a run that is over can be followed by another and remembers why it stopped`() {
        runs.begin(session)
        runs.finish(session, "The agent said no")

        assertThat(runs.stateOf(session).running).isFalse()
        assertThat(runs.stateOf(session).failure).isEqualTo("The agent said no")
        assertThat(runs.begin(session)).isTrue()
        assertThat(runs.stateOf(session).failure).isNull()
    }

    @Test
    fun `a follower hears the state it joins at, every step and the end, and then the flow is over`() = runTest {
        runs.begin(session)
        val heard = async(start = CoroutineStart.UNDISPATCHED) { runs.changes(session).toList() }

        runs.progressed(session)
        runs.progressed(session)
        runs.finish(session, "The agent said no")

        assertThat(heard.await().map { it.running }).containsExactly(true, true, true, false)
        assertThat(heard.await().last().failure).isEqualTo("The agent said no")
    }

    @Test
    fun `a follower of a run that is over hears its state once and is done`() = runTest {
        runs.begin(session)
        runs.finish(session)

        assertThat(runs.changes(session).toList().map { it.running }).containsExactly(false)
    }

    @Test
    fun `a follower of a session that never ran hears that nothing runs`() = runTest {
        assertThat(runs.changes(session).toList().map { it.running }).containsExactly(false)
    }

    @Test
    fun `steps of another session are not heard`() = runTest {
        val other = InterviewSessionId(UUID.randomUUID())
        runs.begin(session)
        val heard = async(start = CoroutineStart.UNDISPATCHED) { runs.changes(session).toList() }

        runs.begin(other)
        runs.progressed(other)
        runs.finish(session)

        assertThat(heard.await().map { it.running }).containsExactly(true, false)
    }
}
