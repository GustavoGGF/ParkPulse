#!/usr/bin/env python3
"""Parse Snyk Open Source & Snyk Code JSON outputs and generate Jenkins summary + status."""

import json
import pathlib
import sys

SEVERITIES = ("critical", "high", "medium", "low")
SARIF_LEVEL_MAP = {"error": "high", "warning": "medium", "note": "low"}


def empty_counts() -> dict:
    return {s: 0 for s in SEVERITIES}


def load_json_safe(path: str):
    p = pathlib.Path(path)
    if not p.is_file() or p.stat().st_size == 0:
        return None
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return {"error": f"Arquivo JSON inválido: {path}"}


def parse_oss_file(path: str, target: str):
    counts = empty_counts()
    findings = []
    data = load_json_safe(path)
    if data is None:
        return counts, findings, f"{target}: relatório não encontrado ({path})."
    if isinstance(data, dict) and data.get("error"):
        return counts, findings, f"{target}: {data['error']}"

    entries = data if isinstance(data, list) else [data]
    seen = set()
    for entry in entries:
        for vuln in entry.get("vulnerabilities", []):
            vid = vuln.get("id", "UNKNOWN")
            pkg = vuln.get("packageName", "unknown")
            key = (vid, pkg)
            if key in seen:
                continue
            seen.add(key)

            sev = str(vuln.get("severity", "low")).lower()
            if sev not in counts:
                sev = "low"
            counts[sev] += 1
            fixed = ", ".join(vuln.get("fixedIn") or []) or "-"
            findings.append(
                {
                    "target": target,
                    "severity": sev,
                    "id": vid,
                    "title": vuln.get("title", ""),
                    "location": f"{pkg}@{vuln.get('version', '?')}",
                    "fixed": fixed,
                }
            )
    return counts, findings, ""


def parse_code_file(path: str):
    counts = empty_counts()
    findings = []
    data = load_json_safe(path)
    if data is None:
        return counts, findings, "Code (SAST): relatório não encontrado."
    if isinstance(data, dict) and data.get("error"):
        return counts, findings, f"Code (SAST): {data['error']}"

    for run in data.get("runs", []):
        for res in run.get("results", []):
            level = str(res.get("level", "note")).lower()
            sev = SARIF_LEVEL_MAP.get(level, "low")
            counts[sev] += 1
            loc_str = "-"
            locs = res.get("locations") or []
            if locs:
                phys = locs[0].get("physicalLocation", {})
                uri = phys.get("artifactLocation", {}).get("uri", "")
                line = phys.get("region", {}).get("startLine")
                loc_str = f"{uri}:{line}" if line else uri
            findings.append(
                {
                    "target": "Code (SAST)",
                    "severity": sev,
                    "id": res.get("ruleId", "SAST"),
                    "title": res.get("message", {}).get("text", ""),
                    "location": loc_str,
                    "fixed": "-",
                }
            )
    return counts, findings, ""


def build_summary(totals: dict) -> str:
    return (
        f"Snyk: {totals['critical']}C {totals['high']}H "
        f"{totals['medium']}M {totals['low']}L"
    )


def write_status(status: str, summary: str, error: str = "") -> None:
    payload = {
        "tool": "Snyk",
        "status": status,
        "summary": summary,
        "error": error,
    }
    pathlib.Path("snyk-status.json").write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")


def main() -> int:
    by_target = {}
    notes = []

    for label, filename in (("Maven", "snyk-maven.json"),):
        c, _, note = parse_oss_file(filename, label)
        by_target[label] = c
        if note:
            notes.append(note)

    c_code, _, note_code = parse_code_file("snyk-code.json")
    by_target["Code (SAST)"] = c_code
    if note_code:
        notes.append(note_code)

    totals = empty_counts()
    for c in by_target.values():
        for s in SEVERITIES:
            totals[s] += c[s]

    summary = build_summary(totals)
    pathlib.Path("snyk-summary.txt").write_text(summary + "\n", encoding="utf-8")

    is_unstable = totals["critical"] > 0 or totals["high"] > 0
    error_text = "; ".join(notes) if notes else ""
    write_status("UNSTABLE" if is_unstable else "OK", summary, error=error_text)
    print(f"Snyk Summary: {summary}")
    return 2 if is_unstable else 0


if __name__ == "__main__":
    sys.exit(main())
