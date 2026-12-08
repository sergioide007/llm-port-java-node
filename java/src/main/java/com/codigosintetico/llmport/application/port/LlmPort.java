package com.codigosintetico.llmport.application.port;

import com.codigosintetico.llmport.domain.TaskTier;

/**
 * The port: the application's contract with "an LLM". It knows no provider,
 * no SDK, no model id — only a task tier chosen by policy.
 * "The model is a detail." — Clean Architecture applied to agents (Martin, 2017).
 */
public interface LlmPort {

    /**
     * @param system the system prompt (policy-owned, versioned)
     * @param user   the user prompt built by the use case
     * @param tier   the capability tier the policy decided this task deserves
     */
    LlmResult complete(String system, String user, TaskTier tier);
}
