"""Reproduce the published held-out retrieval table from recorded device scores."""
import hashlib
import json
from pathlib import Path

from frozen_thresholds import select
from threshold_sweep import evaluate


RESULTS = Path(__file__).resolve().parent / "results"


def load_recording(split, expected_digest):
    data = (RESULTS / f"{split}-raw.json").read_bytes()
    if hashlib.sha256(data).hexdigest() != expected_digest:
        raise ValueError(f"Unexpected SHA-256 for the {split} recording")
    recording = json.loads(data)
    if recording["fixture"]["split"] != split:
        raise ValueError(f"Unexpected split in {split} recording")
    return recording


def main():
    report = json.loads((RESULTS / "heldout-comparison.json").read_bytes())
    frozen = json.loads((RESULTS / "frozen-thresholds.json").read_bytes())
    dev = load_recording("dev", frozen["devRawSha256"])
    dev_rows, _ = evaluate(dev, [step / 100 for step in range(30, 81, 5)])
    thresholds = select(dev_rows)
    if thresholds != frozen["thresholds"] or frozen != report["frozen"]:
        raise ValueError("The development-set choice differs from the published thresholds")

    test = load_recording("test", report["testRawSha256"])
    rows, cases = evaluate(test, sorted({0.4, *thresholds.values()}))
    rows = [row for row in rows if row["threshold"] in (0.4, thresholds[row["mode"]])]
    if rows != report["results"]:
        raise ValueError("Replayed metrics differ from the published comparison")

    print("Method                  Floor   Recall@3   Returned precision   Negative false retrieval")
    for row in rows:
        print(f"{row['mode']:<23} {row['threshold']:.2f}    "
              f"{row['positiveMacroRecallAtK']:>6.1%}   "
              f"{row['allQueryMicroReturnedPrecision']:>18.1%}   "
              f"{row['negativeFalseRetrievalRate']:>24.1%}")

    example = next(c for c in test["fixture"]["cases"] if c["id"] == "gardening_subject")
    facts = {f["id"]: f["text"] for f in test["fixture"]["memories"]}
    print(f"\n질문  {example['query']}")
    print("정답 ", " / ".join(facts[i] for i in example["gold"]))
    for row in cases:
        if row["case"] == example["id"] and row["mode"] == "FLAT":
            print(f"검색 {row['threshold']:.1f} ", " / ".join(facts[i] for i in row["selected"]) or "빈 결과")


if __name__ == "__main__":
    main()
