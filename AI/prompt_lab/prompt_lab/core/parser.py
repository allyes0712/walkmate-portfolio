from __future__ import annotations

import json
import re
from typing import Any


FENCED_JSON_RE = re.compile(r"```(?:json)?\s*(.*?)```", re.DOTALL | re.IGNORECASE)


def parse_json_object(text: str) -> tuple[Any | None, bool, str | None]:
    stripped = text.strip()
    match = FENCED_JSON_RE.search(stripped)
    if match:
        stripped = match.group(1).strip()
    try:
        value = json.loads(stripped)
        return value, isinstance(value, dict), None if isinstance(value, dict) else "root_not_object"
    except json.JSONDecodeError:
        start, end = stripped.find("{"), stripped.rfind("}")
        if start >= 0 and end > start:
            try:
                value = json.loads(stripped[start : end + 1])
                return value, isinstance(value, dict), None if isinstance(value, dict) else "root_not_object"
            except json.JSONDecodeError as exc:
                return None, False, f"invalid_json: {exc}"
        return None, False, "invalid_json"

