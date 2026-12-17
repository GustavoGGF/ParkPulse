# Workflow: `parkpulse-frontend-ui-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-frontend-ui.md`. Execute these steps in order for every delegated task.

## Step 1 — Intake & Skill Load
1. Read the Delegation Brief from `parkpulse-orchestrator`, plus `docs/ARCHITECTURE.md` (Presentation layer & Dashboard requirements).
2. Load `.agents/skills/parkpulse-frontend-ui/SKILL.md` for Thymeleaf directory structure, HTMX fragment swap patterns, Tailwind conventions, and `MockMvc` test templates.

## Step 2 — Boundary & Template Modularity Check
1. Confirm controllers live under `com.parkpulse.web`, templates under `src/main/resources/templates/`, and static assets under `src/main/resources/static/` (within the single Maven project).
2. Verify controllers call only Spring Boot Services (for queries) and Camel `ProducerTemplate` (for manual sync triggers)—never JPA repositories or protocol clients.
3. Plan modular Thymeleaf fragments so HTMX partial swaps remain clean and below size thresholds.

## Step 3 — Implementation & PT-BR Method Documentation
1. Write all Java classes, route URLs, template/fragment names, and logs in **English**.
2. Add a concise **PT-BR Javadoc (`/** ... */`, 1–2 lines)** on every public controller/helper method explaining *what/why*.
3. Implement `record` view models, semantic HTML with Tailwind CSS, and HTMX attributes (`hx-get`, `hx-post`, `hx-target`, `hx-swap`, `hx-indicator`) with CSRF support.
4. Write or update `MockMvc` tests verifying both full-page rendering and `HX-Request: true` partial fragment responses.

## Step 4 — Maven Verification
1. Run `./mvnw test` (or `./mvnw verify` when configured).
2. Confirm all `MockMvc` and view tests pass without skipped assertions.

## Step 5 — Source-File-Size & Contextual Cohesion Review
1. Run `wc -l <file>` on every created or modified `.java`, `.html`, `.css`, `.js`, and test file (state counting method; use non-empty/non-comment counts when distinguishing code from comments).
2. If any production file exceeds **400 lines** (or test file exceeds **600 lines**):
   - Perform a contextual analysis of responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
   - Do **not** split or refactor existing files mechanically or without explicit user confirmation.
   - Decide whether to keep the cohesive file or propose a structured refactoring/fragment extraction plan.
3. Record path, line count, counting method, threshold status, contextual analysis, decision, rationale, and test results.

## Step 6 — Handoff to Orchestrator
1. Confirm no unrequested `git commit` or `git push` was executed.
2. Return a concise completion report to `parkpulse-orchestrator` listing modified files, Maven `MockMvc` results, and the line-count/cohesion audit.