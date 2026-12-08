package com.codigosintetico.llmport.infrastructure.llm;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.port.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.infrastructure.config.ModelRegistry;

/**
 * A second adapter proves the point: the use cases do not change.
 * Requires the OpenAI Java SDK on the classpath and OPENAI_API_KEY in the env.
 * Imports are commented so the sample compiles SDK-free; uncomment to wire it.
 *
 * // import com.openai.client.OpenAIClient;
 * // import com.openai.client.okhttp.OpenAIOkHttpClient;
 * // import com.openai.models.chat.completions.*;
 */
public class OpenAILlmAdapter implements LlmPort {

    private final ModelRegistry registry;
    // private final OpenAIClient client = OpenAIOkHttpClient.fromEnv();

    public OpenAILlmAdapter(ModelRegistry registry) {
        this.registry = registry;
    }

    @Override
    public LlmResult complete(String system, String user, TaskTier tier) {
        // var params = ChatCompletionCreateParams.builder()
        //         .model(registry.modelFor(tier))
        //         .addSystemMessage(system)
        //         .addUserMessage(user)
        //         .build();
        // var response = client.chat().completions().create(params);
        // var text = response.choices().get(0).message().content().orElse("");
        // return new LlmResult(text,
        //         (int) response.usage().promptTokens(),
        //         (int) response.usage().completionTokens(),
        //         response.model());
        throw new UnsupportedOperationException(
                "Add the OpenAI Java SDK dependency and uncomment the body. "
                + "Resolved model id for " + tier + ": " + registry.modelFor(tier));
    }
}
