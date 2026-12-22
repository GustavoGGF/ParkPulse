---
name: parkpulse-runtime-ops
description: >-
  Read-only remote ParkPulse runtime application logs and PostgreSQL database
  diagnostics over SSH using environment variables only. Use when checking
  ParkPulse container status, health, recent application logs, or read-only
  SQL queries (such as sync_runs, machines, or source_records) without
  hardcoding sensitive host, user, or credential values in a public repository.
---

# ParkPulse Runtime Ops Skill

## 1. Environment Variable Contract

| Variable | Required | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `PARKPULSE_SSH_HOST` | Yes | — | Remote Docker host (hostname or IP) |
| `PARKPULSE_SSH_USER` | Yes | — | SSH username |
| `PARKPULSE_SSH_PORT` | No | `22` | SSH port |
| `PARKPULSE_SSH_KEY_PATH` | No | — | Optional SSH private key path |
| `PARKPULSE_APP_CONTAINER` | No | `parkpulse_app` | Target app container name or prefix (supports Docker Swarm task names) |
| `PARKPULSE_DB_CONTAINER` | No | `parkpulse_postgres` | Target PostgreSQL container name or prefix (supports Docker Swarm task names) |
| `PARKPULSE_DB_NAME` | No | `parkpulse` | PostgreSQL database name |
| `PARKPULSE_DB_USER` | No | `parkpulse` | PostgreSQL username |

## 2. Safe Environment Loading & Read-Only SSH Diagnostics

Load `.env` without overriding already-exported shell variables, validate required values, resolve Swarm/plain container names dynamically, and run read-only diagnostics:

```bash
set -euo pipefail

# Load local gitignored .env only for variables not already set in the shell
if [ -f .env ]; then
  while IFS='=' read -r key val; do
    [[ -z "$key" || "$key" =~ ^[[:space:]]*# ]] && continue
    key="${key%%[[:space:]]*}"
    val="${val%\"}" ; val="${val#\"}"
    val="${val%\'}" ; val="${val#\'}"
    if [ -z "${!key:-}" ]; then
      export "$key=$val"
    fi
  done < .env
fi

: "${PARKPULSE_SSH_HOST:?Set PARKPULSE_SSH_HOST in env or .env}"
: "${PARKPULSE_SSH_USER:?Set PARKPULSE_SSH_USER in env or .env}"

if [[ "$PARKPULSE_SSH_HOST" == "your-parkpulse-host" || "$PARKPULSE_SSH_USER" == "your-ssh-user" ]]; then
  echo "ERROR: Placeholder values detected. Set real PARKPULSE_SSH_HOST and PARKPULSE_SSH_USER in env or local .env." >&2
  exit 1
fi

SSH_PORT="${PARKPULSE_SSH_PORT:-22}"
APP_FILTER="${PARKPULSE_APP_CONTAINER:-parkpulse_app}"
DB_FILTER="${PARKPULSE_DB_CONTAINER:-parkpulse_postgres}"
DB_NAME="${PARKPULSE_DB_NAME:-parkpulse}"
DB_USER="${PARKPULSE_DB_USER:-parkpulse}"
SSH_OPTS=(-o BatchMode=yes -o ConnectTimeout=10 -p "$SSH_PORT")
if [ -n "${PARKPULSE_SSH_KEY_PATH:-}" ]; then
  SSH_OPTS+=(-i "$PARKPULSE_SSH_KEY_PATH")
fi
```

### 2.1 Container Status, Health & Resources

```bash
ssh "${SSH_OPTS[@]}" "${PARKPULSE_SSH_USER}@${PARKPULSE_SSH_HOST}" bash -s -- "$APP_FILTER" "$DB_FILTER" <<'EOF'
set -euo pipefail
APP_FILTER="$1"
DB_FILTER="$2"
docker ps -a --filter "name=${APP_FILTER}" --filter "name=${DB_FILTER}" --format "table {{.Names}}\t{{.Status}}\t{{.Image}}\t{{.Ports}}"
for prefix in "$APP_FILTER" "$DB_FILTER"; do
  CONTAINER="$(docker ps --filter "name=${prefix}" --format '{{.Names}}' | head -n 1)"
  if [ -n "$CONTAINER" ]; then
    docker inspect --format '{{.Name}} state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} restarts={{.RestartCount}} started={{.State.StartedAt}}' "$CONTAINER"
    docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}" "$CONTAINER"
  else
    echo "WARN: No running container matched filter: ${prefix}"
  fi
done
EOF
```

### 2.2 Bounded Application Logs

```bash
ssh "${SSH_OPTS[@]}" "${PARKPULSE_SSH_USER}@${PARKPULSE_SSH_HOST}" bash -s -- "$APP_FILTER" 100 <<'EOF'
set -euo pipefail
APP_FILTER="$1"
TAIL_LINES="$2"
APP_CONTAINER="$(docker ps --filter "name=${APP_FILTER}" --format '{{.Names}}' | head -n 1)"
: "${APP_CONTAINER:?No running app container matched ${APP_FILTER}}"
docker logs --tail "$TAIL_LINES" "$APP_CONTAINER" 2>&1
EOF
```

### 2.3 Read-Only PostgreSQL Queries (`SELECT` Only)

Strictly execute read-only `SELECT` (or `\d` schema inspection) statements. Never execute `INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, `TRUNCATE`, or DDL/DML mutations.

```bash
ssh "${SSH_OPTS[@]}" "${PARKPULSE_SSH_USER}@${PARKPULSE_SSH_HOST}" bash -s -- "$DB_FILTER" "$DB_USER" "$DB_NAME" <<'EOF'
set -euo pipefail
DB_FILTER="$1"
DB_USER="$2"
DB_NAME="$3"
DB_CONTAINER="$(docker ps --filter "name=${DB_FILTER}" --format '{{.Names}}' | head -n 1)"
: "${DB_CONTAINER:?No running DB container matched ${DB_FILTER}}"
docker exec -i "$DB_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 -c "SELECT * FROM sync_runs ORDER BY started_at DESC LIMIT 15;"
EOF
```

## 3. Diagnostic Report Template

```markdown
### ParkPulse Runtime Diagnostic Report
- **App Container:** `<resolved app container>` (`<state>` / `<health>`, started: `<timestamp>`)
- **DB Container:** `<resolved db container>` (`<state>` / `<health>`, started: `<timestamp>`)
- **Recent Log Highlights (Redacted):**
  - <key observations or "No errors observed in last N lines">
- **Read-Only DB Findings:**
  - <summarized SELECT query results, e.g., latest `sync_runs`>
- **Next Steps:** <none required | recommended remediation awaiting user approval>
```

## 4. Public Repository Hygiene Checklist

1. Confirm `.env` is ignored by Git (`git check-ignore -v .env`).
2. Confirm `.env.example` contains only generic placeholders.
3. Confirm no real hostnames, usernames, IPs, or credentials appear in `.agents/`, `.env.example`, or any tracked file.
