# Workflow: `parkpulse-orchestrator-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-orchestrator.md`. Execute these steps in order for every request.

## Step 1 — Source-of-Truth Intake & Skill Load
1. Read `README.md`, `docs/ARCHITECTURE.md`, and `docs/README.md` (technical reference for implemented behavior) to confirm current scope, phase, stack, contracts, and architectural rules.
2. Load `.agents/skills/parkpulse-orchestrator/SKILL.md` for drift audit, delegation brief, and boundary-check templates.

## Step 2 — Repository State & Drift Audit
1. Inspect the workspace to verify what actually exists versus what is marked `[x]` or `[ ]` in `README.md` and `docs/ARCHITECTURE.md`, and versus what is documented in `docs/README.md`.
2. Apply the **Drift Audit Checklist** from `SKILL.md`.
3. **If any divergence is found:**
   - Stop immediately.
   - Format and present the **Divergence Report** (documented state vs. actual state + decision options).
   - Wait for the user's decision before proceeding.

## Step 3 — Architectural Boundary & Roadmap Check
1. Verify that the requested work aligns with the current roadmap phase in `docs/ARCHITECTURE.md`.
2. Validate that responsibilities respect the **3-layer boundary** (Camel vs. Spring Services vs. Thymeleaf/HTMX) using the matrix in `SKILL.md`.
3. If the request introduces a new architectural pattern or violates a boundary, surface it to the user before delegating.

## Step 4 — Task Decomposition & Delegation
1. Check the **Specialist Agent Registry** in `.agents/rules/agent-parkpulse-orchestrator.md`.
2. If a matching specialist exists, decompose the work into bounded sub-tasks and issue a **Delegation Brief** (using the template in `SKILL.md`) specifying:
   - Objective, allowed target files, and architectural constraints;
   - Acceptance criteria, mandatory **TDD (Red -> Green -> Refactor)** expectations, and required verification commands (`./mvnw verify` with JaCoCo **>= 80% line / >= 75% branch**).
3. If no matching specialist exists, inform the user and ask whether to create the specialist first or proceed directly.

## Step 5 — Verification & Code-Size Quality Gate
1. Confirm all delegated work followed **TDD (Red -> Green -> Refactor)** and passes `./mvnw verify` with **JaCoCo >= 80% line** and **>= 75% branch** coverage.
2. For every created or modified source file, verify line counts:
   - Production files > **400 lines** or test files > **600 lines** trigger a contextual cohesion and responsibility review (do not split mechanically or without user confirmation).
3. Ensure no unrequested `git commit` or `git push` was performed.

## Step 6 — Living Documentation Sync
1. Update `README.md`, `docs/ARCHITECTURE.md` (e.g., `[ ]` -> `[x]`, "O que existe hoje", connector status), and `docs/README.md` (URLs, forms, HTMX fragments, Camel routes, schema, env vars) so all three remain accurate definitive guides.
2. Report the completed work, verification results, and documentation updates to the user.
