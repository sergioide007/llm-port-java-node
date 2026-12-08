// A policy decision, not a model id. The tier -> model mapping lives in
// outer-ring configuration. The domain speaks in tiers so business rules
// never name a provider or a model.
export type TaskTier = "fast" | "balanced" | "quality";
