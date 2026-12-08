package com.codigosintetico.llmport;

import com.codigosintetico.llmport.application.ScreeningService;
import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.Transfer;
import com.codigosintetico.llmport.eval.Eval;
import com.codigosintetico.llmport.infrastructure.LlmConfig;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Demo {
    private static final PrintStream OUT = new PrintStream(System.out, true, StandardCharsets.UTF_8);
    private static final Path CONTRACT = Path.of(System.getProperty("contract.dir", "../contract"));

    private static String opt(String[] args, String name) {
        for (int i = 0; i < args.length - 1; i++) if (args[i].equals("--" + name)) return args[i + 1];
        return null;
    }

    private static String usd(long micros) { return String.format(Locale.ROOT, "$%.3f", micros / 1e6); }

    public static void main(String[] args) throws Exception {
        String cmd = args.length > 0 ? args[0] : "help";
        switch (cmd) {
            case "vectors" -> {
                var loaded = Eval.loadVectors(CONTRACT.resolve("vectors.json"));
                for (var v : loaded.vectors()) {
                    var s = Eval.runVector(v, loaded.policy());
                    String ev = s.evidence() instanceof Evidence.Unassessed u ? "unassessed:" + u.cause() : "assessed";
                    OUT.println(String.join("\t", v.id(), s.ruling().outcome().name(), s.ruling().reason().name(), ev));
                }
            }
            case "eval" -> {
                var cases = Eval.loadCases(CONTRACT.resolve("cases.json"));
                String cfg = opt(args, "config");
                int repeat = Integer.parseInt(opt(args, "repeat") == null ? "1" : opt(args, "repeat"));
                if (cfg != null) {
                    var w = LlmConfig.wire(LlmConfig.load(Path.of(cfg)));
                    var s = Eval.summarize(Eval.runCases(w.port(), cases, w.policy(), repeat));
                    OUT.println(Eval.table(List.of(Map.entry("cadena (" + repeat + "x)", s))));
                    OUT.println("gasto: " + usd(w.ledger().usedMicros()) + " de " + usd(w.ledger().limitMicros()));
                    var g = Eval.gate(s);
                    if (!g.pass()) OUT.println("compuerta: " + String.join("; ", g.reasons()));
                    if (!g.pass()) System.exit(1);
                    return;
                }
                var base = LlmConfig.wire(LlmConfig.load(CONTRACT.resolve("llm.fake.json")));
                List<Map.Entry<String, Eval.Summary>> rows = new ArrayList<>();
                for (var m : Eval.simulatedModels(cases)) rows.add(Map.entry(m.getKey(), Eval.summarize(Eval.runCases(m.getValue(), cases, base.policy(), 1))));
                OUT.println(Eval.table(rows));
            }
            case "budget" -> {
                OUT.println("Límite $0.010; cada llamada cuesta $0.002 (1000 tokens a $2 por millón).");
                for (String[] row : new String[][]{{"consulta y luego llama", "naive"}, {"reserva atómica", "reserved"}}) {
                    var r = Eval.budgetExperiment(row[1], 64);
                    OUT.println(String.format(Locale.ROOT, "%-24s 64 peticiones simultáneas: %2d llamadas, %s", row[0], r.calls(), usd(r.spentMicros())));
                }
            }
            case "screen" -> {
                var w = LlmConfig.wire(LlmConfig.load(opt(args, "config") == null ? CONTRACT.resolve("llm.fake.json") : Path.of(opt(args, "config"))));
                var t = new Transfer("demo", Money.parse(opt(args, "amount") == null ? "500.00" : opt(args, "amount"), "PEN"),
                    opt(args, "from") == null ? "Ana Torres" : opt(args, "from"), opt(args, "to") == null ? "Luis Quispe" : opt(args, "to"),
                    Integer.parseInt(opt(args, "earlier") == null ? "0" : opt(args, "earlier")));
                var s = new ScreeningService(w.port(), w.policy()).screen(t);
                OUT.println("decisión: " + s.ruling().outcome() + " (" + s.ruling().reason() + ")\ndetalle: " + s.ruling().detail() + "\nprompt: " + s.promptId());
                if (s.evidence() instanceof Evidence.Assessed a) {
                    var p = a.provenance();
                    OUT.println("evidencia: " + p.provider() + "/" + p.model() + ", tokens " + p.inputTokens() + "/" + p.outputTokens());
                } else if (s.evidence() instanceof Evidence.Unassessed u) {
                    OUT.println("evidencia: sin evaluar (" + u.cause() + ": " + u.why() + ")");
                }
            }
            default -> OUT.println("uso: Demo vectors | eval [--config f] [--repeat n] | budget | screen [--amount 500.00 --from A --to B --config f]");
        }
    }
}
