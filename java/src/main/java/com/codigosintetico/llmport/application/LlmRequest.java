package com.codigosintetico.llmport.application;

import com.codigosintetico.llmport.domain.TaskTier;

public record LlmRequest(String system, String user, TaskTier tier, int maxOutputTokens) {}
