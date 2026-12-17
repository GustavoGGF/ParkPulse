import importlib.util
import json
import pathlib
import tempfile
import unittest


SCRIPT_PATH = pathlib.Path(__file__).resolve().parent / "snyk-report.py"


def load_module():
    spec = importlib.util.spec_from_file_location("snyk_report", SCRIPT_PATH)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class SnykReportTest(unittest.TestCase):
    def test_parse_oss_report_deduplicates_and_counts_severities(self):
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmpdir:
            p = pathlib.Path(tmpdir) / "snyk-frontend.json"
            p.write_text(
                json.dumps(
                    {
                        "vulnerabilities": [
                            {
                                "id": "SNYK-JS-FOO-1",
                                "title": "Prototype Pollution",
                                "severity": "high",
                                "packageName": "foo",
                                "version": "1.0.0",
                                "fixedIn": ["1.0.1"],
                            },
                            {
                                "id": "SNYK-JS-FOO-1",
                                "title": "Prototype Pollution",
                                "severity": "high",
                                "packageName": "foo",
                                "version": "1.0.0",
                                "fixedIn": ["1.0.1"],
                            },
                            {
                                "id": "SNYK-JS-BAR-2",
                                "title": "ReDoS",
                                "severity": "medium",
                                "packageName": "bar",
                                "version": "2.0.0",
                                "fixedIn": [],
                            },
                        ]
                    }
                ),
                encoding="utf-8",
            )
            counts, findings, note = mod.parse_oss_file(str(p), "Frontend")
            self.assertEqual(counts, {"critical": 0, "high": 1, "medium": 1, "low": 0})
            self.assertEqual(len(findings), 2)
            self.assertEqual(note, "")

    def test_parse_code_report_handles_sarif_and_disabled_error(self):
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmpdir:
            sarif = pathlib.Path(tmpdir) / "snyk-code.json"
            sarif.write_text(
                json.dumps(
                    {
                        "runs": [
                            {
                                "results": [
                                    {
                                        "ruleId": "javascript/XSS",
                                        "level": "error",
                                        "message": {"text": "Potential XSS"},
                                        "locations": [
                                            {
                                                "physicalLocation": {
                                                    "artifactLocation": {"uri": "frontend/src/app.ts"},
                                                    "region": {"startLine": 15},
                                                }
                                            }
                                        ],
                                    }
                                ]
                            }
                        ]
                    }
                ),
                encoding="utf-8",
            )
            counts, findings, note = mod.parse_code_file(str(sarif))
            self.assertEqual(counts["high"], 1)
            self.assertEqual(len(findings), 1)
            self.assertIn("frontend/src/app.ts:15", findings[0]["location"])
            self.assertEqual(note, "")

            err_file = pathlib.Path(tmpdir) / "snyk-code-err.json"
            err_file.write_text(json.dumps({"ok": False, "error": "Snyk Code is not enabled"}), encoding="utf-8")
            counts2, findings2, note2 = mod.parse_code_file(str(err_file))
            self.assertEqual(counts2, {"critical": 0, "high": 0, "medium": 0, "low": 0})
            self.assertEqual(findings2, [])
            self.assertIn("Snyk Code is not enabled", note2)

    def test_build_summary(self):
        mod = load_module()
        totals = {"critical": 0, "high": 1, "medium": 2, "low": 0}
        self.assertEqual(mod.build_summary(totals), "Snyk: 0C 1H 2M 0L")


if __name__ == "__main__":
    unittest.main()
