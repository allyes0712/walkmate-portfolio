from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from typing import Any

import yaml


class ConfigError(ValueError):
    pass


@dataclass(frozen=True)
class ProjectConfig:
    data: dict[str, Any]
    path: Path
    project_dir: Path

    @property
    def name(self) -> str:
        return str(self.data["project"]["name"])

    @property
    def provider(self) -> dict[str, Any]:
        return dict(self.data["provider"])

    @property
    def models(self) -> list[str]:
        return [str(model) for model in self.data["models"]["eval"]]

    @property
    def prompt_path(self) -> Path:
        return self.resolve_path(self.data["prompt"]["path"])

    @property
    def data_path(self) -> Path:
        return self.resolve_path(self.data["data"]["path"])

    @property
    def data_format(self) -> str:
        return str(self.data["data"].get("format") or self.data_path.suffix.lstrip(".")).lower()

    @property
    def output_schema(self) -> dict[str, Any]:
        return dict(self.data["output"]["schema"])

    @property
    def evaluation_fields(self) -> list[dict[str, str]]:
        return list(self.data.get("evaluation", {}).get("fields", []))

    @property
    def results_root(self) -> Path:
        return self.resolve_path(self.data.get("results", {}).get("root", "../../results"))

    @property
    def generation_config(self) -> dict[str, Any]:
        return dict(self.data.get("generation", {}))

    @property
    def generation_plugin(self) -> str | None:
        generation = self.generation_config
        if not generation.get("enabled"):
            return None
        plugin = generation.get("plugin")
        return str(plugin) if plugin else None

    def resolve_path(self, value: str | Path) -> Path:
        path = Path(value)
        return path if path.is_absolute() else (self.project_dir / path).resolve()

    def validate(self) -> None:
        required = [
            ("project", "name"),
            ("project", "version"),
            ("provider", "type"),
            ("models", "eval"),
            ("prompt", "path"),
            ("data", "path"),
            ("output", "schema"),
        ]
        for path in required:
            value: Any = self.data
            for key in path:
                if not isinstance(value, dict) or key not in value:
                    raise ConfigError(f"missing required config key: {'.'.join(path)}")
                value = value[key]
        if self.provider.get("type") != "ollama":
            raise ConfigError(f"unsupported provider.type: {self.provider.get('type')}")
        if not self.models:
            raise ConfigError("models.eval must not be empty")
        if self.data_format not in {"csv", "jsonl", "json"}:
            raise ConfigError(f"unsupported data.format: {self.data_format}")


def load_project_config(project: str | Path) -> ProjectConfig:
    project_dir = Path(project).resolve()
    config_path = project_dir / "config.yaml"
    if not config_path.exists():
        raise ConfigError(f"missing project config: {config_path}")
    data = yaml.safe_load(config_path.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        raise ConfigError("project config must be a mapping")
    config = ProjectConfig(data=data, path=config_path, project_dir=project_dir)
    config.validate()
    return config
