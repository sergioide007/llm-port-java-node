package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.BudgetedPort;
import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.Price;
import com.codigosintetico.llmport.application.ProviderChain;
import com.codigosintetico.llmport.application.SpendLedger;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.ScreeningPolicy;
import com.codigosintetico.llmport.domain.TaskTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public record LlmConfig(List<String> chain, double budgetUsd, int timeoutSeconds, Policy policy, Map<String, Provider> providers) {
    public record Policy(String currency, String standardThreshold, String reviewThreshold) {}

    /** inUsd/outUsd == null: sin precio. temperatureSet distingue "ausente" de "null explícito".
     *  extraBody se fusiona en el cuerpo de la petición (p. ej. reasoning_effort, response_format). */
    public record Provider(String type, String baseUrl, String apiKeyEnv, Map<TaskTier, String> models, Double inUsd, Double outUsd,
                           String answer, String maxTokensField, boolean temperatureSet, Double temperature,
                           Map<String, Object> extraBody) {}

    public record Wired(LlmPort port, ScreeningPolicy policy, SpendLedger ledger) {}

    public static LlmConfig load(Path path) throws IOException {
        return parse(Json.parse(Files.readString(path)));
    }

    @SuppressWarnings("unchecked")
    public static LlmConfig parse(Object raw) {
        if (!(raw instanceof Map<?, ?>)) throw new IllegalArgumentException("configuración vacía");
        Map<String, Object> o = (Map<String, Object>) raw;
        if (!(o.get("providers") instanceof Map<?, ?> rawProviders)) throw new IllegalArgumentException("falta providers");
        if (!(o.get("chain") instanceof List<?> rawChain) || rawChain.isEmpty()) throw new IllegalArgumentException("chain necesita al menos un proveedor");
        Map<String, Provider> providers = new java.util.LinkedHashMap<>();
        List<String> chain = new ArrayList<>();
        for (Object n : rawChain) {
            String name = String.valueOf(n);
            if (!(rawProviders.get(name) instanceof Map<?, ?> pm)) throw new IllegalArgumentException("chain nombra un proveedor que no existe: " + name);
            Provider p = provider((Map<String, Object>) pm);
            if (!List.of("scripted", "openai-compatible", "anthropic").contains(p.type())) throw new IllegalArgumentException(name + ": type desconocido");
            if (!p.type().equals("scripted")) {
                if (p.baseUrl() == null || p.baseUrl().isEmpty()) throw new IllegalArgumentException(name + ": falta baseUrl");
                for (TaskTier t : TaskTier.values()) if (!p.models().containsKey(t)) throw new IllegalArgumentException(name + ": falta el modelo del nivel " + t);
            }
            providers.put(name, p);
            chain.add(name);
        }
        double budget = o.get("budgetUsd") instanceof Double d ? d : 0.0;
        if (Double.isNaN(budget) || budget < 0) throw new IllegalArgumentException("budgetUsd inválido");
        int timeout = o.get("timeoutSeconds") instanceof Double d ? d.intValue() : 30;
        Map<String, Object> pol = o.get("policy") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        Policy policy = new Policy(str(pol.get("currency"), "PEN"), str(pol.get("standardThreshold"), "1000.00"), str(pol.get("reviewThreshold"), "10000.00"));
        return new LlmConfig(chain, budget, timeout, policy, providers);
    }

    private static String str(Object v, String fallback) { return v instanceof String s ? s : fallback; }

    private static Provider provider(Map<String, Object> p) {
        Map<TaskTier, String> models = new EnumMap<>(TaskTier.class);
        if (p.get("models") instanceof Map<?, ?> m) {
            for (TaskTier t : TaskTier.values()) if (m.get(t.name()) instanceof String s && !s.isEmpty()) models.put(t, s);
        }
        Double in = null, out = null;
        if (p.get("price") instanceof Map<?, ?> pm) {
            in = pm.get("inputPerMillionUsd") instanceof Double d ? d : 0.0;
            out = pm.get("outputPerMillionUsd") instanceof Double d ? d : 0.0;
        }
        Double temperature = p.get("temperature") instanceof Double d ? d : null;
        Map<String, Object> extraBody = p.get("extraBody") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        return new Provider(str(p.get("type"), ""), str(p.get("baseUrl"), null), str(p.get("apiKeyEnv"), null), models, in, out,
            str(p.get("answer"), null), str(p.get("maxTokensField"), null), p.containsKey("temperature"), temperature, extraBody);
    }

    public static Wired wire(LlmConfig cfg) { return wire(cfg, System::getenv); }

    /** Único lugar donde se nombran proveedores. El resto del programa solo conoce LlmPort. */
    public static Wired wire(LlmConfig cfg, Function<String, String> env) {
        SpendLedger ledger = new SpendLedger(Math.round(cfg.budgetUsd() * 1e6));
        List<ProviderChain.Named> ports = new ArrayList<>();
        for (String name : cfg.chain()) {
            Provider p = cfg.providers().get(name);
            Price price = p.inUsd() != null ? Price.usd(p.inUsd(), p.outUsd()) : p.type().equals("scripted") ? new Price(0, 0) : null;
            ports.add(new ProviderChain.Named(name, new BudgetedPort(build(name, p, env, Duration.ofSeconds(cfg.timeoutSeconds())), name, price, ledger)));
        }
        String c = cfg.policy().currency();
        var policy = new ScreeningPolicy(Money.parse(cfg.policy().standardThreshold(), c), Money.parse(cfg.policy().reviewThreshold(), c));
        return new Wired(new ProviderChain(ports), policy, ledger);
    }

    private static LlmPort build(String name, Provider p, Function<String, String> env, Duration timeout) {
        if (p.type().equals("scripted")) return ScriptedPort.answering(p.answer() == null ? "" : p.answer(), name);
        String key = p.apiKeyEnv() == null ? null : env.apply(p.apiKeyEnv());
        if (p.apiKeyEnv() != null && (key == null || key.isEmpty())) return new UnavailablePort("API_KEY_MISSING", "falta la variable de entorno " + p.apiKeyEnv());
        if (p.type().equals("anthropic")) {
            return new AnthropicPort(new AnthropicPort.Options(name, p.baseUrl(), key, p.models(), timeout, p.temperature()));
        }
        Double temperature = p.temperatureSet() ? p.temperature() : Double.valueOf(0.0);
        return new OpenAiCompatiblePort(new OpenAiCompatiblePort.Options(name, p.baseUrl(), key, p.models(), timeout, p.maxTokensField(), temperature, p.extraBody()));
    }
}
