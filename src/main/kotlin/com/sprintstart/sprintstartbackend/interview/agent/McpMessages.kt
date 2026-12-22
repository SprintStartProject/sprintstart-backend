package com.sprintstart.sprintstartbackend.interview.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The JSON-RPC messages of the Model Context Protocol that a client needs to call one tool, and the reading of
 * what the server answers.
 */
internal object McpMessages {
    private const val PROTOCOL_VERSION = "2025-06-18"
    private const val DATA = "data:"

    private val json = Json { ignoreUnknownKeys = true }

    const val INITIALIZE_ID = 1
    const val CALL_ID = 2

    /** The `initialize` request that opens a conversation with a server. */
    fun initialize(): String =
        request(INITIALIZE_ID, "initialize") {
            put("protocolVersion", PROTOCOL_VERSION)
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") {
                put("name", "sprintstart-exit-interview")
                put("version", "1")
            }
        }

    /** The notification that tells the server the client is ready; it has no id and no answer. */
    fun initialized(): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }.toString()

    /** A `tools/call` of [tool] with one text argument named [argument]. */
    fun callTool(tool: String, argument: String, value: String): String =
        request(CALL_ID, "tools/call") {
            put("name", tool)
            putJsonObject("arguments") { put(argument, value) }
        }

    /**
     * The text a `tools/call` answered with.
     *
     * A server may answer with plain JSON or with an event stream whose `data:` lines carry the JSON; both are
     * read. The text parts of the result are joined.
     *
     * @throws McpFailure if the server answered with an error, flagged the result as an error, or said nothing.
     */
    fun toolText(body: String): String {
        val result = resultOf(messageIn(body))
        val text = (result["content"] as? JsonArray)
            .orEmpty()
            .map { it.jsonObject }
            .filter { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
            .joinToString("\n") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            .trim()
        if (result["isError"]?.jsonPrimitive?.contentOrNull == "true") throw McpFailure(text.ifEmpty { "tool error" })
        if (text.isEmpty()) throw McpFailure("The tool answered with no text")
        return text
    }

    private fun resultOf(message: JsonObject): JsonObject {
        message["error"]?.let { throw McpFailure(it.jsonObject["message"]?.jsonPrimitive?.contentOrNull ?: "error") }
        return message["result"]?.jsonObject ?: throw McpFailure("The server sent no result")
    }

    private fun messageIn(body: String): JsonObject {
        val payload = body
            .lineSequence()
            .filter { it.startsWith(DATA) }
            .map { it.removePrefix(DATA).trim() }
            .lastOrNull()
            ?: body
        return runCatching { json.parseToJsonElement(payload).jsonObject }
            .getOrElse { throw McpFailure("The server did not answer in JSON-RPC") }
    }

    private fun request(id: Int, method: String, params: JsonObjectBuilder.() -> Unit) =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", buildJsonObject(params))
        }.toString()
}
