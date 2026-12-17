# Workflow: `parkpulse-jenkins-ops-workflow`

Operational sequence for `.agents/rules/agent-parkpulse-jenkins-ops.md`. Execute these steps in order whenever verifying the remote Jenkins Docker container.

## Step 1 — Load Skill & Validate Environment
1. Load `.agents/skills/parkpulse-jenkins-ops/SKILL.md` for the environment variable contract, safe SSH command templates, and report format.
2. Resolve `JENKINS_SSH_HOST`, `JENKINS_SSH_USER`, `JENKINS_SSH_PORT` (default `22`), `JENKINS_SSH_KEY_PATH` (optional), and `JENKINS_CONTAINER_NAME` (default `jenkins`) from process environment variables first, falling back to the local gitignored `.env` file.
3. **Fail fast:** If `JENKINS_SSH_HOST` or `JENKINS_SSH_USER` is unset, empty, or a placeholder value, stop immediately and instruct the user to configure them in their shell environment or local `.env`.

## Step 2 — Non-Interactive SSH & Container Discovery
1. Run a read-only SSH command using `-o BatchMode=yes -o ConnectTimeout=10` (plus `-p "${JENKINS_SSH_PORT:-22}"` and optional `-i "$JENKINS_SSH_KEY_PATH"`).
2. List matching containers:
   `docker ps -a --filter "name=${JENKINS_CONTAINER_NAME:-jenkins}" --format "table {{.Names}}\t{{.Status}}\t{{.Image}}\t{{.Ports}}"`
3. If SSH fails (timeout, host key, or permission denied), stop and report the exact SSH error without retrying destructively.

## Step 3 — Container Health & Resource Inspection
1. Inspect container state, health status, restart count, and start time:
   `docker inspect --format '{{.State.Status}} | health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} | restarts={{.RestartCount}} | started={{.State.StartedAt}}' "$JENKINS_CONTAINER_NAME"`
2. Capture a single-shot resource snapshot:
   `docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}" "$JENKINS_CONTAINER_NAME"`

## Step 4 — Bounded Log Inspection
1. Fetch bounded recent logs:
   `docker logs --tail 50 "$JENKINS_CONTAINER_NAME"` (or the user-requested line count).
2. Scan for errors, OOM kills, plugin/agent disconnects, or pipeline failures.
3. Redact any tokens, passwords, or sensitive URLs before summarizing.

## Step 5 — Redacted Diagnostic Report
1. Present the findings using the **Diagnostic Report Template** from `SKILL.md`.
2. Confirm no sensitive host, user, or credential values were written to any tracked repository file.
3. If remediation (restart, config change, etc.) is needed, state the recommended action and wait for explicit user approval.
