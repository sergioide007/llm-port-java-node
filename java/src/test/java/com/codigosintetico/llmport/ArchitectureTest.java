package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Mini ArchUnit sin dependencias: el núcleo (domain, application) solo usa java.util y no nombra proveedores. */
final class ArchitectureTest {
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+?)(?:\\.\\*)?\\s*;");
    private static final Pattern PROVIDER = Pattern.compile("(?i)gemini|nvidia|anthropic|openai|ollama|llama\\d|claude|\\bgpt");
    private static final String OWN = "com.codigosintetico.llmport.";

    static List<String> violations(String layer, String file, String source) {
        List<String> out = new ArrayList<>();
        Matcher m = IMPORT.matcher(source);
        while (m.find()) {
            String imp = m.group(1);
            if (imp.startsWith(OWN)) {
                if (imp.contains(".infrastructure.") || imp.contains(".eval.")) out.add(file + ": el núcleo importa " + imp);
                else if (layer.equals("domain") && imp.contains(".application.")) out.add(file + ": el dominio importa aplicación (" + imp + ")");
            } else if (!(imp.equals("java.util") || imp.startsWith("java.util."))) {
                out.add(file + ": importa una API fuera de java.util (" + imp + ")");
            }
        }
        if (PROVIDER.matcher(source).find()) out.add(file + ": nombra un proveedor o modelo");
        return out;
    }

    private static List<Path> files(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) { return s.filter(p -> p.toString().endsWith(".java")).toList(); }
    }

    static void register(Suite s) {
        Path root = Path.of(System.getProperty("src.dir", "src/main/java/com/codigosintetico/llmport"));
        s.test("el núcleo está limpio", () -> {
            List<String> found = new ArrayList<>();
            for (String layer : new String[]{"domain", "application"}) {
                for (Path f : files(root.resolve(layer))) found.addAll(violations(layer, root.relativize(f).toString(), Files.readString(f)));
            }
            eq(List.of(), found);
        });
        s.test("la prueba detecta lo que debe detectar (probar la prueba)", () -> {
            eq(1, violations("domain", "X.java", "import java.net.http.HttpClient;").size());
            eq(1, violations("application", "X.java", "import org.springframework.stereotype.Service;").size());
            eq(1, violations("application", "X.java", "import com.codigosintetico.llmport.infrastructure.ScriptedPort;").size());
            eq(1, violations("domain", "X.java", "import com.codigosintetico.llmport.application.Json;").size());
            eq(0, violations("application", "X.java", "import com.codigosintetico.llmport.domain.Money;").size());
            eq(0, violations("domain", "X.java", "import java.util.List;\nimport java.util.concurrent.atomic.AtomicLong;").size());
            eq(1, violations("application", "X.java", "// usa OpenAI").size());
        });
        s.test("ningún archivo fuera de infrastructure, eval y Demo nombra un proveedor", () -> {
            List<String> named = new ArrayList<>();
            for (Path f : files(root)) {
                String rel = root.relativize(f).toString();
                if (rel.startsWith("infrastructure") || rel.startsWith("eval") || rel.equals("Demo.java")) continue;
                if (PROVIDER.matcher(Files.readString(f)).find()) named.add(rel);
            }
            eq(List.of(), named);
        });
    }
}
