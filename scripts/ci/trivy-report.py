#!/usr/bin/env python3
"""Parse trivy-report.json and write trivy-summary.txt and trivy-status.json."""

import json
import os
import pathlib
import sys


def _write_status(root: pathlib.Path, status: str, summary: str, error: str) -> None:
    if summary:
        (root / "trivy-summary.txt").write_text(summary + "\n", encoding="utf-8")
    payload = {
        "tool": "Trivy",
        "status": status,
        "summary": summary,
        "error": error,
    }
    (root / "trivy-status.json").write_text(
        json.dumps(payload, ensure_ascii=False), encoding="utf-8"
    )


def _count_findings(data: dict) -> tuple[dict[str, int], dict[str, int]]:
    sev = {"CRITICAL": 0, "HIGH": 0, "MEDIUM": 0, "LOW": 0}
    cat = {"vuln": 0, "secret": 0, "misconfig": 0}
    mapping = (
        ("Vulnerabilities", "vuln"),
        ("Secrets", "secret"),
        ("Misconfigurations", "misconfig"),
    )
    for result in data.get("Results") or []:
        if not isinstance(result, dict):
            continue
        for key, cat_name in mapping:
            items = result.get(key) or []
            if not isinstance(items, list):
                continue
            cat[cat_name] += len(items)
            for item in items:
                if isinstance(item, dict):
                    s = str(item.get("Severity") or "").upper()
                    if s in sev:
                        sev[s] += 1
    return sev, cat


def _resolve_within_root(root: pathlib.Path, filename: str) -> pathlib.Path:
    safe_name = os.path.basename(filename)
    if not safe_name or safe_name != filename or ".." in filename or "/" in filename or "\\" in filename:
        raise ValueError(f"Caminho fora do diretório de trabalho: {filename}")
    root_real = os.path.realpath(str(root))
    candidate_real = os.path.realpath(os.path.join(root_real, safe_name))
    if not candidate_real.startswith(root_real + os.sep):
        raise ValueError(f"Caminho fora do diretório de trabalho: {filename}")
    return pathlib.Path(candidate_real)


def main(workdir: str | None = None) -> int:
    root = pathlib.Path(workdir) if workdir else pathlib.Path.cwd()
    report_name = os.environ.get("TRIVY_REPORT_FILE", "trivy-report.json").strip() or "trivy-report.json"
    exit_raw = os.environ.get("TRIVY_EXIT_CODE", "0").strip() or "0"
    try:
        exit_code = int(exit_raw)
    except ValueError:
        exit_code = 2

    try:
        report_path = _resolve_within_root(root, report_name)
    except ValueError as exc:
        _write_status(root, "ERROR", "", str(exc))
        return 1
    if exit_code not in (0, 1):
        _write_status(root, "ERROR", "", f"Trivy falhou com exit code {exit_code}.")
        return 1

    if not report_path.is_file() or report_path.stat().st_size == 0:
        _write_status(root, "ERROR", "", f"Relatório {report_name} ausente ou vazio.")
        return 1

    try:
        data = json.loads(report_path.read_text(encoding="utf-8"))
    except Exception as exc:
        _write_status(root, "ERROR", "", f"Falha ao ler {report_name}: {exc}")
        return 1

    sev, cat = _count_findings(data if isinstance(data, dict) else {})
    summary = (
        f"Trivy: {sev['CRITICAL']}C {sev['HIGH']}H {sev['MEDIUM']}M {sev['LOW']}L "
        f"({cat['vuln']} vuln, {cat['secret']} secret, {cat['misconfig']} misconfig)"
    )
    status = "WARN" if exit_code == 1 or (sev["CRITICAL"] + sev["HIGH"]) > 0 else "OK"
    _write_status(root, status, summary, "")
    return 0


if __name__ == "__main__":
    sys.exit(main())
