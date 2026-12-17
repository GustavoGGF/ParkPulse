---
name: parkpulse-camel-integrations
description: >-
  Apache Camel 4 integration patterns for ParkPulse (AD, DNS, GLPI, MeshCentral,
  Antivirus RouteBuilders, AssetSnapshot normalization, Dead Letter Channel,
  mandatory TDD, JaCoCo coverage >= 80% line / >= 75% branch, Maven Camel mock
  tests, SOLID, English code with PT-BR Javadoc, and 400/600-line cohesion review).
---

# ParkPulse Camel Integrations Skill

## 1. Connector Matrix (`docs/ARCHITECTURE.md`)

| Source | Camel Component | Collected Fields | Target Endpoint |
| :--- | :--- | :--- | :--- |
| **Active Directory** | `camel-spring-ldap` / `camel-ldap` | `dNSHostName`, `operatingSystem`, `userAccountControl`, `lastLogonTimestamp` | `direct:reconcile` |
| **DNS** | `camel-dns` / `dnsjava` | Forward (`A`) and reverse (`PTR`) lookup for orphan detection | `direct:reconcile` |
| **GLPI** | `camel-http` | REST `apirest.php`: `Computer`, `last_inventory_update`, `date_mod` | `direct:reconcile` |
| **MeshCentral** | `camel-vertx-websocket` | JSON-over-WebSocket: online/offline status, last agent contact | `direct:reconcile` |
| **Antivirus (Phase 2)** | Dedicated `RouteBuilder` | Endpoint protection coverage & health | `direct:reconcile` |

## 2. `AssetSnapshot` Contract & Handoff

- Every connector normalizes source payloads into an immutable Java 21 `record` (`AssetSnapshot`) containing: normalized `hostname`, `fqdn`, `serialNumber`, `macAddress`, `sourceType`, `sourceStatus`, `lastSeenAt`, and `rawPayloadJson`.
- Connectors **never** compute inactivity bands or write to PostgreSQL; they publish `AssetSnapshot` to `direct:reconcile`.
- Trigger routes use Camel `multicast().parallelProcessing()` so one slow/failing source does not block others.

## 3. Error Handling, Security & PT-BR Javadoc

- Configure `deadLetterChannel("direct:sync-dlq")` with bounded `maximumRedeliveries`, `redeliveryDelay`, and exponential backoff.
- Use `@ConfigurationProperties` + `@Validated` Java `record`s for URLs, timeouts, and credentials (bound to env vars).
- Sanitize LDAP search filters and never log tokens/passwords.
- **English code + concise PT-BR Javadoc (1–2 lines) on methods:**

```java
@Component
public class GlpiInventoryRoute extends RouteBuilder {

    /** Define a rota Camel para coleta e normalização de computadores no GLPI. */
    @Override
    public void configure() {
        onException(Exception.class)
            .maximumRedeliveries(3)
            .redeliveryDelay(2000)
            .handled(true)
            .to("direct:sync-dlq");

        from("direct:collect-glpi")
            .routeId("glpi-inventory-collector")
            .to("direct:glpi-http-fetch")
            .bean(GlpiAssetNormalizer.class, "normalize")
            .to("direct:reconcile");
    }
}
```

## 4. TDD, Offline Testing & JaCoCo Coverage

- **TDD Cadence:** Follow **Red -> Green -> Refactor** for every `RouteBuilder` and normalizer (write failing offline `AdviceWith` / `MockEndpoint` or normalizer unit test first, implement minimal passing route/normalizer, refactor while green).
- **Offline Fixtures:** Test routes with `@CamelSpringBootTest`, `AdviceWith`, and `MockEndpoint` (`mock:direct:reconcile`, `mock:direct:sync-dlq`) using fixture JSON/LDAP responses.
- **JaCoCo Thresholds:** Enforce **>= 80% line** and **>= 75% branch** coverage via `./mvnw verify`, covering happy paths, malformed payloads, and DLC/retry paths.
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
