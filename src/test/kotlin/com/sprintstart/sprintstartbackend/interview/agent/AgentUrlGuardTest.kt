package com.sprintstart.sprintstartbackend.interview.agent

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

class AgentUrlGuardTest {
    private val strict = AgentUrlGuard(allowLocal = false)
    private val local = AgentUrlGuard(allowLocal = true)

    private fun refusal(guard: AgentUrlGuard, url: String): HttpStatus {
        val failure = assertThatThrownBy { guard.check(url) }.isInstanceOf(ResponseStatusException::class.java)
        return (failure.actual() as ResponseStatusException).statusCode as HttpStatus
    }

    @Test
    fun `an https address of a public host is allowed`() {
        assertThat(strict.check("https://8.8.8.8/mcp").host).isEqualTo("8.8.8.8")
    }

    @Test
    fun `plain http is refused`() {
        assertThat(refusal(strict, "http://8.8.8.8/mcp")).isEqualTo(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `addresses inside the network are refused`() {
        listOf(
            "https://127.0.0.1/mcp",
            "https://localhost/mcp",
            "https://10.1.2.3/mcp",
            "https://192.168.0.5/mcp",
            "https://169.254.169.254/latest",
            "https://0.0.0.0/mcp",
        ).forEach { assertThat(refusal(strict, it)).isEqualTo(HttpStatus.BAD_REQUEST) }
    }

    @Test
    fun `a host that does not resolve is refused`() {
        assertThat(refusal(strict, "https://no-such-host.invalid/mcp")).isEqualTo(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `something that is not an address is refused`() {
        assertThat(refusal(strict, "not a url")).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(refusal(strict, "file:///etc/passwd")).isEqualTo(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `a local deployment may allow its own machine over plain http`() {
        assertThat(local.check("http://localhost:9100/mcp").port).isEqualTo(9100)
    }
}
