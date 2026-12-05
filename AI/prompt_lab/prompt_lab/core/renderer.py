from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any


TEMPLATE_RE = re.compile(r"{{\s*([\w.-]+)\s*}}")


def load_prompt(path: Path) -> dict[str, Any]:
    if path.suffix.lower() == ".json":
        value = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(value, dict):
            raise ValueError(f"{path}: JSON prompt must be an object")
        return value
    return {"id": path.stem, "user": path.read_text(encoding="utf-8")}


def render_prompt(prompt: dict[str, Any], row: dict[str, Any]) -> list[dict[str, str]]:
    messages = []
    if prompt.get("system"):
        messages.append({"role": "system", "content": render_template(str(prompt["system"]), row)})
    messages.append({"role": "user", "content": render_template(str(prompt["user"]), row)})
    return messages


def render_template(template: str, row: dict[str, Any]) -> str:
    def replace(match: re.Match[str]) -> str:
        key = match.group(1)
        value = nested_get(row, key)
        return json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else str(value)

    return TEMPLATE_RE.sub(replace, template)


def nested_get(row: dict[str, Any], key: str) -> Any:
    value: Any = row
    for part in key.split("."):
        if not isinstance(value, dict):
            raise KeyError(key)
        actual = part
        if actual not in value:
            matches = [candidate for candidate in value if isinstance(candidate, str) and candidate.casefold() == part.casefold()]
            if len(matches) != 1:
                raise KeyError(key)
            actual = matches[0]
        value = value[actual]
    return value


def placeholders(template: str) -> set[str]:
    return {match.group(1) for match in TEMPLATE_RE.finditer(template)}

