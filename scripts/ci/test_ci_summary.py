#!/usr/bin/env python3
"""Unit tests for scripts/ci/ci-summary.py."""

import importlib.util
import json
import os
import pathlib
import tempfile
import unittest

SCRIPT_PATH = pathlib.Path(__file__).resolve().parent / "ci-summary.py"


def load_module():
    spec = importlib.util.spec_from_file_location("ci_summary", SCRIPT_PATH)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


class CiSummaryTest(unittest.TestCase):
    def test_consolidates_all_four_tools_and_errors(self) -> None:
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "sonarqube-status.json").write_text(
                json.dumps({"tool": "SonarQube", "status": "OK", "summary": "QG: OK", "error": ""}),
                encoding="utf-8",
            )
            (root / "snyk-status.json").write_text(
                json.dumps({"tool": "Snyk", "status": "OK", "summary": "Snyk: 0C 0H 0M 1L", "error": ""}),
                encoding="utf-8",
            )
            (root / "trivy-status.json").write_text(
                json.dumps(
                    {
                        "tool": "Trivy",
                        "status": "OK",
                        "summary": "Trivy: 0C 0H 0M 0L (0 vuln, 0 secret, 0 misconfig)",
                        "error": "",
                    }
                ),
                encoding="utf-8",
            )
            (root / "dependencytrack-status.json").write_text(
                json.dumps(
                    {
                        "tool": "Dependency-Track",
                        "status": "OK",
                        "summary": "Dependency-Track: SBOM enviado (token=abc, findings=0)",
                        "error": "",
                    }
                ),
                encoding="utf-8",
            )
            (root / "defectdojo-status.json").write_text(
                json.dumps(
                    {
                        "tool": "DefectDojo",
                        "status": "ERROR",
                        "summary": "DefectDojo: 5 enviados, 0 ignorados, 1 falhas",
                        "error": "dependencytrack-findings.json: HTTP 400",
                    }
                ),
                encoding="utf-8",
            )

            cwd = os.getcwd()
            try:
                os.chdir(root)
                rc = mod.main()
            finally:
                os.chdir(cwd)

            self.assertEqual(rc, 0)
            report = (root / "ci-summary-report.md").read_text(encoding="utf-8")
            self.assertIn("| SonarQube | `OK` | QG: OK |", report)
            self.assertIn("| Snyk | `OK` | Snyk: 0C 0H 0M 1L |", report)
            self.assertIn("| Trivy | `OK` | Trivy: 0C 0H 0M 0L (0 vuln, 0 secret, 0 misconfig) |", report)
            self.assertIn(
                "| Dependency-Track | `OK` | Dependency-Track: SBOM enviado (token=abc, findings=0) |",
                report,
            )
            self.assertIn("| DefectDojo | `ERROR` | DefectDojo: 5 enviados, 0 ignorados, 1 falhas |", report)
            self.assertIn("## Erros", report)
            self.assertIn("- **DefectDojo:** dependencytrack-findings.json: HTTP 400", report)


if __name__ == "__main__":
    unittest.main()
