package com.codigosintetico.llmport.application.usecase;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.support.Json;
import com.codigosintetico.llmport.domain.RefactoringSuggestion;
import com.codigosintetico.llmport.domain.TaskTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Third use case: refactoring suggestions. This one always runs on QUALITY —
 * proposing structural changes is exactly the kind of task where the tier
 * policy spends more capability. If QUALITY maps to a different provider than
 * FAST, this line is the only place that decision exists.
 */
public class SuggestRefactoringUseCase {

    private static final String SYSTEM_PROMPT =
            "You are a refactoring advisor. Return JSON: "
            + "{suggestions: [{file, change, rationale}]}.";

    private final LlmPort llm;

    public SuggestRefactoringUseCase(LlmPort llm) {
        this.llm = llm;
    }

    public List<RefactoringSuggestion> suggest(String diff) {
        var result = llm.complete(
                SYSTEM_PROMPT,
                "Suggest refactorings for this diff:\n" + diff,
                TaskTier.QUALITY // policy decision: a tier, not a model id
        );

        List<RefactoringSuggestion> suggestions = new ArrayList<>();
        for (Object item : Json.asArray(
                Json.asObject(Json.parse(result.text())).get("suggestions"))) {
            Map<String, Object> s = Json.asObject(item);
            try {
                suggestions.add(new RefactoringSuggestion(
                        Json.asString(s.get("file"), ""),
                        Json.asString(s.get("change"), ""),
                        Json.asString(s.get("rationale"), "")));
            } catch (IllegalArgumentException malformed) {
                // A malformed suggestion is dropped, not fatal: one bad item
                // must not sink the whole batch.
            }
        }
        return List.copyOf(suggestions);
    }
}
