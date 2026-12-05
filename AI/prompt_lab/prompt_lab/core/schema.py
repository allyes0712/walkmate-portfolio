from __future__ import annotations

from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class SchemaError:
    path: str
    type: str
    expected: Any = None
    actual: Any = None

    def to_dict(self) -> dict[str, Any]:
        return {
            "path": self.path,
            "type": self.type,
            "expected": self.expected,
            "actual": self.actual,
        }


def validate_schema_definition(schema: dict[str, Any]) -> list[SchemaError]:
    errors: list[SchemaError] = []
    _validate_schema_node(schema, "$", errors)
    return errors


def _validate_schema_node(schema: Any, path: str, errors: list[SchemaError]) -> None:
    if not isinstance(schema, dict):
        errors.append(SchemaError(path, "schema_not_object", "object", type(schema).__name__))
        return
    schema_type = schema.get("type")
    allowed = {"object", "array", "string", "integer", "number", "boolean", "enum"}
    if schema_type not in allowed:
        errors.append(SchemaError(path + ".type", "invalid_schema_type", sorted(allowed), schema_type))
        return
    if schema_type == "object":
        fields = schema.get("fields", {})
        if not isinstance(fields, dict):
            errors.append(SchemaError(path + ".fields", "schema_fields_not_object", "object", type(fields).__name__))
            return
        required = schema.get("required", [])
        if not isinstance(required, list):
            errors.append(SchemaError(path + ".required", "schema_required_not_array", "array", type(required).__name__))
        for key, child in fields.items():
            _validate_schema_node(child, f"{path}.{key}", errors)
    elif schema_type == "array":
        if "items" not in schema:
            errors.append(SchemaError(path + ".items", "missing_items"))
        else:
            _validate_schema_node(schema["items"], path + "[]", errors)
    elif schema_type == "enum":
        if "values" not in schema or not isinstance(schema["values"], list):
            errors.append(SchemaError(path + ".values", "missing_enum_values", "array", schema.get("values")))

