package com.codigosintetico.llmport.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Analizador JSON estricto y pequeño. Mismo algoritmo en Java y en Node, para que ambos acepten y
 * rechacen exactamente lo mismo. Rechaza claves duplicadas, texto sobrante y anidado excesivo.
 * Objetos: Map, arreglos: List, números: Double.
 */
public final class Json {
    public static final class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public JsonException(String message) { super(message); }
    }

    private static final int MAX_DEPTH = 32;
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    public static boolean isWs(int c) { return c == ' ' || c == '\t' || c == '\n' || c == '\r'; }

    public static String trim(String s) {
        int a = 0, b = s.length();
        while (a < b && isWs(s.charAt(a))) a++;
        while (b > a && isWs(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    public static Object parse(String text) {
        Json p = new Json(text);
        p.ws();
        Object v = p.value(0);
        p.ws();
        if (p.i != text.length()) throw p.fail("contenido extra después del valor");
        return v;
    }

    private JsonException fail(String message) { return new JsonException(message + " (posición " + i + ")"); }

    private int at(int j) { return j < s.length() ? s.charAt(j) : -1; }

    private boolean digit(int j) { int c = at(j); return c >= '0' && c <= '9'; }

    private void ws() { while (isWs(at(i))) i++; }

    private void expect(char c) {
        if (at(i) != c) throw fail("se esperaba '" + c + "'");
        i++;
    }

    private Object value(int depth) {
        if (depth > MAX_DEPTH) throw fail("anidado demasiado profundo");
        int c = at(i);
        if (c == -1) throw fail("fin inesperado");
        switch (c) {
            case '{': return object(depth);
            case '[': return array(depth);
            case '"': return string();
            case 't': return literal("true", Boolean.TRUE);
            case 'f': return literal("false", Boolean.FALSE);
            case 'n': return literal("null", null);
            default: return number();
        }
    }

    private Object literal(String word, Object v) {
        if (!s.startsWith(word, i)) throw fail("valor no válido");
        i += word.length();
        return v;
    }

    private Map<String, Object> object(int depth) {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        ws();
        if (at(i) == '}') { i++; return m; }
        for (;;) {
            ws();
            if (at(i) != '"') throw fail("se esperaba una clave");
            String k = string();
            ws(); expect(':'); ws();
            Object v = value(depth + 1);
            if (m.containsKey(k)) throw fail("clave duplicada: " + k);
            m.put(k, v);
            ws();
            if (at(i) == ',') { i++; continue; }
            expect('}');
            return m;
        }
    }

    private List<Object> array(int depth) {
        List<Object> a = new ArrayList<>();
        i++;
        ws();
        if (at(i) == ']') { i++; return a; }
        for (;;) {
            ws();
            a.add(value(depth + 1));
            ws();
            if (at(i) == ',') { i++; continue; }
            expect(']');
            return a;
        }
    }

    private boolean hex4(int from) {
        if (from + 4 > s.length()) return false;
        for (int j = from; j < from + 4; j++) {
            char c = s.charAt(j);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) return false;
        }
        return true;
    }

    private String string() {
        i++;
        StringBuilder out = new StringBuilder();
        for (;;) {
            if (i >= s.length()) throw fail("cadena sin cerrar");
            char c = s.charAt(i++);
            if (c == '"') return out.toString();
            if (c < ' ') throw fail("carácter de control dentro de una cadena");
            if (c != '\\') { out.append(c); continue; }
            int e = at(i++);
            switch (e) {
                case '"': out.append('"'); break;
                case '\\': out.append('\\'); break;
                case '/': out.append('/'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'u':
                    if (!hex4(i)) throw fail("escape \\u inválido");
                    out.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default: throw fail("escape inválido");
            }
        }
    }

    private Double number() {
        int start = i, j = i;
        if (at(j) == '-') j++;
        if (at(j) == '0') j++;
        else if (digit(j)) { while (digit(j)) j++; }
        else throw fail("valor no válido");
        if (at(j) == '.') { j++; if (!digit(j)) throw fail("número inválido"); while (digit(j)) j++; }
        if (at(j) == 'e' || at(j) == 'E') {
            j++;
            if (at(j) == '+' || at(j) == '-') j++;
            if (!digit(j)) throw fail("número inválido");
            while (digit(j)) j++;
        }
        i = j;
        return Double.valueOf(s.substring(start, j));
    }

    // ---------- escritura (para los cuerpos de las peticiones HTTP) ----------
    public static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(v, b);
        return b.toString();
    }

    private static void write(Object v, StringBuilder b) {
        if (v == null) b.append("null");
        else if (v instanceof String str) quote(str, b);
        else if (v instanceof Boolean || v instanceof Integer || v instanceof Long) b.append(v);
        else if (v instanceof Double d) {
            if (!d.isInfinite() && !d.isNaN() && d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d.doubleValue());
            else b.append(d);
        } else if (v instanceof Map<?, ?> m) {
            b.append('{');
            boolean first = true;
            for (var e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                quote(String.valueOf(e.getKey()), b);
                b.append(':');
                write(e.getValue(), b);
            }
            b.append('}');
        } else if (v instanceof List<?> l) {
            b.append('[');
            for (int k = 0; k < l.size(); k++) {
                if (k > 0) b.append(',');
                write(l.get(k), b);
            }
            b.append(']');
        } else throw new IllegalArgumentException("tipo no serializable: " + v.getClass());
    }

    private static void quote(String str, StringBuilder b) {
        b.append('"');
        for (int k = 0; k < str.length(); k++) {
            char c = str.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < ' ') b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        b.append('"');
    }
}
