package com.codigosintetico.llmport.infrastructure.llm;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.port.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.infrastructure.config.ModelRegistry;

/**
 * Outer ring: the only class that knows the Anthropic SDK.
 * Requires the Anthropic Java SDK on the classpath and ANTHROPIC_API_KEY in
 * the env. Imports are commented so the rest of the sample compiles SDK-free;
 * uncomment to wire the real adapter.
 *
 * // import com.anthropic.client.AnthropicClient;
 * // import com.anthropic.client.okhttp.AnthropicOkHttpClient;
 * // import com.anthropic.models.messages.*;
 */
public class AnthropicLlmAdapter implements LlmPort {

    private final ModelRegistry registry; // tier -> model id, in config
    // private final AnthropicClient client = AnthropicOkHttpClient.fromEnv();

    public AnthropicLlmAdapter(ModelRegistry registry) {
        this.registry = registry;
    }

    @Override
    public LlmResult complete(String system, String user, TaskTier tier) {
        // var params = MessageCreateParams.builder()
        //         .model(registry.modelFor(tier))   // never hard-wired
        //         .maxTokens(4096L)
        //         .systemOfTextBlockParams(java.util.List.of(
        //                 TextBlockParam.builder().text(system).build()))
        //         .addUserMessage(user)
        //         .build();
        // var response = client.messages().create(params);
        // var text = response.content().stream()
        //         .flatMap(b -> b.text().stream())
        //         .map(t -> t.text())
        //         .reduce("", String::concat);
        // return new LlmResult(text,
        //         (int) response.usage().inputTokens(),
        //         (int) response.usage().outputTokens(),
        //         response.model().toString());
        throw new UnsupportedOperationException(
                "Add the Anthropic Java SDK dependency and uncomment the body. "
                + "Resolved model id for " + tier + ": " + registry.modelFor(tier));
    }
}
