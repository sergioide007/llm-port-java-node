package com.codigosintetico.llmport.domain;

import java.util.Optional;

/**
 * The verdict vocabulary of the review bounded context. The model returns a
 * loose token ("approve" / "request-changes"); the domain owns the mapping so
 * provider-specific wording never leaks into policy.
 */
public enum ReviewVerdict {
    APPROVE("approve"),
    REQUEST_CHANGES("request-changes");

    private final String contractToken;

    ReviewVerdict(String contractToken) {
        this.contractToken = contractToken;
    }

    public String contractToken() {
        return contractToken;
    }

    /** Parses the model's contract token. Unknown tokens degrade to REQUEST_CHANGES. */
    public static ReviewVerdict fromContract(String token) {
        for (ReviewVerdict v : values()) {
            if (v.contractToken.equalsIgnoreCase(token)) {
                return v;
            }
        }
        return REQUEST_CHANGES;
    }

    public static Optional<ReviewVerdict> parse(String token) {
        for (ReviewVerdict v : values()) {
            if (v.contractToken.equalsIgnoreCase(token)) {
                return Optional.of(v);
            }
        }
        return Optional.empty();
    }
}
