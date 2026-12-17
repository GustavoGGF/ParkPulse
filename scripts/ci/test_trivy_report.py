#!/usr/bin/env python3
"""Unit tests for scripts/ci/trivy-report.py."""

import importlib.util
import json
import os
import pathlib
import tempfile
import unittest
from unittest import mock

SCRIPT_PATH = pathlib.Path(__file__).resolve().parent / "trivy-report.py"


def load_module():
    spec = importlib.util.spec_from_file_location("trivy_report", SCRIPT_PATH)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


class TrivyReportTest(unittest.TestCase):
    def test_main_reports_ok_when_no_findings(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "trivy-report.json").write_text(json.dumps({"Results": []}), encoding="utf-8")

            with mock.patch.dict(os.environ, {"TRIVY_EXIT_CODE": "0"}, clear=False):
                rc = mod.main(str(root))

            self.assertEqual(rc, 0)
            summary = (root / "trivy-summary.txt").read_text(encoding="utf-8").strip()
            self.assertEqual(summary, "Trivy: 0C 0H 0M 0L (0 vuln, 0 secret, 0 misconfig)")
            status_data = json.loads((root / "trivy-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Trivy")
            self.assertEqual(status_data["status"], "OK")
            self.assertEqual(status_data["summary"], summary)
            self.assertEqual(status_data["error"], "")

    def test_main_counts_vulnerabilities_secrets_and_misconfigs_with_warn(self) -> None:
        mod = load_module()
        payload = {
            "Results": [
                {
                    "Vulnerabilities": [{"Severity": "CRITICAL"}],
                    "Secrets": [{"Severity": "HIGH"}],
                    "Misconfigurations": [{"Severity": "MEDIUM"}],
                }
            ]
        }
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "trivy-report.json").write_text(json.dumps(payload), encoding="utf-8")

            with mock.patch.dict(os.environ, {"TRIVY_EXIT_CODE": "2"}, clear=False):
                rc = mod.main(str(root))

            self.assertEqual(rc, 0)
            summary = (root / "trivy-summary.txt").read_text(encoding="utf-8").strip()
            self.assertEqual(summary, "Trivy: 1C 1H 1M 0L (1 vuln, 1 secret, 1 misconfig)")
            status_data = json.loads((root / "trivy-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["status"], "WARN")
            self.assertEqual(status_data["error"], "")

    def test_main_reports_error_when_report_missing_or_exit_code_invalid(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            with mock.patch.dict(os.environ, {"TRIVY_EXIT_CODE": "1"}, clear=False):
                rc = mod.main(str(root))

            self.assertEqual(rc, 1)
            status_data = json.loads((root / "trivy-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Trivy")
            self.assertEqual(status_data["status"], "ERROR")
            self.assertTrue(status_data["error"])

    def test_main_rejects_path_traversal_in_report_file(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            with mock.patch.dict(
                os.environ,
                {"TRIVY_EXIT_CODE": "0", "TRIVY_REPORT_FILE": "../escape.json"},
                clear=False,
            ):
                rc = mod.main(str(root))

            self.assertEqual(rc, 1)
            status_data = json.loads((root / "trivy-status.json").read_text(encoding="utf-8"))
            self.assertEqual(status_data["tool"], "Trivy")
            self.assertEqual(status_data["status"], "ERROR")
            self.assertIn("fora do diretório de trabalho", status_data["error"])


if __name__ == "__main__":
    unittest.main()
