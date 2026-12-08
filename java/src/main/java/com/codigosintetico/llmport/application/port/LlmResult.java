package com.codigosintetico.llmport.application.port;

/**
 * The port's return type: provider-agnostic. Carries the raw text plus the
 * usage data an auditor or a cost dashboard needs — regardless of vendor.
 */
public record LlmResult(String text, int inputTokens,
                        int outputTokens, String modelUsed) {}
