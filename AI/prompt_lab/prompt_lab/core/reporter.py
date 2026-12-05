from __future__ import annotations

import csv
from pathlib import Path
from typing import Any


def write_csv(path: Path, rows: list[dict[str, Any]], fields: list[str] | None = None) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    if fields is None:
        fields = list(rows[0]) if rows else []
    with path.open("w", encoding="utf-8-sig", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def read_csv(path: Path) -> list[dict[str, str]]:
    if not path.exists():
        return []
    with path.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def write_report(run_dir: Path) -> Path:
    summary = read_csv(run_dir / "summary.csv")
    errors = read_csv(run_dir / "errors.csv")
    lines = [f"# Prompt Lab Report: {run_dir.name}", ""]
    if summary:
        headers = list(summary[0])
        lines.append("## Model Comparison")
        lines.append("")
        lines.append("| " + " | ".join(headers) + " |")
        lines.append("| " + " | ".join("---" for _ in headers) + " |")
        for row in summary:
            lines.append("| " + " | ".join(str(row.get(header, "")) for header in headers) + " |")
        lines.append("")
    if errors:
        counts: dict[str, int] = {}
        for row in errors:
            counts[row.get("field", "")] = counts.get(row.get("field", ""), 0) + 1
        lines.append("## Error Patterns")
        lines.append("")
        for field, count in sorted(counts.items(), key=lambda item: item[1], reverse=True):
            lines.append(f"- {field}: {count}")
        lines.append("")
    path = run_dir / "report.md"
    path.write_text("\n".join(lines), encoding="utf-8")
    return path

