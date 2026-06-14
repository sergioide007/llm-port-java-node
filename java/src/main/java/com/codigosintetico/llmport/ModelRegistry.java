package com.codigosintetico.llmport;

import java.util.Map;

/**
 * Outer-ring configuration: maps a policy tier to a concrete, ephemeral model id.
 * Change providers or models here — the core never notices.
 */
public class ModelRegistry {
    private final Map<TaskTier, String> mapping;

    public ModelRegistry(Map<TaskTier, String> mapping) {
        this.mapping = Map.copyOf(mapping);
    }

    public String modelFor(TaskTier tier) {
        var id = mapping.get(tier);
        if (id == null) {
            throw new IllegalStateException("No model configured for tier " + tier);
        }
        return id;
    }
}
