package com.sprintstart.sprintstartbackend.interview.agent

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class McpMessagesTest {
    @Test
    fun `the conversation opens with initialize and then says it is ready`() {
        assertThat(McpMessages.initialize()).contains("\"method\":\"initialize\"", "\"id\":1", "\"jsonrpc\":\"2.0\"")
        assertThat(McpMessages.initialized())
            .contains("notifications/initialized")
            .doesNotContain("\"id\"")
    }

    @Test
    fun `a tool call names the tool and carries the question`() {
        val body = McpMessages.callTool("answer_question", "question", "Why 640?")

        assertThat(
            body,
        ).contains("\"method\":\"tools/call\"", "\"name\":\"answer_question\"", "\"question\":\"Why 640?\"")
    }

    @Test
    fun `the text parts of a plain JSON answer are joined`() {
        val body = """{"jsonrpc":"2.0","id":2,"result":{"content":[
            {"type":"text","text":"The provider limit"},{"type":"image","data":"x"},{"type":"text","text":"is 640"}]}}"""

        assertThat(McpMessages.toolText(body)).isEqualTo("The provider limit\nis 640")
    }

    @Test
    fun `an answer sent as an event stream is read from its last data line`() {
        val body = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":" +
            "[{\"type\":\"text\",\"text\":\"Seven\"}]}}\n\n"

        assertThat(McpMessages.toolText(body)).isEqualTo("Seven")
    }

    @Test
    fun `an error of the server is a failure with its message`() {
        val body = """{"jsonrpc":"2.0","id":2,"error":{"code":-32601,"message":"No such tool"}}"""

        assertThatThrownBy {
            McpMessages.toolText(
                body,
            )
        }.isInstanceOf(McpFailure::class.java).hasMessage("No such tool")
    }

    @Test
    fun `a result flagged as an error is a failure with its text`() {
        val body = """{"result":{"isError":true,"content":[{"type":"text","text":"Memory is locked"}]}}"""

        assertThatThrownBy {
            McpMessages.toolText(
                body,
            )
        }.isInstanceOf(McpFailure::class.java).hasMessage("Memory is locked")
    }

    @Test
    fun `an answer without any text is a failure`() {
        assertThatThrownBy { McpMessages.toolText("""{"result":{"content":[]}}""") }
            .isInstanceOf(McpFailure::class.java)
            .hasMessageContaining("no text")
    }

    @Test
    fun `an answer without a result is a failure`() {
        assertThatThrownBy { McpMessages.toolText("""{"jsonrpc":"2.0","id":2}""") }
            .isInstanceOf(McpFailure::class.java)
            .hasMessageContaining("no result")
    }

    @Test
    fun `something that is not JSON-RPC is a failure`() {
        assertThatThrownBy { McpMessages.toolText("<html>nope</html>") }
            .isInstanceOf(McpFailure::class.java)
            .hasMessageContaining("JSON-RPC")
    }
}
