---
name: parkpulse-jenkins-ops
description: >-
  Read-only remote Jenkins Docker container diagnostics over SSH using
  environment variables only. Use when checking Jenkins container status,
  health, resource usage, or recent logs without hardcoding sensitive host,
  user, or credential values in a public repository.
---

# ParkPulse Jenkins Ops Skill

## 1. Environment Variable Contract

| Variable | Required | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `JENKINS_SSH_HOST` | Yes | — | Remote Docker host (hostname or IP) |
| `JENKINS_SSH_USER` | Yes | — | SSH username |
| `JENKINS_SSH_PORT` | No | `22` | SSH port |
| `JENKINS_SSH_KEY_PATH` | No | — | Optional SSH private key path |
| `JENKINS_CONTAINER_NAME` | No | `jenkins` | Target Jenkins container name |

## 2. Safe Environment Loading & Read-Only SSH Diagnostics

Use this pattern to load `.env` without overriding already-exported shell variables, validate required values, and run read-only diagnostics:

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

: "${JENKINS_SSH_HOST:?Set JENKINS_SSH_HOST in env or .env}"
: "${JENKINS_SSH_USER:?Set JENKINS_SSH_USER in env or .env}"

if [[ "$JENKINS_SSH_HOST" == "your-jenkins-host" || "$JENKINS_SSH_USER" == "your-ssh-user" ]]; then
  echo "ERROR: Placeholder values detected. Set real JENKINS_SSH_HOST and JENKINS_SSH_USER in env or local .env." >&2
  exit 1
fi

SSH_PORT="${JENKINS_SSH_PORT:-22}"
CONTAINER="${JENKINS_CONTAINER_NAME:-jenkins}"
SSH_OPTS=(-o BatchMode=yes -o ConnectTimeout=10 -p "$SSH_PORT")
if [ -n "${JENKINS_SSH_KEY_PATH:-}" ]; then
  SSH_OPTS+=(-i "$JENKINS_SSH_KEY_PATH")
fi

ssh "${SSH_OPTS[@]}" "${JENKINS_SSH_USER}@${JENKINS_SSH_HOST}" bash -s -- "$CONTAINER" <<'EOF'
set -euo pipefail
CONTAINER="$1"
docker ps -a --filter "name=${CONTAINER}" --format "table {{.Names}}\t{{.Status}}\t{{.Image}}\t{{.Ports}}"
docker inspect --format 'state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} restarts={{.RestartCount}} started={{.State.StartedAt}}' "$CONTAINER"
docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}" "$CONTAINER"
docker logs --tail 50 "$CONTAINER" 2>&1
EOF
```

## 3. Diagnostic Report Template

```markdown
### Jenkins Container Diagnostic Report
- **Container:** `<JENKINS_CONTAINER_NAME>`
- **State / Health:** `<running|exited>` / `<healthy|unhealthy|none>` (restarts: `<N>`, started: `<timestamp>`)
- **Resources:** CPU `<cpu%>` | Memory `<usage / limit>` (`<mem%>`)
- **Recent Log Highlights (Redacted):**
  - <key observations or "No errors observed in last 50 lines">
- **Next Steps:** <none required | recommended remediation awaiting user approval>
```

## 4. Public Repository Hygiene Checklist

1. Confirm `.env` is ignored by Git (`git check-ignore -v .env`).
2. Confirm `.env.example` contains only generic placeholders.
3. Confirm no real hostnames, usernames, IPs, or credentials appear in `.agents/`, `.env.example`, or any tracked file.
