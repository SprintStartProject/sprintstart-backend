package com.sprintstart.sprintstartbackend.interview.agent

import com.sprintstart.sprintstartbackend.interview.model.InterviewSessionId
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
}
