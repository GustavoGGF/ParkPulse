# Workflow: `parkpulse-runtime-ops-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-runtime-ops.md`. Execute these steps in order whenever inspecting remote ParkPulse application logs or PostgreSQL data over SSH.

## Step 1 — Load Skill & Validate Environment
1. Load `.agents/skills/parkpulse-runtime-ops/SKILL.md` for the environment variable contract, safe SSH/psql command templates, and report format.
2. Resolve `PARKPULSE_SSH_HOST`, `PARKPULSE_SSH_USER`, `PARKPULSE_SSH_PORT` (default `22`), `PARKPULSE_SSH_KEY_PATH` (optional), `PARKPULSE_APP_CONTAINER` (default `parkpulse_app`), `PARKPULSE_DB_CONTAINER` (default `parkpulse_postgres`), `PARKPULSE_DB_NAME` (default `parkpulse`), and `PARKPULSE_DB_USER` (default `parkpulse`) from process environment variables first, falling back to the local gitignored `.env` file.
3. **Fail fast:** If `PARKPULSE_SSH_HOST` or `PARKPULSE_SSH_USER` is unset, empty, or a placeholder value, stop immediately and instruct the user to configure them in their shell environment or local `.env`.

## Step 2 — Non-Interactive SSH & Container Discovery
1. Run a read-only SSH command using `-o BatchMode=yes -o ConnectTimeout=10` (plus `-p "${PARKPULSE_SSH_PORT:-22}"` and optional `-i "$PARKPULSE_SSH_KEY_PATH"`).
2. List matching app and DB containers (supporting both plain and Docker Swarm task names):
   `docker ps -a --filter "name=${PARKPULSE_APP_CONTAINER}" --filter "name=${PARKPULSE_DB_CONTAINER}" --format "table {{.Names}}\t{{.Status}}\t{{.Image}}\t{{.Ports}}"`
3. If SSH fails (timeout, host key, or permission denied), stop and report the exact SSH error without retrying destructively.

## Step 3 — Bounded Application Log Inspection
1. Resolve the active app container name dynamically from `PARKPULSE_APP_CONTAINER`.
2. Fetch bounded recent logs:
   `docker logs --tail 100 "$APP_CONTAINER" 2>&1` (or filter with `grep` for the specific event, e.g., `sync-timer-trigger`, `ACTIVE_DIRECTORY`, `sync-all`).
3. Redact any tokens, passwords, or sensitive URLs before summarizing.

## Step 4 — Read-Only PostgreSQL Query Inspection
1. Resolve the active DB container name dynamically from `PARKPULSE_DB_CONTAINER`.
2. Execute only read-only `SELECT` (or `\d` / `\dt`) statements using `docker exec -i "$DB_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 -c "..."`.
3. Never execute `INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, or `TRUNCATE`.

## Step 5 — Redacted Diagnostic Report
1. Present the findings using the **Diagnostic Report Template** from `SKILL.md`.
2. Confirm no sensitive host, user, or credential values were written to any tracked repository file.
3. If remediation (restart, config change, etc.) is needed, state the recommended action and wait for explicit user approval.
