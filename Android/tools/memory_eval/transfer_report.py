"""실기기에서 얻은 두 답변과 검색 근거를 질문 단위로 검증하고 나란히 표시한다."""
import argparse
import csv
from collections import Counter, defaultdict
from html import escape
import json
from pathlib import Path
from statistics import mean

from report import consistency_audit

MODES = ("FLAT", "CONDITIONAL_HIERARCHY")
NAMES = ("기본 검색", "조건부 계층 검색")
SAME = "선택과 순위 동일"
ORDER = "순위만 변경"
SET = "선택 집합 변경"


def compare(raw, fixture):
    # 점수 비교 전에 같은 프로필·본문·모델 입력을 사용하고 200개 답변이 모두 생성됐는지 검사한다.
    assert raw["fixture"] == fixture and len(fixture["cases"]) == 100
    assert raw["complete"] and not raw["retrievalOnly"] and consistency_audit(raw)["validForMethodComparison"]
    facts = {fact["id"]: fact for fact in fixture["memories"]}
    pairs = defaultdict(dict)
    for result in raw["results"]:
        mode = result["mode"]
        assert mode not in pairs[result["case"]] and mode in MODES
        assert result["generationLlmCalls"] == 1 and result["answer"].strip() and not result.get("answerError")
        pairs[result["case"]][mode] = result
    assert set(pairs) == {case["id"] for case in fixture["cases"]} and len(pairs) == 100
    rows = []
    for case in fixture["cases"]:
        flat, hierarchy = (pairs[case["id"]][mode] for mode in MODES)
        scope = {key for key, fact in facts.items() if fact["profile"] == case["profile"]}
        gold = set(case["gold"])
        assert gold and gold <= scope and flat["searchQuery"] == hierarchy["searchQuery"]
        for result in (flat, hierarchy):
            assert {key for cand in result["candidates"] for key in cand["ids"]} == scope
            assert set(result["injected"]) <= set(result["selected"]) <= scope
            assert all(facts[key]["text"] in result["prompt"] for key in result["injected"])
        a, b = flat["selected"], hierarchy["selected"]
        category = SAME if a == b else ORDER if set(a) == set(b) else SET
        rows.append((case, flat, hierarchy, category))
    return rows, facts


def aggregate(rows):
    counts = Counter(category for _, _, _, category in rows)
    metrics = {}
    for arm, name in enumerate(NAMES, start=1):
        ratios, full, first = [], 0, 0
        for row in rows:
            gold, result = set(row[0]["gold"]), row[arm]
            ratios.append(len(gold.intersection(result["selected"])) / len(gold))
            full += gold.issubset(result["injected"])
            first += bool(gold.intersection(result["selected"][:1]))
        metrics[name] = {"goldAt1": first, "macroRecallAt3": mean(ratios), "allGoldInjected": full}
    return {
        "selection": dict(counts), "metrics": metrics,
        "triggered": sum(any(c.get("hierarchyReason") for c in b["candidates"]) for _, _, b, _ in rows),
        "identicalPrompt": sum(a["prompt"] == b["prompt"] for _, a, b, _ in rows),
        "identicalPromptDifferentText": sum(a["prompt"] == b["prompt"] and a["answer"].strip() != b["answer"].strip()
                                           for _, a, b, _ in rows),
    }


def read_reviews(path, rows):
    # 별도 판독표의 ID는 정답이면서 실제로 모델에 전달된 기억만 허용한다.
    with path.open() as stream:
        reviews = {row["case"]: row for row in csv.DictReader(stream, delimiter="\t")}
    assert set(reviews) == {case["id"] for case, *_ in rows}
    for case, a, b, category in rows:
        review = reviews[case["id"]]
        for key, result in zip(("flatEvidence", "hierarchyEvidence"), (a, b)):
            value = review[key]
            ids = [] if value == "-" else value.split(",")
            assert set(ids) <= set(case["gold"]).intersection(result["injected"])
            review[key] = ids
        for key in ("flatAction", "hierarchyAction"):
            assert review[key] in ("0", "1")
            review[key] = int(review[key])
        assert category == SAME or review["comparison"].strip()
    return reviews


def render(raw, rows, facts, summary, reviews):
    def listing(ids):
        return "<ol>" + "".join(f"<li><code>{escape(key)}</code> {escape(facts[key]['text'])}</li>" for key in ids) + "</ol>" if ids else "없음"

    result = ['''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>상황 전이 기억 검색 · 실기기 100문항</title><style>
*{box-sizing:border-box}body{font:16px/1.6 system-ui,sans-serif;color:#1d282b;margin:auto;max-width:1140px;padding:24px}
h1,h2,h3{line-height:1.35}h2{font-size:20px}h3{font-size:16px}p{margin:8px 0}article{border-top:2px solid #416768;margin-top:28px}
.cols{display:grid;grid-template-columns:1fr 1fr;gap:16px}.arm{padding:14px;background:#f0f6f4}blockquote{white-space:pre-wrap;margin:10px 0;font-size:16px}
code,small{color:#365d60}ol{padding-left:24px}table{border-collapse:collapse}td,th{padding:7px 12px;border:1px solid #bfccca;text-align:left}
select{padding:6px}summary{cursor:pointer} @media(max-width:700px){.cols{grid-template-columns:1fr}body{padding:14px}}</style>
<h1>다른 상황의 기억이 새 질문의 답변에 쓰였을까?</h1>''']
    result.append(f'<p>{escape(raw["device"])} · 합성 프로필 20개 · 프로필별 기억 6개, 새 상황 질문 5개 · 독립 생성 200회</p>'
                  f'<p>임베딩 <code>{escape(raw["embeddingModel"])}</code> · 답변 <code>{escape(raw["generationModel"])}</code></p>')
    result.append("<p>이전 경험을 새 선택에 적용하는 질문만 포함했다. 각 질문의 기대 근거를 실행 전에 지정했다. "
                  "같은 프로필에서 유사도 0.4 이상인 기억을 최대 3개 골랐다. 앱의 프롬프트 조립기와 기기 모델을 사용했다. "
                  "대화 이력, 실사용 DB, 주제 자동 분류, Context Agent 경로는 이번 평가 범위 밖이다.</p>")
    result.append("<table><tr><th>방법</th><th>첫 기억이 기대 근거</th><th>Recall@3 (질문별 평균)</th><th>기대 근거 전부 주입</th><th>경험에 맞는 행동 제안</th></tr>")
    for name, m in summary["metrics"].items():
        result.append(f'<tr><td>{name}</td><td>{m["goldAt1"]}/100</td><td>{m["macroRecallAt3"]:.1%}</td><td>{m["allGoldInjected"]}/100</td><td>{m["actionAligned"]}/100</td></tr>')
    result.append("</table><p>" + " · ".join(f"{k} {summary['selection'].get(k, 0)}건" for k in [SAME, ORDER, SET])
                  + f" · 계층 점수 사용 {summary['triggered']}건</p>")
    result.append(f'<p>프롬프트 동일 {summary["identicalPrompt"]}건 중 답변 문자열이 다른 경우는 {summary["identicalPromptDifferentText"]}건이다. '
                  '방식별로 런타임 기본 샘플링을 한 번씩 사용했다. 답변 어휘 차이만으로 검색 효과를 판정할 수 없다.</p>')
    result.append("<p>‘경험에 맞는 행동 제안’은 사전 지정 기억에서 기대되는 선택이나 구체적인 방법을 답변이 제시했는지 사후에 판독한 수치다. "
                  "복합 질문은 두 요구를 모두 충족해야 한다. 되묻기·판단 유보·요구 재진술은 제외한다. "
                  "경험을 인용하지 않아도 행동이 맞으면 인정하며, 이 점수는 답변의 다른 오류를 감점하지 않는다.</p>")
    result.append("<p>답변 근거 연결은 Codex가 방식 이름을 공개한 상태에서 판독했다. "
                  "주입된 기대 근거의 과거 상황이나 이미 확인된 개인 행동·선호를 알아볼 수 있게 언급하고 새 제안에 적용한 경우에만 ID를 표기했다. "
                  "일반 조언으로도 가능한 답, 행동 방향만 일치하는 답, 이전 기억만 되풀이하는 답은 제외했다. "
                  "이 보수적 지표는 답변 전반의 유용성 또는 모델 내부의 인과를 측정하지 않는다.</p>")
    result.append("<p>기대 근거를 하나 이상 명시적으로 연결한 질문　" +
                  " · ".join(f"{n} {s['anyExplicitEvidence']}/100" for n, s in summary["metrics"].items()) + "</p>")
    result.append("<table><tr><th>검색 결과 관계</th><th>양쪽 행동 충족</th><th>기본만</th><th>계층만</th><th>양쪽 미충족</th></tr>")
    for category in (SAME, ORDER, SET):
        outcomes = summary["pairedActionAligned"][category]
        cells = "".join(f"<td>{outcomes.get(key, 0)}</td>" for key in ("both", "flatOnly", "hierarchyOnly", "neither"))
        result.append(f"<tr><td>{category}</td>{cells}</tr>")
    result.append("</table>")
    result.append('<p>사례 바로가기　<a href="#P01-1">담양 가족 여행</a> · '
                  '<a href="#P03-3">호박수프 소분</a> · <a href="#P09-5">조개 사진 촬영</a> · '
                  '<a href="#P03-1">같은 입력에서 반대 추천</a></p>')
    result.append('<label>표시할 질문 <select id="category"><option>전체</option>'
                  + ''.join(f'<option>{k}</option>' for k in (SET, ORDER, SAME)) + '</select></label>')
    for case, a, b, category in rows:
        cid = case["id"]
        result.append(f'<article id="{cid}" data-category="{category}"><h2>{cid} · {escape(case["scenario"])}</h2>'
                      f'<p><b>{escape(case["query"])}</b></p><p>{category}</p>'
                      '<details><summary>사전 지정 근거 및 프로필 전체 보기</summary><b>기대 근거</b>'
                      + listing(case["gold"]) + '<b>프로필 기억</b>' + listing([key for key,f in facts.items() if f["profile"] == case["profile"]])
                      + '</details><div class="cols">')
        review = reviews[cid]
        for name, r, evidence, action in zip(NAMES, (a, b), (review["flatEvidence"], review["hierarchyEvidence"]),
                                              (review["flatAction"], review["hierarchyAction"])):
            result.append(f'<section class="arm"><h3>{name}</h3>{listing(r["selected"])}'
                          f'<small>프롬프트 주입 순서　{escape(", ".join(r["injected"]) or "없음")}</small>'
                          f'<h3>실제 답변</h3><blockquote>{escape(r["answer"].strip())}</blockquote>'
                          f'<small>기대 행동 제안　{"충족" if action else "미충족"}<br>답변에서 명시적으로 연결한 기대 근거　{escape(", ".join(evidence) or "확인되지 않음")}</small></section>')
        result.append('</div>')
        if review["comparison"]:
            result.append(f'<p><b>답변 비교</b>　{escape(review["comparison"])}</p>')
        result.append('</article>')
    result.append('''<script>document.querySelector("select").onchange=e=>{
for(const a of document.querySelectorAll("article")) a.hidden=e.target.value!=="전체" && a.dataset.category!==e.target.value
}
document.querySelectorAll('a[href^="#"]').forEach(link=>link.addEventListener("click",()=>{
const select=document.querySelector("select");select.selectedIndex=0;select.dispatchEvent(new Event("change"))
}))
</script></html>''')
    return "\n".join(result)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("raw", type=Path)
    parser.add_argument("fixture", type=Path)
    parser.add_argument("review", type=Path)
    args = parser.parse_args()
    raw = json.loads(args.raw.read_text())
    rows, facts = compare(raw, json.loads(args.fixture.read_text()))
    summary = aggregate(rows)
    reviews = read_reviews(args.review, rows)
    for name, key in zip(NAMES, ("flatEvidence", "hierarchyEvidence")):
        summary["metrics"][name]["anyExplicitEvidence"] = sum(bool(r[key]) for r in reviews.values())
    for name, key in zip(NAMES, ("flatAction", "hierarchyAction")):
        summary["metrics"][name]["actionAligned"] = sum(r[key] for r in reviews.values())
    actions = defaultdict(Counter)
    paired = defaultdict(Counter)
    for case, _, _, category in rows:
        review = reviews[case["id"]]
        flat, hierarchy = review["flatAction"], review["hierarchyAction"]
        outcome = ("both" if flat else "hierarchyOnly") if hierarchy else ("flatOnly" if flat else "neither")
        actions[category][outcome] += 1
        diff = len(review["hierarchyEvidence"]) - len(review["flatEvidence"])
        paired[category]["hierarchyMore" if diff > 0 else "flatMore" if diff < 0 else "equalCount"] += 1
    summary["pairedExplicitEvidence"] = paired
    summary["pairedActionAligned"] = actions
    args.raw.with_name("report.html").write_text(render(raw, rows, facts, summary, reviews))
    args.raw.with_name("summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")


if __name__ == "__main__":
    main()
