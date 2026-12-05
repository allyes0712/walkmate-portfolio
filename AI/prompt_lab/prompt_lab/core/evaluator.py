from __future__ import annotations

from collections import Counter
from typing import Any

from .parser import parse_json_object
from .validator import validate_output


def evaluate_result(row: dict[str, Any], output_text: str, config: Any) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    parsed, valid_json, parse_error = parse_json_object(output_text)
    schema_result = validate_output(parsed, config.output_schema) if valid_json else None
    metrics = {
        "valid_json": valid_json,
        "schema_valid": bool(schema_result and schema_result.valid),
        "full_exact": False,
    }
    errors: list[dict[str, Any]] = []
    if not valid_json:
        errors.append(error_row(row, "valid_json", True, False, parse_error))
        return metrics, errors
    if schema_result and not schema_result.valid:
        for err in schema_result.errors:
            errors.append(error_row(row, "schema", err.expected, err.actual, f"{err.path}:{err.type}"))
    all_fields_ok = True
    for spec in config.evaluation_fields:
        path = spec["path"]
        expected = coerce_expected(row.get(spec["expected_column"]))
        actual = get_path(parsed, path)
        ok = expected == actual
        metrics[f"field:{path}"] = ok
        all_fields_ok = all_fields_ok and ok
        if not ok:
            errors.append(error_row(row, path, expected, actual))
    metrics["full_exact"] = bool(valid_json and metrics["schema_valid"] and all_fields_ok)
    return metrics, errors


def aggregate(metrics: list[dict[str, Any]]) -> dict[str, float]:
    total = len(metrics) or 1
    keys = sorted({key for item in metrics for key in item})
    result = {}
    for key in keys:
        values = [item[key] for item in metrics if isinstance(item.get(key), bool)]
        if values:
            result[key] = sum(1 for value in values if value) / total
    field_values = [value for item in metrics for key, value in item.items() if key.startswith("field:")]
    if field_values:
        result["field_accuracy"] = sum(1 for value in field_values if value) / len(field_values)
    return result


def error_row(row: dict[str, Any], field: str, expected: Any, predicted: Any, detail: str | None = None) -> dict[str, Any]:
    return {
        "id": row.get("id", ""),
        "field": field,
        "expected": expected,
        "predicted": predicted,
        "detail": detail or "",
    }


def get_path(value: Any, path: str) -> Any:
    current = value
    for token in _path_tokens(path):
        if isinstance(token, int):
            if not isinstance(current, list) or token >= len(current):
                return None
            current = current[token]
        else:
            if not isinstance(current, dict) or token not in current:
                return None
            current = current[token]
    return current


def _path_tokens(path: str) -> list[str | int]:
    tokens: list[str | int] = []
    for part in path.split("."):
        while "[" in part:
            head, rest = part.split("[", 1)
            if head:
                tokens.append(head)
            index, part = rest.split("]", 1)
            tokens.append(int(index))
            part = part.lstrip(".")
        if part:
            tokens.append(part)
    return tokens


def coerce_expected(value: Any) -> Any:
    if value is None or value == "":
        return None
    text = str(value).strip()
    if text.lower() == "true":
        return True
    if text.lower() == "false":
        return False
    try:
        return int(text)
    except ValueError:
        return text

