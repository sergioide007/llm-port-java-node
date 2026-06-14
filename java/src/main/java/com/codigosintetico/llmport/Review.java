package com.codigosintetico.llmport;

import java.util.List;

/**
 * The verifiable output contract of the review use case.
 * fromJson is intentionally minimal here; in production use a JSON library and
 * validate against a schema (Chapter 13).
 */
public record Review(String verdict, List<String> comments) {

    public static Review fromJson(String json) {
        // Placeholder parser to keep the sample dependency-free.
        // Replace with Jackson/Gson + schema validation in real code.
        boolean approve = json.contains("\"approve\"");
        return new Review(approve ? "approve" : "request-changes", List.of());
    }
}
