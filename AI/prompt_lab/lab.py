from __future__ import annotations

import argparse
import importlib
import json
import sys
import urllib.error
from datetime import datetime
from pathlib import Path

from prompt_lab.core.config_loader import ConfigError, ProjectConfig, load_project_config
from prompt_lab.core.ollama_client import OllamaClient
from prompt_lab.core.renderer import load_prompt, placeholders
from prompt_lab.core.reporter import write_report
from prompt_lab.core.runner import load_rows, run_project
from prompt_lab.core.schema import validate_schema_definition


def main() -> int:
    parser = argparse.ArgumentParser(description="Generic structured-output prompt experiment framework.")
    sub = parser.add_subparsers(dest="command", required=True)

    doctor_p = sub.add_parser("doctor")
    doctor_p.add_argument("project", type=Path)

    test_p = sub.add_parser("test")
    test_p.add_argument("project", type=Path)
    test_p.add_argument("--models", nargs="+")
    test_p.add_argument("--name")
    test_p.add_argument("--limit", type=int)

    report_p = sub.add_parser("report")
    report_p.add_argument("project", type=Path)
    report_p.add_argument("--run", type=Path)

    generate_p = sub.add_parser("generate")
    generate_p.add_argument("project", type=Path)
    size = generate_p.add_mutually_exclusive_group()
    size.add_argument("--pilot", action="store_true")
    size.add_argument("--full", action="store_true")
    size.add_argument("--target", type=int)
    generate_p.add_argument("--offline-templates", action="store_true")
    generate_p.add_argument("--teacher-model")

    split_p = sub.add_parser("split")
    split_p.add_argument("project", type=Path)

    args = parser.parse_args()
    try:
        config = load_project_config(args.project)
        if args.command == "doctor":
            return doctor(config)
        if args.command == "test":
            run_dir = run_project(config, models=args.models, name=args.name, limit=args.limit)
            report = write_report(run_dir)
            print(f"run_dir: {run_dir}")
            print(f"report: {report}")
            return 0
        if args.command == "report":
            run_dir = resolve_run_dir(config, args.run) if args.run else latest_run(config.results_root)
            if not run_dir:
                print("[ERROR] no run directory found")
                return 1
            if not run_dir.exists() or not run_dir.is_dir():
                print(f"[ERROR] run directory not found: {run_dir}")
                return 1
            print(f"report: {write_report(run_dir)}")
            return 0
        if args.command == "generate":
            return run_generate(config, args)
        if args.command == "split":
            return run_split(config)
    except ConfigError as exc:
        print(f"[ERROR] {exc}")
        return 2
    return 1


def doctor(config: ProjectConfig) -> int:
    errors: list[str] = []

    def ok(name: str) -> None:
        print(f"[OK] {name}")

    def warn(name: str, message: str) -> None:
        print(f"[WARN] {name}: {message}")

    def error(name: str, message: str) -> None:
        errors.append(f"{name}: {message}")
        print(f"[ERROR] {name}: {message}")

    try:
        config.validate()
        ok("config")
    except ConfigError as exc:
        error("config", str(exc))

    prompt_names: set[str] = set()
    if config.prompt_path.exists():
        ok("prompt")
        prompt = load_prompt(config.prompt_path)
        template = "\n".join(str(prompt.get(key, "")) for key in ("system", "user"))
        prompt_names = placeholders(template)
        configured_fields = set(config.data.get("input", {}).get("fields", []))
        missing = sorted(name for name in prompt_names if name.casefold() not in {field.casefold() for field in configured_fields})
        for name in missing:
            warn("prompt placeholders", f"not listed in input.fields: {name}")
        for name in config.output_schema.get("required", []):
            if name not in template:
                warn("prompt output schema", f"required field not mentioned: {name}")
    else:
        error("prompt", f"missing file: {config.prompt_path}")

    if config.data_path.exists():
        ok("data")
        try:
            rows = load_rows(config.data_path, config.data_format)
            columns = set(rows[0]) if rows else set()
            for name in prompt_names:
                if name.casefold() not in {column.casefold() for column in columns}:
                    error("data", f"placeholder has no data column: {name}")
        except Exception as exc:
            error("data", f"cannot read rows: {exc}")
    else:
        error("data", f"missing file: {config.data_path}")

    schema_errors = validate_schema_definition(config.output_schema)
    if schema_errors:
        for schema_error in schema_errors:
            error("schema", json.dumps(schema_error.to_dict(), ensure_ascii=False))
    else:
        ok("schema")

    configured_paths = {field["path"] for field in config.evaluation_fields if "path" in field}
    for field in config.evaluation_fields:
        if "path" not in field or "expected_column" not in field:
            error("evaluation", f"invalid field entry: {field}")
    if configured_paths:
        ok("evaluation")

    generation = config.generation_config
    if generation.get("enabled"):
        plugin_name = config.generation_plugin
        if not plugin_name:
            error("generation", "generation.enabled=true but generation.plugin is missing")
        else:
            generate_hook = load_plugin_hook(plugin_name, "generator", "generate")
            split_hook = load_plugin_hook(plugin_name, "splitter", "split")
            if generate_hook:
                ok(f"generation plugin {plugin_name}.generate")
            else:
                error("generation", f"missing plugin hook: {plugin_name}.generator.generate")
            if split_hook:
                ok(f"generation plugin {plugin_name}.split")
            else:
                error("generation", f"missing plugin hook: {plugin_name}.splitter.split")

    try:
        OllamaClient(config.provider.get("base_url", "http://localhost:11434")).tags()
        ok("Ollama")
    except (OSError, urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError) as exc:
        warn("Ollama", f"unavailable: {exc}")

    return 1 if errors else 0

def latest_run(root: Path) -> Path | None:
    if not root.exists():
        return None
    dirs = [path for path in root.iterdir() if path.is_dir()]
    return max(dirs, key=lambda path: path.stat().st_mtime, default=None)


def resolve_run_dir(config: ProjectConfig, run: Path) -> Path:
    if run.exists() or run.is_absolute() or len(run.parts) > 1:
        return run
    return config.results_root / run


def run_generate(config: ProjectConfig, args: argparse.Namespace) -> int:
    generation = config.generation_config
    if not generation.get("enabled"):
        print("[ERROR] generation is not enabled for this project")
        return 1
    plugin_name = config.generation_plugin
    if not plugin_name:
        print("[ERROR] generation.enabled=true but generation.plugin is missing")
        return 1
    generate_hook = load_plugin_hook(plugin_name, "generator", "generate")
    if not generate_hook:
        print(f"[ERROR] plugin does not support generate: {plugin_name}")
        return 1

    if args.target is not None:
        target = args.target
    elif args.full:
        target = int(generation.get("full_size", 8000))
    else:
        target = int(generation.get("pilot_size", 400))
    teacher_model = args.teacher_model or generation.get("teacher_model")
    output_dir = unique_generation_dir(config.resolve_path(generation.get("output_dir", "../../generated")))
    generate_hook(
        project_config=config,
        target=target,
        offline_templates=args.offline_templates,
        teacher_model=teacher_model,
        output_dir=output_dir,
    )
    last_path(config).write_text(str(output_dir), encoding="utf-8")
    return 0


def run_split(config: ProjectConfig) -> int:
    generation = config.generation_config
    if not generation.get("enabled"):
        print("[ERROR] generation is not enabled for this project")
        return 1
    plugin_name = config.generation_plugin
    if not plugin_name:
        print("[ERROR] generation.enabled=true but generation.plugin is missing")
        return 1
    split_hook = load_plugin_hook(plugin_name, "splitter", "split")
    if not split_hook:
        print(f"[ERROR] plugin does not support split: {plugin_name}")
        return 1
    output_dir = latest_generation_dir(config)
    if output_dir is None:
        print("[ERROR] no generated dataset found for split")
        return 1
    split_hook(project_config=config, input_path=output_dir / "accepted.jsonl", output_dir=output_dir)
    return 0


def load_plugin_hook(plugin_name: str, module_name: str, hook_name: str):
    try:
        module = importlib.import_module(f"prompt_lab.plugins.{plugin_name}.{module_name}")
    except ModuleNotFoundError:
        return None
    return getattr(module, hook_name, None)


def unique_generation_dir(base_dir: Path) -> Path:
    candidate = base_dir / datetime.now().strftime("%Y%m%d_%H%M%S")
    suffix = 2
    while candidate.exists():
        candidate = base_dir / f"{datetime.now().strftime('%Y%m%d_%H%M%S')}_{suffix}"
        suffix += 1
    return candidate


def last_path(config: ProjectConfig) -> Path:
    return config.project_dir / ".last_generation_path"


def latest_generation_dir(config: ProjectConfig) -> Path | None:
    marker = last_path(config)
    if marker.exists():
        path = Path(marker.read_text(encoding="utf-8").strip())
        if path.exists():
            return path
    base = config.resolve_path(config.generation_config.get("output_dir", "../../generated"))
    if not base.exists():
        return None
    dirs = [path for path in base.iterdir() if path.is_dir()]
    return max(dirs, key=lambda path: path.stat().st_mtime, default=None)


if __name__ == "__main__":
    raise SystemExit(main())
