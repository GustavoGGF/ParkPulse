#!/usr/bin/env python3
"""Fetch SonarQube analysis results and generate Jenkins summary + SARIF report."""

import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

METRICS = (
    "coverage,new_coverage,duplicated_lines_density,"
    "bugs,vulnerabilities,code_smells,security_hotspots"
)

SONAR_TO_SARIF_LEVEL = {
    "BLOCKER": "error",
    "CRITICAL": "error",
    "MAJOR": "warning",
    "MINOR": "note",
    "INFO": "note",
}


def resolve_safe_path(path: str, base_dir: pathlib.Path | None = None) -> pathlib.Path:
    root = (base_dir or pathlib.Path.cwd()).resolve()
    candidate = pathlib.Path(path)
    resolved = candidate.resolve() if candidate.is_absolute() else (root / candidate).resolve()
    try:
        resolved.relative_to(root)
    except ValueError as exc:
        raise ValueError(f"Caminho fora do diretório permitido: {path}") from exc
    return resolved


def parse_report_task(path: str, base_dir: pathlib.Path | None = None) -> dict:
    result = {}
    task_path = resolve_safe_path(path, base_dir=base_dir)
    if not task_path.is_file():
        return result
    for line in task_path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        result[key.strip()] = value.strip()
    return result


def api_get(base_url: str, token: str, endpoint: str) -> dict:
    url = f"{base_url.rstrip('/')}{endpoint}"
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/json",
        },
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.loads(resp.read().decode("utf-8"))


def wait_for_ce_task(base_url: str, token: str, task_id: str, timeout_s: int = 120) -> str:
    if not task_id:
        return "SKIPPED"
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        data = api_get(base_url, token, f"/api/ce/task?id={urllib.parse.quote(task_id)}")
        status = data.get("task", {}).get("status", "UNKNOWN")
        if status in ("SUCCESS", "FAILED", "CANCELED"):
            return status
        time.sleep(2)
    return "TIMEOUT"


def wait_for_project_ce_queue(base_url: str, token: str, project_key: str, timeout_s: int = 120) -> str:
    """Wait until the SonarQube Compute Engine queue for project_key is empty."""
    deadline = time.time() + timeout_s
    endpoint = f"/api/ce/component?component={urllib.parse.quote(project_key)}"
    while time.time() < deadline:
        data = api_get(base_url, token, endpoint)
        if not data.get("queue"):
            current_status = data.get("current", {}).get("status", "UNKNOWN")
            if current_status in ("SUCCESS", "FAILED", "CANCELED"):
                return current_status
        time.sleep(2)
    return "TIMEOUT"


def extract_measures(payload: dict) -> dict:
    measures = {}
    for item in payload.get("component", {}).get("measures", []):
        key = item.get("metric")
        if not key:
            continue
        if "value" in item:
            measures[key] = str(item["value"])
        elif "period" in item and "value" in item["period"]:
            measures[key] = str(item["period"]["value"])
    return measures


def build_summary(qg_status: str, metrics: dict) -> str:
    cov = metrics.get("coverage", "N/A")
    new_cov = metrics.get("new_coverage", "N/A")
    dup = metrics.get("duplicated_lines_density", "N/A")
    bugs = metrics.get("bugs", "0")
    vulns = metrics.get("vulnerabilities", "0")
    smells = metrics.get("code_smells", "0")
    return (
        f"QG: {qg_status} | Cov: {cov}% (New: {new_cov}%) | "
        f"Dup: {dup}% | Bugs: {bugs} | Vuln: {vulns} | Smells: {smells}"
    )


def fetch_all_issues(
    base_url: str,
    token: str,
    project_key: str,
    page_size: int = 500,
    max_pages: int = 20,
) -> dict:
    """Fetch all unresolved SonarQube issues across pages up to the API limit."""
    all_issues: list[dict] = []
    total = 0
    for page in range(1, max_pages + 1):
        endpoint = (
            f"/api/issues/search?componentKeys={urllib.parse.quote(project_key)}"
            f"&resolved=false&ps={page_size}&p={page}"
        )
        payload = api_get(base_url, token, endpoint)
        page_issues = payload.get("issues", [])
        if not page_issues:
            break
        all_issues.extend(page_issues)
        total = int(payload.get("total", len(all_issues)))
        if len(all_issues) >= total or len(page_issues) < page_size:
            break
    return {"total": total, "issues": all_issues}


def build_sarif_report(issues_data: dict, project_key: str) -> dict:
    rules_map: dict[str, dict] = {}
    results: list[dict] = []

    for issue in issues_data.get("issues", []):
        rule_id = issue.get("rule") or issue.get("type") or "sonarqube:issue"
        severity = str(issue.get("severity", "INFO")).upper()
        level = SONAR_TO_SARIF_LEVEL.get(severity, "note")
        message = issue.get("message") or "SonarQube issue"
        comp = issue.get("component", "")
        file_path = comp.split(":", 1)[-1] if ":" in comp else (comp or project_key)
        line_num = issue.get("line")

        if rule_id not in rules_map:
            rules_map[rule_id] = {
                "id": rule_id,
                "shortDescription": {"text": f"{issue.get('type', 'ISSUE')} ({rule_id})"},
            }

        physical_location: dict = {"artifactLocation": {"uri": file_path}}
        if isinstance(line_num, int) and line_num > 0:
            physical_location["region"] = {"startLine": line_num}

        results.append(
            {
                "ruleId": rule_id,
                "level": level,
                "message": {"text": message},
                "locations": [{"physicalLocation": physical_location}],
            }
        )

    return {
        "$schema": "https://json.schemastore.org/sarif-2.1.0.json",
        "version": "2.1.0",
        "runs": [
            {
                "tool": {
                    "driver": {
                        "name": "SonarQube",
                        "rules": list(rules_map.values()),
                    }
                },
                "results": results,
            }
        ],
    }


def write_status(status: str, summary: str, error: str = "") -> None:
    payload = {
        "tool": "SonarQube",
        "status": status,
        "summary": summary,
        "error": error,
    }
    pathlib.Path("sonarqube-status.json").write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")


def main() -> int:
    base_url = os.environ.get("SONAR_HOST_URL", "http://host.docker.internal:9000")
    token = os.environ.get("SONAR_TOKEN", "")

    task_info = parse_report_task(os.environ.get("SONAR_REPORT_TASK", ".scannerwork/report-task.txt"))
    project_key = os.environ.get("SONAR_PROJECT_KEY") or task_info.get("projectKey", "parkpulse")
    ce_task_id = task_info.get("ceTaskId", "")

    if not token:
        err = "SONAR_TOKEN não definido."
        print(f"ERRO: {err}", file=sys.stderr)
        write_status("ERROR", "", error=err)
        return 1

    try:
        ce_status = (
            wait_for_ce_task(base_url, token, ce_task_id)
            if ce_task_id
            else wait_for_project_ce_queue(base_url, token, project_key)
        )
        if ce_status in ("FAILED", "CANCELED", "TIMEOUT"):
            err = f"Processamento do SonarQube terminou com status {ce_status}."
            print(f"ERRO: {err}", file=sys.stderr)
            write_status("ERROR", "", error=err)
            return 1

        qg_payload = api_get(
            base_url, token, f"/api/qualitygates/project_status?projectKey={urllib.parse.quote(project_key)}"
        )
        measures_payload = api_get(
            base_url,
            token,
            f"/api/measures/component?component={urllib.parse.quote(project_key)}&metricKeys={METRICS}",
        )
        issues_payload = fetch_all_issues(base_url, token, project_key)

        qg = qg_payload.get("projectStatus", {})
        qg_status = qg.get("status", "UNKNOWN")
        metrics = extract_measures(measures_payload)
        summary = build_summary(qg_status, metrics)

        pathlib.Path("sonarqube-summary.txt").write_text(summary + "\n", encoding="utf-8")
        sarif = build_sarif_report(issues_payload, project_key)
        pathlib.Path("sonarqube-report.sarif").write_text(
            json.dumps(sarif, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
    except Exception as exc:
        err = f"Falha ao consultar SonarQube: {exc}"
        print(f"ERRO: {err}", file=sys.stderr)
        write_status("ERROR", "", error=err)
        return 1

    write_status("UNSTABLE" if qg_status == "ERROR" else "OK", summary)
    print(f"SonarQube Summary: {summary}")
    return 2 if qg_status == "ERROR" else 0


if __name__ == "__main__":
    sys.exit(main())
