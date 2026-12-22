<div align="center">

# ParkPulse

**Visibilidade unificada e higienização contínua do seu parque tecnológico.**

Plataforma de reconciliação de inventário de ativos de TI que cruza dados de **Active Directory**, **GLPI**, **DNS** e **MeshCentral** para revelar máquinas órfãs, registros desatualizados, lacunas de cobertura e dispositivos inativos — tudo em um único painel.

![Versão](https://img.shields.io/badge/versão-1.1.1-0f766e?style=for-the-badge)
![Java 21](https://img.shields.io/badge/Java-21-ed8b00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5.16-6db33f?style=for-the-badge&logo=springboot&logoColor=white)
![Apache Camel 4.14](https://img.shields.io/badge/Apache%20Camel-4.14.9-f26522?style=for-the-badge)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-336791?style=for-the-badge&logo=postgresql&logoColor=white)
![Licença](https://img.shields.io/badge/Licença-Proprietária%20(Não%20Comercial)-b91c1c?style=for-the-badge)

[Problema](#-qual-problema-o-parkpulse-resolve) •
[Como Funciona](#-como-funciona) •
[Recursos](#-principais-recursos) •
[Como Usar](#-como-executar-e-usar) •
[Estado Atual](#-estado-atual-do-projeto) •
[Documentação](#-documentação) •
[Licença](#-licença)

</div>

---

## 🎯 Qual Problema o ParkPulse Resolve?

Em parques de TI que crescem rapidamente, o inventário fica espalhado em ferramentas diferentes que raramente concordam entre si. O resultado são **horas perdidas em planilhas**, riscos de segurança e decisões baseadas em dados desatualizados.

| Sem o ParkPulse | Com o ParkPulse |
| :--- | :--- |
| Máquinas ativas no **AD** sem cadastro no **GLPI**. | Detecção automática de ativos sem inventário (`IN_AD_MISSING_GLPI`). |
| Registros **DNS** órfãos, antigos ou com IPs duplicados. | Identificação de registros sem máquina no AD, obsoletos (`> 90 dias`) ou conflitantes. |
| Estações sem agente de acesso remoto (**MeshCentral**). | Visão imediata das lacunas de cobertura operacional. |
| Computadores desativados no AD, mas ainda ativos em outras ferramentas. | Alerta claro de descomissionamento incompleto. |
| Auditorias manuais e pontuais em planilhas. | Reconciliação contínua, centralizada e auditável via painel web. |

---

## ⚙️ Como Funciona

O ParkPulse coleta os dados de cada fonte de forma isolada, normaliza as identidades para um modelo canônico (`AssetSnapshot`), executa o cruzamento entre fontes e entrega uma visão consolidada de atividade, inatividade e divergências.

```mermaid
flowchart LR
    AD["Active Directory (LDAP)"] --> Camel["Apache Camel (Coleta e Normalização)"]
    GLPI["GLPI (REST API v1/v2)"] --> Camel
    DNS["DNS (Lookup A / PTR)"] --> Camel
    Mesh["MeshCentral (WebSocket)"] --> Camel

    Camel --> Engine["Motor de Reconciliação, Inatividade e Divergências"]
    Engine --> DB[("PostgreSQL 16")]
    DB --> UI["Painel Web (Thymeleaf + HTMX)"]
```

---

## ✨ Principais Recursos

- **Conectores configuráveis pela interface web (`/settings/connectors`):**
  - **Active Directory (LDAP)**, **GLPI (API v1 e v2 / OAuth2)**, **DNS (A/PTR)** e **MeshCentral (WebSocket)**.
  - Teste de conectividade em **1 clique** diretamente na tela e credenciais armazenadas com criptografia (`SecretCipherService`).
- **Motor de reconciliação com 8 tipos de divergência (Active Directory como conector principal):**
  - `IN_AD_MISSING_GLPI` — ativa no AD, ausente no GLPI.
  - `IN_DNS_MISSING_AD` — registro no DNS sem máquina correspondente no AD.
  - `IN_GLPI_MISSING_AD` — máquina no GLPI sem correspondência no AD.
  - `IN_MESHCENTRAL_MISSING_AD` — dispositivo no MeshCentral sem correspondência no AD.
  - `MISSING_MESHCENTRAL_AGENT` — presente no AD/GLPI sem agente MeshCentral.
  - `DISABLED_IN_AD_ACTIVE_IN_OTHER` — desativada no AD, mas ainda ativa no GLPI ou MeshCentral.
  - `DNS_DUPLICATE_IP` — computadores diferentes compartilhando o mesmo endereço IP no DNS.
  - `DNS_STALE` — registro DNS sem alteração há mais de 90 dias (limiar configurável).
- **Classificação de inatividade configurável:**
  - Faixas **Ativa**, **Atenção (`> 30 dias`)**, **Inativa (`> 60 dias`)** e **Crítica (`> 90 dias`)**.
- **Interface web reativa (HTMX + Tailwind CSS):**
  - **Dashboard de KPIs (`/`)** com resumo consolidado do parque e última sincronização.
  - **Tabela de divergências (`/divergences`)** com filtros por faixa, tipo, fonte e hostname + paginação dinâmica.
  - **Detalhe por máquina (`/machines/{id}`)** comparando todas as fontes lado a lado, com verificação DNS sob demanda e link direto para abrir a máquina no GLPI (`Abrir no GLPI`).
  - **Central de sincronização (`/sync`)** com disparo manual assíncrono, agendamento opcional e histórico de execuções.
- **Segurança pronta para uso:**
  - Autenticação Spring Security com perfis `ADMIN` e `VIEWER`, senhas em BCrypt e **troca obrigatória de senha no 1º acesso**.

---

## 🚀 Como Executar e Usar

### 1. Subir com Docker Compose

```bash
cp .env.example .env
docker build -t parkpulse:latest .
docker compose up -d
```

A aplicação ficará disponível em **`http://localhost:8086`**.

### 2. Primeiros Passos na Aplicação

1. **Acesse e troque a senha:** entre com `admin` / `admin` e defina sua nova senha obrigatória na tela `/change-password`.
2. **Configure os conectores:** vá em **Configurações → Conectores** (`/settings/connectors`), preencha os dados de AD, GLPI, DNS e/ou MeshCentral e use o botão de **teste de conexão**.
3. **Execute a primeira sincronização:** acesse **Sincronização** (`/sync`) e dispare a coleta manual (o histórico é atualizado automaticamente).
4. **Analise o parque:** acompanhe os KPIs no **Dashboard** (`/`), filtre pendências em **Divergências** (`/divergences`) e clique em qualquer máquina (`/machines/{id}`) para inspecionar os dados de cada fonte.

### 3. Desenvolvimento e Testes (Maven)

```bash
# Executar suíte de testes
mvn test

# Build completo com validação de cobertura JaCoCo (>= 80% linha / >= 75% branch)
mvn verify
```

---

## Estado Atual do Projeto

- **Versão atual:** `1.1.1` (fonte única de verdade em `pom.xml`)
- **Fase atual:** **Fase 1 (Core, Conectores e UI Web) implementada.**
- **O que já está entregue:**
  - Base Spring Boot 3.5.16 (Java 21), PostgreSQL 16 + Flyway (`V1`–`V7`), Spring Security (`ADMIN` / `VIEWER`), troca obrigatória de senha no 1º acesso e criptografia de credenciais.
  - Modelo canônico (`machines`, `source_records`, `sync_runs`), `AssetSnapshot`, `IdentityNormalizer`, motor de reconciliação, classificação de inatividade e detecção dos 6 tipos de divergência.
  - Todos os 4 conectores da Fase 1 com configuração pela UI e teste de conexão: **Active Directory (LDAP)**, **GLPI (v1 e v2 / OAuth2)**, **DNS (A/PTR)** e **MeshCentral (WebSocket)**.
  - Painel web completo em Thymeleaf + HTMX + Tailwind: Dashboard (`/`), Divergências (`/divergences`), Detalhe de Máquina (`/machines/{id}`), Sincronização (`/sync`) e Configurações (`/settings/connectors`).
  - Qualidade e CI/CD: testes unitários, `@WebMvcTest`, Camel mock e integração com gate JaCoCo (`>= 80%` linha / `>= 75%` branch), `Dockerfile`, `docker-compose.yml`, `Jenkinsfile`, `sonar-project.properties` e `deploy-portainer.sh`.

> **Nota de governança:** `README.md` e `docs/README.md` são os guias definitivos do projeto e devem ser mantidos sincronizados com o código a cada entrega.

---

## Escopo

### Fase 1 (Core)
- [x] **Active Directory (AD):** leitura de objetos de computador, sistema operacional, status de conta e último logon (`lastLogonTimestamp`).
- [x] **GLPI:** consulta ao inventário de computadores (API v1 e v2 / OAuth2) e data da última atualização de agente/inventário.
- [x] **DNS:** validação de resolução direta (A) e reversa (PTR) para detectar registros órfãos, duplicados ou obsoletos.
- [x] **MeshCentral:** verificação de dispositivos gerenciados via WebSocket, status online/offline e último contato.
- [x] **Motor de Reconciliação:** normalização de identidade, cruzamento multi-fonte, classificação de inatividade e detecção de divergências.
- [x] **Dashboard de Divergências (UI):** KPIs consolidados, filtros por faixa/tipo/fonte/hostname, detalhe por máquina e sincronização via HTMX.

### Fase 2 (Futuro)
- [ ] **Antivírus:** integração plug-and-play para verificar cobertura de proteção e saúde do endpoint no parque.
- [ ] **Observabilidade:** exportação de métricas e traces com OpenTelemetry, Prometheus e Grafana.

---

## Stack Tecnológica

| Camada | Tecnologias |
| :--- | :--- |
| **Core & Integração** | Java 21 (LTS), Spring Boot 3.5.16, Apache Camel 4.14.9 (`camel-spring-boot-starter`, `camel-http`, `camel-dns`, `camel-vertx-websocket`) |
| **Banco de Dados** | PostgreSQL 16, Spring Data JPA, Flyway (`V1`–`V7`) |
| **Segurança & UI** | Spring Security, Thymeleaf, HTMX, Tailwind CSS |
| **Qualidade & CI/CD** | JUnit 5, Spring Boot Test, `@WebMvcTest`, Camel Test, JaCoCo, SonarQube, Jenkins, Docker / Docker Compose |

---

## Documentação

| Documento | Finalidade |
| :--- | :--- |
| [Referência Técnica (`docs/README.md`)](docs/README.md) | Catálogo técnico do que já existe: URLs, entradas/formulários, retornos/HTMX, rotas Camel, `AssetSnapshot`, schema Flyway e variáveis de ambiente. |
| [Histórico de Mudanças (`CHANGELOG.md`)](CHANGELOG.md) | Registro de versões e entregas. |
| [Instruções para Agentes (`AGENTS.md`)](AGENTS.md) | Hierarquia de governança e fontes de verdade para agentes de IA. |

---

## Licença

**Software Proprietário — Uso Não Comercial**

Este software é **proprietário** e todos os direitos são reservados ao autor.

- **Permitido:** utilizar o software para fins pessoais, educacionais ou operacionais internos sem finalidade comercial.
- **Não permitido:** comercializar, revender, sublicenciar, alugar, redistribuir mediante cobrança ou explorar comercialmente o software (ou obras derivadas dele) sem autorização prévia e expressa por escrito do autor.
