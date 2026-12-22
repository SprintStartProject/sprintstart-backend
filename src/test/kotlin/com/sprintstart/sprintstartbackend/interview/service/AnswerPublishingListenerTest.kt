package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.interview.model.InterviewAnswerId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Test
import java.util.UUID

class AnswerPublishingListenerTest {
    private val publisher = mockk<AnswerPublisher>()
    private val listener = AnswerPublishingListener(publisher, CoroutineScope(Dispatchers.Unconfined))
    private val event = AnswerConfirmed(InterviewAnswerId(UUID.randomUUID()))

    @Test
    fun `a confirmed answer is published`() {
        coEvery { publisher.publish(event.answer) } returns true

        listener.onConfirmed(event)

        coVerify(exactly = 1) { publisher.publish(event.answer) }
    }

    @Test
    fun `a corpus that is down does not take the confirmation down with it`() {
        coEvery { publisher.publish(event.answer) } throws AnswerIndexException("down")

        listener.onConfirmed(event)

        coVerify(exactly = 1) { publisher.publish(event.answer) }
    }
}
