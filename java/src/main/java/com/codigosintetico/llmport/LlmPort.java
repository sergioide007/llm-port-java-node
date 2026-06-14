package com.codigosintetico.llmport;

/**
 * The port: the inner ring's contract. It knows no provider.
 * "The model is a detail." — Clean Architecture applied to agents (Martin, 2017).
 */
public interface LlmPort {
    LlmResult complete(String system, String user, TaskTier tier);
}
