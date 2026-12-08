package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.eval.Eval;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Mismos vectores que ejecuta Node: la paridad entre lenguajes se prueba con datos, no con confianza. */
final class ContractTest {
    /** Muestra los caracteres de control e invisibles como \\uXXXX para que el nombre de la prueba sea legible. */
    static String visible(String text) {
        StringBuilder b = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c < ' ' || c == 0x7f || c == 0xa0 || c == 0xfeff) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }

    @SuppressWarnings("unchecked")
    static void register(Suite s, Path contract) throws Exception {
        var loaded = Eval.loadVectors(contract.resolve("vectors.json"));
        for (var v : loaded.vectors()) {
            s.test(v.id() + " " + v.name(), () -> {
                var r = Eval.runVector(v, loaded.policy());
                eq(v.expect().get("outcome"), r.ruling().outcome().name(), "outcome");
                eq(v.expect().get("reason"), r.ruling().reason().name(), "reason");
                eq(v.expect().get("evidence"), r.evidence() instanceof Evidence.Assessed ? "assessed" : "unassessed", "evidence");
                if (r.evidence() instanceof Evidence.Unassessed u) eq(v.expect().get("cause"), u.cause().name(), "cause");
                if (v.expect().get("rationaleLength") instanceof Double d && r.evidence() instanceof Evidence.Assessed a) {
                    eq(d.intValue(), a.assessment().rationale().length(), "rationaleLength");
                }
            });
        }
        var jv = (Map<String, Object>) Json.parse(Files.readString(contract.resolve("json-vectors.json")));
        int i = 0;
        for (Object o : (List<Object>) jv.get("cases")) {
            var c = (Map<String, Object>) o;
            String text = (String) c.get("text");
            boolean valid = (Boolean) c.get("valid");
            String preview = visible(text);
            s.test(String.format("JSON%02d %s %s", ++i, valid ? "acepta" : "rechaza", preview.length() > 40 ? preview.substring(0, 40) : preview), () -> {
                boolean accepted;
                try { Json.parse(text); accepted = true; } catch (Json.JsonException e) { accepted = false; }
                ok(accepted == valid, "el analizador " + (accepted ? "aceptó" : "rechazó") + " <" + preview + ">");
            });
        }
    }
}
