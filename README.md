<div align="center">

<img src="src/main/resources/static/images/parkpulse-logo-banner.svg" alt="ParkPulse" width="280"/>

**Visibilidade unificada e higienização contínua do seu parque tecnológico.**

Plataforma de reconciliação de inventário de ativos de TI que cruza dados de **Active Directory**, **GLPI**, **DNS** e **MeshCentral** para revelar máquinas órfãs, registros desatualizados, lacunas de cobertura e dispositivos inativos — tudo em um único painel.

![Versão](https://img.shields.io/badge/versão-1.14.11-0f766e?style=for-the-badge)
![Java 21](https://img.shields.io/badge/Java-21-ed8b00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2.1-6db33f?style=for-the-badge&logo=springboot&logoColor=white)
![Apache Camel 4.24](https://img.shields.io/badge/Apache%20Camel-4.24.0-f26522?style=for-the-badge)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-336791?style=for-the-badge&logo=postgresql&logoColor=white)
![Licença](https://img.shields.io/badge/Licença-Proprietária%20(Não%20Comercial)-b91c1c?style=for-the-badge)

[Problema](#-qual-problema-o-parkpulse-resolve) •
[Como Funciona](#-como-funciona) •
[Recursos](#-principais-recursos) •
[Como Usar](#-como-executar-e-usar) •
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
    DNS["DNS (DNS Manager / WinRM HTTPS + PTR)"] --> Camel
    Mesh["MeshCentral (WebSocket)"] --> Camel

    Camel --> Engine["Motor de Reconciliação, Inatividade e Divergências"]
    Engine --> DB[("PostgreSQL 16")]
    DB --> UI["Painel Web (Thymeleaf + HTMX)"]
```

---

## ✨ Principais Recursos

- **Conectores configuráveis pela interface web (`/settings/connectors`):**
  - **Active Directory (LDAP)**, **GLPI (API v1 e v2 / OAuth2)**, **DNS (DNS Manager via WinRM HTTPS + PTR)** e **MeshCentral (WebSocket)**.
  - **Conectores Customizados (`/settings/connectors/custom`):** crie integrações **REST (JSON)**, **LDAP genérico**, **SQL somente leitura** (PostgreSQL, MySQL/MariaDB, SQL Server) e **WebSocket**, com 9 modos de autenticação (`NONE`, `BASIC`, `BEARER_TOKEN`, `API_KEY`, `OAUTH2_CLIENT_CREDENTIALS`, `OAUTH2_PASSWORD`, `SESSION_LOGIN`, `SIMPLE_BIND`, `WS_AUTH_MESSAGE`), mapeamento configurável para `AssetSnapshot`, regras próprias de divergência e teste/pré-visualização em 1 clique.
  - Teste de conectividade em **1 clique** diretamente na tela e credenciais armazenadas com criptografia (`SecretCipherService`).
- **Motor de reconciliação com 12 tipos de divergência (Active Directory como conector principal):**
  - `IN_AD_MISSING_GLPI` — ativa no AD, ausente no GLPI.
  - `IN_DNS_MISSING_AD` — registro no DNS sem máquina correspondente no AD.
  - `IN_GLPI_MISSING_AD` — máquina no GLPI sem correspondência no AD.
  - `IN_MESHCENTRAL_MISSING_AD` — dispositivo no MeshCentral sem correspondência no AD.
  - `MISSING_MESHCENTRAL_AGENT` — presente no AD/GLPI sem agente MeshCentral.
  - `MISSING_DNS` — ativa em outra fonte (AD, GLPI ou MeshCentral) sem registro DNS efetivo.
  - `DISABLED_IN_AD_ACTIVE_IN_OTHER` — desativada no AD, mas ainda ativa no GLPI ou MeshCentral.
  - `DNS_DUPLICATE_IP` — computadores diferentes compartilhando o mesmo endereço IP no DNS.
  - `DNS_STALE` — registro DNS sem alteração há mais de 90 dias (limiar configurável).
  - `MISSING_IN_CUSTOM_CONNECTOR` — ativa no AD e ausente em conector customizado que exige presença.
  - `IN_CUSTOM_CONNECTOR_MISSING_AD` — presente em conector customizado e ausente no AD.
  - `DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR` — desativada no AD, mas ainda ativa em conector customizado.
- **Classificação de inatividade configurável:**
  - Faixas **Ativa**, **Atenção (`> 30 dias`)**, **Inativa (`> 60 dias`)** e **Crítica (`> 90 dias`)**.
- **Interface web reativa (HTMX + Tailwind CSS):**
  - **Dashboard de KPIs (`/`)** com resumo consolidado do parque e última sincronização.
  - **Tabela de divergências (`/divergences`)** com filtros por faixa, tipo, fonte e hostname + paginação dinâmica e **barra global de ações de remediação para `ADMIN`** (iniciando pela resolução de IPs duplicados no DNS via WinRM).
  - **Detalhe por máquina (`/machines/{id}`)** comparando todas as fontes lado a lado, com verificação DNS sob demanda e link direto para abrir a máquina no GLPI (`Abrir no GLPI`).
  - **Central de sincronização (`/sync`)** com disparo manual assíncrono, agendamento opcional e histórico de execuções.
- **Segurança pronta para uso:**
  - Autenticação Spring Security com perfis `ADMIN` e `VIEWER`, senhas em BCrypt e **troca obrigatória de senha no 1º acesso**.

---

## 🚀 Como Executar e Usar

### 1. Subir com Docker Compose / Swarm (Nginx Blue/Green)

```bash
cp .env.example .env
docker build -t parkpulse:latest .
docker build -t parkpulse-nginx:latest -f infra/nginx/Dockerfile infra/nginx
docker compose up -d
```

A aplicação ficará disponível em **`http://localhost:8086`** (e **`https://localhost:8443`** quando o certificado TLS estiver montado), servida pelo proxy reverso **Nginx** (`parkpulse-nginx:latest`), que alterna o tráfego entre `app-blue` e `app-green` com zero-downtime durante os deploys automáticos via **Jenkins** (Docker Swarm).

> **HTTPS/TLS opcional via interface:** acesse **Configurações → SSL / TLS (`/settings/tls`)** para habilitar HTTPS, importar o certificado (`.crt`/`.pem`) e a chave privada (`.key`/`.pem`) e ativar o redirecionamento HTTP → HTTPS. Os arquivos são exportados para o volume compartilhado `parkpulse-tls` (`PARKPULSE_TLS_EXPORT_DIR=/etc/parkpulse/tls`), e o Nginx recarrega automaticamente. Sem certificado habilitado, o Nginx opera normalmente em HTTP.

### 2. Primeiros Passos na Aplicação

1. **Acesse e troque a senha:** entre com `admin` / `admin` e defina sua nova senha obrigatória na tela `/change-password`.
2. **Configure os conectores:** vá em **Configurações → Conectores** (`/settings/connectors`), preencha os dados de AD, GLPI, DNS e/ou MeshCentral e use o botão de **teste de conexão**.
3. **Execute a primeira sincronização:** acesse **Sincronização** (`/sync`) e dispare a coleta manual (o histórico é atualizado automaticamente).
4. **Analise o parque:** acompanhe os KPIs no **Dashboard** (`/`), filtre pendências em **Divergências** (`/divergences`) e clique em qualquer máquina (`/machines/{id}`) para inspecionar os dados de cada fonte.

### 3. Pré-requisitos DNS Manager via WinRM HTTPS (porta 5986)

- **Servidor:** informe o **FQDN** do Domain Controller (conforme o `CN` do certificado TLS), e não o endereço IP. Se o container não resolver esse nome pelo DNS interno, descomente `extra_hosts` no `docker-compose.yml`.
- **Credenciais:** use o formato `DOMINIO\usuario` (ou `usuario@dominio`) com permissão em **Remote Management Users** (WinRM) e **DnsAdmins** (leitura DNS) no DC.
- **Certificado autoassinado / CA interna:** o cliente WinRM nativo (`WinRmSoapClient` sobre Apache HttpClient 5) valida o HTTPS contra o truststore da JVM. Basta salvar o arquivo `.crt` (ou `.pem`) do servidor/CA em `./certs/`, descomentar o volume `- ./certs:/app/certs:ro` no `docker-compose.yml` e reiniciar o container — o `docker-entrypoint.sh` importa automaticamente os certificados ao iniciar.

### 4. Observabilidade (Prometheus + Grafana Remoto)

O ParkPulse expõe métricas de infraestrutura (JVM, HTTP, HikariCP) e de negócio via Spring Boot Actuator + Micrometer:

- **`/actuator/health`** e **`/actuator/info`**: públicos para healthchecks (`show-details: when_authorized`).
- **`/actuator/prometheus`**: protegido por **Bearer Token** (`PARKPULSE_PROMETHEUS_SCRAPE_TOKEN`) ou perfil `ADMIN` (ou liberado em rede privada isolada via `PARKPULSE_PROMETHEUS_PUBLIC=true`).
- **Prometheus remoto:** adicione o job de [`monitoring/prometheus/parkpulse-scrape.yml`](monitoring/prometheus/parkpulse-scrape.yml) ao `prometheus.yml` do servidor remoto.
- **Grafana remoto:** importe [`monitoring/grafana/parkpulse-dashboard.json`](monitoring/grafana/parkpulse-dashboard.json) selecionando o datasource Prometheus.

### 5. Desenvolvimento e Testes (Maven)

```bash
# Executar suíte de testes
mvn test

# Build completo com validação de cobertura JaCoCo (>= 80% linha / >= 75% branch)
mvn verify
```

---

## Stack Tecnológica

| Camada | Tecnologias |
| :--- | :--- |
| **Core & Integração** | Java 21 (LTS), Spring Boot 4.2.1, Apache Camel 4.24.0 (`camel-spring-boot-starter`, `camel-http`, `camel-dns`, `camel-vertx-websocket`), Apache HttpClient 5.6.6 (`WinRmSoapClient` nativo) |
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
