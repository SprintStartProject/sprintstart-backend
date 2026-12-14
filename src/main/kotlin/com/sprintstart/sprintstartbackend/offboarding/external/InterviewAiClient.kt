package com.sprintstart.sprintstartbackend.offboarding.external

import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiInterviewRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiInterviewResponse
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiProbeResponse
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsRequest
import com.sprintstart.sprintstartbackend.offboarding.model.ai.AiRecordsResponse
import com.sprintstart.sprintstartbackend.offboarding.model.exception.InterviewAiException
import com.sprintstart.sprintstartbackend.shared.config.ApplicationConfig
import com.sprintstart.sprintstartbackend.shared.web.WebClient
import com.sprintstart.sprintstartbackend.shared.web.WebClientException
import org.springframework.stereotype.Component
import java.net.URI

/**
 * The offboarding module's HTTP wrapper for the AI service's interview planner.
 *
 * It only maps the call onto [WebClient] and turns transport failures into [InterviewAiException];
 * what is sent is decided by the service above.
 */
@Component
class InterviewAiClient(
    private val webClient: WebClient,
    private val applicationConfig: ApplicationConfig,
) {
    /**
     * Asks the AI service for the questions worth a leaver's time.
     *
     * @throws InterviewAiException if the AI service answers with a non-2xx status.
     */
    suspend fun planInterview(request: AiInterviewRequest): AiInterviewResponse =
        try {
            webClient
                .post()
                .uri(URI.create("${applicationConfig.ai.baseUrl}/api/v1/offboarding/interview-questions"))
                .body(request)
                .sync()
                .perform<AiInterviewResponse>()
        } catch (e: WebClientException) {
            throw InterviewAiException("Failed to plan the interview (HTTP ${e.statusCode}): ${e.body}", e)
        }

    /**
     * Asks the AI service for the lines of [request]'s files that may hide unwritten knowledge.
     *
     * @throws InterviewAiException if the AI service answers with a non-2xx status.
     */
    suspend fun findProbes(request: AiProbeRequest): AiProbeResponse =
        post("knowledge-probes", request, "find the knowledge probes")

    /**
     * Asks the AI service whether the project's records already answer [request]'s questions.
     *
     * @throws InterviewAiException if the AI service answers with a non-2xx status.
     */
    suspend fun checkRecords(request: AiRecordsRequest): AiRecordsResponse =
        post("records-check", request, "check the records")

    private suspend inline fun <reified Request : Any, reified Response : Any> post(
        endpoint: String,
        request: Request,
        doing: String,
    ): Response =
        try {
            webClient
                .post()
                .uri(URI.create("${applicationConfig.ai.baseUrl}/api/v1/offboarding/$endpoint"))
                .body(request)
                .sync()
                .perform<Response>()
        } catch (e: WebClientException) {
            throw InterviewAiException("Failed to $doing (HTTP ${e.statusCode}): ${e.body}", e)
        }
}
