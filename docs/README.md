# Referência Técnica — ParkPulse

Documentação técnica viva **exclusivamente do que já está implementado** no repositório ParkPulse.

> **Governança:** Em caso de dúvidas técnicas (URLs, parâmetros, formulários, retornos, fragmentos HTMX, rotas Apache Camel, contrato `AssetSnapshot`, tabelas Flyway ou variáveis de ambiente), consulte este documento. Se qualquer divergência for encontrada entre este arquivo e o código-fonte, **pare imediatamente** e reporte a divergência antes de prosseguir.

---

## 1. Visão Geral Técnica & Stack Atual

- **Versão atual:** `1.14.12` (fonte única de verdade em `pom.xml`, exposta em runtime via `BuildProperties`).
- **Runtime & Frameworks:** Java 21, Spring Boot `4.2.1`, Apache Camel `4.24.0`.
- **Banco de Dados:** PostgreSQL 16 + Spring Data JPA (`ddl-auto: validate`, `open-in-view: false`) + Flyway (`V1`–`V11`).
- **Segurança & UI:** Spring Security + Thymeleaf + HTMX + Tailwind CSS.
- **Qualidade:** JUnit 5, Spring Boot Test, `@WebMvcTest`, `camel-test-spring-junit5`, H2 (modo PostgreSQL nos testes) e JaCoCo (`>= 80%` linha / `>= 75%` branch).

### Estrutura de Pacotes (`src/main/java/com/parkpulse/`)

```text
├── config/         # ClockConfig, DivergenceProperties, InactivityProperties
├── domain/         # Entidades JPA e enums de domínio
├── integration/    # Conectores Apache Camel (ad, dns, glpi, meshcentral), model, normalization, orchestration
├── repository/     # Repositórios Spring Data JPA
├── security/       # SecurityConfig, ForcePasswordChangeFilter, DefaultAdminSeeder, SecretCipherService, UserDetails
├── service/        # Reconciliação, inatividade, divergências, dashboard, detalhe de máquina, sync e configs de conectores
└── web/            # 10 Controllers Spring MVC / HTMX e 5 DTOs de formulário (*Form)
```

### Recursos (`src/main/resources/`)

- `application.yml` — configuração principal da aplicação e variáveis de ambiente.
- `db/migration/` — migrations Flyway `V1` a `V7`.
- `templates/layout/base.html` — layout base Thymeleaf.
- `templates/pages/` — páginas completas (`login`, `change-password`, `dashboard`, `divergences`, `machine-detail`, `sync`, `settings-connectors`, `settings-ad`, `settings-glpi`, `settings-dns`, `settings-meshcentral`).
- `templates/fragments/` — fragmentos reutilizáveis e alvos de swap HTMX (`navbar`, `settings-sidebar`, `divergence-table`, `machine-dns-card`, `sync-panel`, `ad-test-result`, `glpi-test-result`, `dns-test-result`, `meshcentral-test-result`).

---

## 2. Segurança, Sessão e Controle de Acesso

### `SecurityConfig`

| Regra | Caminhos | Comportamento |
| :--- | :--- | :--- |
| Público (`permitAll`) | `/login`, `/error`, `/css/**`, `/js/**`, `/images/**`, `/logout` | Acesso sem autenticação. |
| Restrito (`ROLE_ADMIN`) | `/settings/**`, `/sync/**` | Exige usuário autenticado com perfil `ADMIN`. |
| Autenticado | Demais rotas (`/`, `/divergences/**`, `/machines/**`, `/change-password`) | Exige usuário autenticado (`ADMIN` ou `VIEWER`). |

- **Login por formulário:** página `/login`; sucesso redireciona para a URL protegida original validada (`SavedRequest`, incluindo query string), com fallback para `/`. Requisições HTMX (`HX-Request: true`), não-`GET`, `/error`, `/favicon.ico` e ativos estáticos não são salvos para redirecionamento pós-login (`NavigablePageRequestMatcher` + `SafeLoginSuccessHandler` com proteção contra open redirect).
- **Logout:** `POST /logout`; sucesso redireciona para `/login?logout`.
- **CSRF:** proteção CSRF padrão do Spring Security ativa para formulários e requisições `POST` HTMX.
- **Hash de senha:** `BCryptPasswordEncoder`.

### `ForcePasswordChangeFilter`

Executado após `UsernamePasswordAuthenticationFilter`. Quando o usuário autenticado possui `mustChangePassword = true`, qualquer requisição fora da lista permitida (`/change-password`, `/logout`, `/login`, `/error`, `/css/**`, `/js/**`, `/images/**`) é redirecionada (`302`) para `/change-password`.

### `DefaultAdminSeeder` e `SecretCipherService`

- **`DefaultAdminSeeder`:** cria o usuário administrador inicial usando `parkpulse.security.admin.username` e `parkpulse.security.admin.initial-password` (com troca obrigatória de senha no 1º acesso).
- **`SecretCipherService`:** criptografa e descriptografa credenciais dos conectores armazenadas no banco usando `parkpulse.security.encryption-key`.

---

## 3. Catálogo de URLs / Endpoints HTTP (23 rotas)

> Todas as views retornam `text/html` renderizado pelo Thymeleaf. Endpoints marcados com **(HTMX)** retornam apenas o fragmento HTML indicado para substituição parcial na página.

### 3.1 Autenticação e Troca de Senha (`AuthController` + Spring Security)

| Método | URL | Acesso | O que faz | O que enviar | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/login` | Público | Exibe a tela de login (ou redireciona usuário já autenticado). | — | `pages/login` ou `302 redirect:/`. |
| `POST` | `/login` | Público | Autentica sessão via Spring Security (`formLogin`). | Form: `username`, `password`, `_csrf`. | Sucesso: `302` para URL original validada (`SavedRequest`) ou `/`. Erro: `302 redirect:/login?error`. |
| `POST` | `/logout` | Público | Encerra a sessão atual. | Form/HTMX: `_csrf`. | `302 redirect:/login?logout`. |
| `GET` | `/change-password` | Autenticado | Exibe o formulário de troca de senha. | — | `pages/change-password` (`form: ChangePasswordForm`, `mustChangePassword`). |
| `POST` | `/change-password` | Autenticado | Altera a senha do usuário e atualiza o principal na sessão. | `ChangePasswordForm`: `currentPassword`, `newPassword`, `confirmPassword`, `_csrf`. | Sucesso: `302 redirect:/` (flash `passwordChanged=true`). Erro (`PasswordChangeException`): `pages/change-password` (`errorMessage`, `mustChangePassword`). |

### 3.2 Dashboard (`DashboardController`)

| Método | URL | Acesso | O que faz | O que enviar | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/` | Autenticado | Exibe o painel inicial com KPIs consolidados (`DashboardSummary`). Os 5 cards de resumo (**Total de Máquinas**, **Ativas**, **Atenção**, **Inativas**, **Críticas**) são links clicáveis para `/divergences` e `/divergences?inactivityBand=<ACTIVE\|WARNING\|INACTIVE\|CRITICAL>`. O card **Conectores de Inventário** só é exibido para `ADMIN` quando `!hasAnyConnector`. | — | `pages/dashboard` (`username`, `role`, `activeNav="dashboard"`, `summary`, `appVersion`, `adPrimaryReady`, `hasAnyConnector`). |

### 3.3 Divergências (`DivergenceController`)

| Método | URL | Acesso | O que faz | O que enviar (Query Params) | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/divergences` | Autenticado | Exibe a página completa de divergências com filtros, barra global de ações (`ADMIN`) e tabela inicial. | `inactivityBand` (opcional, `InactivityBand`), `divergenceType` (opcional, `DivergenceType`), `sourceType` (opcional, `SourceType`), `hostname` (opcional, `String`), `page` (default `0`), `size` (default `20`). | `pages/divergences` (`username`, `role`, `activeNav="divergences"`, `inactivityBands`, `divergenceTypes`, `sourceTypes`, `customConnectors`, `dnsWinrmAvailable`, `divergencePage`, `selectedBand`, `selectedDivergence`, `selectedSource`, `selectedSourceKey`, `hostname`). |
| `GET` | `/divergences/table` **(HTMX)** | Autenticado | Retorna apenas a tabela paginada e filtrada de divergências. | Mesmos query params de `GET /divergences`. | `fragments/divergence-table :: table` (`divergencePage`, `selectedBand`, `selectedDivergence`, `selectedSource`, `selectedSourceKey`, `hostname`). |
| `POST` | `/divergences/actions/resolve-duplicate-dns-ips` **(HTMX)** | `ADMIN` | Resolve divergências `DNS_DUPLICATE_IP` removendo no servidor DNS via WinRM os registros `A` mais antigos (preservando o mais recente) e atualizando os `SourceRecord`s locais. Registros com `lastSeenAt` ausente ou empate são reportados para revisão manual. Exige WinRM habilitado. | `_csrf` + query/form params de filtro de `GET /divergences`. | `fragments/divergence-table :: table` (inclui `actionResult` com banner de resumo, avisos de revisão manual e eventuais falhas). |

### 3.4 Detalhe de Máquina (`MachineDetailController`)

| Método | URL | Acesso | O que faz | O que enviar | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/machines/{id}` | Autenticado | Exibe os `SourceRecord` da máquina lado a lado (`AD`, `DNS`, `GLPI`, `MESHCENTRAL`). Quando há registro `GLPI` com `id` válido e `baseUrl` configurada, renderiza o link `Abrir no GLPI` (`<GLPI_WEB_BASE_URL>/front/computer.form.php?id=<id>`, em nova aba). Quando `DNS` está ausente e `AD` possui `lastSeenAt`, exibe estimativa amigável do tempo sem registro no DNS (`detail.dnsOfflineEstimate`) calculada com o `Clock` injetado. | Path: `id` (`Long`). | `pages/machine-detail` (`username`, `role`, `activeNav="divergences"`, `detail` incluindo `glpiMachineUrl` e `dnsOfflineEstimate`, `displaySources`, `autoLoadDns`). **`404 Not Found`** se não existir. |
| `POST` | `/machines/{id}/dns-check` **(HTMX)** | Autenticado | Consulta registros `A` e `Timestamp` diretamente no **DNS Manager** via WinRM HTTPS (`Get-DnsServerResourceRecord`, ou fallback `dnsjava` quando WinRM está desabilitado) e resolve `PTR` via porta 53, atualizando o registro DNS da máquina. Em `NOT_FOUND` (sem IPs/PTR), remove o registro `DNS` e exclui a máquina se não restarem outras fontes. Se o `DNS` permanecer ausente e o `AD` possuir `lastSeenAt`, retorna também `detail.dnsOfflineEstimate`. | Path: `id` (`Long`), `_csrf`. | `fragments/machine-dns-card :: dnsCard` (`detail`, `rec`, `autoLoadDns=false`). **`404 Not Found`** (com header `HX-Redirect: /divergences`) se não existir ou tiver sido removida. |

### 3.5 Sincronização (`SyncController`)

| Método | URL | Acesso | O que faz | O que enviar | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/sync` | `ROLE_ADMIN` | Exibe a tela de disparo manual e histórico recente de `SyncRun` (horários exibidos em `America/Sao_Paulo`). | — | `pages/sync` (`username`, `role`, `activeNav="sync"`, `syncRuns`, `pollingActive`). |
| `POST` | `/sync/trigger` **(HTMX)** | `ROLE_ADMIN` | Verifica `SyncExecutionGuard` e, se não houver execução ativa, pré-cria `SyncRun` com status `RUNNING` para todos os conectores ativos (`SyncSourceRegistry.resolveActiveSourceTypes()` + `SyncRunService.startRuns`) e dispara `direct:sync-all` de forma assíncrona via `ProducerTemplate.asyncRequestBodyAndHeader` (`ParkPulsePrecreatedSyncRunIds`); botão com ícone de sincronização e `hx-disabled-elt="this"`. | `_csrf`. | `fragments/sync-panel :: panel` (`syncRuns`, `feedbackSuccess`, `feedbackMessage`, `pollingActive`). |
| `GET` | `/sync/history` **(HTMX)** | `ROLE_ADMIN` | Atualiza o histórico de execuções em tempo real (polling `every 2s` enquanto houver sincronização ativa, encerrando automaticamente ao finalizar). | — | `fragments/sync-panel :: panel` (`syncRuns`, `pollingActive`). |

### 3.6 Configurações & Catálogo de Conectores (`SettingsController`)

| Método | URL | Acesso | O que faz | O que enviar | O que retorna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `GET` | `/settings` | `ROLE_ADMIN` | Redireciona para o catálogo de conectores. | — | `302 redirect:/settings/connectors`. |
| `GET` | `/settings/connectors` | `ROLE_ADMIN` | Exibe o catálogo de conectores com o status configurado de AD, GLPI, DNS e MeshCentral. | — | `pages/settings-connectors` (`username`, `role`, `activeNav="settings"`, `activeSettingsTab="connectors"`, `adConfig`, `adConfigured`, `glpiConfig`, `glpiConfigured`, `dnsConfig`, `dnsConfigured`, `meshConfig`, `meshConfigured`). |
| `GET` | `/settings/sessions` | `ROLE_ADMIN` | Exibe as sessões autenticadas ativas distinguindo por IP e hostname (inventário ParkPulse ou DNS reverso). | — | `pages/settings-sessions` (`username`, `role`, `activeNav="settings"`, `activeSettingsTab="sessions"`, `sessions`, `currentSessionId`, `totalSessions`, `uniqueUsers`, `refreshedAt`). |
| `GET` | `/settings/sessions/table` **(HTMX)** | `ROLE_ADMIN` | Atualiza o fragmento da tabela de sessões ativas (polling 30s e botão manual). | — | `fragments/active-sessions-table :: table` (`sessions`, `currentSessionId`, `totalSessions`, `uniqueUsers`, `refreshedAt`). |

### 3.7 Conector Active Directory (`AdConnectorController`)

Base path: `/settings/connectors/ad` (todos `ROLE_ADMIN`).

| Método | URL | O que faz | O que enviar (`AdConnectorForm` + `_csrf`) | O que retorna |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/settings/connectors/ad` | Exibe o formulário de configuração LDAP/AD. | — | `pages/settings-ad` (`form`, `hasSavedPassword`, `activeNav="settings"`, `activeSettingsTab="connectors"`). |
| `POST` | `/settings/connectors/ad` | Valida e persiste a configuração do conector AD. | `enabled` (`boolean`), `ldapUrl` (`@NotBlank`), `baseDn` (`@NotBlank`), `bindDn` (`@NotBlank`), `bindPassword` (opcional; mantém salva se em branco), `searchFilter` (`@NotBlank`, default `(objectClass=computer)`), `connectionTimeoutMs` (`500..60000`, default `5000`), `readTimeoutMs` (`500..120000`, default `15000`), `pageSize` (`10..5000`, default `500`). | Sucesso: `302 redirect:/settings/connectors/ad` (flash `saved=true`). Erro de validação: `pages/settings-ad`. |
| `POST` | `/settings/connectors/ad/test` **(HTMX)** | Testa conexão LDAP/AD com os dados atuais do formulário. | `AdConnectorForm` (sem `@Valid`) + `_csrf`. | `fragments/ad-test-result :: result` (`testResult: AdConnectionTestResult`). |

### 3.8 Conector GLPI (`GlpiConnectorController`)

Base path: `/settings/connectors/glpi` (todos `ROLE_ADMIN`).

| Método | URL | O que faz | O que enviar (`GlpiConnectorForm` + `_csrf`) | O que retorna |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/settings/connectors/glpi` | Exibe o formulário de configuração GLPI (API V1 ou V2 / OAuth2). | — | `pages/settings-glpi` (`form`, `hasSavedTokens`, `hasSavedOauthSecrets`, `activeNav="settings"`, `activeSettingsTab="connectors"`). |
| `POST` | `/settings/connectors/glpi` | Valida e persiste a configuração do conector GLPI. | `enabled` (`boolean`), `apiVersion` (`GlpiApiVersion`, default `V1`), `baseUrl` (`@NotBlank`), `appToken`, `userToken` (V1), `oauthClientId`, `oauthClientSecret`, `oauthUsername`, `oauthPassword`, `oauthScope` (default `api`, V2), `pageSize` (`>= 1`, default `200`), `connectTimeoutMs` (`>= 100`, default `5000`), `readTimeoutMs` (`>= 100`, default `15000`). | Sucesso: `302 redirect:/settings/connectors/glpi` (flash `saved=true`). Erro de validação: `pages/settings-glpi`. |
| `POST` | `/settings/connectors/glpi/test` **(HTMX)** | Testa conexão com GLPI (V1 ou V2) usando os dados do formulário. | `GlpiConnectorForm` (sem `@Valid`) + `_csrf`. | `fragments/glpi-test-result :: result` (`testResult: GlpiConnectionTestResult`). |

### 3.9 Conector DNS (`DnsConnectorController`)

Base path: `/settings/connectors/dns` (todos `ROLE_ADMIN`).

| Método | URL | O que faz | O que enviar (`DnsConnectorForm` + `_csrf`) | O que retorna |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/settings/connectors/dns` | Exibe o formulário de configuração DNS. | — | `pages/settings-dns` (`form`, `activeNav="settings"`, `activeSettingsTab="connectors"`). |
| `POST` | `/settings/connectors/dns` | Valida e persiste a configuração do conector DNS. | `enabled` (`boolean`), `server` (`@NotBlank`), `port` (`1..65535`, default `53`), `defaultZone`, `reverseSubnets`, `timeoutMs` (`500..30000`, default `3000`), `winrmEnabled` (`boolean`, default `true`), `winrmPort` (`1..65535`, default `5986`), `winrmUseHttps` (`boolean`, default `true`), `winrmUsername` (opcional; fallback AD), `winrmPassword` (opcional; mantém salva quando vazia), `winrmTrustAllCerts` (`boolean`, default `true`). | Sucesso: `302 redirect:/settings/connectors/dns` (flash `saved=true`). Erro de validação: `pages/settings-dns`. |
| `POST` | `/settings/connectors/dns/test` **(HTMX)** | Executa teste de conectividade no DNS Manager via WinRM (quando `winrmEnabled=true`) ou no servidor DNS porta 53. | `DnsConnectorForm` (sem `@Valid`) + `_csrf`. | `fragments/dns-test-result :: result` (`testResult: DnsConnectionTestResult`). |

### 3.10 Conector MeshCentral (`MeshCentralConnectorController`)

Base path: `/settings/connectors/meshcentral` (todos `ROLE_ADMIN`).

| Método | URL | O que faz | O que enviar (`MeshCentralConnectorForm` + `_csrf`) | O que retorna |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/settings/connectors/meshcentral` | Exibe o formulário de configuração MeshCentral (WebSocket). | — | `pages/settings-meshcentral` (`form`, `activeNav="settings"`, `activeSettingsTab="connectors"`). |
| `POST` | `/settings/connectors/meshcentral` | Valida e persiste a configuração do conector MeshCentral. | `enabled` (`boolean`), `url` (`@NotBlank`), `authToken`, `username`, `password`, `connectTimeoutMs` (`>= 500`, default `5000`), `readTimeoutMs` (`>= 500`, default `15000`). | Sucesso: `302 redirect:/settings/connectors/meshcentral` (flash `saved=true`). Erro de validação: `pages/settings-meshcentral`. |
| `POST` | `/settings/connectors/meshcentral/test` **(HTMX)** | Executa teste de conectividade WebSocket. | `MeshCentralConnectorForm` (sem `@Valid`) + `_csrf`. | `fragments/meshcentral-test-result :: result` (`testResult: MeshCentralConnectionTestResult`). |

---

## 4. Rotas Internas Apache Camel & Contrato `AssetSnapshot`

### 4.1 Orquestração (`SyncOrchestratorRoute`)

| Endpoint | `routeId` | Função |
| :--- | :--- | :--- |
| `timer:parkpulse-sync` | `sync-timer-trigger` | Disparador periódico (registrado apenas quando `parkpulse.sync.schedule.enabled=true`). Envia para `direct:sync-all`. |
| `direct:sync-all` | `sync-orchestrator` | Protegida por `SyncExecutionGuard` (*single-flight*: ignora disparos concorrentes e libera o lock em `onCompletion`). Executa primeiro o conector principal (`AD`, via `SyncSourceRegistry.resolvePrimaryEndpoints`), em seguida dispara os conectores secundários em paralelo (`resolveSecondaryEndpoints` + `parallelProcessing()`) e, por fim, executa `direct:sync-cleanup`. |
| `direct:sync-cleanup` | `sync-cleanup-stage` | Invoca `ReconciliationService.cleanupOrphanMachines()` para remover máquinas que ficaram sem nenhum `SourceRecord`. |
| `direct:reconcile` | `asset-reconcile` | Invoca `ReconciliationService.reconcile(AssetSnapshot)`. |
| `direct:sync-dlq` | `sync-dead-letter-channel` | Dead Letter Channel (sem error handler próprio). Aciona `SyncDeadLetterProcessor`. |

- **Header de contexto:** `ParkPulseSourceType`.
- **Política de erro padrão:** `DeadLetterChannelBuilder` com retry exponencial (`maximumRedeliveries`, `redeliveryDelayMs`, `backOffMultiplier`, `maximumRedeliveryDelayMs`) registrado no `CamelContext`.

### 4.2 Conectores Registrados

| Conector | Endpoint principal (`routeId`) | Sub-rotas internas |
| :--- | :--- | :--- |
| **Active Directory** | `direct:sync-ad` (`ad-ldap-connector`) | Remove registros `AD` obsoletos (*prune* seguro) após coleta completa bem-sucedida (`ReconciliationService.pruneStaleSourceRecords`). |
| **DNS** | `direct:sync-dns` (`dns-lookup-connector`) | Quando `winrmEnabled=true`, carrega os registros `A` da zona **1 única vez por sync** no DNS Manager via WinRM HTTPS e cruza em memória apenas com as máquinas do ParkPulse (`machineRepository.findAll()`). Reconcilia apenas resultados com dados reais (`hasDnsData()`). Em `NOT_FOUND`, remove o registro `DNS` e exclui máquinas órfãs sem outras fontes (`ReconciliationService.removeSourceRecord`); em `TIMEOUT`/`ERROR`, ignora sem alterar o registro existente. |
| **GLPI** | `direct:sync-glpi` (`glpi-rest-connector`) | Remove registros `GLPI` obsoletos (*prune* seguro) após coleta bem-sucedida (`ReconciliationService.pruneStaleSourceRecords`). V1: `direct:glpi-init-session` (`glpi-init-session`), `direct:glpi-paginate` (`glpi-paginate`), `direct:glpi-fetch-computers-page` (`glpi-fetch-computers-page`), `direct:glpi-kill-session` (`glpi-kill-session`). V2: `direct:glpi-v2-token` (`glpi-v2-oauth-token`), `direct:glpi-v2-paginate` (`glpi-v2-paginate`), `direct:glpi-v2-fetch-computers-page` (`glpi-v2-fetch-computers-page`). |
| **MeshCentral** | `direct:sync-meshcentral` (`meshcentral-websocket-connector`) | `direct:meshcentral-ws-fetch` (`meshcentral-ws-fetch`), via `MeshCentralWebSocketClient` (cliente request-response `java.net.http.WebSocket` do JDK 21 com suporte a `ws://`/`wss://`, autenticação `x-meshauth` ou `Authorization: Bearer`, remontagem de frames fragmentados e aguardo do frame `"action":"nodes"` respeitando `readTimeoutMs`). Remove registros `MESHCENTRAL` obsoletos (*prune* seguro) após coleta bem-sucedida (`ReconciliationService.pruneStaleSourceRecords`). |

> **Observação:** `ANTIVIRUS` existe apenas como constante no enum `SourceType`; não há conector/rota Camel implementado para ele.

### 4.3 Contrato Canônico `AssetSnapshot`

Record imutável publicado pelas rotas em `direct:reconcile`:

| Campo | Tipo | Observação |
| :--- | :--- | :--- |
| `sourceType` | `SourceType` | Obrigatório (`Objects.requireNonNull`). |
| `rawHostname` | `String` | Hostname bruto; em branco vira `null`. |
| `normalizedHostname` | `String` | Maiúsculas, sem domínio (via `IdentityNormalizer`; usa `fqdn` como fallback). |
| `fqdn` | `String` | Normalizado via `IdentityNormalizer`. |
| `serialNumber` | `String` | Normalizado via `IdentityNormalizer`. |
| `macAddress` | `String` | Normalizado (`AA:BB:CC:DD:EE:FF`). |
| `operatingSystem` | `String` | Sistema operacional reportado. |
| `sourceStatus` | `String` | Status na fonte de origem. |
| `lastSeenAt` | `Instant` | Último contato observado na fonte. |
| `rawPayload` | `String` | Payload JSON bruto; se `null`/vazio, assume `"{}"`. |

---

## 5. Banco de Dados (`V1`–`V11`) e Enums de Domínio

### Migrations Flyway

| Migration | Operação | Tabela(s) |
| :--- | :--- | :--- |
| `V1__create_users_table.sql` | `CREATE TABLE` | `users` |
| `V2__create_canonical_asset_tables.sql` | `CREATE TABLE` | `machines`, `source_records`, `sync_runs` |
| `V3__create_ad_connector_config_table.sql` | `CREATE TABLE` | `ad_connector_config` |
| `V4__create_glpi_connector_config_table.sql` | `CREATE TABLE` | `glpi_connector_config` |
| `V5__add_glpi_api_v2_columns.sql` | `ALTER TABLE` | `glpi_connector_config` (adiciona `api_version`, `oauth_client_id`, `oauth_client_secret_encrypted`, `oauth_username`, `oauth_password_encrypted`, `oauth_scope`) |
| `V6__create_dns_connector_config_table.sql` | `CREATE TABLE` | `dns_connector_config` |
| `V7__create_meshcentral_connector_config_table.sql` | `CREATE TABLE` | `meshcentral_connector_config` |
| `V8__cleanup_empty_dns_records_and_orphan_machines.sql` | `DELETE` | `source_records` (remove `DNS` com status `NOT_FOUND`/`TIMEOUT`/`ERROR`), `machines` (remove máquinas sem nenhum `SourceRecord`) |
| `V9__add_dns_winrm_columns.sql` | `ALTER TABLE` | `dns_connector_config` (`winrm_enabled`, `winrm_port`, `winrm_use_https`, `winrm_username`, `winrm_password`, `winrm_trust_all_certs`) |

### Enums de Domínio

- **`SourceType`:** `AD`, `DNS`, `GLPI`, `MESHCENTRAL`, `ANTIVIRUS` *(apenas constante no enum; conector ainda não implementado)*.
- **`InactivityBand`:** `ACTIVE`, `WARNING`, `INACTIVE`, `CRITICAL`.
- **`DivergenceType`:** `IN_AD_MISSING_GLPI`, `IN_DNS_MISSING_AD`, `IN_GLPI_MISSING_AD`, `IN_MESHCENTRAL_MISSING_AD`, `MISSING_MESHCENTRAL_AGENT`, `MISSING_DNS`, `DISABLED_IN_AD_ACTIVE_IN_OTHER`, `DNS_DUPLICATE_IP`, `DNS_STALE`.
- **`SyncStatus`:** `RUNNING`, `SUCCESS`, `PARTIAL_FAILURE`, `FAILED`.
- **`UserRole`:** `ADMIN`, `VIEWER`.
- **`GlpiApiVersion`:** `V1`, `V2`.

---

## 6. Variáveis de Ambiente e Configurações (`application.yml`)

| Variável de Ambiente | Propriedade Spring | Valor Padrão |
| :--- | :--- | :--- |
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/parkpulse` |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` | `parkpulse` |
| `SPRING_DATASOURCE_PASSWORD` | `spring.datasource.password` | `parkpulse` |
| `PARKPULSE_ENCRYPTION_KEY` | `parkpulse.security.encryption-key` | `change-me-in-production-parkpulse-key` |
| `PARKPULSE_ADMIN_USERNAME` | `parkpulse.security.admin.username` | `admin` |
| `PARKPULSE_ADMIN_INITIAL_PASSWORD` | `parkpulse.security.admin.initial-password` | `admin` |
| `PARKPULSE_INACTIVITY_WARNING_DAYS` | `parkpulse.inactivity.warning-days` | `30` |
| `PARKPULSE_INACTIVITY_INACTIVE_DAYS` | `parkpulse.inactivity.inactive-days` | `60` |
| `PARKPULSE_INACTIVITY_CRITICAL_DAYS` | `parkpulse.inactivity.critical-days` | `90` |
| `PARKPULSE_DIVERGENCE_DNS_STALE_DAYS` | `parkpulse.divergence.dns-stale-days` | `90` |
| `PARKPULSE_SYNC_SCHEDULE_ENABLED` | `parkpulse.sync.schedule.enabled` | `false` |
| `PARKPULSE_SYNC_SCHEDULE_PERIOD_MS` | `parkpulse.sync.schedule.period-ms` | `900000` |
| `PARKPULSE_SYNC_SCHEDULE_DELAY_MS` | `parkpulse.sync.schedule.delay-ms` | `10000` |
| `PARKPULSE_SYNC_RETRY_MAX_REDELIVERIES` | `parkpulse.sync.retry.maximum-redeliveries` | `3` |
| `PARKPULSE_SYNC_RETRY_DELAY_MS` | `parkpulse.sync.retry.redelivery-delay-ms` | `1000` |
| `PARKPULSE_SYNC_RETRY_BACKOFF_MULTIPLIER` | `parkpulse.sync.retry.back-off-multiplier` | `2.0` |
| `PARKPULSE_SYNC_RETRY_MAX_DELAY_MS` | `parkpulse.sync.retry.maximum-redelivery-delay-ms` | `10000` |
| `PARKPULSE_GLPI_ENABLED` | `parkpulse.connectors.glpi.enabled` | `false` |
| `PARKPULSE_GLPI_API_VERSION` | `parkpulse.connectors.glpi.api-version` | `V1` |
| `PARKPULSE_GLPI_BASE_URL` | `parkpulse.connectors.glpi.base-url` | *(vazio)* |
| `PARKPULSE_GLPI_APP_TOKEN` | `parkpulse.connectors.glpi.app-token` | *(vazio)* |
| `PARKPULSE_GLPI_USER_TOKEN` | `parkpulse.connectors.glpi.user-token` | *(vazio)* |
| `PARKPULSE_GLPI_OAUTH_CLIENT_ID` | `parkpulse.connectors.glpi.oauth-client-id` | *(vazio)* |
| `PARKPULSE_GLPI_OAUTH_CLIENT_SECRET` | `parkpulse.connectors.glpi.oauth-client-secret` | *(vazio)* |
| `PARKPULSE_GLPI_OAUTH_USERNAME` | `parkpulse.connectors.glpi.oauth-username` | *(vazio)* |
| `PARKPULSE_GLPI_OAUTH_PASSWORD` | `parkpulse.connectors.glpi.oauth-password` | *(vazio)* |
| `PARKPULSE_GLPI_OAUTH_SCOPE` | `parkpulse.connectors.glpi.oauth-scope` | `api` |
| `PARKPULSE_GLPI_PAGE_SIZE` | `parkpulse.connectors.glpi.page-size` | `200` |
| `PARKPULSE_GLPI_CONNECT_TIMEOUT_MS` | `parkpulse.connectors.glpi.connect-timeout-ms` | `5000` |
| `PARKPULSE_GLPI_READ_TIMEOUT_MS` | `parkpulse.connectors.glpi.read-timeout-ms` | `15000` |
| `PARKPULSE_DNS_ENABLED` | `parkpulse.connectors.dns.enabled` | `false` |
| `PARKPULSE_DNS_SERVER` | `parkpulse.connectors.dns.server` | *(vazio)* |
| `PARKPULSE_DNS_PORT` | `parkpulse.connectors.dns.port` | `53` |
| `PARKPULSE_DNS_DEFAULT_ZONE` | `parkpulse.connectors.dns.default-zone` | *(vazio)* |
| `PARKPULSE_DNS_REVERSE_SUBNETS` | `parkpulse.connectors.dns.reverse-subnets` | *(vazio)* |
| `PARKPULSE_DNS_TIMEOUT_MS` | `parkpulse.connectors.dns.timeout-ms` | `3000` |
| `PARKPULSE_DNS_WINRM_ENABLED` | `parkpulse.connectors.dns.winrm-enabled` | `true` |
| `PARKPULSE_DNS_WINRM_PORT` | `parkpulse.connectors.dns.winrm-port` | `5986` |
| `PARKPULSE_DNS_WINRM_USE_HTTPS` | `parkpulse.connectors.dns.winrm-use-https` | `true` |
| `PARKPULSE_DNS_WINRM_USERNAME` | `parkpulse.connectors.dns.winrm-username` | *(vazio — fallback AD)* |
| `PARKPULSE_DNS_WINRM_PASSWORD` | `parkpulse.connectors.dns.winrm-password` | *(vazio — fallback AD)* |
| `PARKPULSE_DNS_WINRM_TRUST_ALL_CERTS` | `parkpulse.connectors.dns.winrm-trust-all-certs` | `true` |
| `PARKPULSE_MESHCENTRAL_ENABLED` | `parkpulse.connectors.meshcentral.enabled` | `false` |
| `PARKPULSE_MESHCENTRAL_URL` | `parkpulse.connectors.meshcentral.url` | *(vazio)* |
| `PARKPULSE_MESHCENTRAL_AUTH_TOKEN` | `parkpulse.connectors.meshcentral.auth-token` | *(vazio)* |
| `PARKPULSE_MESHCENTRAL_USERNAME` | `parkpulse.connectors.meshcentral.username` | *(vazio)* |
| `PARKPULSE_MESHCENTRAL_PASSWORD` | `parkpulse.connectors.meshcentral.password` | *(vazio)* |
| `PARKPULSE_MESHCENTRAL_CONNECT_TIMEOUT_MS` | `parkpulse.connectors.meshcentral.connect-timeout-ms` | `5000` |
| `PARKPULSE_MESHCENTRAL_READ_TIMEOUT_MS` | `parkpulse.connectors.meshcentral.read-timeout-ms` | `15000` |
| `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` | `management.endpoints.web.exposure.include` | `health,info,prometheus` |
| `PARKPULSE_PROMETHEUS_SCRAPE_TOKEN` | `parkpulse.observability.prometheus-scrape-token` | *(vazio)* |
| `PARKPULSE_PROMETHEUS_PUBLIC` | `parkpulse.observability.prometheus-public` | `false` |
| `PARKPULSE_METRICS_CACHE_TTL_SECONDS` | `parkpulse.observability.metrics-cache-ttl-seconds` | `30` |

### Observabilidade (Prometheus & Grafana Remoto)

- **Endpoints expostos:**
  - `GET /actuator/health` — público (`show-details: when_authorized`).
  - `GET /actuator/info` — público.
  - `GET /actuator/prometheus` — exige `ROLE_ADMIN`, `Authorization: Bearer <PARKPULSE_PROMETHEUS_SCRAPE_TOKEN>` (`ROLE_METRICS_SCRAPER`), ou `PARKPULSE_PROMETHEUS_PUBLIC=true`.
- **Métricas customizadas (`parkpulse_*`):**
  - Gauges (cache TTL configurável): `parkpulse_machines_total`, `parkpulse_divergent_machines_total`, `parkpulse_machines_by_inactivity_band{band}`, `parkpulse_source_records_total{source}`, `parkpulse_divergences_total{type}`.
  - Counters / Timers: `parkpulse_sync_runs_total{source,status}`, `parkpulse_sync_duration_seconds{source,status}`, `parkpulse_sync_all_duration_seconds`, `parkpulse_sync_dlq_total{source}`.
- **Artefatos prontos:**
  - `monitoring/prometheus/parkpulse-scrape.yml` — snippet de `scrape_configs` para o Prometheus remoto.
  - `monitoring/grafana/parkpulse-dashboard.json` — dashboard JSON importável no Grafana remoto (`${DS_PROMETHEUS}`).

---

## 7. Conectores Customizados (Issue #35)

Permite cadastrar, testar, habilitar/desabilitar e excluir conectores externos diretamente pela interface web (`ROLE_ADMIN`), sem alterar o núcleo de reconciliação.

### Migration `V11__support_custom_connectors.sql`
- Amplia `source_records.source_type` e `sync_runs.source_type` de `VARCHAR(32)` para `VARCHAR(64)`.
- Cria a tabela `custom_connectors` com configurações comuns, blocos `JSONB` (`protocol_config`, `auth_config`, `mapping_config`), segredos criptografados (`encrypted_secrets` via `SecretCipherService`) e flags de reconciliação/divergência.

### Endpoints (`/settings/connectors/custom`, `ROLE_ADMIN`)
| Método | URL | Função |
| :--- | :--- | :--- |
| `GET` | `/settings/connectors/custom/new` | Exibe o formulário de criação. |
| `GET` | `/settings/connectors/custom/{id}` | Exibe o formulário de edição (segredos nunca são reexibidos). |
| `POST` | `/settings/connectors/custom` | Valida e cria um novo conector customizado. |
| `POST` | `/settings/connectors/custom/{id}` | Valida e atualiza (preserva segredos quando campos vêm em branco). |
| `POST` | `/settings/connectors/custom/{id}/toggle` | Alterna habilitado/desabilitado. |
| `POST` | `/settings/connectors/custom/{id}/delete` | Exclui o conector, seus `SourceRecord`s e máquinas órfãs. |
| `POST` | `/settings/connectors/custom/test` **(HTMX)** | Testa conexão e retorna amostra de até 5 `AssetSnapshot` mapeados. |
| `GET` | `/settings/connectors/custom/protocol-fields` **(HTMX)** | Retorna os campos dinâmicos do protocolo selecionado. |
| `GET` | `/settings/connectors/custom/auth-fields` **(HTMX)** | Retorna apenas os campos do modo de autenticação selecionado. |

### Protocolos, Autenticação & Rotas Camel
- **Protocolos (`CustomConnectorProtocol`):** `REST` (JSON com paginação `NONE`, `PAGE_NUMBER`, `OFFSET_LIMIT`, `CURSOR`, `NEXT_URL`/`Link`), `LDAP` (JNDI genérico com `PagedResultsControl` e suporte a `trustAllCerts` em `ldaps://`), `SQL` (somente leitura: PostgreSQL, MySQL, MariaDB e SQL Server; validação bloqueando DML/DDL e múltiplas instruções) e `WEBSOCKET` (JDK 21 `ws://`/`wss://` com filtro opcional de resposta).
- **Autenticação (`CustomConnectorAuthType`):** `NONE`, `BASIC`, `BEARER_TOKEN`, `API_KEY` (header/query), `OAUTH2_CLIENT_CREDENTIALS`, `OAUTH2_PASSWORD`, `SESSION_LOGIN` (login prévio + extração JSONPath + logout opcional), `SIMPLE_BIND` (LDAP) e `WS_AUTH_MESSAGE` (WebSocket).
- **Rotas Camel (`CustomConnectorSyncRoute`):** `direct:sync-custom-all` (fan-out paralelo dos conectores habilitados, acionada por `SyncSourceRegistry.resolveSecondaryEndpoints()`) e `direct:sync-custom` (execução individual com `SyncRun`, *prune* opcional e *Dead Letter Channel*).
- **Divergências dinâmicas (`DivergenceType`):** `MISSING_IN_CUSTOM_CONNECTOR`, `IN_CUSTOM_CONNECTOR_MISSING_AD` e `DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR` (exibidas em `/divergences` e `/machines/{id}` com `displayName` do conector).

### Exemplos Práticos de Configuração

| Cenário | Protocolo & Auth | Configuração Principal | Mapeamento (`AssetSnapshot`) |
| :--- | :--- | :--- | :--- |
| **EDR / Antivírus (REST)** | `REST` + `BEARER_TOKEN` (ou `OAUTH2_CLIENT_CREDENTIALS`) | `baseUrl`: `https://edr.empresa.com`, `endpointPath`: `/api/v1/hosts`, `paginationType`: `CURSOR`, `cursorPath`: `$.meta.next`, `cursorParam`: `cursor` | `itemsPath`: `$.resources`, `hostname`: `hostname`, `serialNumber`: `serial_number`, `macAddress`: `mac_address`, `operatingSystem`: `os_version`, `sourceStatus`: `status`, `lastSeenAt`: `last_seen` (`ISO_8601`) |
| **Diretório LDAP Alternativo** | `LDAP` + `SIMPLE_BIND` | `ldapUrl`: `ldaps://ipa.empresa.local:636`, `baseDn`: `cn=computers,dc=empresa,dc=local`, `searchFilter`: `(objectClass=ipHost)`, `searchScope`: `SUBTREE`, `trustAllCerts`: `true` | `hostname`: `cn`, `fqdn`: `fqdn`, `macAddress`: `macAddress`, `operatingSystem`: `operatingSystem`, `lastSeenAt`: `modifyTimestamp` (`LDAP_GENERALIZED_TIME`) |
| **Banco de Inventário Legado (SQL)** | `SQL` + `BASIC` | `dbEngine`: `SQLSERVER` (ou `POSTGRESQL`/`MYSQL`/`MARIADB`), `sqlQuery`: `SELECT hostname, fqdn, serial_number, mac_address, os_name, status, last_seen_at FROM computers` | Colunas diretas do `ResultSet`: `hostname`, `fqdn`, `serial_number`, `mac_address`, `os_name`, `status`, `last_seen_at` (`ISO_8601`) |
| **Agente em Tempo Real (WebSocket)** | `WEBSOCKET` + `WS_AUTH_MESSAGE` | `wsUrl`: `wss://agentes.empresa.local/ws`, `authWsMessage`: `{"action":"auth","token":"..."}`, `requestMessage`: `{"action":"nodes"}`, `responseMatchField`: `$.action`, `responseMatchValue`: `nodes` | `itemsPath`: `$.data`, `hostname`: `name`, `operatingSystem`: `os`, `sourceStatus`: `online` (`true=ACTIVE`, `false=INACTIVE`), `lastSeenAt`: `lastSeen` (`EPOCH_MILLIS`) |

### Pré-requisitos DNS Manager via WinRM HTTPS (porta 5986)

1. **FQDN do DC:** no campo *Servidor DNS*, informe o FQDN correspondente ao `CN` do certificado WinRM (não o IP). Se o container não resolver o nome, configure `extra_hosts` no `docker-compose.yml`.
2. **Credenciais NTLM:** use `DOMINIO\usuario` (ou `usuario@dominio`). A conta deve pertencer a **Remote Management Users** (ou **Administrators**) e **DnsAdmins** (ou **Administrators**) no Domain Controller.
3. **Certificado autoassinado / CA interna:** conexões HTTPS do cliente WinRM nativo (`WinRmSoapClient` sobre Apache HttpClient 5) validam contra o truststore da JVM (ou validam vigência da cadeia quando `winrmTrustAllCerts` está ativo). Coloque os arquivos `.crt`/`.pem` em `./certs/` e descomente `- ./certs:/app/certs:ro` no `docker-compose.yml`: o `docker-entrypoint.sh` importa os certificados automaticamente para `/tmp/parkpulse-cacerts` na inicialização.

### Deploy Zero-Downtime (Nginx Blue/Green no Docker Swarm)

- **Topologia (`docker-compose.yml`):**
  - `nginx` (`parkpulse-nginx:latest`, construído a partir de `infra/nginx/Dockerfile`) expõe as portas externas `8086:80` e `${PARKPULSE_HTTPS_PORT:-8443}:443`, usa `resolver 127.0.0.11 valid=5s ipv6=off;` para resolução dinâmica no Docker Swarm e expõe `GET /nginx-health` para healthcheck próprio.
- **Terminação SSL/TLS (HTTPS) no Nginx (`infra/nginx/10-configure-tls.sh` e `20-tls-watcher.sh`):**
  - Gerenciada pela interface administrativa em `GET/POST /settings/tls` (`POST /settings/tls/remove`), persistida em `tls_config` (`V10__create_tls_config_table.sql`) com chave privada criptografada via `SecretCipherService`.
  - A aplicação exporta `tls.env`, `tls.crt` e `tls.key` para `PARKPULSE_TLS_EXPORT_DIR` (`/etc/parkpulse/tls` no volume compartilhado `parkpulse-tls`), lido em `:ro` pelo Nginx em `/etc/nginx/certs`. O watcher (`inotifywait` com fallback para `sleep 5`) recarrega instantaneamente o Nginx quando os arquivos mudam.
  - Variáveis de ambiente suportadas: `PARKPULSE_TLS_EXPORT_DIR`, `PARKPULSE_TLS_CERT_FILE`, `PARKPULSE_TLS_KEY_FILE`, `PARKPULSE_TLS_REDIRECT` e `PARKPULSE_HTTPS_PUBLIC_PORT` (default `8443`).
  - `app-blue` (`deploy.replicas: 1`) e `app-green` (`deploy.replicas: 0`) compartilham a âncora `x-app-common` com healthcheck em `http://127.0.0.1:8080/actuator/health` (sem `container_name` nem portas publicadas diretamente).
- **Proxy headers no Spring Boot (`application.yml`):** `server.forward-headers-strategy: framework` para honrar `X-Forwarded-*` enviados pelo Nginx (preparando também a terminação SSL/TLS).
- **Automação (`Jenkinsfile`):** na branch `main`, o pipeline constrói `parkpulse` e `parkpulse-nginx`, detecta a cor ativa (`blue`/`green`), sobe a cor inativa, aguarda até `120s` por status `healthy` (fazendo rollback para `0` réplicas se falhar), atualiza `/etc/nginx/conf.d/upstream.inc`, valida com `nginx -t && nginx -s reload`, faz smoke-test em `/actuator/health` e só então escala a cor antiga para `0`.

