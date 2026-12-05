from __future__ import annotations

import random

from .schema import TemporalStructure


UNIT_KO = {
    "minute": "분",
    "hour": "시간",
    "day": "일",
    "week": "주",
    "month": "달",
    "year": "년",
}

KOREAN_AMOUNT = {
    ("day", 1): "하루",
    ("day", 2): "이틀",
    ("day", 3): "사흘",
    ("day", 4): "나흘",
    ("day", 5): "닷새",
    ("day", 10): "열흘",
    ("hour", 1): "한 시간",
    ("hour", 2): "두 시간",
    ("hour", 3): "세 시간",
    ("hour", 4): "네 시간",
    ("week", 1): "한 주",
    ("week", 2): "두 주",
    ("month", 1): "한 달",
    ("month", 2): "두 달",
}


class TemporalSampler:
    def __init__(self, seed: int = 42) -> None:
        self.random = random.Random(seed)
        self._minimal_pairs = [
            ("mp_3day_offset", TemporalStructure(-1, 3, "day", "offset", False), ["3일 전"]),
            ("mp_3day_approx", TemporalStructure(-1, 3, "day", "offset", True), ["3일쯤 전", "약 3일 전"]),
            ("mp_3day_since", TemporalStructure(-1, 3, "day", "window", False), ["3일 전부터"]),
            ("mp_3day_recent", TemporalStructure(-1, 3, "day", "window", False), ["최근 3일"]),
            ("mp_last_week_calendar", TemporalStructure(-1, 1, "week", "calendar", False), ["지난주"]),
            ("mp_last_week_window", TemporalStructure(-1, 1, "week", "window", False), ["지난 일주일", "지난 1주일"]),
            ("mp_next_month_calendar", TemporalStructure(1, 1, "month", "calendar", False), ["다음달"]),
            ("mp_month_offset", TemporalStructure(1, 1, "month", "offset", False), ["한 달 뒤"]),
            ("mp_month_window", TemporalStructure(-1, 1, "month", "window", False), ["한 달 동안", "한 달간"]),
        ]

    def sample(self, bucket: str) -> tuple[str, TemporalStructure | None, list[str]]:
        if bucket == "hard_negative":
            return "event_based", None, ["비 오던 날", "산책했던 날", "음악 들었던 날", "친구 만났던 날", "회사 갔던 날"]
        if bucket == "calendar":
            cases = [
                ("today", TemporalStructure(0, 0, "day", "calendar", False), ["오늘"]),
                ("yesterday", TemporalStructure(-1, 1, "day", "calendar", False), ["어제"]),
                ("tomorrow", TemporalStructure(1, 1, "day", "calendar", False), ["내일"]),
                ("last_week", TemporalStructure(-1, 1, "week", "calendar", False), ["지난주", "지난 주"]),
                ("next_month", TemporalStructure(1, 1, "month", "calendar", False), ["다음달", "다음 달"]),
            ]
            return self.random.choice(cases)
        if bucket == "window":
            amount = self.random.choice([1, 2, 3, 5, 7])
            unit = self.random.choice(["hour", "day", "week", "month"])
            structure = TemporalStructure(-1, amount, unit, "window", False)
            amount_text = amount_surface(amount, unit)
            return "window", structure, [f"최근 {amount_text}", f"지난 {amount_text}", f"{amount_text} 전부터"]
        if bucket == "approximate_offset":
            amount = self.random.choice([2, 3, 4, 5])
            unit = self.random.choice(["hour", "day", "week", "month"])
            structure = TemporalStructure(-1, amount, unit, "offset", True)
            amount_text = amount_surface(amount, unit)
            return "approximate_offset", structure, [f"{amount_text}쯤 전", f"약 {amount_text} 전", f"{amount_text} 정도 전"]
        if bucket == "minimal_pair":
            return self.random.choice(self._minimal_pairs)
        amount = self.random.choice([1, 2, 3, 4, 5, 10])
        unit = self.random.choice(["minute", "hour", "day", "week", "month", "year"])
        direction = self.random.choice([-1, 1])
        structure = TemporalStructure(direction, amount, unit, "offset", False)
        suffix = "전" if direction == -1 else "후"
        amount_text = amount_surface(amount, unit)
        return "exact_offset", structure, [f"{amount_text} {suffix}"]


def amount_surface(amount: int, unit: str) -> str:
    if (unit, amount) in KOREAN_AMOUNT:
        return KOREAN_AMOUNT[(unit, amount)]
    return f"{amount}{UNIT_KO[unit]}"
