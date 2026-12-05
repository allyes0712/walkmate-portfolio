"""승인된 배정표를 기기 출력과 대조하고 세 방식의 선택·응답을 나란히 렌더링한다."""
from collections import Counter
from html import escape
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
EXPERIMENT = ROOT / "artifacts/memory-retrieval-eval/walk-profile"
OUT = EXPERIMENT / "frozen-topics-comparison"
MODES = ("FLAT", "CONDITIONAL_HIERARCHY", "L2_INDEX")
NAMES = ("기본 검색", "조건부 계층 검색", "L2_INDEX")


def load(path):
    return json.loads(path.read_text())


def l2_path(row):
    reasons = {c["hierarchyReason"] for c in row["candidates"] if c["hierarchyReason"]}
    assert len(reasons) == 1
    return reasons.pop().split(": ", 1)[1]


def in_topic(row):
    return [cand for cand in row["candidates"] if cand["score"] is not None]


def audit(raw, cases, rows, edges, facts):
    assert raw["complete"] and len(rows) == len(raw["results"]) == 72 and len(cases) == 24
    assert raw["effectiveAssignments"] == edges
    assert raw["fixture"] == load(ROOT / "app/src/androidTest/assets/memory_eval/walk_profile.json")
    probe = raw["embeddingConsistency"]
    assert max(probe["repeatMaxDelta"], probe["interleavedMaxDelta"]) <= 1e-5
    assert probe["differentInputMaxDelta"] > 1e-4
    for cid, case in cases.items():
        flat, conditional, l2 = (rows[cid, mode] for mode in MODES)
        pool = {k for k, f in facts.items() if case["pool"] == "all" or f["pool"] == "base"}
        path = l2_path(l2)
        allowed = {e["claimId"] for e in edges if e["l1Key"] + "/" + e["l2Key"] == path} & pool
        candidates = in_topic(l2)
        assert allowed == {c["ids"][0] for c in candidates}
        assert l2["selected"] == [c["ids"][0] for c in candidates if c["score"] >= raw["minSimilarity"]][:raw["k"]]
        scores = {c["ids"][0]: c["score"] for c in flat["candidates"]}
        for row in (flat, conditional, l2):
            assert {c["ids"][0] for c in row["candidates"]} == pool
            assert row["searchQuery"] == flat["searchQuery"]
            assert row["answer"].strip() and not row.get("answerError") and row["generationLlmCalls"] == 1
            assert row["injected"] == row["selected"]
            for c in in_topic(row):
                assert abs(c["score"] - scores[c["ids"][0]]) < 1e-4


def main():
    raw = load(OUT / "raw.json")
    edges = load(EXPERIMENT / "app-topics/assignments.json")["assignments"]
    labels = {e["l1Key"] + "/" + e["l2Key"]: e["l1Label"] + " / " + e["l2Label"] for e in edges}
    cases = {c["id"]: c for c in raw["fixture"]["cases"]}
    facts = {f["id"]: f for f in raw["fixture"]["memories"]}
    rows = {(r["case"], r["mode"]): r for r in raw["results"]}
    audit(raw, cases, rows, edges, facts)
    review = load(OUT / "review.json")
    assert set(review) == set(cases)
    for v in review.values():
        assert set(v) == set(MODES) and all(type(flag) is bool for flag in v.values())
    html = ['''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>산책 기억 8개·40개 실기기 비교</title><style>
body{font:16px/1.55 system-ui;margin:auto;padding:22px;max-width:1300px;color:#203933}h2{border-top:2px solid #a2b9b0;padding-top:20px}
table{border-collapse:collapse}th,td{border:1px solid #c3d1ca;padding:7px 12px;text-align:left}
.grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px}.arm{background:#f0f5f1;padding:12px}
ol{padding-left:22px}blockquote{white-space:pre-wrap;margin:12px 0}details{margin-top:8px}small{color:#435d52}
@media(max-width:780px){.grid{grid-template-columns:1fr}body{padding:10px}td,th{padding:4px}}</style>
<h1>같은 산책 질문, 세 가지 검색 방식</h1>''']
    html.append(f'<p>{escape(raw["device"])} · {escape(raw["embeddingModel"])} · {escape(raw["generationModel"])}. '
                '기존 12문항에 대해 72회 새로 생성했다. 8개 집합에는 사전 지정 대표 기억이 7문항분 있다. '
                '대표 기억은 문항별로 1개이며 다른 적절한 기억도 있을 수 있다. 행동 충족은 이전과 같은 기준으로 답변을 비맹검 판독했다. '
                '앱 기본 샘플링으로 각 조건을 한 번 실행했다.</p>')
    html.append('<table><tr><th>기억 수</th><th>방식</th><th>대표 기억 1위</th><th>대표 기억 반환</th><th>빈 결과</th><th>기대 행동 제안</th></tr>')
    summary = {}
    for size, pool in [(8, "base"), (40, "all")]:
        for mode, name in zip(MODES, NAMES):
            hits = Counter()
            for cid, c in cases.items():
                if c["pool"] != pool:
                    continue
                r = rows[cid, mode]
                gold = c["gold"][0]
                hits["first"] += gold in r["selected"][:1]
                hits["returned"] += gold in r["selected"]
                hits["empty"] += not r["selected"]
                hits["action"] += review[cid][mode]
            summary[f"{size}/{mode}"] = dict(hits)
            cells = "".join(f"<td>{n}/12</td>" for n in hits.values())
            html.append(f"<tr><td>{size}</td><td>{name}</td>{cells}</tr>")
    html.append('</table>')
    html.append("<h2>L2_INDEX의 두 단계</h2><p>각 단계에서 대표 기억이 후보로 남았는지 집계했다. 여러 후보 중에서 고른 문항 수는 첫 주제에 본문 후보가 두 개 이상 있었던 횟수다.</p>"
                "<table><tr><th>기억 수</th><th>집합에 대표 기억 없음</th><th>선택 주제 밖</th><th>주제 안에서 탈락</th><th>최종 반환</th><th>여러 후보 중 선별</th></tr>")
    for size, pool in [(8, "base"), (40, "all")]:
        stages = Counter()
        for cid, case in cases.items():
            if case["pool"] != pool:
                continue
            gold = case["gold"][0]
            r = rows[cid, "L2_INDEX"]
            candidates = {c["ids"][0] for c in in_topic(r)}
            stages["multiple"] += len(candidates) > 1
            if pool == "base" and facts[gold]["pool"] != "base":
                stages["unavailable"] += 1
            elif gold not in candidates:
                stages["outsideTopic"] += 1
            elif gold not in r["selected"]:
                stages["insideNotSelected"] += 1
            else:
                stages["returned"] += 1
        summary[f"{size}/stages"] = dict(stages)
        counts = "".join(f"<td>{stages[k]}</td>" for k in ("unavailable","outsideTopic","insideNotSelected","returned","multiple"))
        html.append(f"<tr><td>{size}</td>{counts}</tr>")
    html.append("</table>")
    for q in sorted({cid.split("-")[0] for cid in cases}):
        case = cases[q + "-all"]
        html.append(f'<h2 id="{q}">{q}　{escape(case["query"])}</h2><p>대표 기억 {case["gold"][0]} · '
                    f'{escape(facts[case["gold"][0]]["text"])}<br>기대 행동　{escape(case["action"])}</p>')
        for size, pool in [(8,"base"), (40,"all")]:
            cid = q + "-" + pool
            html.append(f'<h3>기억 {size}개</h3><div class="grid">')
            for name, mode in zip(NAMES, MODES):
                r = rows[cid, mode]
                html.append(f'<section class="arm"><b>{name}</b>')
                if mode == "L2_INDEX":
                    candidates = in_topic(r)
                    label = escape(labels[l2_path(r)])
                    html.append(f'<p>먼저 고른 주제　<b>{label}</b> · 후보 {len(candidates)}개</p>'
                                '<details><summary>주제 안의 모든 후보와 본문 점수</summary><ol>')
                    # 기기 순위 그대로 모든 후보를 보여 줘 주제 선택과 주제 내부 선별을 구별한다.
                    for cand in candidates:
                        html.append(f'<li>{cand["ids"][0]} · {cand["score"]:.4f} · {escape(cand["reason"])}<br>{escape(cand["text"])}</li>')
                    html.append('</ol></details>')
                elif mode == "CONDITIONAL_HIERARCHY":
                    html.append('<p>주제 보정 '+('발동' if any(c["hierarchyReason"] for c in r["candidates"]) else '미발동')+'</p>')
                texts = {c["ids"][0]:c["text"] for c in r["candidates"]}
                html.append('<p>선택한 기억</p><ol>'+(''.join(f'<li><b>{k}</b> {escape(texts[k])}</li>' for k in r["selected"]) or '<li>없음</li>')+'</ol>')
                html.append(f'<b>실제 답변</b><blockquote>{escape(r["answer"].strip())}</blockquote><small>기대 행동 '
                            +('충족' if review[cid][mode] else '미충족')+'</small></section>')
            html.append('</div>')
    (OUT / "report.html").write_text("\n".join(html) + "</html>\n")
    (OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")


if __name__ == "__main__":
    main()
