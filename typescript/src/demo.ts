// Runs the use case against the FakeLlmPort — no API key, no network.
// Swap FakeLlmPort for AnthropicAdapter or OpenAIAdapter and nothing else changes:
// that is the whole point.
import { FakeLlmPort } from "./fakeAdapter.js";
import { ReviewCodeUseCase } from "./reviewCodeUseCase.js";

async function main() {
  const canned = JSON.stringify({
    verdict: "request-changes",
    comments: ["Missing null check on user.email", "Add a test for the empty-cart path"],
  });

  const llm = new FakeLlmPort(canned);          // <- the only line that names the provider
  const useCase = new ReviewCodeUseCase(llm);

  const review = await useCase.run("- return user.email.toLowerCase();");
  console.log("verdict:", review.verdict);
  console.log("comments:", review.comments);
  console.log("tier used by policy:", llm.calls[0].tier); // "balanced"
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
