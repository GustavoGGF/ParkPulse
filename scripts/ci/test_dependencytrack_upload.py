#!/usr/bin/env python3
"""Unit tests for scripts/ci/dependencytrack-upload.py."""

import importlib.util
import io
import json
import os
import pathlib
import tempfile
import unittest
import urllib.error
from unittest import mock

SCRIPT_PATH = pathlib.Path(__file__).resolve().parent / "dependencytrack-upload.py"


def load_module():
    spec = importlib.util.spec_from_file_location("dependencytrack_upload", SCRIPT_PATH)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


class _FakeResponse:
    def __init__(self, status: int, body: str) -> None:
        self.status = status
        self._body = body.encode("utf-8")

    def read(self) -> bytes:
        return self._body

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, tb):
        return False


class DependencyTrackUploadTest(unittest.TestCase):
    def test_build_multipart_form_data_contains_fields_and_bom_file(self) -> None:
        mod = load_module()
        body, content_type = mod.build_multipart_form_data(
            fields={
                "autoCreate": "true",
                "projectName": "Facilita-co",
                "projectVersion": "main",
            },
            file_field="bom",
            filename="sbom.cdx.json",
            file_bytes=b'{"bomFormat":"CycloneDX"}',
        )
        self.assertIn("multipart/form-data; boundary=", content_type)
        self.assertIn(b'name="autoCreate"\r\n\r\ntrue', body)
        self.assertIn(b'name="projectName"\r\n\r\nFacilita-co', body)
        self.assertIn(b'name="projectVersion"\r\n\r\nmain', body)
        self.assertIn(b'name="bom"; filename="sbom.cdx.json"', body)
        self.assertIn(b'{"bomFormat":"CycloneDX"}', body)

    def test_main_uploads_sbom_polls_and_exports_fpf_findings(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sbom.cdx.json").write_text('{"bomFormat":"CycloneDX"}', encoding="utf-8")

            fpf_payload = '{"version":"1.2","findings":[{"vulnerability":{"vulnId":"CVE-2026-0001"}}]}'
            responses = [
                _FakeResponse(200, '{"token": "abc-123"}'),
                _FakeResponse(200, '{"processing": true}'),
                _FakeResponse(200, '{"processing": false}'),
                _FakeResponse(200, '{"uuid": "proj-uuid-999"}'),
                _FakeResponse(200, fpf_payload),
            ]
            env = {
                "DEPENDENCY_TRACK_URL": "http://dtrack.local:8081",
                "DEPENDENCY_TRACK_API_KEY": "dtrack-secret",
                "DEPENDENCY_TRACK_PROJECT_NAME": "Facilita-co",
                "DEPENDENCY_TRACK_PROJECT_VERSION": "origin/main",
                "DEPENDENCY_TRACK_POLL_INTERVAL": "0",
            }
            with mock.patch.dict(os.environ, env, clear=False), mock.patch.object(
                mod.urllib.request, "urlopen", side_effect=responses
            ) as mock_urlopen:
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 0)
            urls = [call.args[0].full_url for call in mock_urlopen.call_args_list]
            self.assertEqual(
                urls,
                [
                    "http://dtrack.local:8081/api/v1/bom",
                    "http://dtrack.local:8081/api/v1/bom/token/abc-123",
                    "http://dtrack.local:8081/api/v1/bom/token/abc-123",
                    "http://dtrack.local:8081/api/v1/project/lookup?name=Facilita-co&version=main",
                    "http://dtrack.local:8081/api/v1/finding/project/proj-uuid-999/export",
                ],
            )
            self.assertEqual(mock_urlopen.call_args_list[0].args[0].get_header("X-api-key"), "dtrack-secret")

            exported = (root / "dependencytrack-findings.json").read_text(encoding="utf-8")
            self.assertEqual(exported, fpf_payload)

            summary = (root / "dependencytrack-summary.txt").read_text(encoding="utf-8").strip()
            self.assertEqual(summary, "Dependency-Track: SBOM enviado (token=abc-123, findings=1)")
            self.assertFalse((root / "dependencytrack-report.md").exists())
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Dependency-Track")
            self.assertEqual(status_data["status"], "OK")
            self.assertEqual(status_data["summary"], summary)
            self.assertEqual(status_data["error"], "")
            self.assertEqual(status_data["filename"], "sbom.cdx.json")
            self.assertEqual(status_data["project"], "Facilita-co")
            self.assertEqual(status_data["version"], "main")

    def test_main_returns_1_when_fpf_export_fails_with_403(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sbom.cdx.json").write_text('{"bomFormat":"CycloneDX"}', encoding="utf-8")

            err = urllib.error.HTTPError(
                url="http://dtrack.local:8081/api/v1/finding/project/proj-uuid-999/export",
                code=403,
                msg="Forbidden",
                hdrs=None,
                fp=io.BytesIO(b"Missing VIEW_VULNERABILITY"),
            )
            responses = [
                _FakeResponse(200, '{"token": "abc-123"}'),
                _FakeResponse(200, '{"processing": false}'),
                _FakeResponse(200, '{"uuid": "proj-uuid-999"}'),
                err,
            ]
            env = {
                "DEPENDENCY_TRACK_URL": "http://dtrack.local:8081",
                "DEPENDENCY_TRACK_API_KEY": "dtrack-secret",
                "DEPENDENCY_TRACK_POLL_INTERVAL": "0",
            }
            with mock.patch.dict(os.environ, env, clear=False), mock.patch.object(
                mod.urllib.request, "urlopen", side_effect=responses
            ):
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 1)
            self.assertFalse((root / "dependencytrack-findings.json").exists())
            self.assertFalse((root / "dependencytrack-report.md").exists())
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Dependency-Track")
            self.assertEqual(status_data["status"], "ERROR")
            self.assertIn("HTTP 403", status_data["error"])

    def test_main_skips_when_sbom_missing_or_empty(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sbom.cdx.json").write_text("", encoding="utf-8")

            with mock.patch.dict(os.environ, {"DEPENDENCY_TRACK_API_KEY": "dtrack-secret"}, clear=False):
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 0)
            summary = (root / "dependencytrack-summary.txt").read_text(encoding="utf-8").strip()
            self.assertEqual(summary, "Dependency-Track: SBOM ignorado (ausente ou vazio)")
            self.assertFalse((root / "dependencytrack-report.md").exists())
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Dependency-Track")
            self.assertEqual(status_data["status"], "SKIPPED")
            self.assertEqual(status_data["summary"], summary)
            self.assertEqual(status_data["error"], "")

    def test_main_returns_1_on_http_error(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sbom.cdx.json").write_text('{"bomFormat":"CycloneDX"}', encoding="utf-8")

            err = urllib.error.HTTPError(
                url="http://dtrack.local:8081/api/v1/bom",
                code=401,
                msg="Unauthorized",
                hdrs=None,
                fp=io.BytesIO(b"Invalid API key"),
            )
            with mock.patch.dict(os.environ, {"DEPENDENCY_TRACK_API_KEY": "bad-key"}, clear=False), mock.patch.object(
                mod.urllib.request, "urlopen", side_effect=err
            ):
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 1)
            summary = (root / "dependencytrack-summary.txt").read_text(encoding="utf-8").strip()
            self.assertEqual(summary, "Dependency-Track: falha no envio do SBOM")
            self.assertFalse((root / "dependencytrack-report.md").exists())
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Dependency-Track")
            self.assertEqual(status_data["status"], "ERROR")
            self.assertIn("HTTP 401", status_data["error"])

    def test_main_returns_1_when_api_key_missing(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            with mock.patch.dict(os.environ, {"DEPENDENCY_TRACK_API_KEY": ""}, clear=False):
                exit_code = mod.main(str(root))
            self.assertEqual(exit_code, 1)
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Dependency-Track")
            self.assertEqual(status_data["status"], "ERROR")
            self.assertEqual(status_data["error"], "DEPENDENCY_TRACK_API_KEY não definido.")

    def test_main_rejects_sbom_path_traversal(self) -> None:
        mod = load_module()
        for bad_path in ("../outside.json", "/etc/passwd"):
            with self.subTest(bad_path=bad_path), tempfile.TemporaryDirectory() as tmp:
                root = pathlib.Path(tmp)
                env = {
                    "DEPENDENCY_TRACK_API_KEY": "dtrack-secret",
                    "SBOM_FILE": bad_path,
                }
                with mock.patch.dict(os.environ, env, clear=False), mock.patch.object(
                    mod.urllib.request, "urlopen"
                ) as mock_urlopen:
                    exit_code = mod.main(str(root))

                self.assertEqual(exit_code, 1)
                mock_urlopen.assert_not_called()
                status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
                self.assertEqual(status_data["status"], "ERROR")

    def test_main_rejects_fpf_path_traversal(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sbom.cdx.json").write_text('{"bomFormat":"CycloneDX"}', encoding="utf-8")
            env = {
                "DEPENDENCY_TRACK_API_KEY": "dtrack-secret",
                "DEPENDENCY_TRACK_FPF_FILE": "../evil.json",
            }
            with mock.patch.dict(os.environ, env, clear=False), mock.patch.object(
                mod.urllib.request, "urlopen"
            ) as mock_urlopen:
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 1)
            mock_urlopen.assert_not_called()
            status_data = json.loads((root / "dependencytrack-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["status"], "ERROR")

    def test_main_allows_nested_relative_paths_within_root(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            nested_dir = root / "artifacts"
            nested_dir.mkdir(parents=True, exist_ok=True)
            (nested_dir / "sbom.cdx.json").write_text('{"bomFormat":"CycloneDX"}', encoding="utf-8")

            responses = [
                _FakeResponse(200, '{"token": "abc-123"}'),
                _FakeResponse(200, '{"processing": false}'),
                _FakeResponse(200, '{"uuid": "proj-uuid-999"}'),
                _FakeResponse(200, '{"version":"1.2","findings":[]}'),
            ]
            env = {
                "DEPENDENCY_TRACK_URL": "http://dtrack.local:8081",
                "DEPENDENCY_TRACK_API_KEY": "dtrack-secret",
                "DEPENDENCY_TRACK_POLL_INTERVAL": "0",
                "SBOM_FILE": "artifacts/sbom.cdx.json",
            }
            with mock.patch.dict(os.environ, env, clear=False), mock.patch.object(
                mod.urllib.request, "urlopen", side_effect=responses
            ):
                exit_code = mod.main(str(root))

            self.assertEqual(exit_code, 0)


if __name__ == "__main__":
    unittest.main()
