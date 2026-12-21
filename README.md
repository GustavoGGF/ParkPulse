# ParkPulse

Plataforma de reconciliação de inventário de ativos de TI e higienização de parque tecnológico. O **ParkPulse** cruza informações de múltiplas fontes da infraestrutura para identificar máquinas órfãs, registros desatualizados, lacunas de integração e acompanhar o tempo de atividade e inatividade dos dispositivos.

## Estado Atual do Projeto

- **Versão atual:** `0.14.0-SNAPSHOT` (fonte única de verdade em `pom.xml`)
- **Fase atual:** Fase 1 (Core e Conectores) em andamento avançado — motor de reconciliação e todos os 4 conectores da Fase 1 implementados.
- **O que já está implementado:**
  - **Base e Segurança:** Spring Boot 3.4.2 (Java 21), PostgreSQL 16 + Flyway (`V1` a `V7`), Spring Security com seed automático do usuário `admin` (BCrypt) e troca obrigatória de senha no 1º acesso (`/login`, `/change-password`).
  - **Modelo Canônico e Reconciliação:** tabelas `machines`, `source_records` (`JSONB`) e `sync_runs`; contrato `AssetSnapshot`, `IdentityNormalizer`, `MachineMatcher`, `ReconciliationService`, `InactivityClassificationService` e `DivergenceDetectionService`.
  - **Conectores Apache Camel 4.9 + Orquestração:** `SyncOrchestratorRoute`, `SyncSourceRegistry`, `SyncDeadLetterProcessor` e conectores configuráveis dinamicamente via banco + teste de conexão na UI:
    - **Active Directory (LDAP)** (`/settings/ad`, `V3`)
    - **GLPI (API v1 e v2 / OAuth2)** (`/settings/glpi`, `V4`–`V5`)
    - **DNS (resolução A/PTR)** (`/settings/dns`, `V6`)
    - **MeshCentral (WebSocket)** (`/settings/meshcentral`, `V7`)
  - **Interface Web:** Thymeleaf + HTMX + Tailwind CSS com barra de navegação unificada, página inicial (`/`) e catálogo de conectores (`/settings/connectors`).
  - **Qualidade e Infraestrutura:** testes unitários, `@WebMvcTest`, Camel mock e integração com gate JaCoCo (`>= 80%` linha / `>= 75%` branch), `Dockerfile` multi-stage, `docker-compose.yml`, `Jenkinsfile`, `sonar-project.properties` e `deploy-portainer.sh`.
- **Próximas entregas:**
  - Dashboard completo de divergências e listagem interativa de ativos com filtros e disparo de sincronização (HTMX)
  - Conector de Antivírus (Fase 2)
  - Observabilidade (OpenTelemetry, Prometheus e Grafana)

> **Nota de governança:** `README.md` e `docs/ARCHITECTURE.md` são os guias definitivos do projeto e devem ser mantidos sincronizados com o código a cada entrega.

## Escopo

### Fase 1 (Core)
- [x] **Active Directory (AD):** leitura de objetos de computador, sistema operacional, status de conta e último logon (`lastLogonTimestamp`).
- [x] **GLPI:** consulta ao inventário de computadores (API v1 e v2 / OAuth2) e data da última atualização de agente/inventário.
- [x] **DNS:** validação de resolução direta (A) e reversa (PTR) para detectar registros órfãos ou inconsistentes.
- [x] **MeshCentral:** verificação de dispositivos gerenciados via WebSocket, status online/offline e último contato.
- [x] **Motor de Reconciliação:** normalização de identidade, cruzamento multi-fonte, classificação de inatividade e detecção de divergências.
- [ ] **Dashboard de Divergências (UI):** visualização consolidada, filtros por faixa de inatividade/fonte e sincronização sob demanda via HTMX.

### Fase 2 (Futuro)
- [ ] **Antivírus:** integração plug-and-play para verificar cobertura de proteção e saúde do endpoint no parque.
- [ ] **Observabilidade:** exportação de métricas e traces com OpenTelemetry, Prometheus e Grafana.

## Stack Tecnológica

- **Core & Integração:** Java 21 (LTS), Spring Boot 3.4.2, Apache Camel 4.9.0 (`camel-spring-boot-starter`, `camel-http`, `camel-dns`, `camel-vertx-websocket`)
- **Banco de Dados:** PostgreSQL 16 + Spring Data JPA + Flyway
- **Segurança & Frontend:** Spring Security + Thymeleaf + HTMX + Tailwind CSS
- **Qualidade & CI/CD:** JUnit 5, Spring Boot Test, Camel Test, JaCoCo, SonarQube, Jenkins, Docker / Docker Compose

## Como Executar

### Com Docker Compose
```bash
cp .env.example .env
docker build -t parkpulse:latest .
docker compose up -d
```
A aplicação ficará disponível em `http://localhost:8086` (credenciais iniciais padrão: `admin` / `admin`, com troca obrigatória no 1º login).

### Desenvolvimento e Testes (Maven)
```bash
# Executar suíte de testes
mvn test

# Build completo com verificação de cobertura JaCoCo (>= 80% linha / >= 75% branch)
mvn verify
```

## Estrutura do Projeto

```text
├── docs/                  # Especificação técnica e arquitetura
├── src/main/java/com/parkpulse/
│   ├── config/            # Configurações Spring e propriedades da aplicação
│   ├── domain/            # Entidades JPA e enums do modelo canônico
│   ├── integration/       # Conectores Apache Camel (ad, glpi, dns, meshcentral), normalização e orquestração
│   ├── repository/        # Repositórios Spring Data JPA
│   ├── security/          # Spring Security, UserDetails e fluxo de troca de senha
│   ├── service/           # Reconciliação, inatividade, divergências e configuração de conectores
│   └── web/               # Controllers Spring MVC / HTMX
├── src/main/resources/
│   ├── db/migration/      # Migrations Flyway (V1..V7)
│   └── templates/         # Layouts, fragmentos e páginas Thymeleaf
└── src/test/              # Testes unitários, @WebMvcTest, Camel e integração
```

## Documentação

- [Arquitetura e Especificação Técnica](docs/ARCHITECTURE.md)
- [Histórico de Mudanças](CHANGELOG.md)
- [Hierarquia de Instruções para Agentes](AGENTS.md)