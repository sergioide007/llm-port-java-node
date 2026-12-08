package com.codigosintetico.llmport.application;

@FunctionalInterface
public interface LlmPort {
    LlmResult execute(LlmRequest request);
}
