from __future__ import annotations

from dataclasses import dataclass
from typing import Any

from .schema import SchemaError


@dataclass(frozen=True)
class ValidationResult:
    valid: bool
    errors: list[SchemaError]

    def to_dict(self) -> dict[str, Any]:
        return {"valid": self.valid, "errors": [error.to_dict() for error in self.errors]}


def validate_output(output: Any, schema: dict[str, Any]) -> ValidationResult:
    errors: list[SchemaError] = []
    _validate(output, schema, "$", errors)
    return ValidationResult(not errors, errors)


def _validate(value: Any, schema: dict[str, Any], path: str, errors: list[SchemaError]) -> None:
    if value is None:
        if schema.get("nullable") or _enum_allows_null(schema):
            return
        errors.append(SchemaError(path, "null_not_allowed", schema.get("type"), None))
        return

    schema_type = schema.get("type")
    if schema_type == "object":
        if not isinstance(value, dict):
            errors.append(SchemaError(path, "invalid_type", "object", type(value).__name__))
            return
        fields = schema.get("fields", {})
        for key in schema.get("required", []):
            if key not in value:
                errors.append(SchemaError(f"{path}.{key}", "missing_required"))
        for key, child_schema in fields.items():
            if key in value:
                _validate(value[key], child_schema, f"{path}.{key}", errors)
        return

    if schema_type == "array":
        if not isinstance(value, list):
            errors.append(SchemaError(path, "invalid_type", "array", type(value).__name__))
            return
        item_schema = schema.get("items")
        if isinstance(item_schema, dict):
            for index, item in enumerate(value):
                _validate(item, item_schema, f"{path}[{index}]", errors)
        return

    if schema_type == "string" and not isinstance(value, str):
        errors.append(SchemaError(path, "invalid_type", "string", type(value).__name__))
    elif schema_type == "integer" and not (isinstance(value, int) and not isinstance(value, bool)):
        errors.append(SchemaError(path, "invalid_type", "integer", value))
    elif schema_type == "number" and not (isinstance(value, (int, float)) and not isinstance(value, bool)):
        errors.append(SchemaError(path, "invalid_type", "number", value))
    elif schema_type == "boolean" and not isinstance(value, bool):
        errors.append(SchemaError(path, "invalid_type", "boolean", value))
    elif schema_type == "enum" and value not in schema.get("values", []):
        errors.append(SchemaError(path, "invalid_enum", schema.get("values", []), value))


def _enum_allows_null(schema: dict[str, Any]) -> bool:
    return schema.get("type") == "enum" and None in schema.get("values", [])

