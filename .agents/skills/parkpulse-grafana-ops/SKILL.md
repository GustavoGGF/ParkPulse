---
name: parkpulse-grafana-ops
description: >-
  Read-only remote Grafana and Prometheus observability diagnostics over HTTPS
  API and SSH using environment variables only. Use when checking Grafana
  health, datasources, dashboards, Prometheus scrape targets, or
  grafana-server/prometheus systemd services and logs without hardcoding
  sensitive host, user, or credential values in a public repository.
---

# ParkPulse Grafana Ops Skill

## 1. Environment Variable Contract

| Variable | Required | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `GRAFANA_SSH_HOST` | Yes (SSH) | — | Remote host (hostname or IP) running Grafana & Prometheus |
| `GRAFANA_SSH_USER` | Yes (SSH) | — | SSH username |
| `GRAFANA_SSH_PORT` | No | `22` | SSH port |
| `GRAFANA_SSH_KEY_PATH` | No | — | Optional SSH private key path |
| `GRAFANA_URL` | Yes (API) | — | Base Grafana URL (e.g., `https://your-grafana-host`) |
| `GRAFANA_API_USER` | Yes (API) | — | Grafana API username for Basic Auth |
| `GRAFANA_API_PASSWORD` | Yes (API) | — | Grafana API password for Basic Auth |
| `GRAFANA_TLS_INSECURE` | No | `false` | Set `true` to allow self-signed TLS certs (`curl -k`) |
| `GRAFANA_DASHBOARD_UID` | No | `parkpulse-observability` | ParkPulse dashboard UID |
| `PROMETHEUS_LOCAL_URL` | No | `http://127.0.0.1:9090` | Local Prometheus URL queried over SSH |

## 2. Safe Environment Loading & Read-Only Diagnostics

Load `.env` without overriding already-exported shell variables, strip surrounding quotes, validate required values, and reject placeholders:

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

: "${GRAFANA_SSH_HOST:?Set GRAFANA_SSH_HOST in env or .env}"
: "${GRAFANA_SSH_USER:?Set GRAFANA_SSH_USER in env or .env}"
: "${GRAFANA_URL:?Set GRAFANA_URL in env or .env}"
: "${GRAFANA_API_USER:?Set GRAFANA_API_USER in env or .env}"
: "${GRAFANA_API_PASSWORD:?Set GRAFANA_API_PASSWORD in env or .env}"

if [[ "$GRAFANA_SSH_HOST" == "your-grafana-host" \
   || "$GRAFANA_SSH_USER" == "your-ssh-user" \
   || "$GRAFANA_URL" == "https://your-grafana-host" \
   || "$GRAFANA_API_USER" == "your-grafana-user" \
   || "$GRAFANA_API_PASSWORD" == "your-grafana-password" ]]; then
  echo "ERROR: Placeholder values detected. Set real Grafana env vars in shell or local .env." >&2
  exit 1
fi

CURL_OPTS=(-sS --connect-timeout 10)
if [ "${GRAFANA_TLS_INSECURE:-false}" = "true" ]; then
  CURL_OPTS+=(-k)
fi
DASH_UID="${GRAFANA_DASHBOARD_UID:-parkpulse-observability}"
PROM_URL="${PROMETHEUS_LOCAL_URL:-http://127.0.0.1:9090}"
SSH_PORT="${GRAFANA_SSH_PORT:-22}"
SSH_OPTS=(-o BatchMode=yes -o ConnectTimeout=10 -p "$SSH_PORT")
if [ -n "${GRAFANA_SSH_KEY_PATH:-}" ]; then
  SSH_OPTS+=(-i "$GRAFANA_SSH_KEY_PATH")
fi
```

### 2.1 Read-Only Grafana API Checks

```bash
curl "${CURL_OPTS[@]}" "${GRAFANA_URL}/api/health"
echo
curl "${CURL_OPTS[@]}" -u "${GRAFANA_API_USER}:${GRAFANA_API_PASSWORD}" "${GRAFANA_URL}/api/datasources"
echo
curl "${CURL_OPTS[@]}" -u "${GRAFANA_API_USER}:${GRAFANA_API_PASSWORD}" "${GRAFANA_URL}/api/dashboards/uid/${DASH_UID}"
echo
```

### 2.2 Read-Only SSH Service, Logs & Prometheus Target Checks

```bash
ssh "${SSH_OPTS[@]}" "${GRAFANA_SSH_USER}@${GRAFANA_SSH_HOST}" bash -s -- "$PROM_URL" <<'EOF'
set -euo pipefail
PROM_URL="$1"
echo "=== systemd ==="
systemctl is-active grafana-server prometheus || true
echo "=== prometheus health ==="
curl -sS "${PROM_URL}/-/healthy" || true
echo
echo "=== prometheus targets ==="
curl -sS "${PROM_URL}/api/v1/targets" || true
echo
echo "=== recent journald logs ==="
journalctl -u grafana-server -u prometheus -n 50 --no-pager || true
EOF
```

## 3. Diagnostic Report Template

```markdown
### Grafana & Prometheus Diagnostic Report
- **Grafana Health:** `<ok|error>` (version: `<version>`, db: `<ok|error>`)
- **Datasources:** `<name (type, url)>`
- **Dashboard (`<GRAFANA_DASHBOARD_UID>`):** `<found|missing>` (folder: `<folder>`, title: `<title>`)
- **Services:** `grafana-server=<active|inactive>` | `prometheus=<active|inactive>`
- **Prometheus Targets:** `<job/instance: up|down, lastError>`
- **Recent Log Highlights (Redacted):**
  - <key observations or "No errors observed in last 50 lines">
- **Next Steps:** <none required | recommended remediation awaiting user approval>
```

## 4. Public Repository Hygiene Checklist

1. Confirm `.env` is ignored by Git (`git check-ignore -v .env`).
2. Confirm `.env.example` contains only generic placeholders.
3. Confirm no real hostnames, usernames, IPs, passwords, or tokens appear in `.agents/`, `.env.example`, or any tracked file.
