import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import run_experiments as runner


class RunnerTests(unittest.TestCase):
    def test_load_config_resolves_prompt_paths(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            prompts = root / "prompts"
            prompts.mkdir()
            (prompts / "first.json").write_text(
                json.dumps({"id": "first", "system": "분류", "user": "{{text}}"}),
                encoding="utf-8",
            )
            (prompts / "second.txt").write_text("입력: {{text}}", encoding="utf-8")
            config_path = root / "config.json"
            config_path.write_text(
                json.dumps({"models": ["model"], "prompts": ["prompts/first.json", "prompts/second.txt"]}),
                encoding="utf-8",
            )

            config = runner.load_config(config_path)

        self.assertEqual([prompt["id"] for prompt in config["prompts"]], ["first", "second"])
        self.assertEqual(config["prompts"][1]["user"], "입력: {{text}}")

    def test_job_execution_and_summary(self):
        config = {
            "base_url": "http://localhost:11434",
            "models": ["test-model"],
            "prompts": [{"id": "p1", "system": "분류", "user": "{{text}}"}],
            "parameter_grid": {"temperature": [0]},
            "expected_field": "expected",
        }
        rows = [{"id": "a", "text": "좋아요", "expected": "positive"}]
        job = runner.build_jobs(config, rows)[0]
        fake_response = {
            "message": {"role": "assistant", "content": "positive"},
            "done": True,
            "done_reason": "stop",
            "prompt_eval_count": 10,
            "eval_count": 2,
            "eval_duration": 100_000_000,
        }
        with patch.object(runner, "http_json", return_value=fake_response) as call:
            result = runner.execute_job(job, config)
        self.assertEqual(call.call_args.args[0], "http://localhost:11434/api/chat")
        self.assertEqual(result["status"], "ok")
        self.assertTrue(result["exact_match"])
        self.assertEqual(result["tokens_per_second"], 20.0)

        with tempfile.TemporaryDirectory() as directory:
            results = Path(directory) / "results.jsonl"
            summary = Path(directory) / "summary.csv"
            runner.append_result(results, result)
            self.assertIn(job["experiment_id"], runner.completed_ids(results))
            runner.write_summary(results, summary)
            content = summary.read_text(encoding="utf-8-sig")
            self.assertIn("exact_match_rate", content)
            self.assertIn("1.0", content)

    def test_missing_expected_field_does_not_discard_model_result(self):
        config = {
            "models": ["test-model"],
            "prompts": [{"id": "p1", "user": "{{text}}"}],
            "expected_field": "expected",
        }
        job = runner.build_jobs(config, [{"text": "입력"}])[0]
        fake_response = {"message": {"content": "응답"}}

        with patch.object(runner, "http_json", return_value=fake_response):
            result = runner.execute_job(job, config)

        self.assertEqual(result["status"], "ok")
        self.assertEqual(result["output"], "응답")
        self.assertIn("expected_field 'expected'", result["scoring_error"])
        self.assertNotIn("exact_match", result)

    def test_nested_template(self):
        self.assertEqual(runner.render("제목={{meta.title}}", {"meta": {"title": "테스트"}}), "제목=테스트")

    def test_template_keys_are_case_insensitive(self):
        row = {"date_evidence": "3일 전", "meta": {"Title": "테스트"}}
        self.assertEqual(
            runner.render("{{DATE_EVIDENCE}} / {{META.title}}", row),
            "3일 전 / 테스트",
        )

    def test_build_jobs_accepts_prompt_paths_from_notebook_config(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            prompt_path = root / "prompt.json"
            prompt_path.write_text(
                json.dumps({"id": "path-prompt", "user": "{{text}}"}),
                encoding="utf-8",
            )
            config = {
                "models": ["model"],
                "prompts": ["prompt.json"],
                "_config_dir": str(root),
            }

            job = runner.build_jobs(config, [{"text": "테스트"}])[0]

        self.assertEqual(job["prompt_id"], "path-prompt")
        self.assertEqual(config["prompts"][0]["user"], "{{text}}")

    def test_id_changes_when_prompt_or_data_changes(self):
        base = {
            "models": ["model"],
            "prompts": [{"id": "p1", "user": "{{text}}"}],
        }
        first = runner.build_jobs(base, [{"text": "A"}])[0]["experiment_id"]
        changed_data = runner.build_jobs(base, [{"text": "B"}])[0]["experiment_id"]
        changed_prompt = runner.build_jobs(
            {**base, "prompts": [{"id": "p1", "user": "입력: {{text}}"}]},
            [{"text": "A"}],
        )[0]["experiment_id"]
        self.assertNotEqual(first, changed_data)
        self.assertNotEqual(first, changed_prompt)


if __name__ == "__main__":
    unittest.main()
