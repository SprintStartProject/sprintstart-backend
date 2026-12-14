package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolSpecDto
import com.sprintstart.sprintstartbackend.assistant.external.ToolField
import com.sprintstart.sprintstartbackend.assistant.external.toolFields
import com.sprintstart.sprintstartbackend.interview.model.enums.AnswerConfidence

/**
 * The names and definitions of the five tools an interviewing agent has.
 *
 * The names are those of the interview prompt the AI service serves; renaming one here breaks the agent.
 */
internal object InterviewToolSpecs {
    const val RISK = "departure_risk"
    const val PROBES = "knowledge_probes"
    const val RECORDS = "check_records"
    const val RECORD = "record_answer"
    const val PROGRESS = "interview_progress"

    const val PATHS = "paths"
    const val QUESTION = "question"
    const val PROBE_ID = "probe_id"
    const val ANSWER = "answer"
    const val CONFIDENCE = "confidence"
    const val LINK = "link"

    /** The tools to mount on every hop of an interview turn. */
    val all: List<BuddyToolSpecDto> by lazy {
        listOf(
            spec(
                RISK,
                "The files only the leaving person knows, riskiest first, with why.",
                toolFields(required = emptyList()),
            ),
            spec(
                PROBES,
                "Exact lines worth asking about, strongest first, each with an id and a link. Lines already " +
                    "answered are left out. Without paths it scans the riskiest files.",
                probeFields(),
            ),
            spec(RECORDS, "Whether the project's records already answer a question about a probe.", recordsFields()),
            spec(
                RECORD,
                "Store an answer the person confirmed, linked to its probe. Only after they confirmed it.",
                recordFields(),
            ),
            spec(PROGRESS, "What has been recorded in this interview so far.", toolFields(required = emptyList())),
        )
    }

    private fun probeFields() =
        toolFields(ToolField(PATHS, "Files to scan; leave out for the riskiest.", "array"), required = emptyList())

    private fun recordsFields() =
        toolFields(
            ToolField(QUESTION, "The question as you would ask it."),
            ToolField(PROBE_ID, "The id of the probe it is about."),
            required = listOf(QUESTION),
        )

    private fun recordFields() =
        toolFields(
            ToolField(QUESTION, "The question as it was asked."),
            ToolField(ANSWER, "Their answer in their own words."),
            ToolField(CONFIDENCE, "How sure they were.", values = AnswerConfidence.entries.map { it.wire }),
            ToolField(PROBE_ID, "The id of the probe it is about."),
            ToolField(LINK, "The probe's link, exactly as the probe gave it."),
            required = listOf(QUESTION, ANSWER),
        )

    private fun spec(name: String, description: String, parameters: kotlinx.serialization.json.JsonObject) =
        BuddyToolSpecDto(name, description, parameters)
}
