package com.codigosintetico.llmport.application.usecase;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.port.ReviewStore;
import com.codigosintetico.llmport.application.support.Json;
import com.codigosintetico.llmport.domain.CodeReview;
import com.codigosintetico.llmport.domain.ReviewVerdict;
import com.codigosintetico.llmport.domain.TaskTier;
import java.util.List;
import java.util.Map;

/**
 * Inner ring: pure policy. Depends on ports, never on a provider or a store
 * implementation. Notice: zero infrastructure imports — that is the visual
 * test of a clean use case.
 *
 * Policy visible here and nowhere else:
 *  - the model gets a JSON contract, not prose;
 *  - the tier is chosen by diff size (cheap reviews stay cheap);
 *  - a finished review is persisted through the ReviewStore port.
 */
public class ReviewCodeUseCase {

    private static final String SYSTEM_PROMPT =
            "You are a senior reviewer. Return JSON: {verdict, comments[]}.";

    /** Diffs smaller than this are reviewed on the FAST tier. */
    static final int FAST_DIFF_LIMIT = 2_000;
    /** Diffs larger than this escalate to the QUALITY tier. */
    static final int QUALITY_DIFF_LIMIT = 20_000;

    private final LlmPort llm;
    private final ReviewStore store;

    public ReviewCodeUseCase(LlmPort llm, ReviewStore store) {
        this.llm = llm;
        this.store = store;
    }

    public CodeReview review(String diff) {
        var result = llm.complete(
                SYSTEM_PROMPT,
                "Review this diff:\n" + diff,
                tierFor(diff.length()) // policy decision: a tier, not a model id
        );

        Map<String, Object> contract = Json.asObject(Json.parse(result.text()));
        ReviewVerdict verdict = ReviewVerdict.fromContract(
                Json.asString(contract.get("verdict"), "request-changes"));
        var comments = Json.asStringList(contract.get("comments"));

        CodeReview review = switch (verdict) {
            case APPROVE -> CodeReview.approve();
            case REQUEST_CHANGES ->
                    comments.isEmpty()
                            ? CodeReview.requestChanges(List.of("Model flagged changes but gave no comments"))
                            : CodeReview.requestChanges(comments);
        };
        store.save(review);
        return review;
    }

    /** The tier policy: the smaller the diff, the cheaper the review. */
    static TaskTier tierFor(int diffChars) {
        if (diffChars < FAST_DIFF_LIMIT) return TaskTier.FAST;
        if (diffChars < QUALITY_DIFF_LIMIT) return TaskTier.BALANCED;
        return TaskTier.QUALITY;
    }
}
