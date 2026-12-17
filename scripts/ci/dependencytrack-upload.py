#!/usr/bin/env python3
"""Upload CycloneDX SBOM to OWASP Dependency-Track via /api/v1/bom."""

import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid


def build_multipart_form_data(
    fields: dict[str, str],
    file_field: str,
    filename: str,
    file_bytes: bytes,
    content_type: str = "application/json",
) -> tuple[bytes, str]:
    """Build a multipart/form-data payload using only Python stdlib."""
    boundary = f"----DependencyTrackBoundary{uuid.uuid4().hex}"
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


def _normalize_version(raw_version: str) -> str:
    version = raw_version.strip() or "main"
    if version.startswith("origin/"):
        return version[len("origin/") :]
    return version


def _resolve_within_root(root: pathlib.Path, filename: str) -> pathlib.Path:
    root_real = os.path.realpath(str(root))
    candidate_real = os.path.realpath(os.path.join(root_real, filename))
    if not candidate_real.startswith(root_real + os.sep):
        raise ValueError(f"Caminho fora do diretório de trabalho: {filename}")
    return pathlib.Path(candidate_real)


def _upload_bom(
    base_url: str,
    api_key: str,
    project_name: str,
    project_version: str,
    file_path: pathlib.Path,
) -> tuple[str, str, str]:
    body, content_type = build_multipart_form_data(
        fields={
            "autoCreate": "true",
            "projectName": project_name,
            "projectVersion": project_version,
        },
        file_field="bom",
        filename=file_path.name,
        file_bytes=file_path.read_bytes(),
    )
    url = f"{base_url}/api/v1/bom"
    req = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "X-Api-Key": api_key,
            "Content-Type": content_type,
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            data = json.loads(raw) if raw.strip() else {}
            token = data.get("token") or "-"
            return "UPLOADED", f"HTTP {resp.status} (token={token})", token
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace").strip()
        return "FAILED", f"HTTP {exc.code}: {detail[:200]}", "-"
    except urllib.error.URLError as exc:
        return "FAILED", f"Connection error: {exc.reason}", "-"


def _api_get(base_url: str, api_key: str, path: str) -> tuple[bool, str]:
    url = f"{base_url}{path}"
    req = urllib.request.Request(
        url,
        method="GET",
        headers={"X-Api-Key": api_key},
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return True, resp.read().decode("utf-8", errors="replace")
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace").strip()
        return False, f"HTTP {exc.code}: {detail[:200]}"
    except urllib.error.URLError as exc:
        return False, f"Connection error: {exc.reason}"


def _wait_for_bom_processing(
    base_url: str,
    api_key: str,
    token: str,
    timeout_seconds: float,
    poll_interval: float,
) -> tuple[bool, str]:
    if not token or token == "-":
        return True, ""
    deadline = time.monotonic() + timeout_seconds
    path = f"/api/v1/bom/token/{urllib.parse.quote(token, safe='')}"
    while True:
        ok, payload = _api_get(base_url, api_key, path)
        if not ok:
            return False, f"Falha ao consultar token {token}: {payload}"
        try:
            data = json.loads(payload) if payload.strip() else {}
        except json.JSONDecodeError:
            return False, f"Resposta inválida ao consultar token {token}"
        if not data.get("processing", False):
            return True, ""
        if time.monotonic() >= deadline:
            return False, f"Timeout aguardando processamento do SBOM (token={token})"
        if poll_interval > 0:
            time.sleep(poll_interval)


def _export_fpf_findings(
    base_url: str,
    api_key: str,
    project_name: str,
    project_version: str,
    output_path: pathlib.Path,
) -> tuple[bool, str, int]:
    query = urllib.parse.urlencode({"name": project_name, "version": project_version})
    ok, lookup_raw = _api_get(base_url, api_key, f"/api/v1/project/lookup?{query}")
    if not ok:
        return False, f"Falha no lookup do projeto: {lookup_raw}", 0
    try:
        project_data = json.loads(lookup_raw) if lookup_raw.strip() else {}
    except json.JSONDecodeError:
        return False, "Resposta inválida no lookup do projeto", 0
    project_uuid = str(project_data.get("uuid") or "").strip()
    if not project_uuid:
        return False, "UUID do projeto não encontrado no Dependency-Track", 0

    export_path = f"/api/v1/finding/project/{urllib.parse.quote(project_uuid, safe='')}/export"
    ok, fpf_raw = _api_get(base_url, api_key, export_path)
    if not ok:
        return False, f"Falha ao exportar FPF: {fpf_raw}", 0

    try:
        fpf_data = json.loads(fpf_raw) if fpf_raw.strip() else {}
    except json.JSONDecodeError:
        return False, "Resposta FPF inválida", 0

    findings_count = len(fpf_data.get("findings", [])) if isinstance(fpf_data, dict) else 0
    output_path.write_text(fpf_raw, encoding="utf-8")
    return True, f"FPF exportado ({findings_count} findings)", findings_count


def _write_outputs(
    root: pathlib.Path,
    filename: str,
    project_name: str,
    project_version: str,
    status: str,
    detail: str,
    token: str,
    findings_count: int | None = None,
) -> None:
    if status == "UPLOADED":
        if findings_count is not None:
            summary = f"Dependency-Track: SBOM enviado (token={token}, findings={findings_count})"
        else:
            summary = f"Dependency-Track: SBOM enviado (token={token})"
    elif status == "SKIPPED":
        summary = "Dependency-Track: SBOM ignorado (ausente ou vazio)"
    else:
        summary = "Dependency-Track: falha no envio do SBOM"

    (root / "dependencytrack-summary.txt").write_text(summary + "\n", encoding="utf-8")

    normalized_status = "OK" if status == "UPLOADED" else ("SKIPPED" if status == "SKIPPED" else "ERROR")
    status_payload = {
        "tool": "Dependency-Track",
        "status": normalized_status,
        "summary": summary,
        "error": detail if status == "FAILED" else "",
        "filename": filename,
        "project": project_name,
        "version": project_version,
        "detail": detail,
    }
    (root / "dependencytrack-status.json").write_text(
        json.dumps(status_payload, ensure_ascii=False), encoding="utf-8"
    )


def main(workdir: str | None = None) -> int:
    root = pathlib.Path(workdir) if workdir else pathlib.Path.cwd()
    api_key = os.environ.get("DEPENDENCY_TRACK_API_KEY", "").strip()
    if not api_key:
        err = "DEPENDENCY_TRACK_API_KEY não definido."
        print(err, file=sys.stderr)
        (root / "dependencytrack-status.json").write_text(
            json.dumps(
                {"tool": "Dependency-Track", "status": "ERROR", "summary": "", "error": err},
                ensure_ascii=False,
            ),
            encoding="utf-8",
        )
        return 1

    base_url = os.environ.get("DEPENDENCY_TRACK_URL", "http://host.docker.internal:8081").rstrip("/")
    project_name = os.environ.get("DEPENDENCY_TRACK_PROJECT_NAME", "ParkPulse").strip() or "ParkPulse"
    raw_version = (
        os.environ.get("DEPENDENCY_TRACK_PROJECT_VERSION")
        or os.environ.get("GIT_BRANCH")
        or "main"
    )
    project_version = _normalize_version(raw_version)
    sbom_filename = os.environ.get("SBOM_FILE", "sbom.cdx.json").strip() or "sbom.cdx.json"
    fpf_filename = os.environ.get("DEPENDENCY_TRACK_FPF_FILE", "dependencytrack-findings.json").strip() or "dependencytrack-findings.json"
    poll_timeout = float(os.environ.get("DEPENDENCY_TRACK_POLL_TIMEOUT", "60"))
    poll_interval = float(os.environ.get("DEPENDENCY_TRACK_POLL_INTERVAL", "2"))
    try:
        file_path = _resolve_within_root(root, sbom_filename)
        fpf_path = _resolve_within_root(root, fpf_filename)
    except ValueError as exc:
        err = str(exc)
        print(err, file=sys.stderr)
        _write_outputs(root, sbom_filename, project_name, project_version, "FAILED", err, "-")
        return 1

    if not file_path.is_file() or file_path.stat().st_size == 0:
        _write_outputs(root, sbom_filename, project_name, project_version, "SKIPPED", "Arquivo ausente ou vazio", "-")
        return 0

    status, detail, token = _upload_bom(base_url, api_key, project_name, project_version, file_path)
    if status == "FAILED":
        _write_outputs(root, sbom_filename, project_name, project_version, status, detail, token)
        return 1

    ok, poll_err = _wait_for_bom_processing(base_url, api_key, token, poll_timeout, poll_interval)
    if not ok:
        _write_outputs(root, sbom_filename, project_name, project_version, "FAILED", f"{detail}; {poll_err}", token)
        return 1

    ok, export_detail, findings_count = _export_fpf_findings(
        base_url, api_key, project_name, project_version, fpf_path
    )
    if not ok:
        _write_outputs(root, sbom_filename, project_name, project_version, "FAILED", f"{detail}; {export_detail}", token)
        return 1

    _write_outputs(
        root,
        sbom_filename,
        project_name,
        project_version,
        "UPLOADED",
        f"{detail}; {export_detail}",
        token,
        findings_count=findings_count,
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
