#!/usr/bin/env python3
"""Unit tests for scripts/ci/defectdojo-upload.py."""

import importlib.util
import io
import json
import os
import pathlib
import tempfile
import unittest
from unittest import mock
import urllib.error


def _load_module():
    path = pathlib.Path(__file__).with_name("defectdojo-upload.py")
    spec = importlib.util.spec_from_file_location("defectdojo_upload", path)
    module = importlib.util.module_from_spec(spec)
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


class DefectDojoUploadTest(unittest.TestCase):
    def setUp(self):
        self.mod = _load_module()

    def test_build_multipart_form_data_contains_fields_and_file(self):
        body, content_type = self.mod.build_multipart_form_data(
            fields={"scan_type": "Snyk Scan", "active": "true"},
            file_field="file",
            filename="snyk-frontend.json",
            file_bytes=b'{"vulnerabilities": []}',
        )
        self.assertTrue(content_type.startswith("multipart/form-data; boundary="))
        self.assertIn(b'name="scan_type"', body)
        self.assertIn(b"Snyk Scan", body)
        self.assertIn(b'name="file"; filename="snyk-frontend.json"', body)
        self.assertIn(b'{"vulnerabilities": []}', body)

    def test_report_specs_cover_sonarqube_snyk_trivy_and_dependencytrack(self):
        by_file = {spec["filename"]: spec for spec in self.mod.REPORT_SPECS}
        self.assertEqual(by_file["sonarqube-report.sarif"]["scan_type"], "SARIF")
        self.assertEqual(by_file["snyk-maven.json"]["scan_type"], "Snyk Scan")
        self.assertEqual(by_file["snyk-code.json"]["scan_type"], "SARIF")
        self.assertEqual(by_file["trivy-report.json"]["scan_type"], "Trivy Scan")
        self.assertEqual(
            by_file["dependencytrack-findings.json"]["scan_type"],
            "Dependency Track Finding Packaging Format (FPF) Export",
        )

    def test_missing_api_key_returns_1(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            with mock.patch.dict(os.environ, {}, clear=True):
                rc = self.mod.main(workdir=tmpdir)
        self.assertEqual(rc, 1)

    def test_skips_missing_or_empty_reports_and_uploads_present_ones(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = pathlib.Path(tmpdir)
            (tmp / "snyk-maven.json").write_text('{"vulnerabilities": []}', encoding="utf-8")
            (tmp / "snyk-code.json").write_text("", encoding="utf-8")  # empty -> skip
            (tmp / "trivy-report.json").write_text('{"Results": []}', encoding="utf-8")

            captured_requests = []

            class _FakeResponse:
                status = 201

                def __enter__(self):
                    return self

                def __exit__(self, *args):
                    return False

                def read(self):
                    return json.dumps({"test": 42, "engagement_id": 7}).encode("utf-8")

            def _fake_urlopen(req, timeout=30):
                captured_requests.append(req)
                return _FakeResponse()

            env = {
                "DEFECTDOJO_URL": "http://defectdojo.local:8080/",
                "DEFECTDOJO_API_KEY": "secret-token",
                "DEFECTDOJO_PRODUCT_NAME": "Facilita-co",
                "DEFECTDOJO_PRODUCT_TYPE_NAME": "Research and Development",
                "DEFECTDOJO_ENGAGEMENT_NAME": "Jenkins CI",
                "GIT_BRANCH": "main",
                "GIT_COMMIT": "abc1234",
                "BUILD_NUMBER": "99",
            }
            with mock.patch.dict(os.environ, env, clear=True):
                with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=_fake_urlopen):
                    rc = self.mod.main(workdir=tmpdir)

            self.assertEqual(rc, 0)
            self.assertEqual(len(captured_requests), 2)
            for req in captured_requests:
                self.assertEqual(req.full_url, "http://defectdojo.local:8080/api/v2/reimport-scan/")
                self.assertEqual(req.get_header("Authorization"), "Token secret-token")
                self.assertIn(b"auto_create_context", req.data)
                self.assertIn(b"close_old_findings", req.data)
                self.assertIn(b"close_old_findings_product_scope", req.data)
                self.assertIn(b"abc1234", req.data)

            summary = (tmp / "defectdojo-summary.txt").read_text(encoding="utf-8")
            status_data = json.loads((tmp / "defectdojo-status.json").read_text(encoding="utf-8"))
            self.assertIn("DefectDojo: 2 enviados", summary)
            self.assertIn("3 ignorados", summary)
            self.assertEqual(status_data["status"], "OK")
            by_name = {r["filename"]: r for r in status_data["results"]}
            self.assertEqual(by_name["snyk-maven.json"]["status"], "UPLOADED")
            self.assertEqual(by_name["trivy-report.json"]["status"], "UPLOADED")
            self.assertEqual(by_name["sonarqube-report.sarif"]["status"], "SKIPPED")

    def test_http_error_returns_1_and_records_failure(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = pathlib.Path(tmpdir)
            (tmp / "trivy-report.json").write_text('{"Results": []}', encoding="utf-8")

            err = urllib.error.HTTPError(
                url="http://localhost:8080/api/v2/reimport-scan/",
                code=400,
                msg="Bad Request",
                hdrs=None,
                fp=io.BytesIO(b'{"detail": "Invalid scan_type"}'),
            )

            env = {"DEFECTDOJO_API_KEY": "secret-token"}
            with mock.patch.dict(os.environ, env, clear=True):
                with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=err):
                    rc = self.mod.main(workdir=tmpdir)

            self.assertEqual(rc, 1)
            status_data = json.loads((tmp / "defectdojo-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["status"], "ERROR")
            self.assertIn("HTTP 400", status_data["error"])

    def test_sync_github_issue_creates_consolidated_issue_when_findings_active(self):
        findings_resp = {
            "results": [
                {
                    "id": 1,
                    "title": "Path Traversal in dependencytrack-upload.py",
                    "severity": "Low",
                    "file_path": "scripts/ci/dependencytrack-upload.py",
                    "line": 234,
                }
            ]
        }
        requests_made = []

        def fake_urlopen(req, timeout=30):
            body = req.data.decode("utf-8") if req.data else ""
            requests_made.append((req.get_method(), req.full_url, body))
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, json.dumps(findings_resp))
            if req.get_method() == "GET" and "api.github.com" in req.full_url:
                return _FakeResponse(200, "[]")
            if req.get_method() == "POST" and "api.github.com" in req.full_url:
                return _FakeResponse(201, '{"number": 140}')
            raise AssertionError(f"Unexpected request: {req.get_method()} {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            result = self.mod.sync_github_issue(
                base_url="http://localhost:8080",
                api_key="dojo-token",
                product_name="Facilita-co",
                github_token="ghp_test",
                github_repo="GustavoGGF/Facilita-co",
                branch="fix/133",
                build_id="4",
                commit="abc1234",
            )

        self.assertIn("140", result)
        findings_calls = [r for r in requests_made if "api/v2/findings/" in r[1]]
        self.assertEqual(len(findings_calls), 1)
        self.assertIn("ordering=numerical_severity", findings_calls[0][1])
        post_calls = [r for r in requests_made if r[0] == "POST"]
        self.assertEqual(len(post_calls), 1)
        payload = json.loads(post_calls[0][2])
        self.assertIn("<!-- defectdojo-jenkins-issue -->", payload["body"])
        self.assertIn("Path Traversal in dependencytrack-upload.py", payload["body"])
        self.assertEqual(payload["labels"], ["security"])

    def test_sync_github_issue_updates_existing_issue_when_findings_active(self):
        findings_resp = {
            "results": [
                {"id": 2, "title": "SQL Injection", "severity": "High", "file_path": "app.php", "line": 10}
            ]
        }
        existing = [{"number": 140, "body": "<!-- defectdojo-jenkins-issue -->\nold"}]
        requests_made = []

        def fake_urlopen(req, timeout=30):
            body = req.data.decode("utf-8") if req.data else ""
            requests_made.append((req.get_method(), req.full_url, body))
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, json.dumps(findings_resp))
            if req.get_method() == "GET" and "api.github.com" in req.full_url:
                return _FakeResponse(200, json.dumps(existing))
            if req.get_method() == "PATCH" and req.full_url.endswith("/issues/140"):
                return _FakeResponse(200, '{"number": 140}')
            raise AssertionError(f"Unexpected request: {req.get_method()} {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            self.mod.sync_github_issue(
                base_url="http://localhost:8080",
                api_key="dojo-token",
                product_name="Facilita-co",
                github_token="ghp_test",
                github_repo="GustavoGGF/Facilita-co",
                branch="fix/133",
                build_id="5",
                commit="def5678",
            )

        patch_calls = [r for r in requests_made if r[0] == "PATCH"]
        self.assertEqual(len(patch_calls), 1)
        self.assertTrue(patch_calls[0][1].endswith("/repos/GustavoGGF/Facilita-co/issues/140"))

    def test_sync_github_issue_closes_existing_issue_when_zero_findings(self):
        existing = [{"number": 140, "body": "<!-- defectdojo-jenkins-issue -->\nold"}]
        requests_made = []

        def fake_urlopen(req, timeout=30):
            body = req.data.decode("utf-8") if req.data else ""
            requests_made.append((req.get_method(), req.full_url, body))
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            if req.get_method() == "GET" and "api.github.com" in req.full_url:
                return _FakeResponse(200, json.dumps(existing))
            if req.get_method() == "PATCH" and req.full_url.endswith("/issues/140"):
                return _FakeResponse(200, '{"number": 140, "state": "closed"}')
            raise AssertionError(f"Unexpected request: {req.get_method()} {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            self.mod.sync_github_issue(
                base_url="http://localhost:8080",
                api_key="dojo-token",
                product_name="Facilita-co",
                github_token="ghp_test",
                github_repo="GustavoGGF/Facilita-co",
                branch="fix/133",
                build_id="6",
                commit="ghi9012",
            )

        patch_calls = [r for r in requests_made if r[0] == "PATCH"]
        self.assertEqual(len(patch_calls), 1)
        self.assertEqual(json.loads(patch_calls[0][2])["state"], "closed")

    def test_sync_github_issue_opens_issue_when_only_sonarqube_coverage_fails(self):
        requests_made = []

        def fake_urlopen(req, timeout=30):
            body = req.data.decode("utf-8") if req.data else ""
            requests_made.append((req.get_method(), req.full_url, body))
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            if req.get_method() == "GET" and "api.github.com" in req.full_url:
                return _FakeResponse(200, "[]")
            if req.get_method() == "POST" and "api.github.com" in req.full_url:
                return _FakeResponse(201, '{"number": 141}')
            raise AssertionError(f"Unexpected request: {req.get_method()} {req.full_url}")

        with tempfile.TemporaryDirectory() as tmpdir:
            root = pathlib.Path(tmpdir)
            (root / "sonarqube-status.json").write_text(
                json.dumps({"tool": "SonarQube", "status": "UNSTABLE", "summary": "QG: ERROR | Cov: 74.5% (New: 63.5%)"}),
                encoding="utf-8",
            )
            with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
                self.mod.sync_github_issue(
                    base_url="http://localhost:8080",
                    api_key="dojo-token",
                    product_name="Facilita-co",
                    github_token="ghp_test",
                    github_repo="GustavoGGF/Facilita-co",
                    branch="fix/133",
                    build_id="7",
                    commit="abc1234",
                    root=root,
                )

        post_calls = [r for r in requests_made if r[0] == "POST"]
        self.assertEqual(len(post_calls), 1)
        payload = json.loads(post_calls[0][2])
        self.assertIn("Qualidade / Cobertura (SonarQube)", payload["body"])
        self.assertIn("New: 63.5%", payload["body"])

    def test_sync_github_issue_keeps_issue_open_when_zero_findings_but_sonarqube_unstable(self):
        existing = [{"number": 140, "body": "<!-- defectdojo-jenkins-issue -->\nold"}]
        requests_made = []

        def fake_urlopen(req, timeout=30):
            body = req.data.decode("utf-8") if req.data else ""
            requests_made.append((req.get_method(), req.full_url, body))
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            if req.get_method() == "GET" and "api.github.com" in req.full_url:
                return _FakeResponse(200, json.dumps(existing))
            if req.get_method() == "PATCH" and req.full_url.endswith("/issues/140"):
                return _FakeResponse(200, '{"number": 140}')
            raise AssertionError(f"Unexpected request: {req.get_method()} {req.full_url}")

        with tempfile.TemporaryDirectory() as tmpdir:
            root = pathlib.Path(tmpdir)
            (root / "sonarqube-status.json").write_text(
                json.dumps({"tool": "SonarQube", "status": "UNSTABLE", "summary": "QG: ERROR | Cov: 74.5% (New: 63.5%)"}),
                encoding="utf-8",
            )
            with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
                self.mod.sync_github_issue(
                    base_url="http://localhost:8080",
                    api_key="dojo-token",
                    product_name="Facilita-co",
                    github_token="ghp_test",
                    github_repo="GustavoGGF/Facilita-co",
                    branch="fix/133",
                    build_id="8",
                    commit="def5678",
                    root=root,
                )

        patch_calls = [r for r in requests_made if r[0] == "PATCH"]
        self.assertEqual(len(patch_calls), 1)
        payload = json.loads(patch_calls[0][2])
        self.assertNotIn("state", payload)
        self.assertIn("Qualidade / Cobertura (SonarQube)", payload["body"])

    def test_build_issue_body_orders_findings_by_severity_critical_first(self):
        findings = [
            {"title": "Info item", "severity": "Info"},
            {"title": "Medium item", "severity": "Medium"},
            {"title": "Critical item", "severity": "Critical"},
            {"title": "Low item", "severity": "Low"},
            {"title": "High item", "severity": "High"},
        ]
        body = self.mod._build_issue_body(findings, branch="main", build_id="1", commit="abc1234")
        pos_critical = body.index("[CRITICAL]")
        pos_high = body.index("[HIGH]")
        pos_medium = body.index("[MEDIUM]")
        pos_low = body.index("[LOW]")
        pos_info = body.index("[INFO]")
        self.assertLess(pos_critical, pos_high)
        self.assertLess(pos_high, pos_medium)
        self.assertLess(pos_medium, pos_low)
        self.assertLess(pos_low, pos_info)

    def test_fetch_active_findings_filters_by_engagement_when_found(self):
        urls = []

        def fake_urlopen(req, timeout=30):
            urls.append(req.full_url)
            if "api/v2/products/" in req.full_url:
                return _FakeResponse(200, '{"results": [{"id": 7, "name": "ParkPulse"}]}')
            if "api/v2/engagements/" in req.full_url:
                return _FakeResponse(200, '{"results": [{"id": 42, "name": "Jenkins CI"}]}')
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": [{"title": "Finding 1", "severity": "High"}]}')
            raise AssertionError(f"Unexpected URL: {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            results = self.mod._fetch_active_findings(
                "http://localhost:8080",
                "dojo-token",
                "ParkPulse",
                engagement_name="Jenkins CI",
            )

        self.assertEqual(len(results), 1)
        self.assertEqual(len(urls), 3)
        self.assertIn("api/v2/products/", urls[0])
        self.assertIn("name=ParkPulse", urls[0])
        self.assertIn("api/v2/engagements/", urls[1])
        self.assertIn("name=Jenkins+CI", urls[1])
        self.assertIn("product=7", urls[1])
        self.assertIn("test__engagement=42", urls[2])

    def test_fetch_active_findings_falls_back_when_engagement_not_found(self):
        urls = []

        def fake_urlopen(req, timeout=30):
            urls.append(req.full_url)
            if "api/v2/products/" in req.full_url:
                return _FakeResponse(200, '{"results": [{"id": 7, "name": "ParkPulse"}]}')
            if "api/v2/engagements/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            raise AssertionError(f"Unexpected URL: {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            results = self.mod._fetch_active_findings(
                "http://localhost:8080",
                "dojo-token",
                "ParkPulse",
                engagement_name="Jenkins CI",
            )

        self.assertEqual(results, [])
        self.assertEqual(len(urls), 3)
        self.assertNotIn("test__engagement=", urls[2])

    def test_fetch_active_findings_falls_back_when_product_not_found(self):
        urls = []

        def fake_urlopen(req, timeout=30):
            urls.append(req.full_url)
            if "api/v2/products/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            if "api/v2/findings/" in req.full_url:
                return _FakeResponse(200, '{"results": []}')
            raise AssertionError(f"Unexpected URL: {req.full_url}")

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            results = self.mod._fetch_active_findings(
                "http://localhost:8080",
                "dojo-token",
                "ParkPulse",
                engagement_name="Jenkins CI",
            )

        self.assertEqual(results, [])
        self.assertEqual(len(urls), 2)
        self.assertIn("api/v2/products/", urls[0])
        self.assertIn("api/v2/findings/", urls[1])
        self.assertNotIn("test__engagement=", urls[1])


    def test_fetch_active_findings_paginates_absolute_and_relative_next_urls(self):
        urls = []
        pages = [
            json.dumps({
                "next": "http://localhost:8080/api/v2/findings/?limit=100&offset=100",
                "results": [{"id": 1, "severity": "Critical"}],
            }),
            json.dumps({
                "next": "/api/v2/findings/?limit=100&offset=200",
                "results": [{"id": 2, "severity": "High"}],
            }),
            json.dumps({
                "next": None,
                "results": [{"id": 3, "severity": "Medium"}],
            }),
        ]

        def fake_urlopen(req, timeout=30):
            urls.append(req.full_url)
            return _FakeResponse(200, pages.pop(0))

        with mock.patch.object(self.mod.urllib.request, "urlopen", side_effect=fake_urlopen):
            results = self.mod._fetch_active_findings("http://localhost:8080", "dojo-token", "ParkPulse")

        self.assertEqual([r["id"] for r in results], [1, 2, 3])
        self.assertEqual(len(urls), 3)
        self.assertEqual(urls[1], "http://localhost:8080/api/v2/findings/?limit=100&offset=100")
        self.assertEqual(urls[2], "http://localhost:8080/api/v2/findings/?limit=100&offset=200")


    def test_build_issue_body_truncation_notice_and_total_counts(self):
        findings = (
            [{"severity": "Low", "title": f"low-{i}"} for i in range(15)]
            + [{"severity": "Medium", "title": f"med-{i}"} for i in range(20)]
            + [{"severity": "High", "title": f"high-{i}"} for i in range(15)]
            + [{"severity": "Critical", "title": f"crit-{i}"} for i in range(5)]
        )
        body = self.mod._build_issue_body(findings, "fix/test", "12", "abcdef123456")
        self.assertIn("| 5 | 15 | 20 | 15 | 0 |", body)
        self.assertIn("## Achados Ativos (55)", body)
        self.assertEqual(body.count("- [ ] **["), 50)
        self.assertIn("crit-0", body)
        self.assertIn("high-0", body)
        self.assertIn("Exibindo os 50 achados mais críticos de 55 ativos", body)

        short_body = self.mod._build_issue_body(findings[:10], "fix/test", "12", "abcdef123456")
        self.assertNotIn("Exibindo os 50 achados mais críticos", short_body)


if __name__ == "__main__":
    unittest.main()
