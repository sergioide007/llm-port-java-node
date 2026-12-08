package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.LlmError;
import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;

/** Null Object: un proveedor mal configurado no rompe nada, solo falla cerrado. */
public final class UnavailablePort implements LlmPort {
    private final String code;
    private final String message;

    public UnavailablePort(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public LlmResult execute(LlmRequest request) {
        return LlmResult.failure(LlmError.Category.PERMISSION, code, message, false);
    }
}
