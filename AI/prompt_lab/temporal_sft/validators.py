from __future__ import annotations

import re
from dataclasses import dataclass

from .schema import TemporalStructure


APPROX_RE = re.compile(r"쯤|정도|약|대략|몇|며칠|한두|두세|서너|한\s*\d+")
EXPLICIT_CLOCK_RE = re.compile(r"(오전|오후)?\s*\d{1,2}시(?!간)|\d{1,2}:\d{2}|\d{1,2}시\s*반")
DAYPART_RE = re.compile(r"새벽|오전|아침|낮|점심|오후|저녁|밤")
RECENCY_RE = re.compile(r"방금|아까|좀 전에|조금 전")
ABSOLUTE_DATE_RE = re.compile(r"\d{4}년|\d{1,2}월\s*\d{1,2}일|\d{4}[-./]\d{1,2}[-./]\d{1,2}")
UNSUPPORTED_TEMPORAL_RE = re.compile(
    r"\d{4}년|\d{3,4}년대|\d{1,2}세기|서기\s*\d+년|"
    r"조선\s*시대|고려\s*시대|삼국\s*시대|일제\s*강점기|"
    r"세계대전|한국전쟁|전쟁\s*(당시|기간)|시대\s*(초기|중기|후기)|"
    r"(초반|중반|후반|말)$"
)

CALENDAR_FORMS = {
    "오늘": TemporalStructure(0, 0, "day", "calendar", False),
    "어제": TemporalStructure(-1, 1, "day", "calendar", False),
    "그저께": TemporalStructure(-1, 2, "day", "calendar", False),
    "내일": TemporalStructure(1, 1, "day", "calendar", False),
    "이번주": TemporalStructure(0, 0, "week", "calendar", False),
    "이번 주": TemporalStructure(0, 0, "week", "calendar", False),
    "지난주": TemporalStructure(-1, 1, "week", "calendar", False),
    "지난 주": TemporalStructure(-1, 1, "week", "calendar", False),
    "다음주": TemporalStructure(1, 1, "week", "calendar", False),
    "다음 주": TemporalStructure(1, 1, "week", "calendar", False),
    "이번달": TemporalStructure(0, 0, "month", "calendar", False),
    "이번 달": TemporalStructure(0, 0, "month", "calendar", False),
    "지난달": TemporalStructure(-1, 1, "month", "calendar", False),
    "지난 달": TemporalStructure(-1, 1, "month", "calendar", False),
    "다음달": TemporalStructure(1, 1, "month", "calendar", False),
    "다음 달": TemporalStructure(1, 1, "month", "calendar", False),
    "내달": TemporalStructure(1, 1, "month", "calendar", False),
    "올해": TemporalStructure(0, 0, "year", "calendar", False),
    "작년": TemporalStructure(-1, 1, "year", "calendar", False),
    "내년": TemporalStructure(1, 1, "year", "calendar", False),
}

KOREAN_NUMBERS = {
    "하루": 1,
    "이틀": 2,
    "사흘": 3,
    "나흘": 4,
    "닷새": 5,
    "엿새": 6,
    "이레": 7,
    "여드레": 8,
    "아흐레": 9,
    "열흘": 10,
    "한": 1,
    "두": 2,
    "세": 3,
    "네": 4,
    "일": 1,
    "이": 2,
    "삼": 3,
    "사": 4,
    "오": 5,
}

UNIT_RE = {
    "minute": re.compile(r"분"),
    "hour": re.compile(r"시간"),
    "week": re.compile(r"주|일주일"),
    "day": re.compile(r"일|하루|이틀|사흘|나흘|닷새|엿새|이레|여드레|아흐레|열흘"),
    "month": re.compile(r"달|개월"),
    "year": re.compile(r"년|해"),
}


@dataclass(frozen=True)
class ValidationResult:
    accepted: bool
    expression: str
    reject_reason: str | None = None


def validate_expression(expression: str, structure: TemporalStructure | None) -> ValidationResult:
    expr = " ".join(expression.strip().split())
    if not expr:
        return ValidationResult(False, expr, "empty")
    if len(expr) > 40:
        return ValidationResult(False, expr, "too_long")
    if EXPLICIT_CLOCK_RE.search(expr):
        return ValidationResult(False, expr, "explicit_clock")
    if ABSOLUTE_DATE_RE.search(expr) or UNSUPPORTED_TEMPORAL_RE.search(expr):
        return ValidationResult(False, expr, "unsupported_temporal")

    if structure is None:
        if looks_resolvable(expr):
            return ValidationResult(False, expr, "hard_negative_temporal")
        return ValidationResult(True, expr)

    if DAYPART_RE.search(expr) or RECENCY_RE.search(expr):
        return ValidationResult(False, expr, "forbidden_lexical")

    expected_scope = "point" if structure.mode in {"offset", "calendar"} else "span"
    if structure.to_dict().get("scope") != expected_scope:
        return ValidationResult(False, expr, "scope_mismatch")

    inferred = infer_structure(expr)
    if inferred is None:
        return ValidationResult(False, expr, "semantic_unknown")

    for field in ("mode", "direction", "amount", "unit", "approximate"):
        expected = getattr(structure, field)
        actual = getattr(inferred, field)
        if expected != actual:
            return ValidationResult(False, expr, f"{field}_mismatch")
    return ValidationResult(True, expr)


def infer_structure(expr: str) -> TemporalStructure | None:
    if expr in CALENDAR_FORMS:
        return CALENDAR_FORMS[expr]

    approximate = bool(APPROX_RE.search(expr))
    amount = extract_amount(expr)
    unit = extract_unit(expr)
    if unit is None:
        return None

    if "최근" in expr or "부터" in expr or "과거" in expr or has_duration_marker(expr):
        direction = 1 if ("앞으로" in expr or "향후" in expr) else -1
        return TemporalStructure(direction, amount, unit, "window", approximate)

    if re.search(r"^지난\s+", expr):
        return TemporalStructure(-1, amount, unit, "window", approximate)

    if "앞으로" in expr or "향후" in expr:
        return TemporalStructure(1, amount, unit, "window", approximate)

    if "전" in expr:
        return TemporalStructure(-1, amount, unit, "offset", approximate)
    if "후" in expr or "뒤" in expr:
        return TemporalStructure(1, amount, unit, "offset", approximate)
    return None


def looks_resolvable(expr: str) -> bool:
    return expr in CALENDAR_FORMS or infer_structure(expr) is not None


def has_duration_marker(expr: str) -> bool:
    return (
        "동안" in expr
        or bool(re.search(r"(분|시간|일|주|일주일|달|개월|년)\s*간$", expr))
        or bool(re.search(r"(분|시간|일|주|일주일|달|개월|년)\s*사이(?:에)?$", expr))
    )


def extract_unit(expr: str) -> str | None:
    for unit, pattern in UNIT_RE.items():
        if pattern.search(expr):
            return unit
    return None


def extract_amount(expr: str) -> int | None:
    digit = re.search(r"\d+", expr)
    if digit:
        return int(digit.group(0))
    compact = expr.replace(" ", "")
    if "일주일" in compact:
        return 1
    for token, value in [("삼", 3), ("사", 4), ("오", 5), ("이", 2), ("일", 1)]:
        if re.search(fr"{token}(분|시간|일|주|달|개월|년)", compact):
            return value
    for token, value in KOREAN_NUMBERS.items():
        if token in compact:
            return value
    if "몇" in expr or "며칠" in expr or "한두" in expr or "두세" in expr or "서너" in expr:
        return None
    return None
