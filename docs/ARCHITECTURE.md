# Arquitetura — ParkPulse

## Estado Atual da Implementação

- **Status atual:** Fase 0 — Bootstrap concluída (estrutura base + Docker Compose + autenticação e troca obrigatória de senha no 1º login)
- **O que existe hoje:** `pom.xml`, `Dockerfile`, `docker-compose.yml`, Flyway (`V1__create_users_table.sql`), Spring Security (`DefaultAdminSeeder`, `ForcePasswordChangeFilter`, `PasswordChangeService`), telas `/login`, `/change-password` e `/` (Thymeleaf + HTMX + Tailwind), suíte de testes e documentação viva (`README.md`, `docs/ARCHITECTURE.md`).
- **O que ainda será criado:** conectores Apache Camel (AD, DNS, GLPI, MeshCentral, Antivírus), motor de reconciliação/inatividade, dashboard de ativos e observabilidade (OpenTelemetry, Prometheus e Grafana).

**Legenda de status:**
- `[x]` Implementado
- `[ ]` A criar

---

## Visão Geral & Regra de Fronteira

O **ParkPulse** é estruturado como um motor de integração e reconciliação de ativos de TI. A arquitetura-alvo planejada divide a responsabilidade em três camadas bem definidas para manter o código limpo e testável:

- [ ] **Apache Camel (Camada de Integração — A criar):** responsável exclusivamente por coleta, retentativas (*retry* / *Dead Letter Channel*), transformação para o modelo canônico (`AssetSnapshot`) e enriquecimento (ex.: consulta DNS).
- [ ] **Spring Boot Services (Camada de Negócio — A criar):** responsável por reconciliação entre fontes, resolução de conflitos de identidade, cálculo de tempo de atividade/inatividade e classificação de divergências.
- [ ] **Spring MVC + Thymeleaf + HTMX (Camada de Apresentação — A criar):** dashboard interativo, filtros de máquinas órfãs/inativas e disparo manual de sincronizações via `ProducerTemplate`.

---

## Fluxo de Integração

> Fluxo-alvo planejado (ainda não implementado).

```mermaid
flowchart TD
    Trigger["Timer / Botão HTMX"] --> Multicast["Multicast Paralelo (Apache Camel)"]
    Multicast --> AD["Active Directory (LDAP)"]
    Multicast --> GLPI["GLPI (REST API)"]
    Multicast --> Mesh["MeshCentral (WebSocket)"]
    Multicast --> DNS["DNS (Lookup A / PTR)"]

    AD --> Normalize["Normalização para AssetSnapshot"]
    GLPI --> Normalize
    Mesh --> Normalize
    DNS --> Normalize

    Normalize --> Reconcile["direct:reconcile"]
    Reconcile --> Service["Spring Service (Reconciliação + Inatividade)"]
    Service --> DB[("PostgreSQL")]
    DB --> UI["Thymeleaf + HTMX"]
```

---

## Detalhamento dos Conectores (Rotas Camel)

Cada fonte externa é implementada como uma `RouteBuilder` isolada que publica objetos `AssetSnapshot` na rota interna `direct:reconcile`:

| Fonte | Componente Camel | Dados Coletados | Status |
| :--- | :--- | :--- | :--- |
| **Active Directory** | `camel-ldap` / `camel-spring-ldap` | `dNSHostName`, `operatingSystem`, `userAccountControl`, `lastLogonTimestamp` | A criar (Fase 1) |
| **DNS** | `camel-dns` / `dnsjava` | Resolução direta (`A`) e reversa (`PTR`) para detecção de registros órfãos | A criar (Fase 1) |
| **GLPI** | `camel-http` | REST API (`apirest.php`): entidade `Computer`, `last_inventory_update`, `date_mod` | A criar (Fase 1) |
| **MeshCentral** | `camel-vertx-websocket` | API JSON-over-WebSocket: status online/offline e último contato do agente | A criar (Fase 1) |
| **Antivírus (Fase 2)** | `RouteBuilder` dedicada | Plug-and-play publicando o mesmo `AssetSnapshot` em `direct:reconcile` | A criar (Fase 2) |

---

## Modelo de Dados Canônico & Reconciliação

### Entidades Sugeridas (A criar)
- [ ] **`Machine`**: registro unificado da máquina no parque (identificador canônico, hostname normalizado, status consolidado de atividade/inatividade, timestamps de primeira e última visualização).
- [ ] **`SourceRecord`**: presença da máquina em cada fonte (`AD`, `DNS`, `GLPI`, `MESHCENTRAL`, `ANTIVIRUS`), contendo `lastSeenAt`, status específico na fonte e o payload bruto armazenado em coluna `JSONB` no PostgreSQL.
- [ ] **`SyncRun`**: histórico de execuções das coletas (início, fim, quantidade de registros processados, falhas por fonte).

### Estratégia de Cruzamento (*Matching*)
1. **Chave Primária:** `hostname` normalizado (em maiúsculas e sem sufixo de domínio, ex.: `PC-FIN-01`).
2. **Chaves Secundárias (desempate e resolução de conflitos):** `FQDN`, `serialNumber` e `macAddress`.

---

## Classificação de Atividade / Inatividade & Divergências

> Regras de negócio planejadas para a camada de serviços (a criar).

### Faixas de Inatividade (Configuráveis)
- **Ativa:** vista recentemente dentro da janela operacional padrão.
- **Atenção (`> 30 dias`):** sem comunicação recente em uma ou mais fontes.
- **Inativa (`> 60 dias`):** candidata forte à revisão ou desativação.
- **Crítica / Limpeza (`> 90 dias`):** candidata à remoção do AD, DNS, GLPI e ferramentas de gestão.

### Matriz de Divergências (Exemplos)
- **No AD, fora do GLPI:** máquina ativa no domínio sem inventário cadastrado.
- **No DNS, fora do AD:** registro DNS possivelmente órfão.
- **Sem agente MeshCentral:** máquina presente no AD/GLPI sem cobertura de acesso remoto.
- **Desativada no AD, ativa no GLPI/MeshCentral:** divergência de ciclo de vida / descomissionamento incompleto.
- **DNS duplicado (mesmo IP):** computadores diferentes compartilhando o mesmo endereço IP em registros DNS.
- **DNS inalterado (`> 90 dias`):** registro DNS sem atualização há mais de 90 dias (limiar configurável).

---

## Roadmap de Implementação

- [x] **Documentação Inicial:** definição de escopo, stack e arquitetura (`README.md` e `docs/ARCHITECTURE.md`).
- [x] **Fase 0 — Bootstrap:** estrutura inicial com Java 21, Spring Boot 3.4, Apache Camel 4.9, PostgreSQL, Flyway, Docker Compose, Spring Security (seed `admin` + troca obrigatória de senha no 1º login) e Thymeleaf + HTMX + Tailwind.
- [ ] **Fase 1 — Core & Conectores:** implementação das rotas Camel (AD, DNS, GLPI, MeshCentral), motor de reconciliação, cálculo de inatividade e dashboard de divergências.
- [ ] **Fase 2 — Observabilidade:** instrumentação com OpenTelemetry e exposição de métricas de negócio para Prometheus/Grafana.
- [ ] **Fase 3 — Antivírus:** adição de novo conector `RouteBuilder` para validação de cobertura de segurança nos endpoints.