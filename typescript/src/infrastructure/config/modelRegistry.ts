import type { TaskTier } from "../../domain/taskTier.js";

/**
 * Outer-ring configuration: maps a policy tier to a concrete, ephemeral model
 * id. Change providers or models here — the core never notices.
 * In a real system this is loaded from env vars / a secrets manager.
 */
export type ModelRegistry = Readonly<Record<TaskTier, string>>;

export function modelFor(registry: ModelRegistry, tier: TaskTier): string {
  const id = registry[tier];
  if (!id) {
    throw new Error(`No model configured for tier ${tier}`);
  }
  return id;
}
