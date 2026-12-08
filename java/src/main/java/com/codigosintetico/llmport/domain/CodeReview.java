package com.codigosintetico.llmport.domain;

import java.util.List;

/**
 * Aggregate root of the review bounded context. Enforces its invariants at
 * construction time: a request-changes verdict is meaningless without at least
 * one comment, and comments are immutable once the review exists.
 */
public final class CodeReview {

    private final ReviewVerdict verdict;
    private final List<String> comments;

    private CodeReview(ReviewVerdict verdict, List<String> comments) {
        this.verdict = verdict;
        this.comments = List.copyOf(comments);
    }

    public static CodeReview approve() {
        return new CodeReview(ReviewVerdict.APPROVE, List.of());
    }

    public static CodeReview requestChanges(List<String> comments) {
        if (comments == null || comments.isEmpty()) {
            throw new IllegalArgumentException(
                    "REQUEST_CHANGES requires at least one comment");
        }
        return new CodeReview(ReviewVerdict.REQUEST_CHANGES, comments);
    }

    public ReviewVerdict verdict() {
        return verdict;
    }

    public List<String> comments() {
        return comments;
    }

    public boolean approved() {
        return verdict == ReviewVerdict.APPROVE;
    }

    @Override
    public String toString() {
        return "CodeReview[" + verdict.contractToken() + ", " + comments.size() + " comments]";
    }
}
