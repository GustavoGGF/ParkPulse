# ParkPulse

Plataforma de reconciliação de inventário de ativos de TI e higienização de parque tecnológico. O **ParkPulse** cruza informações de múltiplas fontes da infraestrutura para identificar máquinas órfãs, registros desatualizados, lacunas de integração e acompanhar o tempo de atividade e inatividade dos dispositivos.

## Estado Atual do Projeto

- **Fase atual:** Fase 0 — Bootstrap concluída (estrutura base + Docker Compose + autenticação com troca obrigatória de senha no 1º login).
- **O que existe hoje:**
  - Estrutura Maven (Java 21 / Spring Boot 3.4 / Apache Camel 4.9 / PostgreSQL + Flyway / Spring Security / Thymeleaf + HTMX + Tailwind CSS)
  - `Dockerfile` multi-stage e `docker-compose.yml` (PostgreSQL 16 + aplicação ParkPulse)
  - Migration Flyway `V1__create_users_table.sql`, seed automático do usuário `admin` (senha inicial `admin`, BCrypt) e fluxo obrigatório de troca de senha no 1º acesso (`/login`, `/change-password`, `/`)
  - Suíte de testes unitários, `@WebMvcTest` e integração (`AuthenticationFlowIntegrationTest`) com JaCoCo configurado (`>= 80%` linha / `>= 75%` branch)
  - `README.md`, `docs/ARCHITECTURE.md`, `AGENTS.md` e estrutura de agentes em `.agents/`
- **O que ainda será criado:**
  - Conectores Apache Camel (AD, DNS, GLPI, MeshCentral e, futuramente, Antivírus)
  - Motor de reconciliação e cálculo de inatividade
  - Dashboard completo de divergências (HTMX)
  - Observabilidade (OpenTelemetry, Prometheus e Grafana)

> **Nota de governança:** `README.md` e `docs/ARCHITECTURE.md` são os guias definitivos do projeto e devem ser atualizados conforme cada entrega for implementada.

## Escopo

### Fase 1 (Core — A criar)
- [ ] **DNS:** validação de resolução direta (A) e reversa (PTR) para detectar registros órfãos ou inconsistentes.
- [ ] **Active Directory (AD):** leitura de objetos de computador, sistema operacional, status de conta e último logon (`lastLogonTimestamp`).
- [ ] **GLPI:** consulta ao inventário de computadores e data da última atualização de agente/inventário.
- [ ] **MeshCentral:** verificação de dispositivos gerenciados, status online/offline e último contato via agente.

### Fase 2 (Futuro — A criar)
- [ ] **Antivírus:** integração plug-and-play para verificar cobertura de proteção e saúde do endpoint no parque.

## Stack Tecnológica (Planejada)

> A ser inicializada na **Fase 0 — Bootstrap**.

- **Core & Integração:** Java 21 (LTS), Spring Boot 3.x, Apache Camel 4.x (`camel-spring-boot-starter`)
- **Banco de Dados:** PostgreSQL + Spring Data JPA + Flyway
- **Frontend:** Thymeleaf + HTMX + Tailwind CSS
- **Infraestrutura & Observabilidade:** Docker / Docker Compose, OpenTelemetry, Prometheus & Grafana

## Documentação

- [Arquitetura e Especificação Técnica](docs/ARCHITECTURE.md) — **Disponível**
