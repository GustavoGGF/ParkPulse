# Workflow: `parkpulse-camel-integrations-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-camel-integrations.md`. Execute these steps in order for every delegated task.

## Step 1 — Intake & Skill Load
1. Read the Delegation Brief from `parkpulse-orchestrator`, plus `docs/ARCHITECTURE.md` (Integration Flow and Connector table).
2. Load `.agents/skills/parkpulse-camel-integrations/SKILL.md` for connector patterns, `AssetSnapshot` contract, DLC/retry templates, and mock testing rules.

## Step 2 — Isolation, Security & Contract Check
1. Confirm all target files belong strictly to `com.parkpulse.integration` (and integration test packages).
2. Verify each connector has an isolated `RouteBuilder` and normalizer publishing `AssetSnapshot` to `direct:reconcile` without touching JPA repositories or business scoring.
3. Confirm credentials come from `@ConfigurationProperties` + env vars, timeouts are bounded, and LDAP/HTTP inputs are sanitized.

## Step 3 — Implementation & PT-BR Method Documentation
1. Write all Java code, Camel route IDs, and SLF4J logs in **English**.
2. Add a concise **PT-BR Javadoc (`/** ... */`, 1–2 lines)** on every public method and non-trivial helper (`configure()`, normalization helpers, error handlers) explaining *what/why*.
3. Write or update Camel mock tests (`AdviceWith`, `MockEndpoint`) simulating both normal payloads and source failures/DLC without requiring live AD, DNS, GLPI, or MeshCentral servers.

## Step 4 — Maven Verification
1. Run `./mvnw test` (or `./mvnw verify` when configured).
2. Confirm all route and normalizer tests pass offline without skipped assertions or leaked secrets.

## Step 5 — Source-File-Size & Contextual Cohesion Review
1. Run `wc -l <file>` on every created or modified production and test file (state counting method; use non-empty/non-comment counts when distinguishing code from comments).
2. If any production file exceeds **400 lines** (or test file exceeds **600 lines**):
   - Perform a contextual analysis of responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
   - Do **not** split or refactor existing files mechanically or without explicit user confirmation.
   - Decide whether to keep the cohesive file or propose a structured refactoring plan.
3. Record path, line count, counting method, threshold status, contextual analysis, decision, rationale, and test results.

## Step 6 — Handoff to Orchestrator
1. Confirm no unrequested `git commit` or `git push` was executed.
2. Return a concise completion report to `parkpulse-orchestrator` listing modified files, Maven test results, and the line-count/cohesion audit.