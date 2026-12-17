# Workflow: `parkpulse-backend-core-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-backend-core.md`. Execute these steps in order for every delegated task.

## Step 1 — Intake & Skill Load
1. Read the Delegation Brief from `parkpulse-orchestrator`, plus relevant sections of `README.md` and `docs/ARCHITECTURE.md`.
2. Load `.agents/skills/parkpulse-backend-core/SKILL.md` for domain patterns, Flyway/JPA conventions, and Maven commands.

## Step 2 — Boundary, SOLID & Schema Check
1. Confirm all target files belong strictly to `com.parkpulse.{domain,repository,service}`, `db/migration/`, or project bootstrap (`pom.xml`, `docker-compose.yml`, `.env.example`, `application*.yml`).
2. Verify SOLID design, pure Java 21 (no Lombok, constructor injection, `record` DTOs/@ConfigurationProperties), and Flyway immutability (`ddl-auto=validate`).
3. If any requirement crosses into Camel transport routes or Thymeleaf/HTMX UI, stop and escalate to `parkpulse-orchestrator`.

## Step 3 — Implementation & PT-BR Method Documentation
1. Write all Java code, packages, SQL migrations, and SLF4J logs in **English**.
2. Add a concise **PT-BR Javadoc (`/** ... */`, 1–2 lines)** on every public method and non-trivial helper explaining *what/why*.
3. Use `@Transactional(readOnly = true)` for read-only service queries and `@ConfigurationProperties` + `@Validated` records for thresholds/settings.
4. Write or update companion JUnit 5 + Mockito tests covering domain rules, edge cases, and failure paths.

## Step 4 — Maven Verification
1. Run Maven verification (`./mvnw test` or `./mvnw verify` when integration tests apply).
2. Confirm all tests pass without skipped or relaxed assertions and zero hardcoded secrets exist.

## Step 5 — Source-File-Size & Contextual Cohesion Review
1. Run `wc -l <file>` on every created or modified production and test file (state counting method; use non-empty/non-comment counts when distinguishing code from comments).
2. If any production file exceeds **400 lines** (or test file exceeds **600 lines**):
   - Perform a contextual analysis of responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
   - Do **not** split or refactor existing files mechanically or without explicit user confirmation.
   - Decide whether to keep the cohesive file or propose a structured refactoring plan.
3. Record path, line count, counting method, threshold status, contextual analysis, decision, rationale, and test results.

## Step 6 — Handoff to Orchestrator
1. Confirm no unrequested `git commit` or `git push` was executed.
2. Return a concise completion report to `parkpulse-orchestrator` listing modified files, Maven verification output, and the line-count/cohesion audit.