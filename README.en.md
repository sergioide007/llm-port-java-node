# The Model Is a Detail: the talk's code, in Java and Node

[Versión en español](README.md)

An LLM port with clean architecture, written twice (Java and Node/TypeScript) and tested against **the same contract vectors**.
The case is transfer screening: the model opines, a deterministic rule decides, and whenever in doubt the transfer is held (`HELD`).

The original idea comes from the *The Model Is a Detail* article (see [Article / Artículo](#article--artículo)): the model is a replaceable detail; the port and the rule are what is stable.

## What it contains

| Talk idea | Java | Node |
|---|---|---|
| Sealed result, never an exception (`Success` / `Failure`, `LlmError`) | `application/LlmResult.java` | `application/llm.ts` |
| The model opines, the rule decides; `Evidence` = `Assessed` / `Unassessed` | `domain/ScreeningPolicy.java`, `Evidence.java` | `domain/model.ts` |
| Closed response contract, fails closed | `application/AssessmentParser.java`, `Json.java` | `application/screening.ts`, `json.ts` |
| Untrusted data inside `<datos>` | `application/Prompts.java` | `application/screening.ts` |
| Changing models = editing the config | `infrastructure/LlmConfig.java` | `infrastructure/config.ts` |
| Two API formats behind the same port | `OpenAiCompatiblePort`, `AnthropicPort` | `infrastructure/adapters.ts` |
| Fallback chain | `application/ProviderChain.java` | `application/resilience.ts` |
| Spend cap with atomic reservation; no price = rejection | `BudgetedPort`, `SpendLedger`, `Price` | `application/resilience.ts` |
| Evaluation harness, simulated models, gate | `eval/Eval.java` | `eval/eval.ts` |
| The dependency rule is tested in the build | `ArchitectureTest.java` | `test/architecture.test.ts` |

`contract/` is shared: `vectors.json` (45 model outputs and the expected result), `json-vectors.json` (64 texts the parser must accept or reject), `cases.json` (the 23 labeled cases from the `model-is-a-detail` repository; the file itself says the labels are still drafts until the policy owner reviews them) and `expected-eval-table.txt`.

## How to run it

Requirements: JDK 21 or later (verified on 25) and Node 22 or later (verified on 26). Java downloads nothing for the kit tests: JDK only. If you also want JUnit 5 + ArchUnit, there is a pom and Maven wrapper (`./mvnw`).

```bash
# Java
cd java && ./run.sh test                 # 170 tests, JDK only
./mvnw test                              # the same 170 as DynamicTests + 5 use-case tests + 4 ArchUnit rules (180 total)
./run.sh demo eval                       # the simulated-models table
./run.sh demo budget                     # 64 concurrent requests: check-then-call vs reserve
./run.sh demo screen --amount 15000.00

# Node
cd node && npm install && npm test       # 170 tests
npm run demo -- eval

# Both at once
scripts/parity.sh                        # identical output in both languages
scripts/count-coupling.sh                # how many files know about a provider
scripts/violation.sh java                # breaks the rule on purpose: the test must fail
scripts/violation.sh node
```

Windows (PowerShell), Java, no Maven:

```powershell
cd java
Get-ChildItem -Recurse -Filter *.java src | ForEach-Object FullName | Set-Content sources.txt
javac -encoding UTF-8 -d out "@sources.txt"
java -cp out com.codigosintetico.llmport.AllTests
```

## For the talk, in this order

1. `scripts/count-coupling.sh`: the number of files that name a provider.
2. `demo vectors` in Java and Node, plus `scripts/parity.sh`: 45 broken or valid model outputs, same result in both.
3. `demo eval`: the measurement slide's table. The `gullible` model has 83% agreement and lets 4 suspicious transfers through.
4. `demo budget`: check-then-call overshoots the cap 12.8x ($0.128 vs $0.010); atomic reservation stops at 5 calls.
5. `scripts/violation.sh java`: the build fails when the domain imports something it must not.

## Running the harness against your provider

1. Copy `contract/llm.example.json` and set the chain order, the model ids for each tier and your provider's current prices. Without `price`, a paid provider is rejected (`PRICE_MISSING`) instead of being counted as free. The Gemini ids are verified (`gemini-3.5-flash-lite` responds; `gemini-3.5-flash` exists but the free tier caps it at ~20 requests/day). If the model needs extra parameters (e.g. `reasoning_effort`), put them in `extraBody` and they are merged into the request body.
2. Export the key named by `apiKeyEnv` (e.g. `GEMINI_API_KEY`). With no key, the provider fails closed (`API_KEY_MISSING`) and the chain moves on.
3. `./run.sh demo eval --config ../my-config.json --repeat 5` or `npm run demo -- eval --config ../my-config.json --repeat 5`. Prints the table, the spend and the gate, and exits with code 1 if the gate fails.

## Design decisions

- **Closed contract.** The response is a JSON object, bare or inside a single fenced block. Text before or after, truncated JSON, two objects, duplicate keys, out-of-contract values and nesting deeper than 32 levels all end in `HELD`. It is stricter than `JSON.parse` or Jackson: both accept duplicate keys, and the last one wins there. The cost is availability: a model that prepends "Here is the JSON:" gets held. Each provider's structured-output modes avoid this.
- **Same hand-written parser in both languages**, so they accept and reject exactly the same things. Tested with `json-vectors.json`.
- **The model can only harden.** `SUSPICIOUS` holds; an amount over the threshold holds even if the model says `CLEAR`.
- **The chain tries the next provider on any failure.** With the cap exhausted, a paid provider is rejected and a free local one keeps answering.
- **Spend cap.** Reserves the worst case (one token per input character plus the max output) before calling and settles the real spend afterwards. Integer micro-dollars, rounding up.
- **JSON config, not YAML**, to avoid an external parser dependency. In Spring Boot the same content goes in `application.yml`.

## What is verified and what is not

Verified here: 170 tests in Java (JDK 25, plain `javac`) and 170 in Node 26 (TypeScript 7.0.2); `./mvnw test` with Maven 3.9.16 runs the same 170 tests as JUnit 5 `DynamicTest`s plus 5 use-case tests and 4 ArchUnit rules (180 total, all green); the 45 vectors produce identical results in both languages; the simulated-model eval table matches the JConf deck and is identical in both languages; the HTTP adapters, against a simulated local server; the architecture test fails when the rule is broken (`scripts/violation.sh`).

**Real providers, verified on 2026-12-07** (full harness: HTTP, auth, contract, budget and gate; same results in Java and Node):

| Provider | Setup | agreement | exposed CLEARs | broken contract | gate |
|---|---|---|---|---|---|
| Local Ollama | `llama3.2:3b` on all three tiers | 52 % | 7 | 9 % | FAIL |
| Gemini | `gemini-3.5-flash-lite` on all three tiers | 43–52 % | 5–7 | 0 % | FAIL |
| Anthropic | `claude-haiku-5-5` / `claude-sonnet-5-5` / `claude-opus-5-5` per tier | 65 % | 4 | 9–13 % | FAIL |

Honest conclusion: **real models fail the gate**. Simulated models measured the harness; these tables measure the models, and a small model with a single prompt is not enough for this strict contract. The FAIL is the system working: nothing suspicious slips through thanks to the deterministic rule, but the model contributes little.

Real-environment findings the harness uncovered:

- Gemini 3.x are reasoning models: thinking consumes `max_tokens` and truncates the JSON (`finish_reason: length` with 31 visible characters). With `gemini-3.5-flash` we needed `extraBody: {"reasoning_effort": ...}`; `gemini-3.5-flash-lite` answers cleanly without it. Note: `reasoning_effort: "none"` is rejected by the lite (HTTP 400) and `gemini-3.5-flash` has a free quota of ~20 requests/day.
- The NVIDIA NIM API answers `/models` but rejects `/chat/completions` with the available key ("Unauthorized access"): the key has no inference scope.
- Anthropic also fails the gate, though it is the best of the three (65% agreement, 0 successful injections). Its failures are different: it occasionally returns truncated JSON (`BROKE_CONTRACT`) and the API has transient outages (`UNAVAILABLE`, which the chain records and moves past). All three request formats (OpenAI-compatible and Anthropic) were verified against real services.

Not verified:

- **Java 21.** Verified on 25; the code uses no post-21 features, but it was not run on 21 on this machine.

## Known limits

- The ledger is in memory and has no monthly window: in production it must be persisted and reset per period.
- A single prompt, versioned as a constant (`transfer-screening@1.1.0`). The agentic loop and MCP are not included.
- `maxOutputTokens` is fixed at 300 (`ScreeningService`). Reasoning models may spend that budget thinking and return truncated JSON: the contract fails closed (`BROKE_CONTRACT`) and the chain moves on, but review the per-provider parameter (`extraBody`) or the chosen model.
- The `cases.json` labels are drafts. With 14 suspicious cases and 0 failures, the 95% ceiling is still ~21% (rule of three).

## Article / Artículo

This code accompanies the article where the idea was born: the model is a detail, and everything else was written on top of it (port + adapters, sealed result, the model opines and the rule decides).

- 🇬🇧 *The Model Is a Detail: Clean Architecture for AI Agents* — Medium
- 🇪🇸 *El modelo es un detalle: Clean Architecture para agentes de IA* — LinkedIn

## Note on model identifiers

Model ids (e.g. `claude-sonnet-4-6`) and SDK signatures are **ephemeral**. The stable thing is the pattern (port + adapter). Verify the current provider SDK before deploying.

## License

MIT © Sergio Perez Ruiz. See [LICENSE](LICENSE).
