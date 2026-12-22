package com.sprintstart.sprintstartbackend.interview.service

import com.sprintstart.sprintstartbackend.shared.failure.recovering
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

/**
 * Publishes an answer once the leaver's confirmation of it is stored.
 *
 * It runs on its own coroutine after the commit, so a slow or unreachable corpus never delays or undoes the
 * confirmation. A failure is logged with the answer's id; the manager can publish the departure again.
 */
@Component
class AnswerPublishingListener(
    private val publisher: AnswerPublisher,
    private val applicationScope: CoroutineScope,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun onConfirmed(event: AnswerConfirmed) {
        applicationScope.launch {
            recovering(
                fallback = { e -> logger.error("Answer {} could not be made searchable", event.answer.value, e) },
            ) {
                publisher.publish(event.answer)
            }
        }
    }
}
