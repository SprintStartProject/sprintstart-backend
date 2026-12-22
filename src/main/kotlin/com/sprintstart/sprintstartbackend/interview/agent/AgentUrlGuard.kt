package com.sprintstart.sprintstartbackend.interview.agent

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.net.InetAddress
import java.net.URI

/**
 * Decides which addresses the backend may call on behalf of a leaver.
 *
 * The leaver supplies the address, so without a guard it would be a way to make the backend call things inside
 * its own network. Only https is allowed, and only to hosts that resolve to public addresses; a local
 * deployment may allow plain http to its own machine with `sprintstart.interview.agent.allow-local`.
 */
@Component
class AgentUrlGuard(
    @Value("\${sprintstart.interview.agent.allow-local:false}") private val allowLocal: Boolean,
) {
    /**
     * The address as a [URI] when it may be called.
     *
     * @throws ResponseStatusException 400 if it is not an https address of a public host.
     */
    fun check(url: String): URI {
        val uri = runCatching { URI.create(url.trim()) }.getOrNull()
        val reason = uri?.let(::reasonToRefuse) ?: "That is not an address"
        if (reason.isNotEmpty() && uri?.let { allowedHere(it) } != true) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, reason)
        }
        return requireNotNull(uri) { "A checked address is an address" }
    }

    private fun allowedHere(uri: URI) = allowLocal && uri.host != null && uri.scheme in setOf("http", "https")

    private fun reasonToRefuse(uri: URI): String {
        val host = uri.host ?: return "That is not an address"
        val found = addressesOf(host)
        return when {
            uri.scheme != "https" -> "Only https addresses can be called"
            found.isEmpty() || found.any { it.isLocal() } -> "That address is not a public host"
            else -> ""
        }
    }

    private fun addressesOf(host: String): List<InetAddress> =
        runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())

    private fun InetAddress.isLocal() =
        isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress
}
