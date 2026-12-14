package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.entity.IssuedProbe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A probe as the agent reads it: its short id, the line, why it matters and where to read it. */
internal fun IssuedProbe.toToolJson(): JsonObject =
    buildJsonObject {
        put("id", ref)
        put("path", path)
        put("line", line)
        put("excerpt", excerpt)
        put("reason", reason)
        link?.let { put("link", it) }
    }

/** What a tool says when it could not do what was asked, so the agent can correct itself. */
internal fun toolFailure(message: String): JsonObject = buildJsonObject { put("error", message) }

/** The failure for a probe id the interview never handed out. */
internal fun unknownProbe(ref: String): JsonObject =
    toolFailure("There is no probe $ref in this interview; use an id from knowledge_probes")
