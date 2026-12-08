package com.codigosintetico.llmport.application;

/** El contrato: un resultado, nunca una excepción. Los adaptadores traducen todo fallo a Failure. */
public sealed interface LlmResult permits LlmResult.Success, LlmResult.Failure {
    enum StopReason { END_TURN, MAX_TOKENS, OTHER }

    record TokenUsage(long input, long output) {}

    record Success(String content, StopReason stopReason, TokenUsage tokens, String provider, String model) implements LlmResult {}

    record Failure(LlmError error) implements LlmResult {}

    static Failure failure(LlmError.Category category, String code, String message, boolean retryable) {
        return new Failure(new LlmError(category, code, message, retryable));
    }
}
