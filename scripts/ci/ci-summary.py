#!/usr/bin/env python3
"""Print a consolidated final CI summary for SonarQube, Snyk, and DefectDojo (including errors)."""

import json
import pathlib
import sys

STATUS_FILES = (
    ("SonarQube", "sonarqube-status.json"),
    ("Snyk", "snyk-status.json"),
    ("Trivy", "trivy-status.json"),
    ("Dependency-Track", "dependencytrack-status.json"),
    ("DefectDojo", "defectdojo-status.json"),
)


def load_status(tool_name: str, path: str) -> dict:
    p = pathlib.Path(path)
    if not p.is_file():
        return {
            "tool": tool_name,
            "status": "NOT RUN",
            "summary": "Stage não executado ou falhou antes de gerar status.",
            "error": "",
        }
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except Exception as exc:
        return {
            "tool": tool_name,
            "status": "ERROR",
            "summary": "",
            "error": f"Falha ao ler {path}: {exc}",
        }


def format_summary_lines(entries: list[dict]) -> str:
    lines = ["", "=" * 68, "RESUMO FINAL CI — SONARQUBE, SNYK, TRIVY, DEPENDENCY-TRACK & DEFECTDOJO", "=" * 68]
    for item in entries:
        tool = item.get("tool", "-")
        status = item.get("status", "UNKNOWN")
        summary = item.get("summary") or "-"
        error = item.get("error") or ""

        lines.append(f"[{tool}] Status: {status}")
        lines.append(f"  Resumo: {summary}")
        if error:
            lines.append(f"  ERRO: {error}")
    lines.append("=" * 68)
    lines.append("")
    return "\n".join(lines)


def format_markdown_report(entries: list[dict]) -> str:
    lines = [
        "# CI Quality & Security Summary — SonarQube, Snyk, Trivy, Dependency-Track & DefectDojo",
        "",
        "| Ferramenta | Status | Resumo |",
        "| --- | --- | --- |",
    ]
    errors = []
    for item in entries:
        tool = item.get("tool", "-")
        status = item.get("status", "UNKNOWN")
        summary = item.get("summary") or "-"
        error = item.get("error") or ""

        lines.append(f"| {tool} | `{status}` | {summary} |")
        if error:
            errors.append((tool, error))

    if errors:
        lines.extend(["", "## Erros", ""])
        for tool, err in errors:
            lines.append(f"- **{tool}:** {err}")

    lines.append("")
    return "\n".join(lines)


def main() -> int:
    entries = [load_status(name, filename) for name, filename in STATUS_FILES]
    report_md = format_markdown_report(entries)
    pathlib.Path("ci-summary-report.md").write_text(report_md, encoding="utf-8")
    print(format_summary_lines(entries))
    return 0


if __name__ == "__main__":
    sys.exit(main())
