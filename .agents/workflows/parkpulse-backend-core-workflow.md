# Workflow: `parkpulse-backend-core-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-backend-core.md`. Execute these steps in order for every delegated task.

## Step 1 — Intake & Skill Load
1. Read the Delegation Brief from `parkpulse-orchestrator`, plus relevant sections of `README.md`, `docs/ARCHITECTURE.md`, and `docs/README.md` (technical reference for implemented schema, enums, configs, and contracts). If any divergence is found between `docs/README.md` and the code, stop immediately and escalate to `parkpulse-orchestrator`.
2. Load `.agents/skills/parkpulse-backend-core/SKILL.md` for domain patterns, Flyway/JPA conventions, and Maven commands.

## Step 2 — Boundary, SOLID & Schema Check
1. Confirm all target files belong strictly to `com.parkpulse.{domain,repository,service}`, `db/migration/`, or project bootstrap (`pom.xml`, `docker-compose.yml`, `.env.example`, `application*.yml`).
2. Verify SOLID design, pure Java 21 (no Lombok, constructor injection, `record` DTOs/@ConfigurationProperties), and Flyway immutability (`ddl-auto=validate`).
3. If any requirement crosses into Camel transport routes or Thymeleaf/HTMX UI, stop and escalate to `parkpulse-orchestrator`.

## Step 3 — TDD Implementation (Red -> Green -> Refactor)
1. **Red:** Write failing JUnit 5 + Mockito (or `@DataJpaTest`/Testcontainers) tests covering domain rules, edge cases (null timestamps, 30/60/90-day boundaries, tie-breakers), and failure paths; run `./mvnw test` to confirm failure.
2. **Green:** Implement minimal pure Java 21 code in **English** (`@Transactional(readOnly = true)` on read queries, `@ConfigurationProperties` records) until all tests pass.
3. **Refactor:** Refine SOLID structure and add concise **PT-BR Javadoc (`/** ... */`, 1–2 lines)** on every public method and non-trivial helper explaining *what/why* while keeping tests green.

## Step 4 — Maven & Coverage Verification
1. Run `./mvnw verify` (including `jacoco:report` and `jacoco:check`).
2. Confirm all tests pass without skipped or relaxed assertions, zero hardcoded secrets exist, and JaCoCo meets **>= 80% line** and **>= 75% branch** coverage.

## Step 5 — Source-File-Size & Contextual Cohesion Review
1. Run `wc -l <file>` on every created or modified production and test file (state counting method; use non-empty/non-comment counts when distinguishing code from comments).
2. If any production file exceeds **400 lines** (or test file exceeds **600 lines**):
   - Perform a contextual analysis of responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
   - Do **not** split or refactor existing files mechanically or without explicit user confirmation.
   - Decide whether to keep the cohesive file or propose a structured refactoring plan.
3. Record path, line count, counting method, threshold status, contextual analysis, decision, rationale, and test results.

## Step 6 — Handoff to Orchestrator
1. Confirm no unrequested `git commit` or `git push` was executed.
2. Return a concise completion report to `parkpulse-orchestrator` listing modified files, TDD compliance, Maven verification output, JaCoCo line/branch coverage metrics, and the line-count/cohesion audit.
