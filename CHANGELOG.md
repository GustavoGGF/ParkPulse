# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.14.16] - 2026-12-30

### Security
- Hardened MeshCentral WebSocket URL validation in `MeshCentralWebSocketClient` (rejecting fragments and control characters in query strings) and enforced `parseWebSocketUri(...)` in `MeshCentralConnectorConfigService.save(...)` and `resolveRuntimeSettings()`.
- Hardened Active Directory LDAP validation in `JndiAdLdapClient` (rejecting multiple top-level search filter expressions, `userInfo`, and fragments in LDAP URLs) and enforced `JndiAdLdapClient.sanitizeSettings(...)` in `AdConnectorConfigService.save(...)` and `resolveRuntimeSettings()`.
- Hardened DNS/WinRM host validation in `WinRmSoapClient` (making `validateHost(...)` public and rejecting fragments in `validateEndpoint(...)`) and enforced `WinRmSoapClient.validateHost(...)` in `DnsConnectorConfigService.save(...)`, `resolveRuntimeSettings()`, and `testSavedConnection()`.
- Hardened `RestCustomConnectorAdapter` by disabling HTTP redirect following (`HttpClient.Redirect.NEVER`) and rejecting fragments in `validateHttpUri(...)`.
- Replaced hardcoded IP literals with `InetAddress.getAllByName(...)` checks (blocking link-local, any-local, and multicast addresses while preserving loopback for tests and RFC1918 for on-prem corporate networks) in `MeshCentralWebSocketClient`, `JndiAdLdapClient`, `WinRmSoapClient`, and `RestCustomConnectorAdapter`.

### Changed
- Updated tests (`MeshCentralWebSocketClientTest`, `MeshCentralConnectorConfigServiceTest`, `JndiAdLdapClientTest`, `AdConnectorConfigServiceTest`, `WinRmSoapClientTest`, `DnsConnectorConfigServiceTest`, `RestAndAuthCoverageTest`) and version/documentation references in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.16`.

## [1.14.15] - 2026-12-30

### Security
- Remediated the MEDIUM `NoopHostnameVerifier` finding from DefectDojo Issue #1 in `WinRmSoapClient` by removing `NoopHostnameVerifier.INSTANCE` so `DefaultClientTlsStrategy` enforces the default hostname verifier.

### Fixed
- Remediated three MEDIUM code quality/accessibility findings from DefectDojo Issue #1: explicit regex anchor grouping `(?:^-+)|(?:-+$)` in `IdentityNormalizer` (`java:S5850`), removed `autofocus` from `login.html`, and removed the redundant ternary in `FlexibleTimestampParser.parseLdapGeneralizedTime`.

### Changed
- Updated version and documentation references in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.15`.

## [1.14.14] - 2026-12-30

### Security
- Remediated both MEDIUM SSRF findings from DefectDojo Issue #1 by enforcing `MeshCentralWebSocketClient.parseWebSocketUri(...)` in `MeshCentralConnectionTester` and `MeshCentralConnectorConfigService.testConnection(form)`, and hardening `RestCustomConnectorAdapter` with validated `URI` construction, host/port/userInfo/control-char checks, normalized same-origin `NEXT_URL` validation with query re-encoding, and origin assertions inside `buildRequest`.
- Remediated the MEDIUM LDAP Injection finding from DefectDojo Issue #1 by adding `JndiAdLdapClient.sanitizeSettings(...)`, enforcing control-character rejection and RDN validation in `parseBaseDn`, enforcing a 512-character max length and full control-character check in `validateSearchFilter`, and sanitizing runtime settings in `AdConnectorRoute` before calling `ldapClient.fetchComputers(...)`.
- Remediated the MEDIUM hardcoded password comparison finding from DefectDojo Issue #1 in `RestAuthResolver` by passing `CustomConnectorAuthType` to `requestOAuthToken(...)` instead of comparing `"password".equals(grantType)`.

### Changed
- Updated tests (`MeshCentralConnectionTesterTest`, `MeshCentralConnectorConfigServiceTest`, `RestAndAuthCoverageTest`, `JndiAdLdapClientTest`, `AdConnectorRouteTest`) and version/documentation references in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.14`.

## [1.14.13] - 2026-12-30

### Security
- Remediated both MEDIUM permissive `TrustManager` findings (CWE-295) from DefectDojo Issue #1 by removing custom anonymous `X509TrustManager` implementations in `CustomTlsHelper` and `WinRmSoapClient` and delegating TLS validation to the JVM's default `TrustManagerFactory`.
- Remediated both MEDIUM SSRF findings from DefectDojo Issue #1 by enforcing same-origin validation on `NEXT_URL` pagination links in `RestCustomConnectorAdapter` and validating/normalizing saved MeshCentral WebSocket URLs in `MeshCentralConnectorConfigService.testSavedConnection()` via `MeshCentralWebSocketClient.parseWebSocketUri(...)`.

### Changed
- Updated tests (`WinRmDnsManagerClientTest`, `RestAndAuthCoverageTest`, `MeshCentralConnectorConfigServiceTest`) and version/documentation references in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.13`.

## [1.14.12] - 2026-12-30

### Security
- Remediated both MEDIUM `jackson-core` Inefficient Algorithmic Complexity findings from DefectDojo Issue #1 by pinning `com.fasterxml.jackson.core:jackson-core` (`2.21.9` → `2.21.10`) and `tools.jackson.core:jackson-core` (`3.1.9` → `3.1.10`) in `pom.xml` `<dependencyManagement>`.

### Fixed
- Remediated both MEDIUM accessibility findings (`Web:S6853` — `Associate a Valid Label to This Input Field`) from DefectDojo Issue #1 in `src/main/resources/templates/pages/settings-tls.html` by adding `sr-only` `<label for="...">` elements for `#certificatePem` and `#privateKeyPem`.

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.12`.

## [1.14.11] - 2026-12-30

### Security
- Remediated all 5 MEDIUM SSRF findings (`Unsanitized Input From a Database Flows Into HttpPost`) from DefectDojo Issue #1 by using constant `WSMAN_PATH = "/wsman"` in `HttpPost`, enforcing `/wsman` path in `WinRmSoapClient.validateEndpoint`, and passing `HttpHost` to `client.execute(target, post, ...)`.

### Fixed
- Remediated all 5 MEDIUM `InterruptedException` findings (`java:S2142`) from DefectDojo Issue #1 by restoring thread interrupt status (`Thread.currentThread().interrupt()`) in `RestAuthResolver`, `RestCustomConnectorAdapter`, and `WebSocketCustomConnectorAdapter`.

### Changed
- Added `WinRmSoapClientTest` coverage for invalid endpoint paths and updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.11`.

## [1.14.10] - 2026-12-30

### Fixed
- Remediated all 28 MEDIUM HTML quality findings (`Web:PageWithoutTitleCheck` — `Add a <title> Tag to This Page.`) from DefectDojo Issue #1 by adding `<head><title>...</title></head>` before `<body>` across 14 templates in `src/main/resources/templates/pages/` and 14 templates in `src/main/resources/templates/fragments/`.

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.10`.

## [1.14.9] - 2026-12-30

### Fixed
- Remediated all 71 remaining MEDIUM accessibility findings (`Web:S6853` — form label association `for`/`id`) from DefectDojo Issue #1 across:
  - `src/main/resources/templates/fragments/custom-connector-protocol-fields.html` (30 associations)
  - `src/main/resources/templates/fragments/custom-connector-auth-fields.html` (17 associations, using distinct IDs across mutually exclusive auth blocks)
  - `src/main/resources/templates/pages/settings-custom-connector.html` (24 associations)

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.9`.

## [1.14.8] - 2026-12-30

### Fixed
- Restored WinRM NTLM authentication in `WinRmSoapClient` after the `httpclient5` `5.6.6` upgrade:
  - Registered `NTLMSchemeFactory.INSTANCE` for `StandardAuthScheme.NTLM` via `setDefaultAuthSchemeRegistry(...)`.
  - Configured `.setTargetPreferredAuthSchemes(List.of(StandardAuthScheme.NTLM))` on `RequestConfig` since `DefaultAuthenticationStrategy.DEFAULT_SCHEME_PRIORITY` no longer includes `NTLM` by default.

### Changed
- Added `respondsToNtlmChallengeWithAuthorizationHeader` unit test in `WinRmSoapClientTest` covering the `401` + `WWW-Authenticate: NTLM` challenge retry flow.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.8`.

## [1.14.7] - 2026-12-30

### Security
- Remediated the remaining HIGH SSRF/taint finding from DefectDojo Issue #1 (Build #13):
  - Validated `DnsConnectorForm.server` with `@Pattern(regexp = "^[a-zA-Z0-9.-]+$|^\\[[0-9a-fA-F:]+\\]$")` (matching `WinRmSoapClient.SAFE_HOST_PATTERN`).
  - Removed the unused `DnsConnectorConfigService.testConnection(DnsConnectorForm)` method, since `POST /settings/connectors/dns/test` exclusively uses `testSavedConnection()`.

### Changed
- Updated `DnsConnectorControllerTest` to assert that invalid `server` URLs fail validation without saving, and removed the obsolete `testConnection(DnsConnectorForm)` test from `DnsConnectorConfigServiceTest`.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.7`.

## [1.14.6] - 2026-12-30

### Fixed
- Remediated the first 10 MEDIUM accessibility findings (`Web:S6853` — form label association and accessible text) from DefectDojo Issue #1 (Build #12) across `settings-glpi.html`, `custom-connector-auth-fields.html`, and `custom-connector-protocol-fields.html`.

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.6`.

## [1.14.5] - 2026-12-30

### Security
- Remediated the 4 HIGH findings from DefectDojo Issue #1 (Build #10):
  - Pinned `org.glassfish.jaxb:jaxb-runtime` and `org.glassfish.jaxb:jaxb-core` to `4.0.10` in `pom.xml` `<dependencyManagement>` (overriding Hibernate's transitive `4.0.9`).
  - Changed `POST /settings/connectors/meshcentral/test`, `POST /settings/connectors/dns/test`, and `POST /settings/connectors/ad/test` to test **exclusively** the persisted configuration (or environment fallback), removing direct `@ModelAttribute("form")` input flow to WebSocket, HTTP/WinRM, and LDAP sinks.

### Changed
- Added `MeshCentralConnectorConfigService.testSavedConnection()`, `DnsConnectorConfigService.testSavedConnection()`, and `AdConnectorConfigService.resolveSavedSettingsForTest()`.
- Updated controller tests in `MeshCentralConnectorControllerTest`, `DnsConnectorControllerTest`, and `AdConnectorControllerTest` to match the zero-argument `/test` endpoints.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.5`.

## [1.14.4] - 2026-12-30

### Security
- Remediated the 4 HIGH findings from DefectDojo Issue #1 (Build #9):
  - Excluded `org.apache.camel:camel-xml-jaxb` from `camel-test-spring-junit5` in `pom.xml` to drop the test-scope `org.glassfish.jaxb:jaxb-runtime` / `jaxb-core` path.
  - Hardened `MeshCentralWebSocketClient.parseWebSocketUri` against SSRF with strict scheme allowlist (`ws`/`wss`), host pattern (`SAFE_HOST_PATTERN`), disallowed-host blocking, port bounds (`1..65535`), path traversal/control-char rejection, and clean `URI` reconstruction.
  - Hardened `WinRmSoapClient.buildEndpoint` and added `WinRmSoapClient.validateEndpoint` in `sendSoap` to validate `http`/`https` scheme, absent `userinfo`, safe host, and valid port (`1..65535`) before instantiating `HttpPost`.
  - Hardened `JndiAdLdapClient.validateSearchFilter` with a strict RFC 4515 character allowlist and added `JndiAdLdapClient.validateLdapUrl` in `buildEnvironment` to validate `ldap`/`ldaps` scheme and block disallowed hosts.

### Changed
- Added unit tests for the new SSRF and LDAP validation branches in `MeshCentralWebSocketClientTest`, `WinRmSoapClientTest`, and `JndiAdLdapClientTest`.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.4`.

## [1.14.3] - 2026-12-30

### Security
- Remediated all 9 remaining HIGH findings from DefectDojo Issue #1:
  - Replaced legacy `io.cloudsoft.windows:winrm4j:0.12.3`, Apache CXF 3.x, `javax.xml.bind:jaxb-api:2.3.1`, `org.glassfish.jaxb:jaxb-runtime:2.3.9` (CVE-2026-12603 / Uncontrolled Recursion), `saaj-impl:1.5.3`, and `javax.annotation-api:1.3.2` with a native XXE-safe WS-Management client (`WinRmSoapClient`) built on Apache HttpClient `5.6.6`, and aligned `org.apache.logging.log4j:log4j-api` to `2.26.1`.
  - Managed `commons-io:commons-io:2.18.0` in `pom.xml` to address CVE-2024-47554.
  - Hardened `infra/nginx/Dockerfile` to run as non-root `USER nginx` with `cap_net_bind_service=+ep` and `/tmp/nginx.pid` (DS-0002).
  - Updated `CustomTlsHelper` and `WinRmSoapClient` TrustManagers to delegate `checkClientTrusted` / `getAcceptedIssuers` to the JVM default `X509TrustManager` and validate non-empty certificate chains and validity windows in `checkServerTrusted`.
  - Hardened `MeshCentralWebSocketClient.parseWebSocketUri` against SSRF (rejecting invalid schemes, `userInfo`, metadata/link-local/unspecified hosts) and reconstructing clean URIs.
  - Hardened `JndiAdLdapClient` against LDAP injection by parsing `baseDn` with `LdapName` and validating `searchFilter` syntax (rejecting control characters, missing outer parentheses, and unbalanced parentheses).

### Changed
- Removed `TrustAllAsyncHttpConduitFactory` and `TrustAllAsyncHttpConduitFactoryTest`, added `WinRmSoapClient` and `WinRmSoapClientTest`, and updated `WinRmDnsManagerClient` and `WinRmDnsManagerClientTest`.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.3`.

## [1.14.2] - 2026-12-30

### Security
- Enforced authenticated LDAP binds (`SIMPLE_BIND` or `BASIC` with non-blank bind DN/username) in `LdapCustomConnectorAdapter`, removing anonymous `"none"` authentication (#1).
- Imported `io.vertx:vertx-dependencies:5.2.5` in `pom.xml` to upgrade transitive `io.vertx:vertx-core` and `io.vertx:vertx-web` (remediating Allocation of Resources Without Limits or Throttling, HTTP Request Smuggling, ReDoS, and Non-Canonical URL Paths findings) (#1).
- Pinned `commons-codec:commons-codec` to `1.23.0` in `pom.xml` (remediating Improper Neutralization of Null Byte or NUL Character) (#1).
- Pinned `tools.jackson.core:jackson-databind` to `3.1.10` in `pom.xml` (remediating Inefficient Algorithmic Complexity) (#1).

### Changed
- Updated `FinalBranchCoverageTest` to assert rejection of unauthenticated/blank-principal LDAP connector configurations and valid authenticated bind behavior (#1).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.2`.

## [1.14.1] - 2026-12-30

### Security
- Pinned `org.apache.httpcomponents.client5:httpclient5` to `5.6.6` in `pom.xml` to remediate CVE-2026-135460 and CVE-2026-135461 (Improper Certificate Validation) (#1).
- Imported `org.apache.cxf:cxf-bom:3.6.14` in `pom.xml` to upgrade transitive `cxf-core` (`3.3.9` → `3.6.14`, fixing CVE-2022-46364 and CVE-2026-49875) and `woodstox-core` (`5.0.3` → `6.6.2`, fixing XXE) (#1).

### Changed
- Pinned `jakarta.xml.soap:jakarta.xml.soap-api:1.4.2`, `jakarta.xml.ws:jakarta.xml.ws-api:2.3.3`, `org.apache.cxf:cxf-rt-transports-http-hc:3.3.9`, and added `javax.annotation:javax.annotation-api:1.3.2` in `pom.xml` to preserve `winrm4j:0.12.3` runtime compatibility with CXF `3.6.14` under Spring Boot `4.2.1`.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.1`.

## [1.14.0] - 2026-12-29

### Changed
- Migrated `spring-boot-starter-parent` from `3.5.16` to `4.2.1` (Spring Framework `7.1.1`, Spring Security `7.2.1`, Tomcat `11.0.30`, Flyway `12.11.0`, Jackson 3) and `camel.version` from `4.14.9` to `4.24.0` (Vert.x 5) to address critical DefectDojo vulnerabilities (#1).
- Replaced `org.flywaydb:flyway-core` with `org.springframework.boot:spring-boot-starter-flyway` and added modularized Spring Boot 4 test starters (`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-security-test`).
- Migrated Jackson 2 (`com.fasterxml.jackson.*`) imports and renamed APIs (`isContainer()`, `properties().iterator()`) to Jackson 3 (`tools.jackson.*`).
- Updated Spring Boot 4 test slice imports, Vert.x 5 `onComplete` callbacks in `MeshCentralWebSocketClientTest`, and Spring Security 7 relative redirect assertions across controller and integration tests.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.14.0`.

## [1.13.4] - 2026-12-29

### Fixed
- Paginated active DefectDojo findings in `scripts/ci/defectdojo-upload.py` (`_fetch_active_findings()`) following `next` URLs so GitHub Issue #1 computes accurate severity totals across all active findings instead of truncating at 100 (#1).
- Added explicit truncation notice in `_build_issue_body()` when more than 50 active findings exist (#1).
- Paginated unresolved SonarQube issues in `scripts/ci/sonarqube-report.py` (`fetch_all_issues()`) across pages (`ps=500`) so all open issues are exported to SARIF (#1).

### Changed
- Added unit tests in `scripts/ci/test_defectdojo_upload.py` and `scripts/ci/test_sonarqube_report.py` covering DefectDojo pagination, Issue #1 truncation notice/totals, and SonarQube issue pagination (#1).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.13.4`.

## [1.13.3] - 2026-12-29

### Fixed
- Scoped DefectDojo engagement resolution in `scripts/ci/defectdojo-upload.py` by product (`GET /api/v2/products/?name=<product_name>&limit=1` followed by `GET /api/v2/engagements/?name=<engagement_name>&product=<product_id>&limit=1`) via `_fetch_first_id()` so shared engagement names like `Jenkins CI` across multiple products do not return another product's engagement ID (#1).

### Changed
- Updated unit tests in `scripts/ci/test_defectdojo_upload.py` to cover product-scoped engagement resolution and fallback when the product is not found (#1).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.13.3`.

## [1.13.2] - 2026-12-29

### Fixed
- Filtered active DefectDojo findings in `scripts/ci/defectdojo-upload.py` by the Jenkins CI engagement (`DEFECTDOJO_ENGAGEMENT_NAME`, default `Jenkins CI`) via `_resolve_engagement_id()` and `test__engagement` query parameter, with graceful fallback to product-wide query when no matching engagement is found (#1).

### Changed
- Added unit tests in `scripts/ci/test_defectdojo_upload.py` covering engagement-filtered queries and fallback behavior when the engagement is missing (#1).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.13.2`.

## [1.13.1] - 2026-12-29

### Fixed
- Configured `scripts/ci/defectdojo-upload.py` to send `close_old_findings_product_scope=true` on DefectDojo reimport so obsolete findings from previous scans/engagements are closed automatically (#1).
- Ordered active DefectDojo findings by severity (`CRITICAL` → `HIGH` → `MEDIUM` → `LOW` → `INFO`) both via API (`ordering=numerical_severity`) and when rendering the consolidated GitHub security issue body (#1).

### Changed
- Updated unit tests in `scripts/ci/test_defectdojo_upload.py` to cover product-scope closing, severity ordering in the DefectDojo API query, and deterministic severity sorting in the GitHub issue body (#1).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.13.1`.

## [1.13.0] - 2026-12-29

### Added
- Added active authenticated session tracking in `com.parkpulse.security` (`ActiveSessionInfo`, `ActiveSessionRegistry`, `ClientIpResolver`, `ClientHostnameResolver`, `ActiveSessionTrackingFilter`) distinguishing multiple logins per user by client IP (`X-Forwarded-For` / `X-Real-IP` / `remoteAddr`, normalizing IPv6 loopback) and hostname (ParkPulse inventory via `SourceRecordRepository` + `DnsPayloadIpExtractor`, with reverse DNS fallback and graceful `Não resolvido` display) (#84).
- Added `ADMIN`-only Active Sessions UI at `GET /settings/sessions` and HTMX refresh fragment `GET /settings/sessions/table` (`SessionSettingsController`, `pages/settings-sessions.html`, `fragments/active-sessions-table.html`) with 30s auto-refresh, manual refresh button, current session badge, and machine detail links (#84).
- Added unit and `MockMvc` test coverage in `ClientIpResolverTest`, `ClientHostnameResolverTest`, `ActiveSessionRegistryTest`, `ActiveSessionTrackingFilterTest`, and `SessionSettingsControllerTest` (#84).

### Changed
- Wired `HttpSessionEventPublisher`, `ActiveSessionTrackingFilter`, login registration in `SafeLoginSuccessHandler`, and logout session removal into `SecurityConfig` (#84).
- Added **Sessões** navigation link to `src/main/resources/templates/fragments/settings-sidebar.html` (#84).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.13.0`.

## [1.12.1] - 2026-12-29

### Added
- Reusable custom HTMX confirmation modal fragment (`src/main/resources/templates/fragments/confirm-modal.html`) supporting `warning`, `danger`, and `info` tones, optional detail callout, Escape/backdrop/close dismissal, and `data-confirm-*` attributes.

### Changed
- Included `fragments/confirm-modal :: modal` in `src/main/resources/templates/layout/base.html` so `hx-confirm` actions use the custom ParkPulse modal instead of the browser's native `window.confirm`.
- Updated the **Resolver IPs duplicados no DNS** action on `/divergences` (`src/main/resources/templates/pages/divergences.html`) to use `data-confirm-title`, `data-confirm-detail`, `data-confirm-ok`, and `data-confirm-tone="warning"`.
- Extended `DivergenceControllerTest` to verify the custom confirmation modal markup and `data-confirm-title` attribute on `GET /divergences`.
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.12.1`.

## [1.12.0] - 2026-12-29

### Added
- Added an `ADMIN`-only global remediation actions bar (`#divergence-actions-bar`) on `/divergences` with CSRF protection, HTMX confirmation dialog (`hx-confirm`), and WinRM availability guard (#83).
- Added `POST /divergences/actions/resolve-duplicate-dns-ips` restricted to `ROLE_ADMIN` in `SecurityConfig`, returning `fragments/divergence-table :: table` with an `actionResult` feedback banner (#83).
- Added `DnsManagerClient.removeHostARecord` and implemented it in `WinRmDnsManagerClient` via PowerShell (`Remove-DnsServerResourceRecord -RRType A -Force`) with strict zone, hostname, and IPv4 validation (#83).
- Added `DnsDuplicateIpResolutionService` and `DnsDuplicateIpResolutionResult` to resolve `DNS_DUPLICATE_IP` by removing older DNS records via WinRM and cleaning up local `SourceRecord`s (flagging ties and null timestamps for manual review without deleting) (#83).
- Added unit and `MockMvc` test coverage in `WinRmDnsManagerClientTest`, `DnsDuplicateIpResolutionServiceTest`, and `DivergenceControllerTest` (#83).

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.12.0`.

## [1.11.1] - 2026-12-29

### Added
- Made the 5 Dashboard summary cards (**Total de Máquinas**, **Ativas**, **Atenção**, **Inativas**, **Críticas**) in `pages/dashboard.html` clickable links to `/divergences` and `/divergences?inactivityBand=<BAND>` with hover and `focus-visible` states (#81).
- Added web layer test coverage verifying all 5 summary card links in `DashboardControllerTest` (#81).

### Changed
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.11.1`.

## [1.11.0] - 2026-12-29

### Added
- Added UI-managed Custom Connectors at `/settings/connectors/custom` (`CustomConnectorController`, `CustomConnectorForm`, `CustomConnectorConfigService`, `CustomConnectorTestService`, `CustomConnectorFormMapper`, `pages/settings-custom-connector.html`, HTMX dynamic fragments for protocol fields, auth fields, and test/preview results) (#35).
- Added Flyway migration `V11__support_custom_connectors.sql` widening `source_records.source_type` and `sync_runs.source_type` to `VARCHAR(64)` and creating `custom_connectors` with `JSONB` protocol/auth/mapping configs and encrypted secrets via `SecretCipherService` (#35).
- Added 4 protocol adapters (`RestCustomConnectorAdapter`, `LdapCustomConnectorAdapter` with `TrustAllLdapSocketFactory` for LDAPS `trustAllCerts`, `SqlCustomConnectorAdapter` with `SqlQuerySafetyValidator` for read-only PostgreSQL/MySQL/MariaDB/SQL Server, and `WebSocketCustomConnectorAdapter`) plus `RestAuthResolver` (supporting 9 auth modes including `OAUTH2_*`, `SESSION_LOGIN`, `SIMPLE_BIND`, and `WS_AUTH_MESSAGE`) (#35).
- Added universal mapping (`JsonPathExtractor`, `FlexibleTimestampParser`, `UniversalAssetSnapshotMapper`) and Camel orchestration (`CustomConnectorSyncRoute` with `direct:sync-custom-all` and `direct:sync-custom`) (#35).
- Added dynamic divergence types (`MISSING_IN_CUSTOM_CONNECTOR`, `IN_CUSTOM_CONNECTOR_MISSING_AD`, `DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR`) integrated with `/divergences`, `/machines/{id}`, and `DashboardController` (`hasAnyConnector`) (#35).
- Added unit, integration, Camel, and MockMvc tests covering custom connectors, adapters, mapping, services, and UI (#35).

### Changed
- Evolved `SourceRecord`, `SyncRun`, `AssetSnapshot`, `ReconciliationService`, `DivergenceDetectionService`, `SyncRunService`, `ParkPulseBusinessMetrics`, `SyncSourceRegistry`, and `SyncDeadLetterProcessor` to support dynamic `sourceKey` while preserving full `SourceType` backward compatibility (#35).
- Added runtime JDBC drivers `mariadb-java-client` and `mssql-jdbc` to `pom.xml` (#35).
- Updated version references and documentation in `pom.xml`, `README.md`, `docs/README.md`, and `CHANGELOG.md` to `1.11.0`.

## [1.10.2] - 2026-12-28

### Fixed
- Pre-created `/etc/parkpulse/tls` owned by `parkpulse:parkpulse` in `Dockerfile` so Docker initializes the shared `parkpulse-tls` volume with write permissions for the non-root app user.
- Hardened `TlsConfigService.syncOnStartup()` to log and swallow export failures instead of aborting application startup, with unit test coverage in `TlsConfigServiceTest`.
- Updated version references in `pom.xml`, `README.md`, and `docs/README.md` to `1.10.2`.

## [1.10.1] - 2026-12-28

### Added
- Added clickable `Abrir em HTTPS` link (`httpsUrl`, omitting port `443`) and local-mode warning (`exportConfigured`) in `/settings/tls` (`TlsConfigService`, `TlsSettingsController`, `pages/settings-tls.html`).
- Added unit and MVC test coverage for `isExportConfigured()`, `exportConfigured`, and `httpsUrl` (`TlsConfigServiceTest`, `TlsSettingsControllerTest`).

### Changed
- Changed Nginx TLS watcher (`infra/nginx/Dockerfile`, `infra/nginx/20-tls-watcher.sh`) to use `inotify-tools` / `inotifywait` for instant reload with `sleep 5` fallback.
- Updated version references in `pom.xml`, `README.md`, and `docs/README.md` to `1.10.1`.

## [1.10.0] - 2026-12-28

### Added
- Added UI-managed SSL/TLS (HTTPS) configuration at `/settings/tls` (`TlsSettingsController`, `TlsConfigForm`, `pages/settings-tls.html`, sidebar link) with PEM certificate/key upload, X.509 validation, and certificate metadata display (#38).
- Added Flyway migration `V10__create_tls_config_table.sql`, entity `TlsConfig`, repository `TlsConfigRepository`, and `TlsConfigService` encrypting the private key with `SecretCipherService` and atomically exporting `tls.env`, `tls.crt`, and `tls.key` to `PARKPULSE_TLS_EXPORT_DIR` (#38).
- Added Nginx TLS entrypoint script `infra/nginx/10-configure-tls.sh` and hot-reload watcher `infra/nginx/20-tls-watcher.sh`, keeping `/nginx-health` and `/actuator/health` accessible over HTTP when redirect is enabled (#38).
- Added unit and MVC tests (`TlsConfigServiceTest`, `TlsSettingsControllerTest`) (#38).

### Changed
- Updated `docker-compose.yml` to expose `${PARKPULSE_HTTPS_PORT:-8443}:443`, set `PARKPULSE_TLS_EXPORT_DIR: /etc/parkpulse/tls`, and mount shared volume `parkpulse-tls` (RW on app, RO on Nginx) (#38).
- Updated `.gitignore` to ignore local `certs/` directory (#38).
- Updated version references in `pom.xml`, `README.md`, and `docs/README.md` to `1.10.0`.

## [1.9.0] - 2026-12-28

### Added
- Added Nginx reverse proxy (`infra/nginx/Dockerfile`, `infra/nginx/nginx.conf`, `infra/nginx/upstream.inc`) with Docker Swarm DNS resolver (`127.0.0.11`), `/nginx-health` endpoint, and `X-Forwarded-*` headers (#56).

### Changed
- Changed `docker-compose.yml` to Blue/Green topology (`app-blue`, `app-green`, `nginx`) with `/actuator/health` healthcheck and removed fixed `container_name`/direct port mapping from backend services (#56).
- Changed `src/main/resources/application.yml` to enable `server.forward-headers-strategy: framework` (#56).
- Changed `Jenkinsfile` to build `parkpulse-nginx` and automate zero-downtime Blue/Green deployment in Docker Swarm with healthcheck verification, automatic rollback on failure, graceful `nginx -s reload`, and smoke test (#56).
- Updated version references in `pom.xml`, `README.md`, and `docs/README.md` to `1.9.0`.

## [1.8.0] - 2026-12-28

### Added
- Added Spring Boot Actuator and Micrometer Prometheus registry (`spring-boot-starter-actuator`, `micrometer-registry-prometheus`) exposing `/actuator/health`, `/actuator/info`, and `/actuator/prometheus` (#49).
- Added `ObservabilityProperties` and `PrometheusScrapeAuthFilter` supporting Bearer Token authentication (`PARKPULSE_PROMETHEUS_SCRAPE_TOKEN`) with constant-time comparison, `ROLE_ADMIN` fallback, or optional `PARKPULSE_PROMETHEUS_PUBLIC=true` (#49).
- Added `ParkPulseMetricsSnapshot` and `ParkPulseBusinessMetrics` with cached gauges (TTL via `PARKPULSE_METRICS_CACHE_TTL_SECONDS`, default `30s`) for machines, inactivity bands, source records, and divergences, plus sync run/duration/DLQ counters and timers (#49).
- Added `SourceRecordRepository.countBySourceType(SourceType)` and instrumented `SyncRunService`, `SyncOrchestratorRoute`, and `SyncDeadLetterProcessor` (#49).
- Added remote observability artifacts: `monitoring/prometheus/parkpulse-scrape.yml` and importable Grafana dashboard `monitoring/grafana/parkpulse-dashboard.json` (#49).
- Added `ParkPulseBusinessMetricsTest` and `PrometheusScrapeAuthFilterTest`, and updated `README.md` and `docs/README.md` (#49).

### Changed
- Updated `SecurityConfig` (with `@EnableConfigurationProperties(ObservabilityProperties.class)`) and `ForcePasswordChangeFilter` to allow Actuator health/info and avoid redirecting scraper requests (#49).
- Updated version references in `pom.xml`, `README.md`, and `docs/README.md` to `1.8.0`.

## [1.7.2] - 2026-12-28

### Changed
- Updated `DashboardController` to inject `GlpiConnectorConfigService`, `DnsConnectorConfigService`, and `MeshCentralConnectorConfigService` and expose `hasAnyConnector` based on configured connector URLs/servers (`ldapUrl`, `baseUrl`, `server`, `url`).
- Updated `pages/dashboard.html` so the "Conectores de Inventário" card is rendered for `ADMIN` only when `!hasAnyConnector`.
- Updated `DashboardControllerTest` and `docs/README.md` to cover the new dashboard attribute and conditional banner behavior.

## [1.7.1] - 2026-12-28

### Changed
- Removed the "Antivírus" ("Em breve") placeholder card from `pages/settings-connectors.html` (#67).
- Removed the "Em breve" placeholder items (`Sincronização`, `Inatividade`, `Usuários`) from `fragments/settings-sidebar.html`, keeping only `Conectores` (#67).
- Updated `SettingsControllerTest` to assert that removed placeholders are not rendered on `/settings/connectors`.

## [1.7.0] - 2026-12-28

### Added
- Pre-created `SyncRun` entries in `RUNNING` state for all active connectors immediately on `POST /sync/trigger` via `SyncSourceRegistry.resolveActiveSourceTypes()`, `SyncRunService.startRuns(...)`, and `SyncRunService.resolveOrStartRunId(...)`, reusing pre-created IDs through the `ParkPulsePrecreatedSyncRunIds` header across AD, DNS, GLPI, and MeshCentral routes (#53).
- Added a sync/refresh icon to the "Sincronizar Agora" button in `pages/sync.html` alongside the existing `#sync-spinner` indicator.

### Changed
- Reduced HTMX polling interval in `fragments/sync-panel.html` from `every 5s` to `every 2s` with a pulsing real-time status indicator and animated `RUNNING` badge, stopping automatically when no sync is active (#53).
- Updated `SyncController` to dispatch `direct:sync-all` via `ProducerTemplate.asyncRequestBodyAndHeader(...)` and finalize pre-created runs as failed if dispatch throws an exception.
- Updated `SyncSourceRegistryTest`, `SyncRunServiceTest`, `SyncControllerTest`, and `docs/README.md`.

## [1.6.14] - 2026-12-28

### Changed
- Removed the redundant "Último contato" (`rec.lastSeenAt`) field from the DNS source card in `fragments/machine-dns-card.html`, keeping "Atualizado em" (`rec.updatedAt`) alongside "IP no DNS" and "Timestamp DNS".

## [1.6.13] - 2026-12-23

### Fixed
- Added `MeshCentralWebSocketClient` (JDK 21 `java.net.http.WebSocket` request-response client) and updated `MeshCentralConnectorRoute` (`direct:meshcentral-ws-fetch`) to wait for and return the `"action":"nodes"` JSON frame (with `x-meshauth` / `Bearer` auth and fragmented frame reassembly) instead of using the fire-and-forget `camel-vertx-websocket` producer that left `processed_count = 0`.
- Added `MeshCentralWebSocketClientTest` and updated `MeshCentralConnectorRouteTest` and `docs/README.md`.

## [1.6.12] - 2026-12-23

### Fixed
- Replaced `meshCentralSslContextParameters` (`SSLContextParameters`) with `meshCentralSslClientOptions` (`io.vertx.core.http.HttpClientOptions` with `setSsl(true)`) in `MeshCentralConnectorRoute` and updated `MeshCentralProperties.toCamelWebsocketUri()` to use `clientOptions=#meshCentralSslClientOptions` for `wss://` URLs, preventing `NullPointerException: Cannot invoke "javax.net.ssl.KeyManagerFactory.getKeyManagers()" because "this.keyManagerFactory" is null` in `camel-vertx-websocket` (`VertxHelper.setupSSLOptions`).
- Updated `MeshCentralPropertiesTest`, `MeshCentralConnectorRouteTest`, and `docs/README.md`.

## [1.6.11] - 2026-12-23

### Fixed
- Added `SyncExecutionGuard` (`AtomicBoolean` single-flight lock) to `SyncOrchestratorRoute` (`direct:sync-all`) so concurrent manual and scheduled timer triggers cannot overlap and run connectors twice (#68).
- Updated `SyncController` to check `SyncExecutionGuard.isRunning()` before triggering `direct:sync-all` (returning an immediate in-progress message and keeping polling active) and added `hx-disabled-elt="this"` on the manual trigger button in `sync.html` (#68).
- Added `SyncExecutionGuardTest` and updated `SyncOrchestratorRouteTest` and `SyncControllerTest` to cover concurrent trigger suppression and UI button disabling.

## [1.6.10] - 2026-12-23

### Fixed
- Added `wss://` TLS support in `MeshCentralProperties.toCamelWebsocketUri()` (defaulting port to `:443` when omitted and appending `sslContextParameters=#meshCentralSslContextParameters`) and registered the `meshCentralSslContextParameters` bean in `MeshCentralConnectorRoute`, resolving `WebSocket upgrade failure: 301` (#68).
- Recorded the full `SyncRun` lifecycle (`RUNNING` → `SUCCESS` / `FAILED`) across `AD`, `DNS`, `GLPI`, and `MESHCENTRAL` connector routes and updated `SyncDeadLetterProcessor` to reuse `ParkPulseSyncRunId` and `ParkPulseSyncProcessedCount` when present (#68).
- Fixed timestamp display timezone in `SyncRunSummary` to `America/Sao_Paulo` instead of the container's UTC `ZoneId.systemDefault()` (#68).
- Updated and added unit tests in `MeshCentralPropertiesTest`, `SyncDeadLetterProcessorTest`, `DnsConnectorRouteTest`, and `SyncRunSummaryTest`.

## [1.6.9] - 2026-12-23

### Fixed
- Closed remote WinRM shells via `try (ShellCommand shell = client.createShell())` in `TrustAllAsyncHttpConduitFactory.executeWithClient(...)` instead of `WinRmClient.command(...)`, preventing WinRM shell leaks that exhausted `MaxShellsPerUser` (`The maximum number of concurrent shells for this user has been exceeded`) (#45).
- Added an actionable Portuguese diagnostic hint in `WinRmErrorFormatter` for WinRM concurrent shell quota errors (`MaxShellsPerUser`).
- Added unit tests in `TrustAllAsyncHttpConduitFactoryTest` and `WinRmErrorFormatterTest` verifying shell closure on both success and exception paths.

## [1.6.8] - 2026-12-22

### Fixed
- Added `TrustAllAsyncHttpConduitFactory` and wired it into `WinRmDnsManagerClient` so enabling **Aceitar certificado interno** (`winrmTrustAllCerts = true`) replaces the `AsyncHTTPConduit` factory after `WinRmClientBuilder.build()` and uses a trust-all `SSLIOSessionStrategy` in `PoolingNHttpClientConnectionManager`, working without requiring `/app/certs` (#45).
- Added real self-signed `HttpsServer` integration test `trustAllCertsAcceptsSelfSignedHttpsServerWhileStrictRejectsIt` in `WinRmDnsManagerClientTest` proving strict mode rejects and trust-all mode accepts self-signed HTTPS certificates.

## [1.6.7] - 2026-12-22

### Fixed
- Removed `.sslContext(...)` and `.hostnameVerifier(...)` overrides in `WinRmDnsManagerClient` so `winrm4j-client 0.12.3` preserves the `TLSClientParameters` (trust-all `TrustManager` and `disableCNCheck`) configured by `.disableCertificateChecks(true)` when **Aceitar certificado interno** is enabled (#45).
- Extracted `WinRmDnsManagerClient.createToolBuilder(...)` and added `createToolBuilderUsesDisableCertificateChecksWithoutOverridingTlsParameters()` in `WinRmDnsManagerClientTest` to prevent regressions.

## [1.6.6] - 2026-12-22

### Changed
- Made WinRM connection error messages in `WinRmErrorFormatter` user-friendly and actionable in Portuguese, leading with clear guidance (including enabling **Aceitar certificado interno** or importing `.crt` certificates in `/app/certs`) and appending the technical detail in parentheses (#45).
- Updated `WinRmErrorFormatterTest` to verify the friendly error prefixes, actionable hints, and preserved technical details.

## [1.6.5] - 2026-12-22

### Added
- Automatic JVM truststore import of `.crt`/`.pem` certificates from `/app/certs` via `docker-entrypoint.sh`, `Dockerfile`, and `docker-compose.yml` to support WinRM HTTPS with self-signed or internal CA certificates (#45).
- Extracted `WinRmErrorFormatter` (with unit tests in `WinRmErrorFormatterTest`) and integrated it into `WinRmDnsManagerClient` for clearer WinRM HTTPS/NTLM error diagnostics.

### Changed
- Updated `README.md` and `docs/README.md` with WinRM HTTPS prerequisites (DC FQDN, NTLM credentials, and certificate mounting).
- Removed `quietPeriod(30)` from `Jenkinsfile`.

## [1.6.4] - 2026-12-22

### Fixed
- Parsed `DOMAIN\user` and `user@domain` formats in `WinRmDnsManagerClient.parseDomainAndUsername(...)` and passed the extracted `domain` explicitly to `WinRmTool.Builder.builder(host, domain, user, password)`, resolving WinRM NTLM `Authorization loop detected` authentication failures (#45).
- Added `parsesDomainAndUsernameForNtlmFormats()` in `WinRmDnsManagerClientTest` covering backslash, UPN, plain username, edge cases, and `WinRmTool` builder initialization.

## [1.6.3] - 2026-12-22

### Fixed
- Explicitly configured a trust-all `SSLContext` and permissive `HostnameVerifier` on `WinRmTool.Builder` when `winrmUseHttps` and `winrmTrustAllCerts` are enabled, resolving `PKIX path building failed` SSL handshake failures against self-signed DC certificates in `cxf-rt-transports-http-hc` / `AsyncHTTPConduit` (#45).
- Included the deepest root-cause exception message in `WinRmDnsManagerClient.testConnection(...)` error responses and logs to simplify runtime diagnostics.

## [1.6.2] - 2026-12-22

### Fixed
- Added `com.sun.xml.messaging.saaj:saaj-impl:1.5.3` dependency required by `winrm4j:0.12.3` / Apache CXF 3.3.9 SOAP handling on Java 21, resolving `SOAPException: Unable to create message factory for SOAP` during WinRM calls (#45).
- Extended `initializesWinRmContextAndJaxbClassesOnJava21()` in `WinRmDnsManagerClientTest` to verify `MessageFactory.newInstance()` and SOAP 1.2 initialization.

## [1.6.1] - 2026-12-22

### Fixed
- Added missing `javax.xml.bind:jaxb-api:2.3.1` and `org.glassfish.jaxb:jaxb-runtime:2.3.9` dependencies required by `winrm4j:0.12.3` (`DatatypeConverter`) on Java 21, resolving `NoClassDefFoundError: javax/xml/bind/DatatypeConverter` during WinRM PowerShell execution (#45).
- Added runtime initialization test `initializesWinRmContextAndJaxbClassesOnJava21()` in `WinRmDnsManagerClientTest`.

## [1.6.0] - 2026-12-22

### Changed
- Switched DNS data collection from Active Directory integrated DNS (LDAP/JNDI) to direct **Windows DNS Manager** queries over **WinRM HTTPS (port 5986, NTLM)** (#45):
  - Added `io.cloudsoft.windows:winrm4j:0.12.3` dependency and Flyway migration `V9__add_dns_winrm_columns.sql` (`winrm_enabled`, `winrm_port`, `winrm_use_https`, `winrm_username`, `winrm_password`, `winrm_trust_all_certs`).
  - Added `DnsManagerClient`, `DnsManagerRecord`, and `WinRmDnsManagerClient` executing `Get-DnsServerResourceRecord` with strict zone/hostname sanitization, JSON array/object parsing, and fallback to AD connector credentials when WinRM credentials are blank.
  - Updated `DnsConnectorRoute` to fetch zone `A` records once per sync and match only machines registered in ParkPulse, and updated `DnsMachineLookupService` to use `DnsManagerClient` (with fallback to `dnsjava` when WinRM is disabled) while keeping `PTR` lookups for `ORPHAN_PTR` detection.
  - Removed legacy `AdDnsTimestampClient`, `JndiAdDnsTimestampClient`, and `JndiAdDnsTimestampClientTest`.
  - Updated `/settings/connectors/dns` UI (`settings-dns.html`), `application.yml` (`PARKPULSE_DNS_WINRM_*`), `README.md`, and `docs/README.md`.

## [1.5.0] - 2026-12-22

### Added
- Add `MISSING_DNS` divergence type to the reconciliation matrix (#54):
  - Added `MISSING_DNS` to `DivergenceType` and detection rule in `DivergenceDetectionService.evaluate(...)` for machines active in AD, GLPI, or MeshCentral without an effective DNS record (ignoring empty `NOT_FOUND`/`TIMEOUT`/`ERROR` records without IPs and disabled machines).
  - Added the **Sem registro DNS** counter row to `pages/dashboard.html` and updated `README.md` and `docs/README.md`.
  - Added unit test coverage in `DivergenceDetectionServiceTest`.

## [1.4.0] - 2026-12-22

### Added
- Display estimated DNS offline time based on the last AD contact (`lastSeenAt`) when no DNS record exists (#46):
  - Added `DnsOfflineEstimate` record with friendly Portuguese duration formatting (`menos de 1 hora`, `N hora(s)`, `N dia(s)`, `N dia(s) e M hora(s)`).
  - Added `dnsOfflineEstimate` to `MachineDetail` and injected `Clock` into `MachineDetailService` to compute the elapsed time deterministically during `findDetail()` (and automatically on `refreshDns()`).
  - Rendered an amber informative block in `fragments/machine-dns-card.html` below the default absence message when `rec == null` and `detail.dnsOfflineEstimate != null`, covering both `GET /machines/{id}` and HTMX `POST /machines/{id}/dns-check`.

## [1.3.0] - 2026-12-22

### Added
- Redirect back to the originally requested protected URL (including query string) after login (#32):
  - `NavigablePageRequestMatcher` configured in `HttpSessionRequestCache` (with `matchingRequestParameterName = null` to avoid appending `?continue`) saves only navigable `GET` requests while ignoring HTMX fragments (`HX-Request: true`), `/login`, `/logout`, `/error`, `/favicon.ico`, and static assets.
  - `SafeLoginSuccessHandler` validates `SavedRequest` URLs against open redirect (allowing only same-origin URLs or safe relative paths) and falls back to `/` when absent or invalid.

## [1.2.0] - 2026-12-22

### Added
- Direct link to open a machine in GLPI from the GLPI source card on `/machines/{id}` (#33):
  - `GlpiMachineUrlBuilder` normalizes the configured GLPI `baseUrl` (stripping trailing slashes and `/apirest.php` or `/api.php` subpaths, validating `http://`/`https://` scheme and host) and extracts the positive computer `id` from the JSON payload to build `<GLPI_WEB_BASE_URL>/front/computer.form.php?id=<id>`.
  - `GlpiConnectorConfigService.resolveBaseUrl()` reads the saved `baseUrl` with fallback to `parkpulse.connectors.glpi.base-url` without decrypting tokens or requiring the connector to be enabled.
  - Added `glpiMachineUrl` to `MachineDetail` and populated it in `MachineDetailService.findDetail()`.
  - Rendered **Abrir no GLPI** (`target="_blank" rel="noopener noreferrer"`) in `pages/machine-detail.html` only when `detail.glpiMachineUrl` is present.

## [1.1.5] - 2026-12-21

### Security
- Upgraded `spring-boot-starter-parent` from `3.4.2` to `3.5.16` and Apache Camel from `4.9.0` to `4.14.9` to remediate critical/high SCA dependency vulnerabilities (`postgresql`, `tomcat-embed-core`, `tomcat-embed-websocket`, `thymeleaf-spring6`, `spring-boot-autoconfigure`, `jackson`, `logback`, `spring-framework`, `spring-security`) tracked in #1.

## [1.1.4] - 2026-12-21

### Fixed
- Added missing branch-coverage tests in `GlpiConnectorRouteTest`, `MeshCentralConnectorRouteTest`, and `ReconciliationServiceTest` to restore JaCoCo branch coverage above the 75% quality gate (`mvn verify`).
- Enforced `mvn verify` (JaCoCo gate) and `git diff --stat` production-to-test parity in `AGENTS.md` and `.agents/rules/agent-parkpulse-orchestrator.md`.

## [1.1.3] - 2026-12-21

### Added
- Safe post-sync pruning (`ReconciliationService.pruneStaleSourceRecords` with anti-wipeout guard) added to `GlpiConnectorRoute` (V1/V2) and `MeshCentralConnectorRoute`.
- Final `direct:sync-cleanup` (`sync-cleanup-stage`) stage in `SyncOrchestratorRoute` invoking `ReconciliationService.cleanupOrphanMachines()` after `direct:sync-primary` and `direct:sync-secondary` to remove any machine left with zero source records.

### Fixed
- Added Flyway migration `V8__cleanup_empty_dns_records_and_orphan_machines.sql` to clean up legacy `DNS` (`NOT_FOUND`, `TIMEOUT`, `ERROR`) records and orphan machines with zero sources automatically on startup.

## [1.1.2] - 2026-12-21

### Fixed
- Prevented `DNS` `NOT_FOUND`, `TIMEOUT`, and `ERROR` lookups (empty IPs/PTR) from persisting phantom `DNS` `SourceRecord`s in `DnsConnectorRoute` and `MachineDetailService.refreshDns()`.
- Added `ReconciliationService.removeSourceRecord(machineId, SourceType.DNS)` so confirmed `NOT_FOUND` lookups remove stale `DNS` records, recalculate `lastSeenAt`/`inactivityBand` when other sources remain, and automatically delete machines left with zero sources (with `HX-Redirect: /divergences` on `POST /machines/{id}/dns-check`).
- Added defensive filtering in `DivergenceDetectionService` to ignore legacy empty `DNS` `NOT_FOUND`/`TIMEOUT`/`ERROR` records in `presentSources` and divergence evaluation.

## [1.1.1] - 2026-12-21

### Fixed
- Safe post-sync pruning for Active Directory (`ReconciliationService.pruneStaleSourceRecords` wired into `AdConnectorRoute`): removes stale `AD` `SourceRecord`s absent from a completed non-empty AD collection, recalculates `lastSeenAt`/`inactivityBand` for machines still present in other sources (so they are detected as `IN_DNS_MISSING_AD` / `IN_GLPI_MISSING_AD` / `IN_MESHCENTRAL_MISSING_AD`), and deletes machines with no remaining source records. Includes anti-wipeout guard skipping prune when `seenMachineIds` is empty.

## [1.1.0] - 2026-12-21

### Added
- Active Directory (AD) as the primary connector (#37):
  - Two-stage `direct:sync-all` orchestration using sequential `multicast()` between `direct:sync-primary` (AD) and `direct:sync-secondary` (parallel fan-out for GLPI, DNS, and MeshCentral) with isolated sub-exchanges so DLQ handling on AD does not block secondary connectors.
  - `SyncSourceRegistry.resolvePrimaryEndpoints()` and `SyncSourceRegistry.resolveSecondaryEndpoints()`.
  - New orphan divergence types `IN_GLPI_MISSING_AD` and `IN_MESHCENTRAL_MISSING_AD` in `DivergenceType`, `DivergenceDetectionService`, and the Dashboard summary card.
  - AD primary identity precedence (`Machine.updatePrimaryIdentity`) in `ReconciliationService`: AD overwrites `hostname` and `fqdn`, while secondary connectors preserve AD values when an AD `SourceRecord` exists and continue populating `serialNumber` and `macAddress`.
  - UI visibility: "Conector Principal" badge on the AD card in `/settings/connectors` and amber alert banners on `/` and `/sync` when the AD connector is not configured or enabled (`adPrimaryReady == false`).

## [1.0.1] - 2026-12-21

### Fixed
- AD-integrated DNS timestamp resolution in `JndiAdDnsTimestampClient`: set `Context.REFERRAL=ignore` and `java.naming.ldap.attributes.binary=dnsRecord`, search across `DomainDnsZones`, `ForestDnsZones`, and `CN=System` (trying zone-scoped `DC=<zone>,<partition>` first), exclude tombstoned nodes (`!(dNSTombstoned=TRUE)`), and parse dynamic `dnsRecord` `dwTimeStamp` (preferring `A` records) with fallback to `whenChanged`, `createTimeStamp`, and `whenCreated`.

## [1.0.0] - 2026-12-21

### Fixed
- Duplicate DNS cards on machine detail page (`0.18.1-SNAPSHOT`): wrapped `th:replace="~{fragments/machine-dns-card :: dnsCard}"` in a parent `<th:block th:if="${source.name() == 'DNS'}">` in `pages/machine-detail.html` so Thymeleaf evaluates the condition before fragment replacement, and added regression assertions in `MachineDetailControllerTest`.

### Added
- Hybrid DNS IP and AD `createTimeStamp` verification on machine detail (`0.18.0-SNAPSHOT`, #30): `AdDnsTimestampClient`, `JndiAdDnsTimestampClient` (LDAP query against `CN=MicrosoftDNS,DC=DomainDnsZones,<domainDn>`), `DnsMachineLookupService`, `DnsRecordSummary`, `MachineDetailService.refreshDns()`, `POST /machines/{id}/dns-check`, `fragments/machine-dns-card.html` with HTMX refresh & initial auto-load, and updated unit/MockMvc tests.
- Manual async sync trigger & `SyncRun` history UI (`0.17.0-SNAPSHOT`, #14): `SyncController` (`/sync`, `POST /sync/trigger` via `ProducerTemplate.asyncSendBody("direct:sync-all", null)`, `GET /sync/history`), `ROLE_ADMIN` restriction in `SecurityConfig`, `SyncRunService.findRecentRuns()`, `pages/sync.html` & `fragments/sync-panel.html` with conditional HTMX polling, navbar link, and `@WebMvcTest` suite.
- Settings & Connectors UI (`0.9.0-SNAPSHOT`): unified navigation bar (`navbar.html`), Settings sidebar (`settings-sidebar.html`), Connectors catalog (`/settings/connectors`) with Active Directory status and upcoming connectors, integrated Active Directory (LDAP) settings layout, and Dashboard quick-action card.
- Configurable inactivity band classification (`0.5.0-SNAPSHOT`, #5): `InactivityProperties` (`parkpulse.inactivity.*`), `InactivityClassificationService` (consolidating `max(lastSeenAt)` across `SourceRecord`s), integration into `ReconciliationService`, and boundary/divergent-source unit and integration tests.
- Reconciliation engine and cross-source matching (`0.4.0-SNAPSHOT`, #4): `MachineMatcher` (primary `hostname` + secondary `FQDN`/`serialNumber`/`macAddress` tie-breakers), idempotent `ReconciliationService` (`Machine` and `SourceRecord` `JSONB` upsert), `SyncRunService` lifecycle management, `ClockConfig`, and unit/integration tests.
- Canonical `AssetSnapshot` contract and identity normalization (`0.3.0-SNAPSHOT`, #3): immutable `AssetSnapshot` record, `IdentityNormalizer` (`hostname`, `FQDN`, `serialNumber`, `macAddress`), and edge-case unit tests.
- Canonical asset persistence model (`0.2.0-SNAPSHOT`, #2): Flyway `V2` migration (`machines`, `source_records` with `JSONB`, `sync_runs`), domain enums (`SourceType`, `InactivityBand`, `SyncStatus`), JPA entities, Spring Data JPA repositories, and unit/persistence tests.
- Initial project bootstrap (`0.1.0-SNAPSHOT`) with Spring Boot 3.4.2, Apache Camel 4.9.0, Flyway, PostgreSQL, and JaCoCo configuration.