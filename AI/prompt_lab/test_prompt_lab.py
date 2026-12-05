import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from prompt_lab.core.config_loader import load_project_config
from prompt_lab.core.evaluator import evaluate_result, get_path
from prompt_lab.core.parser import parse_json_object
from prompt_lab.core.renderer import render_template
from prompt_lab.core.runner import unique_dir
from prompt_lab.core.schema import validate_schema_definition
from prompt_lab.core.validator import validate_output
import lab
from temporal_sft.schema import TemporalStructure
from temporal_sft.validators import validate_expression


class PromptLabTests(unittest.TestCase):
    def test_project_config_loads(self):
        config = load_project_config("projects/temporal_resolver")

        self.assertEqual(config.name, "temporal_resolver")
        self.assertTrue(config.prompt_path.exists())
        self.assertTrue(config.data_path.exists())

    def test_schema_definition_and_output_validation(self):
        schema = {
            "type": "object",
            "required": ["label"],
            "fields": {
                "label": {"type": "enum", "values": ["yes", "no"]},
                "score": {"type": "number", "nullable": True},
            },
        }

        self.assertEqual(validate_schema_definition(schema), [])
        self.assertTrue(validate_output({"label": "yes", "score": None}, schema).valid)
        result = validate_output({"label": "maybe"}, schema)
        self.assertFalse(result.valid)
        self.assertEqual(result.errors[0].type, "invalid_enum")

    def test_parser_accepts_fenced_json(self):
        value, valid, error = parse_json_object("```json\n{\"label\":\"yes\"}\n```")

        self.assertTrue(valid)
        self.assertIsNone(error)
        self.assertEqual(value["label"], "yes")

    def test_renderer_is_case_insensitive(self):
        self.assertEqual(render_template("{{TEXT}}", {"text": "hello"}), "hello")

    def test_path_reader(self):
        value = {"items": [{"label": "yes"}]}

        self.assertEqual(get_path(value, "items[0].label"), "yes")
        self.assertIsNone(get_path(value, "items[1].label"))

    def test_evaluator_uses_config_fields(self):
        config = load_project_config("projects/temporal_resolver")
        row = {
            "id": "1",
            "expected_direction": "-1",
            "expected_amount": "3",
            "expected_unit": "day",
            "expected_mode": "offset",
            "expected_approximate": "false",
            "expected_scope": "point",
        }
        output = json.dumps({
            "temporal_conditions": [{
                "evidence": "3일 전",
                "scope": "point",
                "direction": -1,
                "amount": 3,
                "unit": "day",
                "mode": "offset",
                "approximate": False,
            }]
        }, ensure_ascii=False)

        metrics, errors = evaluate_result(row, output, config)

        self.assertTrue(metrics["valid_json"])
        self.assertTrue(metrics["schema_valid"])
        self.assertTrue(metrics["full_exact"])
        self.assertEqual(errors, [])

    def test_lab_doctor(self):
        config = load_project_config("projects/temporal_resolver")
        with patch("prompt_lab.core.ollama_client.OllamaClient.tags", side_effect=OSError("offline")):
            self.assertEqual(lab.doctor(config), 0)

    def test_generation_plugin_configured(self):
        config = load_project_config("projects/temporal_resolver")

        self.assertEqual(config.generation_plugin, "temporal")
        self.assertIsNotNone(lab.load_plugin_hook("temporal", "generator", "generate"))
        self.assertIsNotNone(lab.load_plugin_hook("temporal", "splitter", "split"))

    def test_temporal_semantic_contrasts(self):
        cases = [
            ("지난주", TemporalStructure(-1, 1, "week", "calendar", False), True, None),
            ("지난 1주일", TemporalStructure(-1, 1, "week", "calendar", False), False, "mode_mismatch"),
            ("지난 일주일", TemporalStructure(-1, 1, "week", "window", False), True, None),
            ("다음달", TemporalStructure(1, 1, "month", "calendar", False), True, None),
            ("한 달 뒤", TemporalStructure(1, 1, "month", "offset", False), True, None),
            ("한 달 동안", TemporalStructure(1, 1, "month", "calendar", False), False, "mode_mismatch"),
            ("한 달간", TemporalStructure(1, 1, "month", "calendar", False), False, "mode_mismatch"),
            ("3일 전", TemporalStructure(-1, 3, "day", "offset", False), True, None),
            ("3일 전부터", TemporalStructure(-1, 3, "day", "window", False), True, None),
            ("최근 3일", TemporalStructure(-1, 3, "day", "window", False), True, None),
        ]
        for expression, structure, accepted, reason in cases:
            with self.subTest(expression=expression):
                result = validate_expression(expression, structure)
                self.assertEqual(result.accepted, accepted)
                self.assertEqual(result.reject_reason, reason)

    def test_calendar_scope_is_point(self):
        self.assertEqual(TemporalStructure(-1, 1, "week", "calendar", False).to_dict()["scope"], "point")

    def test_unique_dir(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "run").mkdir()
            self.assertEqual(unique_dir(root / "run").name, "run_2")

    def test_report_run_name_resolves_under_results_root(self):
        config = load_project_config("projects/temporal_resolver")

        self.assertEqual(
            lab.resolve_run_dir(config, Path("temporal_smoke_v1")),
            config.results_root / "temporal_smoke_v1",
        )


if __name__ == "__main__":
    unittest.main()
