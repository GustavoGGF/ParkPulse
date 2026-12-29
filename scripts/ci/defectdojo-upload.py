#!/usr/bin/env python3
"""Upload SonarQube, Snyk, and Trivy security reports to DefectDojo via /api/v2/reimport-scan/."""

import json
import os
import pathlib
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

ISSUE_MARKER = "<!-- defectdojo-jenkins-issue -->"
SEVERITY_ORDER = {"Critical": 0, "High": 1, "Medium": 2, "Low": 3, "Info": 4}

REPORT_SPECS = (
    {
        "filename": "sonarqube-report.sarif",
        "scan_type": "SARIF",
        "test_title": "SonarQube Analysis",
    },
    {
        "filename": "snyk-maven.json",
        "scan_type": "Snyk Scan",
        "test_title": "Snyk Open Source (Maven)",
    },
    {
        "filename": "snyk-code.json",
        "scan_type": "SARIF",
        "test_title": "Snyk Code (SAST)",
    },
    {
        "filename": "trivy-report.json",
        "scan_type": "Trivy Scan",
        "test_title": "Trivy Filesystem Scan",
    },
    {
        "filename": "dependencytrack-findings.json",
        "scan_type": "Dependency Track Finding Packaging Format (FPF) Export",
        "test_title": "Dependency-Track (SBOM)",
    },
)


def build_multipart_form_data(
    fields: dict[str, str],
    file_field: str,
    filename: str,
    file_bytes: bytes,
    content_type: str = "application/json",
) -> tuple[bytes, str]:
    """Build a multipart/form-data payload using only Python stdlib."""
    boundary = f"----DefectDojoBoundary{uuid.uuid4().hex}"
    chunks: list[bytes] = []

    for name, value in fields.items():
        if value == "":
            continue
        chunks.append(f"--{boundary}\r\n".encode("utf-8"))
        chunks.append(f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode("utf-8"))
        chunks.append(f"{value}\r\n".encode("utf-8"))

    chunks.append(f"--{boundary}\r\n".encode("utf-8"))
    chunks.append(
        f'Content-Disposition: form-data; name="{file_field}"; filename="{filename}"\r\n'.encode("utf-8")
    )
    chunks.append(f"Content-Type: {content_type}\r\n\r\n".encode("utf-8"))
    chunks.append(file_bytes)
    chunks.append(f"\r\n--{boundary}--\r\n".encode("utf-8"))

    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


def _build_fields(spec: dict[str, str]) -> dict[str, str]:
    fields = {
        "auto_create_context": "true",
        "product_name": os.environ.get("DEFECTDOJO_PRODUCT_NAME", "ParkPulse"),
        "product_type_name": os.environ.get("DEFECTDOJO_PRODUCT_TYPE_NAME", "Research and Development"),
        "engagement_name": os.environ.get("DEFECTDOJO_ENGAGEMENT_NAME", "Jenkins CI"),
        "test_title": spec["test_title"],
        "scan_type": spec["scan_type"],
        "active": "true",
        "verified": "false",
        "close_old_findings": "true",
        "close_old_findings_product_scope": "true",
    }
    branch = os.environ.get("GIT_BRANCH") or os.environ.get("BRANCH_NAME") or ""
    commit = os.environ.get("GIT_COMMIT") or ""
    build_id = os.environ.get("BUILD_NUMBER") or ""
    if branch:
        fields["branch_tag"] = branch
    if commit:
        fields["commit_hash"] = commit
    if build_id:
        fields["build_id"] = build_id
    return fields


def _upload_report(base_url: str, api_key: str, spec: dict[str, str], file_path: pathlib.Path) -> tuple[str, str]:
    body, content_type = build_multipart_form_data(
        fields=_build_fields(spec),
        file_field="file",
        filename=file_path.name,
        file_bytes=file_path.read_bytes(),
    )
    url = f"{base_url}/api/v2/reimport-scan/"
    req = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "Authorization": f"Token {api_key}",
            "Content-Type": content_type,
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            data = json.loads(raw) if raw.strip() else {}
            test_id = data.get("test") or data.get("test_id") or "-"
            return "UPLOADED", f"HTTP {resp.status} (test={test_id})"
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace").strip()
        return "FAILED", f"HTTP {exc.code}: {detail[:200]}"
    except urllib.error.URLError as exc:
        return "FAILED", f"Connection error: {exc.reason}"


def _fetch_first_id(url: str, api_key: str) -> int | None:
    req = urllib.request.Request(url, method="GET", headers={"Authorization": f"Token {api_key}"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode("utf-8", errors="replace") or "{}")
    except (urllib.error.HTTPError, urllib.error.URLError, json.JSONDecodeError):
        return None
    results = data.get("results", []) if isinstance(data, dict) else []
    if results and isinstance(results[0], dict) and results[0].get("id") is not None:
        return int(results[0]["id"])
    return None


def _resolve_engagement_id(
    base_url: str,
    api_key: str,
    product_name: str,
    engagement_name: str,
) -> int | None:
    product_query = urllib.parse.urlencode({"name": product_name, "limit": "1"})
    product_id = _fetch_first_id(f"{base_url}/api/v2/products/?{product_query}", api_key)
    if product_id is None:
        return None
    eng_query = urllib.parse.urlencode({"name": engagement_name, "product": str(product_id), "limit": "1"})
    return _fetch_first_id(f"{base_url}/api/v2/engagements/?{eng_query}", api_key)


def _fetch_active_findings(
    base_url: str,
    api_key: str,
    product_name: str,
    engagement_name: str | None = None,
    max_pages: int = 50,
) -> list[dict]:
    params = {"product_name": product_name, "active": "true", "duplicate": "false", "is_mitigated": "false", "ordering": "numerical_severity", "limit": "100"}
    if engagement_name:
        engagement_id = _resolve_engagement_id(base_url, api_key, product_name, engagement_name)
        if engagement_id is not None:
            params["test__engagement"] = str(engagement_id)
    findings: list[dict] = []
    url = f"{base_url}/api/v2/findings/?{urllib.parse.urlencode(params)}"
    for _ in range(max_pages):
        req = urllib.request.Request(url, method="GET", headers={"Authorization": f"Token {api_key}"})
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode("utf-8", errors="replace") or "{}")
        if not isinstance(data, dict):
            break
        findings.extend(data.get("results", []))
        next_url = data.get("next")
        if not next_url:
            break
        url = urllib.parse.urljoin(f"{base_url}/", next_url)
    return findings


def _github_request(method: str, url: str, token: str, payload: dict | None = None) -> dict | list:
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(
        url,
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "parkpulse-ci",
            "Content-Type": "application/json",
        },
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        raw = resp.read().decode("utf-8", errors="replace").strip()
        return json.loads(raw) if raw else {}


def _read_sonarqube_issue(root: pathlib.Path | None) -> str | None:
    if not root:
        return None
    status_file = root / "sonarqube-status.json"
    if not status_file.is_file():
        return None
    try:
        data = json.loads(status_file.read_text(encoding="utf-8") or "{}")
    except (OSError, json.JSONDecodeError):
        return None
    if str(data.get("status") or "").upper() in ("UNSTABLE", "ERROR"):
        return str(data.get("summary") or data.get("error") or "Quality Gate reprovado").strip()
    return None


def _build_issue_body(
    findings: list[dict],
    branch: str,
    build_id: str,
    commit: str,
    sonar_issue: str | None = None,
) -> str:
    counts = {"Critical": 0, "High": 0, "Medium": 0, "Low": 0, "Info": 0}
    for item in findings:
        sev = str(item.get("severity") or "Info").capitalize()
        counts[sev] = counts.get(sev, 0) + 1

    lines = [
        ISSUE_MARKER,
        "# DefectDojo — Pendências de Segurança",
        "",
        f"**Origem:** Build `#{build_id or '-'}` | Branch `{branch or '-'}` | Commit `{commit[:8] if commit else '-'}`",
        "",
        "| Critical | High | Medium | Low | Info |",
        "| ---: | ---: | ---: | ---: | ---: |",
        f"| {counts['Critical']} | {counts['High']} | {counts['Medium']} | {counts['Low']} | {counts['Info']} |",
        "",
        f"## Achados Ativos ({len(findings)})",
        "",
    ]
    ordered_findings = sorted(
        findings,
        key=lambda item: (
            SEVERITY_ORDER.get(str(item.get("severity") or "Info").capitalize(), 99),
            str(item.get("title") or "").lower(),
        ),
    )
    for item in ordered_findings[:50]:
        sev = str(item.get("severity") or "Info").upper()
        title = str(item.get("title") or "Sem título")
        fpath = str(item.get("file_path") or "").strip()
        line_no = item.get("line")
        loc = f" (`{fpath}:{line_no}`)" if fpath and line_no else (f" (`{fpath}`)" if fpath else "")
        lines.append(f"- [ ] **[{sev}]** {title}{loc}")
    if len(ordered_findings) > 50:
        lines.extend(["", f"> _Exibindo os 50 achados mais críticos de {len(ordered_findings)} ativos. Consulte o DefectDojo para a lista completa._"])
    if sonar_issue:
        lines.extend(["", "## Qualidade / Cobertura (SonarQube)", "", f"- [ ] **[QUALITY GATE]** {sonar_issue}"])
    return "\n".join(lines) + "\n"


def sync_github_issue(
    base_url: str,
    api_key: str,
    product_name: str,
    github_token: str,
    github_repo: str,
    branch: str,
    build_id: str,
    commit: str,
    root: pathlib.Path | None = None,
    engagement_name: str | None = None,
) -> str:
    try:
        findings = _fetch_active_findings(base_url, api_key, product_name, engagement_name=engagement_name)
        sonar_issue = _read_sonarqube_issue(root)
        issues = _github_request(
            "GET",
            f"https://api.github.com/repos/{github_repo}/issues?state=open&per_page=100",
            github_token,
        )
        existing = next(
            (i for i in (issues if isinstance(issues, list) else []) if ISSUE_MARKER in (i.get("body") or "")),
            None,
        )
        if not findings and not sonar_issue:
            if existing:
                _github_request(
                    "PATCH",
                    f"https://api.github.com/repos/{github_repo}/issues/{existing['number']}",
                    github_token,
                    {"state": "closed"},
                )
                return f"Issue #{existing['number']} fechada (0 achados)"
            return "0 achados ativos"

        suffix = " + SonarQube QG" if sonar_issue else ""
        title = f"[DefectDojo] Pendências de segurança/qualidade — {len(findings)} achados ativos{suffix}"
        body = _build_issue_body(findings, branch, build_id, commit, sonar_issue=sonar_issue)
        if existing:
            _github_request(
                "PATCH",
                f"https://api.github.com/repos/{github_repo}/issues/{existing['number']}",
                github_token,
                {"title": title, "body": body},
            )
            return f"Issue #{existing['number']} atualizada"

        created = _github_request(
            "POST",
            f"https://api.github.com/repos/{github_repo}/issues",
            github_token,
            {"title": title, "body": body, "labels": ["security"]},
        )
        return f"Issue #{created.get('number', '-')} criada"
    except (urllib.error.HTTPError, urllib.error.URLError, json.JSONDecodeError) as exc:
        print(f"Aviso ao sincronizar issue no GitHub: {exc}", file=sys.stderr)
        return f"Aviso GitHub: {exc}"


def _write_outputs(root: pathlib.Path, results: list[dict[str, str]]) -> None:
    uploaded = sum(1 for r in results if r["status"] == "UPLOADED")
    skipped = sum(1 for r in results if r["status"] == "SKIPPED")
    failed = sum(1 for r in results if r["status"] == "FAILED")

    summary = f"DefectDojo: {uploaded} enviados, {skipped} ignorados, {failed} falhas"
    (root / "defectdojo-summary.txt").write_text(summary + "\n", encoding="utf-8")

    errors = [f"{r['filename']}: {r['detail']}" for r in results if r["status"] == "FAILED"]
    status_payload = {
        "tool": "DefectDojo",
        "status": "ERROR" if failed > 0 else "OK",
        "summary": summary,
        "error": "; ".join(errors),
        "results": results,
    }
    (root / "defectdojo-status.json").write_text(
        json.dumps(status_payload, ensure_ascii=False), encoding="utf-8"
    )


def main(workdir: str | None = None) -> int:
    root = pathlib.Path(workdir) if workdir else pathlib.Path.cwd()
    api_key = os.environ.get("DEFECTDOJO_API_KEY", "").strip()
    if not api_key:
        err = "DEFECTDOJO_API_KEY não definido."
        print(err, file=sys.stderr)
        (root / "defectdojo-status.json").write_text(
            json.dumps({"tool": "DefectDojo", "status": "ERROR", "summary": "", "error": err}, ensure_ascii=False),
            encoding="utf-8",
        )
        return 1

    base_url = os.environ.get("DEFECTDOJO_URL", "http://host.docker.internal:8080").rstrip("/")
    results: list[dict[str, str]] = []
    has_failure = False

    for spec in REPORT_SPECS:
        file_path = root / spec["filename"]
        if not file_path.is_file() or file_path.stat().st_size == 0:
            results.append({**spec, "status": "SKIPPED", "detail": "Arquivo ausente ou vazio"})
            continue
        status, detail = _upload_report(base_url, api_key, spec, file_path)
        if status == "FAILED":
            has_failure = True
        results.append({**spec, "status": status, "detail": detail})

    _write_outputs(root, results)

    github_token = os.environ.get("GITHUB_TOKEN", "").strip()
    github_repo = (os.environ.get("GITHUB_REPO") or os.environ.get("GITHUB_REPOSITORY") or "").strip()
    if github_token and github_repo:
        sync_github_issue(
            base_url=base_url,
            api_key=api_key,
            product_name=os.environ.get("DEFECTDOJO_PRODUCT_NAME", "ParkPulse"),
            github_token=github_token,
            github_repo=github_repo,
            branch=os.environ.get("GIT_BRANCH") or os.environ.get("BRANCH_NAME") or "",
            build_id=os.environ.get("BUILD_NUMBER") or "",
            commit=os.environ.get("GIT_COMMIT") or "",
            root=root,
            engagement_name=os.environ.get("DEFECTDOJO_ENGAGEMENT_NAME", "Jenkins CI"),
        )

    return 1 if has_failure else 0


if __name__ == "__main__":
    sys.exit(main())
