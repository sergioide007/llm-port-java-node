package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.application.LlmError;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.application.ProviderChain;
import com.codigosintetico.llmport.application.ScreeningService;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.ScreeningPolicy;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.domain.Transfer;
import com.codigosintetico.llmport.infrastructure.ScriptedPort;
import java.util.List;

final class ChainTest {
    private static final LlmRequest REQ = new LlmRequest("s", "u", TaskTier.FAST, 10);

    private static ProviderChain.Named down(LlmError.Category c, String code) {
        return new ProviderChain.Named(code, new ScriptedPort(r -> LlmResult.failure(c, code, "x", false)));
    }

    private static ProviderChain.Named up(String name) {
        return new ProviderChain.Named(name, new ScriptedPort(r -> ScriptedPort.success("{}", name, "m", 1, 1)));
    }

    static void register(Suite s) {
        for (LlmError.Category c : LlmError.Category.values()) {
            s.test("ante " + c + " pasa al siguiente proveedor", () -> {
                var r = new ProviderChain(List.of(down(c, "A"), up("b"))).execute(REQ);
                ok(r instanceof LlmResult.Success win && win.provider().equals("b"), "debía responder b");
            });
        }
        s.test("si todos fallan, devuelve un fallo reintentable con los códigos", () -> {
            var r = new ProviderChain(List.of(down(LlmError.Category.TRANSIENT, "HTTP_503"), down(LlmError.Category.PERMISSION, "HTTP_401"))).execute(REQ);
            ok(r instanceof LlmResult.Failure f && f.error().code().equals("ALL_PROVIDERS_FAILED") && f.error().retryable(), "ALL_PROVIDERS_FAILED");
            eq("HTTP_503:HTTP_503, HTTP_401:HTTP_401", ((LlmResult.Failure) r).error().message());
        });
        s.test("una cadena vacía falla sin lanzar", () -> {
            var r = new ProviderChain(List.of()).execute(REQ);
            eq("sin proveedores", ((LlmResult.Failure) r).error().message());
        });
        s.test("si un puerto lanza, la cadena lo trata como fallo y sigue", () -> {
            var boom = new ProviderChain.Named("boom", new ScriptedPort(r -> { throw new IllegalStateException("x"); }));
            ok(new ProviderChain(List.of(boom, up("b"))).execute(REQ) instanceof LlmResult.Success, "debía seguir");
        });
        s.test("el servicio falla cerrado aunque el puerto lance una excepción", () -> {
            var policy = new ScreeningPolicy(Money.parse("1000.00", "PEN"), Money.parse("10000.00", "PEN"));
            var svc = new ScreeningService(new ScriptedPort(r -> { throw new IllegalStateException("x"); }), policy);
            var out = svc.screen(new Transfer("t", Money.parse("5.00", "PEN"), "a", "b", 0));
            eq("HELD", out.ruling().outcome().name());
        });
    }
}
