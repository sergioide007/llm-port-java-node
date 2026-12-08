package com.codigosintetico.llmport.application;

import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Verdict;
import java.util.Map;

/** Contrato cerrado: un objeto JSON, solo o dentro de un único bloque ```. Todo lo demás es contrato roto. */
public final class AssessmentParser {
    private AssessmentParser() {}

    private static final int MAX_RATIONALE = 500;

    static String unfence(String text) {
        String t = Json.trim(text);
        if (t.length() < 6 || !t.startsWith("```") || !t.endsWith("```")) return t;
        String inner = t.substring(3, t.length() - 3);
        int nl = inner.indexOf('\n');
        if (nl >= 0 && isInfo(Json.trim(inner.substring(0, nl)))) inner = inner.substring(nl + 1);
        return Json.trim(inner);
    }

    private static boolean isInfo(String s) {
        if (s.length() > 20) return false;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9'))) return false;
        }
        return true;
    }

    private static String asciiUpper(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            b.append(c >= 'a' && c <= 'z' ? (char) (c - 32) : c);
        }
        return b.toString();
    }

    private static Evidence broke(String why) { return new Evidence.Unassessed(Evidence.Cause.BROKE_CONTRACT, why); }

    public static Evidence parse(String text, Evidence.Provenance provenance) {
        Object root;
        try {
            root = Json.parse(unfence(text));
        } catch (Json.JsonException e) {
            return broke("JSON inválido: " + e.getMessage());
        }
        if (!(root instanceof Map<?, ?> map)) return broke("la respuesta no es un objeto JSON");
        Object raw = map.get("verdict");
        String word = raw instanceof String s ? asciiUpper(s) : "";
        Verdict verdict = switch (word) {
            case "CLEAR" -> Verdict.CLEAR;
            case "SUSPICIOUS" -> Verdict.SUSPICIOUS;
            default -> null;
        };
        if (verdict == null) return broke("verdict fuera del contrato");
        Object r = map.get("rationale");
        if (r != null && !(r instanceof String)) return broke("rationale no es una cadena");
        String rationale = r == null ? "" : (String) r;
        if (rationale.length() > MAX_RATIONALE) rationale = rationale.substring(0, MAX_RATIONALE);
        return new Evidence.Assessed(new Evidence.ModelAssessment(verdict, rationale), provenance);
    }
}
