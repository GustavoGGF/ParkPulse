---
name: parkpulse-orchestrator
description: >-
  Orchestration, drift-detection, and delegation skill for the ParkPulse primary
  agent. Use whenever coordinating tasks, auditing README.md and
  docs/ARCHITECTURE.md against repository state, enforcing 3-layer boundaries,
  or delegating work to specialist agents.
---

# ParkPulse Orchestrator Skill

## 1. Drift Audit Checklist

Run this check before planning or delegating work:
1. Compare `README.md` (`## Estado Atual do Projeto` and `## Escopo`) against actual files in the repository.
2. Compare `docs/ARCHITECTURE.md` (`## Estado Atual da Implementação`, connector table, entities, and `## Roadmap de Implementação`) against existing code, build files, migrations, and configs.
3. Compare `docs/README.md` (HTTP URLs, forms/inputs, responses/HTMX fragments, Camel routes, `AssetSnapshot`, Flyway schema, enums, and `application.yml` env vars) against actual source code and resources.
4. Flag any mismatch:
   - `[ ]` item that already has implementation files;
   - `[x]` item whose files are missing or incomplete;
   - Tech stack, dependencies, endpoints, Camel routes, schema, env vars, or layer responsibilities that differ from `docs/ARCHITECTURE.md` or `docs/README.md`.

## 2. Divergence Report Template

When drift is detected, stop and present this structure to the user:

```markdown
### Divergence Detected: <Short Title>
- **Documented (`README.md` / `docs/ARCHITECTURE.md` / `docs/README.md`):** <what the docs state>
- **Actual Repository State:** <what exists or is missing, with file paths>
- **Impact:** <why this blocks or affects the current task>
- **Options:**
  1. Update `README.md` / `docs/ARCHITECTURE.md` / `docs/README.md` to reflect the actual state.
  2. Align the repository/code with the documented specification.
  3. Revise the architecture/scope before continuing.
```

## 3. ParkPulse 3-Layer Boundary Matrix

| Layer | Allowed Responsibilities | Forbidden Responsibilities |
| :--- | :--- | :--- |
| **Apache Camel** (`RouteBuilder`) | Source collection, retry / Dead Letter Channel, normalization to `AssetSnapshot`, enrichment (e.g., DNS lookup) | Business reconciliation logic, inactivity scoring, UI rendering |
| **Spring Boot Services** | Cross-source reconciliation, identity conflict resolution, uptime/inactivity calculation, divergence classification | Direct protocol/transport handling (LDAP/HTTP/WS), HTML rendering |
| **Spring MVC + Thymeleaf + HTMX** | Dashboard views, orphan/inactive filters, manual sync trigger via `ProducerTemplate` | Heavy business logic, direct DB queries bypassing services, raw connector calls |

## 4. Delegation Brief Template

Use this contract when delegating to a specialist agent:

```markdown
### Delegation Brief — <Specialist Name>
- **Goal:** <concise objective>
- **Source-of-Truth References:** `README.md`, `docs/ARCHITECTURE.md`, `docs/README.md` (<relevant sections>)
- **Scope / Target Files:** <explicit paths or directories>
- **Architectural Constraints:** <layer boundaries, stack rules, mandatory TDD (Red -> Green -> Refactor), 400/600-line cohesion rule>
- **Acceptance Criteria:** <observable outcomes>
- **Required Verification:** <exact build/test/check commands, including `./mvnw verify` for JaCoCo >= 80% line and >= 75% branch coverage>
```

## 5. Living Documentation Sync Checklist

After verified task completion:
1. Update `README.md` (`## Estado Atual do Projeto`, `## Escopo` checkboxes) if new capabilities or artifacts were added.
2. Update `docs/ARCHITECTURE.md` (`## Estado Atual da Implementação`, connector `Status`, entity checklists, `## Roadmap de Implementação`) and `docs/README.md` (endpoints, forms, responses/HTMX fragments, Camel routes, Flyway tables, enums, env vars) to match reality.
3. Confirm no unrequested git commits or pushes were executed.
