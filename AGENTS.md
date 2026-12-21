# ParkPulse — Agent Instruction Hierarchy

## Primary Entry-Point Agent (Always First)

For every task in this repository, **`.agents/rules/agent-parkpulse-orchestrator.md` (`parkpulse-orchestrator`) MUST be invoked first** as the primary coordinator and architectural gatekeeper.

## Definitive Sources of Truth

Whenever there is any doubt about the application—its scope, current implementation state, tech stack, architectural boundaries, connectors, data model, or roadmap—agents MUST read and follow:
1. `README.md`
2. `docs/ARCHITECTURE.md`
3. `docs/README.md` *(technical reference for implemented HTTP URLs, inputs/forms, responses/HTMX fragments, Camel routes, `AssetSnapshot`, Flyway schema, enums, and `application.yml` env vars)*

## Divergence Escalation Rule

If any discrepancy is found between `README.md` / `docs/ARCHITECTURE.md` / `docs/README.md` and the actual repository state, **stop immediately and halt silent assumptions**, report the exact divergence to the user, and wait for a decision before proceeding with conflicting work.

## Application Version (Single Source of Truth)

- **Where to check:** Read `<version>` in `pom.xml`, plus Git tags (`vX.Y.Z`) and `CHANGELOG.md` for release history.
- **Standard:** Semantic Versioning (`MAJOR.MINOR.PATCH` with `-SNAPSHOT` during development).
- **Runtime exposure:** `spring-boot-maven-plugin` generates `META-INF/build-info.properties` via the `build-info` goal. When implementing backend or UI components, inject `org.springframework.boot.info.BuildProperties` instead of hardcoding version strings in `application.yml` or Thymeleaf templates.
- **Release workflow:** Bump via `mvn versions:set`, update `CHANGELOG.md`, and create an annotated Git tag `vX.Y.Z` (only when explicitly requested by the user).
