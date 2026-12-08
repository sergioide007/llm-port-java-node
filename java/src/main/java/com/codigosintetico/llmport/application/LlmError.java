package com.codigosintetico.llmport.application;

public record LlmError(Category category, String code, String message, boolean retryable) {
    public enum Category { TRANSIENT, VALIDATION, BUSINESS, PERMISSION }
}
