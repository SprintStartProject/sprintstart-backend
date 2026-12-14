package com.sprintstart.sprintstartbackend.interview.model.request

import com.sprintstart.sprintstartbackend.interview.agent.LeaverAgentConnection
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class StartAgentRunRequestTest {
    @Test
    fun `a request with only an address uses the default tool and no token`() {
        val connection = StartAgentRunRequest("https://agent.example/mcp").toConnection()

        assertThat(connection).isEqualTo(LeaverAgentConnection("https://agent.example/mcp", null, "answer_question"))
    }

    @Test
    fun `blank tokens and tools count as left out`() {
        val connection = StartAgentRunRequest("https://agent.example/mcp", "  ", "").toConnection()

        assertThat(connection.token).isNull()
        assertThat(connection.tool).isEqualTo("answer_question")
    }

    @Test
    fun `a token and a tool the leaver gave are kept`() {
        val connection = StartAgentRunRequest("https://agent.example/mcp", "secret", "ask").toConnection()

        assertThat(connection.token).isEqualTo("secret")
        assertThat(connection.tool).isEqualTo("ask")
    }
}
