package com.codigosintetico.llmport.application;

import java.util.ArrayList;
import java.util.List;

/** Cadena de respaldo: el primero que responde. Ante cualquier fallo prueba el siguiente; el tope de gasto lo aplica cada proveedor de pago. */
public final class ProviderChain implements LlmPort {
    public record Named(String name, LlmPort port) {}

    private final List<Named> ports;

    public ProviderChain(List<Named> ports) { this.ports = List.copyOf(ports); }

    @Override
    public LlmResult execute(LlmRequest req) {
        List<String> seen = new ArrayList<>();
        for (Named n : ports) {
            LlmResult r;
            try {
                r = n.port().execute(req);
            } catch (RuntimeException e) {
                r = LlmResult.failure(LlmError.Category.TRANSIENT, "PORT_THREW", "el puerto lanzó una excepción", true);
            }
            if (r instanceof LlmResult.Success) return r;
            seen.add(n.name() + ":" + ((LlmResult.Failure) r).error().code());
        }
        return LlmResult.failure(LlmError.Category.TRANSIENT, "ALL_PROVIDERS_FAILED", seen.isEmpty() ? "sin proveedores" : String.join(", ", seen), true);
    }
}
