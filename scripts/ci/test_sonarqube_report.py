import importlib.util
import pathlib
import tempfile
import unittest


SCRIPT_PATH = pathlib.Path(__file__).resolve().parent / "sonarqube-report.py"


def load_module():
    spec = importlib.util.spec_from_file_location("sonarqube_report", SCRIPT_PATH)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class SonarQubeReportTest(unittest.TestCase):
    def test_parse_report_task_extracts_task_id_and_project_key(self):
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmpdir:
            task_file = pathlib.Path(tmpdir) / "report-task.txt"
            task_file.write_text(
                "projectKey=facilita-co\n"
                "serverUrl=http://host.docker.internal:9000\n"
                "ceTaskId=task-123\n"
                "dashboardUrl=http://host.docker.internal:9000/dashboard?id=facilita-co\n",
                encoding="utf-8",
            )
            data = mod.parse_report_task(str(task_file), base_dir=pathlib.Path(tmpdir))
            self.assertEqual(data["projectKey"], "facilita-co")
            self.assertEqual(data["ceTaskId"], "task-123")

    def test_parse_report_task_rejects_path_traversal(self):
        mod = load_module()
        with tempfile.TemporaryDirectory() as tmpdir:
            base_dir = pathlib.Path(tmpdir)
            with self.assertRaises(ValueError):
                mod.parse_report_task("../outside.txt", base_dir=base_dir)
            with self.assertRaises(ValueError):
                mod.parse_report_task("/etc/passwd", base_dir=base_dir)

    def test_extract_measures_handles_period_and_flat_values(self):
        mod = load_module()
        payload = {
            "component": {
                "measures": [
                    {"metric": "coverage", "value": "74.9"},
                    {"metric": "new_coverage", "period": {"index": 1, "value": "92.7"}},
                    {"metric": "duplicated_lines_density", "value": "0.2"},
                    {"metric": "bugs", "value": "1"},
                    {"metric": "vulnerabilities", "value": "0"},
                    {"metric": "code_smells", "value": "3"},
                    {"metric": "security_hotspots", "value": "2"},
                ]
            }
        }
        metrics = mod.extract_measures(payload)
        self.assertEqual(metrics["coverage"], "74.9")
        self.assertEqual(metrics["new_coverage"], "92.7")
        self.assertEqual(metrics["duplicated_lines_density"], "0.2")
        self.assertEqual(metrics["bugs"], "1")
        self.assertEqual(metrics["code_smells"], "3")

    def test_build_summary(self):
        mod = load_module()
        metrics = {
            "coverage": "74.9",
            "new_coverage": "65.0",
            "duplicated_lines_density": "0.2",
            "bugs": "1",
            "vulnerabilities": "0",
            "code_smells": "2",
            "security_hotspots": "0",
        }
        summary = mod.build_summary("ERROR", metrics)
        self.assertIn("QG: ERROR", summary)
        self.assertIn("Cov: 74.9%", summary)
        self.assertIn("New: 65.0%", summary)
        self.assertIn("Dup: 0.2%", summary)
        self.assertIn("Bugs: 1", summary)

    def test_build_sarif_report_maps_issues_and_severities(self):
        mod = load_module()
        issues_data = {
            "total": 2,
            "issues": [
                {
                    "rule": "typescript:S1481",
                    "severity": "MAJOR",
                    "type": "CODE_SMELL",
                    "component": "facilita-co:frontend/src/app/app.ts",
                    "line": 42,
                    "message": "Remove unused variable",
                },
                {
                    "rule": "php:S3649",
                    "severity": "CRITICAL",
                    "type": "VULNERABILITY",
                    "component": "facilita-co:backend/app/Http/Controller.php",
                    "line": 15,
                    "message": "SQL injection risk",
                },
            ],
        }
        sarif = mod.build_sarif_report(issues_data, "facilita-co")
        self.assertEqual(sarif["version"], "2.1.0")
        run = sarif["runs"][0]
        self.assertEqual(run["tool"]["driver"]["name"], "SonarQube")
        self.assertEqual(len(run["results"]), 2)
        self.assertEqual(run["results"][0]["level"], "warning")
        self.assertEqual(
            run["results"][0]["locations"][0]["physicalLocation"]["artifactLocation"]["uri"],
            "frontend/src/app/app.ts",
        )
        self.assertEqual(run["results"][0]["locations"][0]["physicalLocation"]["region"]["startLine"], 42)
        self.assertEqual(run["results"][1]["level"], "error")
        self.assertEqual(run["results"][1]["ruleId"], "php:S3649")

    def test_wait_for_ce_task_polls_until_success(self):
        mod = load_module()
        responses = [
            {"task": {"status": "IN_PROGRESS"}},
            {"task": {"status": "SUCCESS"}},
        ]
        orig_api_get = mod.api_get
        orig_sleep = mod.time.sleep
        try:
            mod.api_get = lambda base_url, token, endpoint: responses.pop(0)
            mod.time.sleep = lambda _: None
            status = mod.wait_for_ce_task("http://sonar:9000", "tok", "task-123", timeout_s=10)
            self.assertEqual(status, "SUCCESS")
            self.assertEqual(len(responses), 0)
        finally:
            mod.api_get = orig_api_get
            mod.time.sleep = orig_sleep

    def test_wait_for_project_ce_queue_waits_until_queue_empty_and_success(self):
        mod = load_module()
        responses = [
            {"queue": [{"id": "task-99", "status": "PENDING"}], "current": {"status": "SUCCESS"}},
            {"queue": [], "current": {"status": "SUCCESS"}},
        ]
        called_endpoints = []
        orig_api_get = mod.api_get
        orig_sleep = mod.time.sleep
        try:
            def fake_api_get(base_url, token, endpoint):
                called_endpoints.append(endpoint)
                return responses.pop(0)

            mod.api_get = fake_api_get
            mod.time.sleep = lambda _: None
            status = mod.wait_for_project_ce_queue("http://sonar:9000", "tok", "facilita-co", timeout_s=10)
            self.assertEqual(status, "SUCCESS")
            self.assertEqual(called_endpoints, [
                "/api/ce/component?component=facilita-co",
                "/api/ce/component?component=facilita-co",
            ])
        finally:
            mod.api_get = orig_api_get
            mod.time.sleep = orig_sleep

    def test_wait_for_project_ce_queue_returns_timeout_when_queue_never_empties(self):
        mod = load_module()
        orig_api_get = mod.api_get
        orig_sleep = mod.time.sleep
        orig_time = mod.time.time
        clock = iter([0.0, 1.0, 11.0])
        try:
            mod.api_get = lambda base_url, token, endpoint: {"queue": [{"id": "t1"}], "current": {}}
            mod.time.sleep = lambda _: None
            mod.time.time = lambda: next(clock)
            status = mod.wait_for_project_ce_queue("http://sonar:9000", "tok", "facilita-co", timeout_s=10)
            self.assertEqual(status, "TIMEOUT")
        finally:
            mod.api_get = orig_api_get
            mod.time.sleep = orig_sleep
            mod.time.time = orig_time


    def test_fetch_all_issues_paginates_multiple_pages(self):
        mod = load_module()
        responses = [
            {"total": 3, "issues": [{"rule": "java:S1"}, {"rule": "java:S2"}]},
            {"total": 3, "issues": [{"rule": "java:S3"}]},
        ]
        called_endpoints = []
        orig_api_get = mod.api_get
        try:
            def fake_api_get(base_url, token, endpoint):
                called_endpoints.append(endpoint)
                return responses.pop(0)

            mod.api_get = fake_api_get
            result = mod.fetch_all_issues("http://sonar:9000", "tok", "parkpulse", page_size=2, max_pages=5)
            self.assertEqual(result["total"], 3)
            self.assertEqual([i["rule"] for i in result["issues"]], ["java:S1", "java:S2", "java:S3"])
            self.assertEqual(called_endpoints, [
                "/api/issues/search?componentKeys=parkpulse&resolved=false&ps=2&p=1",
                "/api/issues/search?componentKeys=parkpulse&resolved=false&ps=2&p=2",
            ])
        finally:
            mod.api_get = orig_api_get


if __name__ == "__main__":
    unittest.main()
