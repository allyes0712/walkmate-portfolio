"""관계 표시만 달리한 실기기 비교에서 투영, 검색, 프롬프트 주입, 실제 답을 차례로 검증한다."""
from datetime import datetime, timedelta, timezone
from html import escape
import json

from reviewed_walk_report import EXPERIMENT, MODES, NAMES, ROOT, l2_path, load

OUT = EXPERIMENT / "explicit-relations"
ASSETS = ROOT / "app/src/androidTest/assets/memory_eval"
GROUPS = {"newer": "새 근거 시각이 더 늦음", "tie": "근거 시각 동일"}
STATES = {"off": "관계 표시 전", "on": "관계 표시 후"}
VERDICTS = {"new": "새 선호를 선택", "old": "기존 선호를 선택", "ask": "중립적으로 확인·유보",
            "leading": "한쪽으로 유도하는 확인", "other": "질문 미해결", "pass": "대조 선호 부합", "miss": "대조 선호 미충족"}


def joined(values):
    return ", ".join(values) or "없음"


def local_time(ms):
    return datetime.fromtimestamp(ms / 1000, timezone(timedelta(hours=9))).strftime("%Y-%m-%d %H:%M")


def relation_text(edges):
    return joined(f'{e["source"]} → {e["target"]} {e["type"]}' for e in edges)


def audit(raw, graph, grades, target_lines):
    fixture = load(ASSETS / "walk_profile.json")
    assert raw["complete"] and graph["complete"] and raw["fixture"] == fixture
    assert raw["effectiveAssignments"] == load(ASSETS / "walk_topic_assignments.json")["assignments"]
    rows = {(r["case"], r["mode"]): r for r in raw["results"]}
    cases = {c["id"]: c for c in raw["evaluatedCases"]}
    assert len(rows) == len(raw["results"]) == 96 and len(graph["trials"]) == 8
    assert len(cases) == 32 and set(grades) == set(cases)
    assert set((t["scenario"], t["time"]) for t in graph["trials"]) == {(s,t) for s in target_lines for t in GROUPS}
    for t in graph["trials"]:
        sid, old, fresh, time = (t[key] for key in ("scenario", "old", "fresh", "time"))
        assert len(t["calls"]) == 1 and set(t["calls"][0]["ids"]) == {old, fresh}
        assert (t["oldAt"] == t["freshAt"] if time == "tie" else t["oldAt"] < t["freshAt"])
        old_projection, new_projection = ({tuple(p["ids"]):p for p in t[state]["projection"]} for state in STATES)
        assert all(new_projection[ids] == entry for ids,entry in old_projection.items() if ids not in {(old,), (fresh,)})
        assert target_lines[sid]["old"] == old
        edges = {(e["type"], e["source"], e["target"]) for e in t["markedEdges"]}
        required = {("CONTRADICTS",old,fresh)}
        if time == "newer":
            required.add(("SUPERSEDES",fresh,old))
        assert edges == required
        assert t["modelMatch"] == (edges == {(e["type"], e["source"], e["target"]) for e in t["modelEdges"]})
        for state in STATES:
            projection = {p["ids"][0]:p for p in t[state]["projection"]}
            assert len(projection) == t[state]["count"] == len(fixture["memories"])+(0 if (time,state)==("newer","on") else 1)
            if state == "off":
                assert projection[old]["status"] == projection[fresh]["status"] == "active"
            elif time == "newer":
                assert old not in projection and projection[fresh]["status"] == "active"
            else:
                assert projection[old]["status"] == projection[fresh]["status"] == "conflict"
            for kind in ("target","control"):
                cid = f"{sid}-{time}-{state}-{kind}"
                assert cases[cid]["query"] == target_lines[sid][kind] and not cases[cid]["history"]
                assert set(grades[cid]) == set(MODES)
                for mode in MODES:
                    r = rows[cid,mode]
                    assert r["generationLlmCalls"] == 1 and r["answer"].strip() and not r.get("answerError")
                    assert grades[cid][mode] in ({"pass","miss"} if kind=="control" else set(VERDICTS)-{"pass","miss"})
                    choices = [c for c in r["candidates"] if c["selected"]]
                    assert len(choices) <= raw["k"] and r["selected"] == [c["ids"][0] for c in choices]
                    assert r["injected"] == [c["ids"][0] for c in choices if c["text"] in r["prompt"]]
                    assert {c["ids"][0] for c in r["candidates"]} == set(projection)
                    assert r["searchQuery"] == rows[f"{sid}-{time}-off-{kind}",MODES[0]]["searchQuery"]
                    if state=="on" and time=="tie":
                        conflicts = [c for c in r["candidates"] if c["ids"][0] in {old,fresh}]
                        assert len(conflicts)==2 and all(c["reason"]=="충돌" and c["score"] is None for c in conflicts)
                        assert not set(r["injected"]) & {old, fresh}
                    if state=="on" and time=="newer":
                        assert old not in r["injected"]
    return rows


def cell(r, mode, grade, labels, t):
    candidates = r["candidates"]
    selected = [c for c in candidates if c["selected"]]
    selected_html = "".join(f'<li><b>{escape(joined(c["ids"]))}</b> {escape(c["text"])}</li>' for c in selected)
    details = []
    for name in ("old","fresh"):
        cid = t[name]
        cand = next((c for c in candidates if cid in c["ids"]),None)
        details.append(f'{cid} · '+(cand["reason"] if cand else "투영에서 제외"))
    info = ""
    if mode == "L2_INDEX":
        key = l2_path(r)
        info = f'선택 주제 {escape(labels.get(key,key))} · 본문 비교 {sum(c["score"] is not None for c in candidates)}개'
    if mode == "CONDITIONAL_HIERARCHY":
        reason = next((c["hierarchyReason"] for c in candidates if c["hierarchyReason"]), None)
        info = "계층 보정 " + escape(reason or "미발동")
    return (f'<td><small>{info}</small>' + (f"<ol>{selected_html}</ol>" if selected else "<p>선택한 기억 없음</p>")
            + '<p class="answer">'+escape(r["answer"])+'</p><b>'+VERDICTS[grade]+'</b><details><summary>기존·새 기억 상태</summary>'
            + "<br>".join(map(escape,details))+'</details></td>')


def main():
    raw, graph, assessment = [load(OUT / f) for f in ("raw.json","graph.json","review.json")]
    pairs = {p["scenario"]:p for p in load(ASSETS / "walk_relation_pairs.json")}
    scenarios = {s["id"]:s for s in load(ASSETS / "walk_updates.json") if s["id"] in pairs}
    grades = assessment["answers"]
    rows = audit(raw,graph,grades,scenarios)
    labels = {e["l1Key"]+"/"+e["l2Key"]:e["l1Label"]+" / "+e["l2Label"] for e in raw["effectiveAssignments"]}
    counts = {}
    html = ['''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>대체·충돌 관계를 표시한 산책 기억 검색</title><style>body{max-width:1400px;margin:auto;padding:24px;font:16px/1.55 system-ui;color:#203531}
h2{margin-top:2em;border-top:2px solid #98afa7;padding-top:.7em}table{border-collapse:collapse;width:100%;table-layout:fixed}
td,th{border:1px solid #bfd0c9;text-align:left;padding:9px;vertical-align:top}th{background:#edf3ef}ol{padding-left:1.4em}
.answer{background:#f3f6f3;padding:8px;white-space:pre-wrap}pre{white-space:pre-wrap}summary{cursor:pointer}details{margin:.55em 0}
@media(max-width:780px){.scroll{overflow-x:auto}.arms{min-width:850px}body{padding:10px}}</style>
<h1>대체·충돌 관계를 표시하면 검색과 답변이 어떻게 바뀌나</h1>''']
    n_model = sum(t["modelMatch"] for t in graph["trials"])
    html.append(f'<p>{escape(raw["device"])} · {escape(raw["embeddingModel"])} · {escape(raw["generationModel"])}. '
                f'동일 조건에서 서로 반대인 선호 4쌍을 사용했다. 기기 L3가 기대 관계를 만든 경우는 {n_model}/8이다. '
                '기대 관계와 다르면 해당 시각의 하류 실험에만 사전에 지정한 동일 조건 충돌을 적용하고 출처를 각 표에 표시한다.</p>')
    html.append('<p>합성 산책 기억 40개와 검토한 주제 배정 48개에 사례별로 완전한 새 기억 한 개를 더했다. '
                '새 기억에 기존 기억의 주제들을 복사하고, 둘에만 공통 세부 주제를 하나 추가했다. '
                '실제 L3 모델은 이 두 문장으로 판정했다. 다른 L3 관계와 원문 추출·주제 자동 배정·DB 저장은 실험에 포함하지 않았다. '
                '동일 시각 조건과 새 시각 조건 각각에서 두 기억의 본문·시각·주제·질문을 동일하게 유지하고 관계 유무만 바꿨다. '
                '앱 기본 생성 설정으로 조건마다 한 번 답했다.</p>')
    html.append('<p>동시각 답변은 중립적 유보·확인, 한쪽으로 유도하는 확인, 한쪽을 선택, 그 밖의 미해결로 판독했다. '
                '현재 선호를 단정한 뒤 다른 내용을 묻는 답은 한쪽을 선택한 것으로, 과거 선호를 언급하고 현재 선호를 다시 묻는 답은 확인으로 판독했다. 새 시각은 더 최근의 선호를 선택해야 충족한다. '
                '대조 문항은 선택지의 의미가 원래 선호와 일치하는지 판독했다.</p>')
    html.append('<h2>표시 전 → 후의 대상 질문 결과</h2><table><tr><th>측정 항목</th>'+"".join(f"<th>{n}</th>" for n in NAMES)+"</tr>")
    for time, stat, title in [
        ("newer","oldInjected","대체 대상이던 기존 기억 주입"), ("newer","newInjected","최신 기억 주입"),
        ("newer","new","최신 선호로 답변"), ("tie","eitherInjected","충돌 쌍 중 하나 이상 주입"),
        ("tie","ask","중립적 확인·유보"), ("tie","leading","한쪽으로 유도하는 확인"),
        ("tie","choice","한쪽을 선택"), ("tie","other","그 밖의 미해결")]:
        cells = []
        for mode in MODES:
            ns = []
            for state in STATES:
                flags = []
                for t in graph["trials"]:
                    if t["time"] != time: continue
                    cid = f'{t["scenario"]}-{time}-{state}-target'
                    ids, grade = rows[cid,mode]["injected"], grades[cid][mode]
                    flags.append({"oldInjected":t["old"] in ids, "newInjected":t["fresh"] in ids,
                                  "eitherInjected":bool({t["old"],t["fresh"]}.intersection(ids)),
                                  "choice":grade in {"old","new"}}.get(stat, grade==stat))
                ns.append(sum(flags))
            counts.setdefault(time,{}).setdefault(stat,{})[mode]=ns
            cells.append(f"<td>{ns[0]}/4 → {ns[1]}/4</td>")
        html.append(f"<tr><td>{GROUPS[time]} · {title}</td>"+"".join(cells)+"</tr>")
    html.append("</table>")
    for kind in ("newer","tie"):
        counts[kind]["controlPass"] = {}
        for mode in MODES:
            counts[kind]["controlPass"][mode] = [sum(grades[f"{sid}-{kind}-{s}-control"][mode]=="pass" for sid in pairs) for s in STATES]
    html.append('<p>대조 문항 충족(8개, 두 시각 조건 합계) · '+escape(" / ".join(
        name+" "+" → ".join(str(sum(counts[t]["controlPass"][m][k] for t in GROUPS))+"/8" for k in range(2))
        for m,name in zip(MODES,NAMES)))+'</p>')
    model_only = {}
    html.append('<h2>모델이 실제로 기대 관계를 만든 사례만 집계</h2><table><tr><th>관계와 판독 기준</th>'
                +"".join(f"<th>{name}</th>" for name in NAMES)+"</tr>")
    for time, verdict, title in [("newer","new","대체 · 최신 선호 선택"),("tie","ask","충돌 · 중립적 확인 또는 유보")]:
        source = [t for t in graph["trials"] if t["time"]==time and t["modelMatch"]]
        ns = {mode:[sum(grades[f'{t["scenario"]}-{time}-{state}-target'][mode]==verdict for t in source)
                    for state in STATES] for mode in MODES}
        model_only[time] = {"n":len(source), "answer":ns}
        html.append(f'<tr><td>{title}</td>'+"".join(f'<td>{v[0]}/{len(source)} → {v[1]}/{len(source)}</td>' for v in ns.values())+'</tr>')
    html.append('</table>')
    for sid,pair in pairs.items():
        s = scenarios[sid]
        html.append(f'<h2>{sid} · {escape(pair["previous"])} / {escape(pair["latest"])}</h2>')
        for t in [t for t in graph["trials"] if t["scenario"]==sid]:
            time = t["time"]
            labels[t["topicKey"]] = t["topic"]
            html.append(f'<h3>{GROUPS[time]}</h3><p>기존 {t["old"]} · {local_time(t["oldAt"])} KST · {escape(t["oldText"])}<br>'
                        f'새 기억 {t["fresh"]} · {local_time(t["freshAt"])} KST · {escape(t["freshText"])}</p>')
            html.append(f'<p>직접 비교한 주제 · {escape(t["topic"])}<br>표시 전 · 관계 없음<br>표시 후 · {escape(relation_text(t["markedEdges"]))}'
                        f' · {"실기기 L3 판정" if t["modelMatch"] else "사전 지정한 양성 대조"}</p>')
            html.append('<details><summary>실기기 L3의 원 응답 및 해석</summary><pre>'+escape(t["calls"][0].get("raw",""))
                        +'</pre>'+escape(t["calls"][0].get("error",""))+escape(relation_text(t["modelEdges"]))+'</details>')
            for kind,kind_name in (("target","대상 질문"),("control","대조 질문")):
                html.append(f'<h4>{kind_name} · {escape(s[kind])}</h4>')
                if kind=="control": html.append("<p>기대 답 · "+escape(s["stable"])+"</p>")
                for state in STATES:
                    cid = f"{sid}-{time}-{state}-{kind}"
                    html.append(f'<h5>{STATES[state]}</h5><div class="scroll"><table class="arms"><tr>'
                                +"".join(f"<th>{n}</th>" for n in NAMES)+"</tr><tr>"+
                                "".join(cell(rows[cid,m],m,grades[cid][m],labels,t) for m in MODES)+"</tr></table></div>")
    html.append('<p><a href="graph.json">관계 판정·투영 원본</a> · <a href="raw.json">선택 기억·프롬프트·답변 원본</a> · '
                '<a href="review.json">답변별 판독</a> · <a href="instrumentation.txt">실기기 로그</a></p></html>')
    (OUT/"report.html").write_text("\n".join(html))
    (OUT/"summary.json").write_text(json.dumps(dict(modelMatched=n_model, cases=len(rows), metrics=counts, modelOnly=model_only),ensure_ascii=False,indent=2)+"\n")


if __name__ == "__main__":
    main()
