package com.codigosintetico.llmport;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Mini marco de pruebas sin dependencias: se ejecuta con solo el JDK, sin descargar nada. */
public final class Suite {
    public interface Body { void run() throws Exception; }

    record T(String name, Body body) {}

    private static final PrintStream OUT = new PrintStream(System.out, true, StandardCharsets.UTF_8);
    private final List<T> tests = new ArrayList<>();

    public void test(String name, Body body) { tests.add(new T(name, body)); }

    /** Las pruebas registradas, para que el puente JUnit las exponga una a una. */
    public List<T> registered() { return List.copyOf(tests); }

    public static void eq(Object expected, Object actual) { eq(expected, actual, "valor"); }

    public static void eq(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(what + ": esperado <" + expected + "> pero fue <" + actual + ">");
    }

    public static void ok(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }

    /** Debe lanzar una excepción (no un AssertionError) cuyo mensaje contenga el fragmento. */
    public static void failsWith(String fragment, Body body) {
        try {
            body.run();
        } catch (Exception e) {
            ok(e.getMessage() != null && e.getMessage().contains(fragment), "mensaje esperado <" + fragment + "> pero fue <" + e.getMessage() + ">");
            return;
        }
        throw new AssertionError("debía lanzar una excepción con <" + fragment + ">");
    }

    public int run(String filter) {
        int n = 0, failed = 0;
        for (T t : tests) {
            if (filter != null && !t.name().toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
            n++;
            try {
                t.body().run();
                OUT.println("ok " + n + " - " + t.name());
            } catch (Throwable e) {
                failed++;
                OUT.println("not ok " + n + " - " + t.name() + "\n    " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        OUT.println("# tests " + n + "\n# pass " + (n - failed) + "\n# fail " + failed);
        return failed;
    }
}
