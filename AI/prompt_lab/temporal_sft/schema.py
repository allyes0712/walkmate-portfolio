from __future__ import annotations

from dataclasses import asdict, dataclass
from typing import Any


@dataclass(frozen=True)
class TemporalStructure:
    direction: int
    amount: int | None
    unit: str
    mode: str
    approximate: bool
    scope: str | None = None

    def to_dict(self) -> dict[str, Any]:
        payload = asdict(self)
        if payload["scope"] is None:
            payload["scope"] = "point" if self.mode in {"offset", "calendar"} else "span"
        return payload


def bucket_targets(total: int, ratios: dict[str, float]) -> dict[str, int]:
    targets = {bucket: int(total * ratio) for bucket, ratio in ratios.items()}
    remainder = total - sum(targets.values())
    for bucket in ratios:
        if remainder <= 0:
            break
        targets[bucket] += 1
        remainder -= 1
    return targets


def sft_record(expression: str, structure: TemporalStructure | None, bucket: str, family: str) -> dict[str, Any]:
    input_payload = {"date_evidence": [expression], "time_evidence": []}
    if structure is None:
        output_payload = {"temporal_conditions": []}
    else:
        output_payload = {"temporal_conditions": [{"evidence": expression, **structure.to_dict()}]}
    return {
        "messages": [
            {
                "role": "user",
                "content": (
                    "History 검색에서 추출된 날짜/시간 표현을 검색 계산에 필요한 상대 시간 정보로 분석하세요.\n\n"
                    "입력:\n"
                    + json_dumps(input_payload)
                ),
            },
            {"role": "assistant", "content": json_dumps(output_payload)},
        ],
        "metadata": {"bucket": bucket, "family": family},
    }


def json_dumps(value: Any) -> str:
    import json

    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))
