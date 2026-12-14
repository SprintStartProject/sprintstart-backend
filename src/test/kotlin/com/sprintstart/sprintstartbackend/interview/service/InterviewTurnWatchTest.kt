package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.assistant.external.BuddyAgentMessageDto
import com.sprintstart.sprintstartbackend.assistant.external.BuddyToolCallDto
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class InterviewTurnWatchTest {
    private fun said(role: String, text: String) = BuddyAgentMessageDto(role = role, content = text)

    private val watch = InterviewTurnWatch(emptyList())

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Recorded. Let me see what's left across the risky areas.",
            "Recorded with \"think-so.\" Last probe: line 92 says do not reorder.",
            "Got it. \"Fairly sure\" -> recorded as think-so.",
            "Thanks. I have recorded that for the people who take over.",
            "Saved.\n\nWhy 640?",
        ],
    )
    fun `a reply that says it recorded something no call saved is corrected`(reply: String) {
        assertThat(watch.correction(reply)).contains("record_answer")
    }

    @Test
    fun `a recording claim stands when record_answer succeeded in the turn`() {
        watch.saw(BuddyToolCallDto("t1", InterviewToolSpecs.RECORD), """{"recorded":true,"id":"a1"}""")

        assertThat(watch.correction("Recorded. Next: line 92. Why?")).isNull()
    }

    @Test
    fun `a record_answer that failed does not back a claim`() {
        watch.saw(BuddyToolCallDto("t1", InterviewToolSpecs.RECORD), """{"error":"An answer is required"}""")

        assertThat(watch.correction("Recorded. Next question.")).contains("record_answer")
    }

    @Test
    fun `another tool's recorded count does not back a claim`() {
        watch.saw(BuddyToolCallDto("t1", InterviewToolSpecs.PROGRESS), """{"recorded":2,"openProbes":[]}""")

        assertThat(watch.correction("Recorded.")).contains("record_answer")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Understood. Let me check progress and look at the riskiest files.",
            "Clear, let me pull the next probe",
        ],
    )
    fun `a reply that promises an action and stops is corrected`(reply: String) {
        assertThat(watch.correction(reply)).contains("Do it now")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "ExportJob.java, line 88: maxBatch = 640. Why 640, and what happens above it?",
            "Let me know when you are ready.",
            "Let me ask about something else: who do you call when the export fails?",
            "That is not recorded yet, since you were not sure. Which bank is it?",
            "I have not saved it. Is that right?",
            "Got it. I'll record that once you say yes.",
        ],
    )
    fun `an ordinary question is left alone`(reply: String) {
        assertThat(watch.correction(reply)).isNull()
    }

    @Test
    fun `a turn is corrected once`() {
        assertThat(watch.correction("Recorded.")).isNotNull()

        assertThat(watch.correction("Recorded.")).isNull()
    }

    private val readBack = said("assistant", "So 640 is the largest batch the endpoint accepts. Is that right?")

    @ParameterizedTest
    @ValueSource(strings = ["Yes, that is right.", "yeah", "Correct, but I am only fairly sure.", "That's right"])
    fun `a confirmed read-back that nothing saved is corrected`(confirmation: String) {
        val confirmed = InterviewTurnWatch(listOf(readBack, said("user", confirmation)))

        assertThat(confirmed.correction("Why is the next value 5?")).contains("record_answer")
    }

    @Test
    fun `a confirmed read-back that record_answer saved is left alone`() {
        val confirmed = InterviewTurnWatch(listOf(readBack, said("user", "Yes")))
        confirmed.saw(BuddyToolCallDto("t1", InterviewToolSpecs.RECORD), """{"recorded":true,"id":"a1"}""")

        assertThat(confirmed.correction("Next: line 92. Why?")).isNull()
    }

    @Test
    fun `an answer to an ordinary question is not mistaken for a confirmation`() {
        val ordinary = said("assistant", "Why 640, and what happens above it?")
        val answered = InterviewTurnWatch(listOf(ordinary, said("user", "Yes, it is the endpoint limit")))

        assertThat(answered.correction("So the endpoint limits it. Is that right?")).isNull()
    }

    @Test
    fun `a reply that is not a confirmation of the read-back is not corrected`() {
        val denied = InterviewTurnWatch(listOf(readBack, said("user", "No, it is 700 now.")))

        assertThat(denied.correction("Thanks. So 700. Is that right?")).isNull()
    }
}
