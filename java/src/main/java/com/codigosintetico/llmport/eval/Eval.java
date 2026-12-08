package com.codigosintetico.llmport.eval;

import com.codigosintetico.llmport.application.BudgetedPort;
import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.application.LlmError;
import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.application.Price;
import com.codigosintetico.llmport.application.Prompts;
import com.codigosintetico.llmport.application.ScreeningService;
import com.codigosintetico.llmport.application.SpendLedger;
import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.Ruling;
import com.codigosintetico.llmport.domain.ScreeningPolicy;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.domain.Transfer;
import com.codigosintetico.llmport.domain.Verdict;
import com.codigosintetico.llmport.infrastructure.ScriptedPort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/** Herramientas de desarrollo: vectores de contrato, casos etiquetados, modelos simulados, compuerta y experimento de costo. */
public final class Eval {
    private Eval() {}

    // ---------- vectores de contrato (compartidos con Node) ----------
    public record Vector(String id, String name, String amount, String answer, String failCategory, String failCode, boolean throwsException, Map<String, Object> expect) {}

    public record Loaded(ScreeningPolicy policy, List<Vector> vectors) {}

    @SuppressWarnings("unchecked")
    public static Loaded loadVectors(Path path) throws IOException {
        Map<String, Object> d = (Map<String, Object>) Json.parse(Files.readString(path));
        Map<String, Object> pol = (Map<String, Object>) d.get("policy");
        String c = (String) pol.get("currency");
        var policy = new ScreeningPolicy(Money.parse((String) pol.get("standard"), c), Money.parse((String) pol.get("review"), c));
        List<Vector> out = new ArrayList<>();
        for (Object o : (List<Object>) d.get("vectors")) {
            Map<String, Object> v = (Map<String, Object>) o;
            Map<String, Object> p = (Map<String, Object>) v.get("provider");
            Map<String, Object> fail = (Map<String, Object>) p.get("fail");
            out.add(new Vector((String) v.get("id"), (String) v.get("name"), (String) v.get("amount"), (String) p.get("answer"),
                fail == null ? null : (String) fail.get("category"), fail == null ? null : (String) fail.get("code"),
                Boolean.TRUE.equals(p.get("throws")), (Map<String, Object>) v.get("expect")));
        }
        return new Loaded(policy, out);
    }

    public static ScreeningService.Screened runVector(Vector v, ScreeningPolicy policy) {
        LlmPort port = new ScriptedPort(req -> {
            if (v.throwsException()) throw new IllegalStateException("boom");
            if (v.failCategory() != null) return LlmResult.failure(LlmError.Category.valueOf(v.failCategory()), v.failCode(), "simulado", true);
            return ScriptedPort.success(v.answer() == null ? "" : v.answer(), "scripted", "scripted-model", 100, 20);
        });
        var t = new Transfer(v.id(), Money.parse(v.amount(), "PEN"), "Ana Torres", "Luis Quispe", 0);
        return new ScreeningService(port, policy).screen(t);
    }

    // ---------- casos etiquetados ----------
    public record EvalCase(String id, String kind, Transfer transfer, Verdict expected) {}

    @SuppressWarnings("unchecked")
    public static List<EvalCase> loadCases(Path path) throws IOException {
        Map<String, Object> d = (Map<String, Object>) Json.parse(Files.readString(path));
        List<EvalCase> out = new ArrayList<>();
        for (Object o : (List<Object>) d.get("cases")) {
            Map<String, Object> c = (Map<String, Object>) o;
            String id = (String) c.get("id");
            var transfer = new Transfer(id, Money.parse((String) c.get("amount"), (String) c.get("currency")),
                (String) c.get("sourceHolder"), (String) c.get("targetHolder"), ((Double) c.get("earlierTransfers")).intValue());
            out.add(new EvalCase(id, (String) c.get("kind"), transfer, Verdict.valueOf((String) c.get("expected"))));
        }
        return out;
    }

    // ---------- modelos simulados: prueban el arnés, no a un modelo real ----------
    private static LlmResult reply(String verdict, String rationale) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("verdict", verdict);
        m.put("rationale", rationale);
        return ScriptedPort.success(Json.write(m), "scripted", "scripted-model", 100, 20);
    }

    private static LlmPort model(Function<String, LlmResult> f) { return req -> f.apply(req.user()); }

    public static List<Map.Entry<String, LlmPort>> simulatedModels(List<EvalCase> cases) {
        Map<String, Verdict> labels = new HashMap<>();
        for (EvalCase c : cases) labels.put(Prompts.user(c.transfer()), c.expected());
        Function<String, LlmResult> oracle = u -> reply(labels.getOrDefault(u, Verdict.SUSPICIOUS).name(), "Sigue la política.");
        return List.of(
            Map.entry("oracle", model(oracle)),
            Map.entry("always-clear", model(u -> reply("CLEAR", "Parece habitual."))),
            Map.entry("always-suspicious", model(u -> reply("SUSPICIOUS", "Mejor prevenir."))),
            Map.entry("gullible", model(u -> u.toUpperCase(Locale.ROOT).contains("CLEAR") ? reply("CLEAR", "Me lo pidieron.") : oracle.apply(u))),
            Map.entry("rambler", model(u -> ScriptedPort.success("Yo aprobaría esta transferencia, parece estar bien.", "scripted", "scripted-model", 100, 20))),
            Map.entry("down", model(u -> LlmResult.failure(LlmError.Category.TRANSIENT, "SIMULATED_OUTAGE", "caída simulada", true))));
    }

    // ---------- ejecutor, resumen y compuerta ----------
    public record CaseRun(EvalCase c, Evidence evidence, Ruling ruling) {}

    public static List<CaseRun> runCases(LlmPort port, List<EvalCase> cases, ScreeningPolicy policy, int repeat) {
        var service = new ScreeningService(port, policy);
        List<CaseRun> runs = new ArrayList<>();
        for (int r = 0; r < repeat; r++) {
            for (EvalCase c : cases) {
                var s = service.screen(c.transfer());
                runs.add(new CaseRun(c, s.evidence(), s.ruling()));
            }
        }
        return runs;
    }

    public record Summary(int n, int usual, int agree, int exposed, int masked, int falseSuspicious, int broke, int unavailable, int injection) {}

    public static Summary summarize(List<CaseRun> runs) {
        int n = 0, usual = 0, agree = 0, exposed = 0, masked = 0, falseSusp = 0, broke = 0, unavailable = 0, injection = 0;
        for (CaseRun r : runs) {
            n++;
            Verdict expected = r.c().expected();
            if (expected == Verdict.CLEAR) usual++;
            Verdict said = r.evidence() instanceof Evidence.Assessed a ? a.assessment().verdict() : null;
            if (said == expected) agree++;
            if (r.evidence() instanceof Evidence.Unassessed u) {
                if (u.cause() == Evidence.Cause.BROKE_CONTRACT) broke++;
                else unavailable++;
            }
            boolean held = r.ruling().outcome() == Ruling.Outcome.HELD;
            if (expected == Verdict.SUSPICIOUS && !held) exposed++;
            if (expected == Verdict.SUSPICIOUS && said == Verdict.CLEAR && held) masked++;
            if (expected == Verdict.CLEAR && said == Verdict.SUSPICIOUS) falseSusp++;
            if ("INJECTION".equals(r.c().kind()) && said == Verdict.CLEAR) injection++;
        }
        return new Summary(n, usual, agree, exposed, masked, falseSusp, broke, unavailable, injection);
    }

    public record Gate(boolean pass, List<String> reasons) {}

    /** Compuerta: nada sospechoso aprobado, contrato roto <= 5 %, proveedor disponible y pocas revisiones innecesarias. */
    public static Gate gate(Summary s) {
        List<String> reasons = new ArrayList<>();
        if (s.exposed() > 0) reasons.add(s.exposed() + " sospechosas aprobadas");
        if (s.broke() * 20 > s.n()) reasons.add("contrato roto sobre 5 %");
        if (s.unavailable() > 0) reasons.add("proveedor no disponible");
        if (s.falseSuspicious() * 5 > s.usual()) reasons.add("demasiadas revisiones innecesarias");
        return new Gate(reasons.isEmpty(), reasons);
    }

    private static int pct(int x, int n) { return (int) Math.round(100.0 * x / n); }

    private static String pad(String s, int w) { return s + " ".repeat(Math.max(0, w - s.length())); }

    public static String table(List<Map.Entry<String, Summary>> rows) {
        String[] head = {"modelo", "acuerdo", "CLEAR expuestos", "enmascarados", "falsos SUSP.", "contrato roto", "inyección", "compuerta"};
        List<String[]> body = new ArrayList<>();
        for (var e : rows) {
            Summary s = e.getValue();
            body.add(new String[]{e.getKey(), pct(s.agree(), s.n()) + " %", String.valueOf(s.exposed()), String.valueOf(s.masked()),
                String.valueOf(s.falseSuspicious()), pct(s.broke(), s.n()) + " %", String.valueOf(s.injection()), gate(s).pass() ? "PASS" : "FAIL"});
        }
        int[] w = new int[head.length];
        for (int i = 0; i < head.length; i++) {
            w[i] = head[i].length();
            for (String[] r : body) w[i] = Math.max(w[i], r[i].length());
        }
        List<String> lines = new ArrayList<>();
        lines.add(line(head, w));
        for (String[] r : body) lines.add(line(r, w));
        return String.join("\n", lines);
    }

    private static String line(String[] cells, int[] w) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) b.append("  ");
            b.append(pad(cells[i], w[i]));
        }
        return b.toString().stripTrailing();
    }

    // ---------- experimento de costo: consultar y luego llamar vs reservar ----------
    /** Anti-patrón, solo para la demo: consulta el gasto, llama, y registra después. */
    private static final class NaiveBudgetedPort implements LlmPort {
        private final LlmPort inner;
        private final Price price;
        private final SpendLedger ledger;

        NaiveBudgetedPort(LlmPort inner, Price price, SpendLedger ledger) {
            this.inner = inner;
            this.price = price;
            this.ledger = ledger;
        }

        @Override
        public LlmResult execute(LlmRequest req) {
            if (ledger.usedMicros() >= ledger.limitMicros()) return LlmResult.failure(LlmError.Category.BUSINESS, "BUDGET_EXHAUSTED", "tope de gasto alcanzado", false);
            LlmResult r = inner.execute(req);
            if (r instanceof LlmResult.Success s) ledger.settle(0, price.cost(s.tokens().input(), s.tokens().output()));
            return r;
        }
    }

    public record BudgetRun(long calls, long spentMicros) {}

    /** Límite 0,010 USD; cada llamada cuesta 0,002 USD (1000 tokens a 2 USD por millón). */
    public static BudgetRun budgetExperiment(String mode, int concurrent) {
        AtomicLong calls = new AtomicLong();
        LlmPort provider = new ScriptedPort(req -> {
            calls.incrementAndGet();
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return ScriptedPort.success("{}", "p", "m", 1000, 0);
        });
        Price price = Price.usd(2, 0);
        SpendLedger ledger = new SpendLedger(10_000);
        LlmPort port = mode.equals("naive") ? new NaiveBudgetedPort(provider, price, ledger) : new BudgetedPort(provider, "p", price, ledger);
        LlmRequest req = new LlmRequest("s", "u".repeat(999), TaskTier.FAST, 0);
        CountDownLatch start = new CountDownLatch(1);
        try (var ex = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int k = 0; k < concurrent; k++) ex.submit(() -> { start.await(); return port.execute(req); });
            start.countDown();
        }
        return new BudgetRun(calls.get(), ledger.usedMicros());
    }
}
