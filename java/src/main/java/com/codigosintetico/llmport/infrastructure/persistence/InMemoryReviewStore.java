package com.codigosintetico.llmport.infrastructure.persistence;

import com.codigosintetico.llmport.application.port.ReviewStore;
import com.codigosintetico.llmport.domain.CodeReview;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reference ReviewStore implementation: thread-safe in-memory. Swap for a JPA
 * or Redis adapter without touching the use cases — that is the port's job.
 */
public class InMemoryReviewStore implements ReviewStore {

    private final List<CodeReview> reviews = new CopyOnWriteArrayList<>();

    @Override
    public void save(CodeReview review) {
        reviews.add(review);
    }

    @Override
    public List<CodeReview> all() {
        return List.copyOf(reviews);
    }
}
