---
name: parkpulse-frontend-ui
description: >-
  Spring MVC, Thymeleaf, HTMX, and Tailwind CSS patterns for ParkPulse inside
  the single Maven Spring Boot project (fragment swaps, ProducerTemplate sync
  triggers, mandatory TDD, MockMvc tests, JaCoCo coverage >= 80% line / >= 75%
  branch, SOLID, English code with PT-BR Javadoc, and 400/600-line cohesion review).
---

# ParkPulse Frontend UI Skill

## 1. Project Layout (No Separate SPA Folder)

- `src/main/java/com/parkpulse/web/` — `@Controller` classes and `record` view models.
- `src/main/resources/templates/` — `layout/` (base shell), `pages/` (`dashboard.html`), `fragments/` (`machine-table.html`, `sync-status.html`).
- `src/main/resources/static/` — Tailwind CSS output/assets and minimal JS helpers if needed.

## 2. Spring MVC + HTMX Partial Swap Pattern

Detect `HX-Request` so the same endpoint serves full page loads and partial HTMX updates cleanly, keeping controllers thin and business logic in Services:

```java
@Controller
@RequestMapping("/machines")
public class MachineDashboardController {

    private final MachineQueryService queryService;
    private final ProducerTemplate producerTemplate;

    public MachineDashboardController(
            MachineQueryService queryService,
            ProducerTemplate producerTemplate) {
        this.queryService = queryService;
        this.producerTemplate = producerTemplate;
    }

    /** Exibe o painel de máquinas ou apenas a tabela filtrada para requisições HTMX. */
    @GetMapping
    public String listMachines(
            @RequestParam(required = false) ActivityStatus status,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            Model model) {
        model.addAttribute("machines", queryService.findByFilter(status));
        return "true".equals(hxRequest)
            ? "fragments/machine-table :: table"
            : "pages/dashboard";
    }

    /** Dispara a sincronização manual paralela via Apache Camel ProducerTemplate. */
    @PostMapping("/sync")
    public String triggerSync(Model model) {
        producerTemplate.asyncSendBody("direct:sync-all", null);
        model.addAttribute("syncTriggered", true);
        return "fragments/sync-status :: banner";
    }
}
```

## 3. HTMX, Tailwind & CSRF Checklist

- Use `hx-get`, `hx-post`, `hx-target`, `hx-swap="outerHTML"` (or `innerHTML`), and `hx-indicator` for loading states.
- When Spring Security CSRF is active, expose `<meta name="_csrf" ...>` and attach `X-CSRF-TOKEN` via `htmx:configRequest` so `hx-post` succeeds cleanly.
- Use Tailwind utility classes with consistent status badge colors (`ACTIVE`, `WARNING`, `INACTIVE`, `CRITICAL`).

## 4. TDD, `MockMvc` Verification & JaCoCo Coverage

- **TDD Cadence:** Follow **Red -> Green -> Refactor** for every `@Controller` and web helper (write failing `@WebMvcTest` + `MockMvc` test first, implement minimal controller/template, refactor while green).
- **Required `MockMvc` Assertions:**
  - Full page (`GET /machines` -> `200`, view `pages/dashboard`).
  - HTMX fragment (`GET /machines` with header `HX-Request: true` -> `200`, view `fragments/machine-table :: table`).
  - Manual sync (`POST /machines/sync` with CSRF -> verifies `ProducerTemplate` call).
- **JaCoCo Thresholds:** Enforce **>= 80% line** and **>= 75% branch** coverage across `com.parkpulse.web` via `./mvnw verify`.
- **Verification Commands:** `./mvnw test` (Red/Green loop), `./mvnw verify` (full tests + JaCoCo check).

## 5. Source-File-Size & Contextual Cohesion Review

For every created or modified `.java`, `.html`, `.css`, `.js`, or test file:
1. Run `wc -l <file>` (or count non-empty, non-comment lines and state the method).
2. Thresholds: **> 400 code lines** (production) or **> 600 lines** (tests) triggers a contextual architectural review (not an automatic violation).
3. Evaluate responsibilities, cohesion, dependencies, public interfaces, domain boundaries, and testability.
4. Never split existing files mechanically or without explicit user confirmation; keep a cohesive large file when justified, or propose a structured split plan.
5. Report path, count, method, threshold result, contextual analysis, keep/refactor decision, rationale, and test validation.
