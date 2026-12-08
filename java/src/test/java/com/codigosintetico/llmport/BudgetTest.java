package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.application.BudgetedPort;
import com.codigosintetico.llmport.application.LlmError;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.application.Price;
import com.codigosintetico.llmport.application.SpendLedger;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.eval.Eval;
import com.codigosintetico.llmport.infrastructure.ScriptedPort;
import java.util.concurrent.atomic.AtomicInteger;

final class BudgetTest {
    private static final LlmRequest REQ = new LlmRequest("s", "u".repeat(999), TaskTier.FAST, 0);

    private record Setup(BudgetedPort port, SpendLedger ledger, AtomicInteger calls) {}

    private static Setup setup(long limit, Price price, long tokens) {
        var calls = new AtomicInteger();
        var provider = new ScriptedPort(r -> { calls.incrementAndGet(); return ScriptedPort.success("{}", "p", "m", tokens, 0); });
        var ledger = new SpendLedger(limit);
        return new Setup(new BudgetedPort(provider, "p", price, ledger), ledger, calls);
    }

    static void register(Suite s) {
        s.test("el tope aguanta en secuencial: 5 llamadas y la sexta se rechaza", () -> {
            var st = setup(10_000, Price.usd(2, 0), 1000);
            LlmResult last = null;
            for (int i = 0; i < 64; i++) last = st.port().execute(REQ);
            eq(5, st.calls().get());
            eq(10_000L, st.ledger().usedMicros());
            ok(last instanceof LlmResult.Failure f && f.error().code().equals("BUDGET_EXHAUSTED") && f.error().category() == LlmError.Category.BUSINESS, "la última debía rechazarse");
        });
        s.test("el tope aguanta con 64 peticiones simultáneas (reserva atómica con CAS)", () ->
            eq(new Eval.BudgetRun(5, 10_000), Eval.budgetExperiment("reserved", 64)));
        s.test("anti-patrón: consultar y luego llamar se pasa 12,8 veces del tope", () ->
            eq(new Eval.BudgetRun(64, 128_000), Eval.budgetExperiment("naive", 64)));
        s.test("un proveedor sin precio se rechaza y no se llama", () -> {
            var st = setup(10_000, null, 1000);
            var r = st.port().execute(REQ);
            ok(r instanceof LlmResult.Failure f && f.error().code().equals("PRICE_MISSING") && f.error().category() == LlmError.Category.PERMISSION, "PRICE_MISSING");
            eq(0, st.calls().get());
        });
        s.test("un fallo libera la reserva", () -> {
            var ledger = new SpendLedger(10_000);
            var port = new BudgetedPort(new ScriptedPort(r -> LlmResult.failure(LlmError.Category.TRANSIENT, "HTTP_503", "x", true)), "p", Price.usd(2, 0), ledger);
            port.execute(REQ);
            eq(0L, ledger.usedMicros());
        });
        s.test("se liquida el gasto real, no el peor caso", () -> {
            var st = setup(10_000, Price.usd(2, 0), 100);
            st.port().execute(REQ);
            eq(200L, st.ledger().usedMicros());
        });
        s.test("una excepción del puerto libera la reserva y se propaga", () -> {
            var ledger = new SpendLedger(10_000);
            var port = new BudgetedPort(new ScriptedPort(r -> { throw new IllegalStateException("boom"); }), "p", Price.usd(2, 0), ledger);
            Suite.failsWith("boom", () -> port.execute(REQ));
            eq(0L, ledger.usedMicros());
        });
        s.test("un proveedor gratuito nunca se bloquea por el tope", () -> {
            var port = new BudgetedPort(ScriptedPort.answering("{}", "local"), "local", new Price(0, 0), new SpendLedger(0));
            ok(port.execute(REQ) instanceof LlmResult.Success, "debía responder");
        });
        s.test("el costo se redondea hacia arriba", () -> {
            eq(1L, Price.usd(0.1, 0.4).cost(1, 1));
            eq(2000L, Price.usd(2, 0).cost(1000, 0));
        });
    }
}
