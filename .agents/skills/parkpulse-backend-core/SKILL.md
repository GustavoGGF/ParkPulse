---
name: parkpulse-backend-core
description: >-
  Backend core patterns for ParkPulse (Java 21, Spring Boot 3, Maven, PostgreSQL,
  Flyway, JPA, reconciliation, inactivity bands, SOLID, mandatory TDD, JaCoCo
  coverage >= 80% line / >= 75% branch, English code with PT-BR Javadoc, and
  400/600-line cohesion review).
---

# ParkPulse Backend Core Skill

## 1. Package & Layer Conventions

Organize backend core code under `com.parkpulse`:
- `domain` — JPA entities (`Machine`, `SourceRecord`, `SyncRun`), enums (`SourceType`, `ActivityStatus`, `DivergenceType`), and canonical `record`s (`AssetSnapshot`).
- `repository` — Spring Data JPA interfaces (`MachineRepository`, `SourceRecordRepository`, `SyncRunRepository`).
- `service` — Business services (`ReconciliationService`, `InactivityClassifier`, `DivergenceDetector`, `MachineQueryService`) and `@ConfigurationProperties` records.

## 2. Canonical Domain & Reconciliation Rules

- **Primary Matching Key:** Normalized `hostname` (uppercase, domain suffix stripped, e.g., `PC-FIN-01`).
- **Secondary Tie-Breakers:** `fqdn`, `serialNumber`, `macAddress`.
- **`SourceRecord` Payload:** Store raw source JSON in PostgreSQL `JSONB` (`@JdbcTypeCode(SqlTypes.JSON)` in Hibernate 6).
- **Configurable Inactivity Bands (`@ConfigurationProperties`):**
  - Active: within standard operational window
  - Warning: `> 30` days
  - Inactive: `> 60` days
  - Critical / Cleanup: `> 90` days

## 3. Pure Java 21 + PT-BR Javadoc Pattern

- **No Lombok.** Use `record` for DTOs/configs and explicit constructor injection.
- **English identifiers + concise PT-BR Javadoc (1–2 lines) per method:**

```java
@Service
public class InactivityClassifier {

    private final InactivityThresholds properties;

    public InactivityClassifier(InactivityThresholds properties) {
        this.properties = properties;
    }

    /** Classifica o status de atividade da máquina com base nos dias sem contato. */
    @Transactional(readOnly = true)
    public ActivityStatus classify(Instant lastSeenAt, Instant referenceTime) {
        if (lastSeenAt == null) {
            return ActivityStatus.CRITICAL;
        }
        long days = Duration.between(lastSeenAt, referenceTime).toDays();
        if (days > properties.criticalDays()) return ActivityStatus.CRITICAL;
        if (days > properties.inactiveDays()) return ActivityStatus.INACTIVE;
        if (days > properties.warningDays()) return ActivityStatus.WARNING;
        return ActivityStatus.ACTIVE;
    }
}
```

## 4. Flyway, TDD & JaCoCo Coverage Verification

- **Flyway:** Naming `src/main/resources/db/migration/V<N>__<english_snake_case>.sql`. Never edit an already-applied migration; create `V<N+1>__...sql`. Set `spring.jpa.hibernate.ddl-auto=validate`.
- **TDD Cadence:** Follow **Red -> Green -> Refactor** for every domain, repository, and service class (write failing JUnit 5/Mockito or slice test first, implement minimal passing code, refactor while green).
- **JaCoCo (`jacoco-maven-plugin`):** Configure `prepare-agent`, `report`, and `check` in `pom.xml` enforcing **LINE >= 0.80** and **BRANCH >= 0.75** (only `@SpringBootApplication` main class or pure data-carrier boilerplate may be excluded transparently).
- **Verification Commands:**
  - `./mvnw test` (fast Red/Green TDD loop)
  - `./mvnw verify` (full test suite + JaCoCo report & threshold check)

## 5. Source-File-Size & Contextual Cohesion Review

For every created or modified source file:
1. Run `wc -l <file>` (or count non-empty, non-comment lines and state the method).
2. Thresholds: **> 400 code lines** (production) or **> 600 lines** (tests) triggers a contextual architectural review (not an automatic violation).
3. Evaluate responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
4. Never split existing files mechanically or without explicit user confirmation; keep a cohesive large file when justified, or propose a structured split plan.
5. Report path, count, method, threshold result, contextual analysis, keep/refactor decision, rationale, and test validation.
