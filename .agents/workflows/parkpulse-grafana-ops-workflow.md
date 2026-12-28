# Workflow: `parkpulse-grafana-ops-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-grafana-ops.md`. Execute these steps in order whenever inspecting remote Grafana or Prometheus observability state.

## Step 1 — Load Skill & Validate Environment
1. Load `.agents/skills/parkpulse-grafana-ops/SKILL.md` for the environment variable contract, safe `.env` loader, read-only `curl`/`ssh` command templates, and report format.
2. Resolve `GRAFANA_SSH_HOST`, `GRAFANA_SSH_USER`, `GRAFANA_SSH_PORT` (default `22`), `GRAFANA_SSH_KEY_PATH` (optional), `GRAFANA_URL`, `GRAFANA_API_USER`, `GRAFANA_API_PASSWORD`, `GRAFANA_TLS_INSECURE` (default `false`), `GRAFANA_DASHBOARD_UID` (default `parkpulse-observability`), and `PROMETHEUS_LOCAL_URL` (default `http://127.0.0.1:9090`) from process environment variables first, falling back to the local gitignored `.env` file.
3. **Fail fast:** If any required variable is unset, empty, or a placeholder value, stop immediately and instruct the user to configure it in their shell environment or local `.env`.

## Step 2 — Read-Only Grafana API Checks
1. Use `curl -sS` with Basic Auth (`-u "${GRAFANA_API_USER}:${GRAFANA_API_PASSWORD}"`), adding `-k` only when `GRAFANA_TLS_INSECURE=true`.
2. Query only read-only endpoints:
   - `GET ${GRAFANA_URL}/api/health`
   - `GET ${GRAFANA_URL}/api/datasources`
   - `GET ${GRAFANA_URL}/api/dashboards/uid/${GRAFANA_DASHBOARD_UID}`
3. Never send `POST`, `PUT`, `PATCH`, or `DELETE` requests. Redact any credentials or tokens from output.

## Step 3 — Non-Interactive SSH Service & Prometheus Checks
1. Run a read-only SSH command using `-o BatchMode=yes -o ConnectTimeout=10` (plus `-p "${GRAFANA_SSH_PORT:-22}"` and optional `-i "$GRAFANA_SSH_KEY_PATH"`).
2. Check systemd service state and bounded logs:
   - `systemctl is-active grafana-server prometheus`
   - `systemctl status grafana-server prometheus --no-pager -l`
   - `journalctl -u grafana-server -u prometheus -n 50 --no-pager`
3. Query local Prometheus read-only endpoints on the remote host:
   - `curl -sS "${PROMETHEUS_LOCAL_URL}/-/healthy"`
   - `curl -sS "${PROMETHEUS_LOCAL_URL}/api/v1/targets"`
4. If SSH fails (timeout, host key, or permission denied), stop and report the exact SSH error without retrying destructively.

## Step 4 — Redacted Diagnostic Report
1. Present the findings using the **Diagnostic Report Template** from `SKILL.md`.
2. Confirm no sensitive host, user, password, or token values were written to any tracked repository file.
3. If remediation (service restart, scrape config fix, dashboard update) is needed, state the recommended action and wait for explicit user approval.
