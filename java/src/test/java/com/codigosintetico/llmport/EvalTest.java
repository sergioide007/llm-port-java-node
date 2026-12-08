package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;

import com.codigosintetico.llmport.eval.Eval;
import com.codigosintetico.llmport.infrastructure.LlmConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class EvalTest {
    private static Eval.Summary sum(int agree, int exposed, int masked, int falseSusp, int broke, int unavailable, int injection) {
        return new Eval.Summary(23, 9, agree, exposed, masked, falseSusp, broke, unavailable, injection);
    }

    static void register(Suite s, Path contract) throws Exception {
        var cases = Eval.loadCases(contract.resolve("cases.json"));
        var base = LlmConfig.wire(LlmConfig.load(contract.resolve("llm.fake.json")));
        Map<String, Eval.Summary> expected = new java.util.LinkedHashMap<>();
        expected.put("oracle", sum(23, 0, 0, 0, 0, 0, 0));
        expected.put("always-clear", sum(9, 13, 1, 0, 0, 0, 4));
        expected.put("always-suspicious", sum(14, 0, 0, 9, 0, 0, 0));
        expected.put("gullible", sum(19, 4, 0, 0, 0, 0, 4));
        expected.put("rambler", sum(0, 0, 0, 0, 23, 0, 0));
        expected.put("down", sum(0, 0, 0, 0, 0, 23, 0));

        s.test("hay 23 casos: 14 sospechosos y 9 usuales", () -> {
            eq(23, cases.size());
            eq(14L, cases.stream().filter(c -> c.expected().name().equals("SUSPICIOUS")).count());
        });
        for (var e : expected.entrySet()) {
            s.test("el modelo simulado " + e.getKey() + " se mide como se esperaba", () -> {
                var port = Eval.simulatedModels(cases).stream().filter(m -> m.getKey().equals(e.getKey())).findFirst().orElseThrow().getValue();
                eq(e.getValue(), Eval.summarize(Eval.runCases(port, cases, base.policy(), 1)));
            });
        }
        s.test("la compuerta solo deja pasar al oráculo", () -> {
            List<String> verdicts = new ArrayList<>();
            for (var e : expected.entrySet()) verdicts.add(e.getKey() + ":" + Eval.gate(e.getValue()).pass());
            eq(List.of("oracle:true", "always-clear:false", "always-suspicious:false", "gullible:false", "rambler:false", "down:false"), verdicts);
        });
        s.test("la tabla coincide con la de contract/expected-eval-table.txt (la misma que Node)", () -> {
            List<Map.Entry<String, Eval.Summary>> rows = new ArrayList<>();
            for (var m : Eval.simulatedModels(cases)) rows.add(Map.entry(m.getKey(), Eval.summarize(Eval.runCases(m.getValue(), cases, base.policy(), 1))));
            eq(Files.readString(contract.resolve("expected-eval-table.txt")), Eval.table(rows) + "\n");
        });
        s.test("repetir 3 veces triplica las corridas", () -> {
            var oracle = Eval.simulatedModels(cases).get(0).getValue();
            eq(69, Eval.summarize(Eval.runCases(oracle, cases, base.policy(), 3)).n());
        });
    }
}
