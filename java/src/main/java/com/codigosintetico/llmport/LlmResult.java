package com.codigosintetico.llmport;

/** The port's return type: provider-agnostic, with the usage the CIU needs. */
public record LlmResult(String text, int inputTokens,
                        int outputTokens, String modelUsed) {}
