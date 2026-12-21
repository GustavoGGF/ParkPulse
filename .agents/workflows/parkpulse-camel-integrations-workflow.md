# Workflow: `parkpulse-camel-integrations-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-camel-integrations.md`. Execute these steps in order for every delegated task.

## Step 1 — Intake & Skill Load
1. Read the Delegation Brief from `parkpulse-orchestrator`, plus `docs/ARCHITECTURE.md` (Integration Flow and Connector table) and `docs/README.md` (implemented Camel routes, `AssetSnapshot`, and env vars). If any divergence is found between `docs/README.md` and the code, stop immediately and escalate to `parkpulse-orchestrator`.
2. Load `.agents/skills/parkpulse-camel-integrations/SKILL.md` for connector patterns, `AssetSnapshot` contract, DLC/retry templates, and mock testing rules.

## Step 2 — Isolation, Security & Contract Check
1. Confirm all target files belong strictly to `com.parkpulse.integration` (and integration test packages).
2. Verify each connector has an isolated `RouteBuilder` and normalizer publishing `AssetSnapshot` to `direct:reconcile` without touching JPA repositories or business scoring.
3. Confirm credentials come from `@ConfigurationProperties` + env vars, timeouts are bounded, and LDAP/HTTP inputs are sanitized.

## Step 3 — TDD Implementation (Red -> Green -> Refactor)
1. **Red:** Write failing offline Camel mock tests (`AdviceWith`, `MockEndpoint`) and normalizer unit tests covering normal payloads, edge cases, and failure/DLC routing without live AD, DNS, GLPI, or MeshCentral servers; run `./mvnw test` to confirm failure.
2. **Green:** Implement isolated `RouteBuilder` and normalizer code in **English** until all tests pass.
3. **Refactor:** Clean up route/normalizer design and add concise **PT-BR Javadoc (`/** ... */`, 1–2 lines)** on `configure()`, normalizers, and helpers explaining *what/why* while keeping tests green.

## Step 4 — Maven & Coverage Verification
1. Run `./mvnw verify` (including `jacoco:report` and `jacoco:check`).
2. Confirm all route and normalizer tests pass offline without skipped assertions or leaked secrets, and JaCoCo meets **>= 80% line** and **>= 75% branch** coverage.

## Step 5 — Source-File-Size & Contextual Cohesion Review
1. Run `wc -l <file>` on every created or modified production and test file (state counting method; use non-empty/non-comment counts when distinguishing code from comments).
2. If any production file exceeds **400 lines** (or test file exceeds **600 lines**):
   - Perform a contextual analysis of responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
   - Do **not** split or refactor existing files mechanically or without explicit user confirmation.
   - Decide whether to keep the cohesive file or propose a structured refactoring plan.
3. Record path, line count, counting method, threshold status, contextual analysis, decision, rationale, and test results.

## Step 6 — Handoff to Orchestrator
1. Confirm no unrequested `git commit` or `git push` was executed.
2. Return a concise completion report to `parkpulse-orchestrator` listing modified files, TDD compliance, Maven test results, JaCoCo line/branch coverage metrics, and the line-count/cohesion audit.
