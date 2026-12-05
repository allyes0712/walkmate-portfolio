"""산책 기억 갱신의 관계 오류, 검색 선택, 실제 답변을 독립적으로 검증하고 출력한다."""
from collections import Counter
from datetime import datetime, timedelta, timezone
from html import escape
import json
from pathlib import Path

from reviewed_walk_report import EXPERIMENT, MODES, NAMES, ROOT, l2_path, load

OUT = EXPERIMENT / "updates"
ASSETS = ROOT / "app/src/androidTest/assets/memory_eval"


def dump(data, path):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def local_time(ms):
    return datetime.fromtimestamp(ms / 1000, timezone(timedelta(hours=9))).strftime("%Y-%m-%d %H:%M")


def paths(snapshot, claim):
    return {a["path"] for a in snapshot["assignments"] if a["id"] == claim}


def relations(snapshot):
    return {(r["l1"], r["l2"], r["source"], r["target"], r["type"]) for r in snapshot["relations"]}


def relation_list(edges, labels):
    return "<br>".join(escape(f"{src} → {dst} · {rel} ({labels[l1+'/'+l2]})")
                        for l1, l2, src, dst, rel in sorted(edges)) or "없음"


def group_rows(groups):
    names = {"ok": "판정 완료", "singleton": "기억 1개", "limit": "12개 초과로 관계 판정 실패",
             "error": "모델 출력·해석 오류"}
    return "<ul>" + "".join(f'<li>{escape(g["path"])} · {len(g["ids"])}개 · {names[g["status"]]}'
                            + (f' · {escape(g["error"])}' if "error" in g else "") + "</li>" for g in groups) + "</ul>"


def audit(raw, trace, cases, rows, review):
    assert raw["complete"] and trace["complete"] and len(rows) == len(raw["results"]) == 96
    assert len(cases) == 32 and len(trace["scenarios"]) == 8
    assert raw["fixture"] == load(ASSETS / "walk_profile.json")
    assert raw["effectiveAssignments"] == load(EXPERIMENT / "app-topics/assignments.json")["assignments"]
    base = trace["baseline"]
    frozen = [(e["claimId"], e["l1Key"], e["l2Key"]) for e in raw["effectiveAssignments"]]
    scenarios = load(ASSETS / "walk_updates.json")
    probe = raw["embeddingConsistency"]
    assert max(probe["repeatMaxDelta"], probe["interleavedMaxDelta"]) <= 1e-5 < probe["differentInputMaxDelta"]
    assert set(review) == set(cases)
    for i, s in enumerate(trace["scenarios"]):
        sid = s["id"]
        assert all(s[k] == v for k, v in scenarios[i].items())
        assert set(e["id"] for e in s["assignments"][len(frozen):]) <= {n["id"] for n in s["atomic"]}
        assert (s["newEffectiveAt"] == s["oldEffectiveAt"]) == s.get("sameTime", False)
        for phase, snap in (("before", base), ("after", s)):
            assert [(e["id"], e["l1"], e["l2"]) for e in snap["assignments"]][:len(frozen)] == frozen
            for g in snap["groups"]:
                if len(g["ids"]) > 12:
                    assert g["status"] == "limit" and "raw" not in g and "prompt" not in g
            for kind in ["target", "control"]:
                cid = f"{sid}-{phase}-{kind}"
                assert set(review[cid]) == set(MODES)
                assert cases[cid]["query"] == s[kind] and cases[cid]["history"] == []
                assert cases[cid]["snapshot"] == ("baseline" if phase == "before" else sid)
                for mode in MODES:
                    r = rows[cid, mode]
                    assert r["answer"].strip() and r["generationLlmCalls"] == 1 and "answerError" not in r
                    assert type(review[cid][mode]) is bool
                    assert r["searchQuery"] == rows[cid, MODES[0]]["searchQuery"]
                    selected = [c for c in r["candidates"] if c["selected"]]
                    assert len(selected) <= raw["k"]
                    assert [i for c in selected for i in c["ids"]] == r["selected"]
                    assert [i for c in selected if c["text"] in r["prompt"] for i in c["ids"]] == r["injected"]
                    assert {tuple(c["ids"]) for c in r["candidates"]} == {tuple(p["ids"]) for p in snap["projection"]}
                    if mode == "L2_INDEX":
                        key = l2_path(r)
                        ids = {e["id"] for e in snap["assignments"] if e["l1"] + "/" + e["l2"] == key}
                        assert all(ids.intersection(c["ids"]) for c in r["candidates"] if c["score"] is not None)
    assert len(review) == 32


def arm(row, mode, labels, interest, passed):
    cand = row["candidates"]
    result = ["<td>"]
    reason = next((c["hierarchyReason"] for c in cand if c["hierarchyReason"]), "")
    if mode == "L2_INDEX":
        key = l2_path(row)
        n = sum(c["score"] is not None for c in cand)
        result.append(f'<p><b>선택 주제</b> {escape(labels.get(key,key))} · 본문 비교 {n}개</p>')
    elif mode == "CONDITIONAL_HIERARCHY":
        result.append(f'<p><b>계층 보정</b> {escape(reason) if reason else "미발동"}</p>')
    chosen = [c for c in cand if c["selected"]]
    if chosen:
        result.append("<ol>" + "".join(f'<li><b>{escape("+".join(c["ids"]))}</b> {escape(c["text"])}</li>'
                                         for c in chosen) + "</ol>")
    else:
        result.append("<p>선택한 기억 없음</p>")
    if row["selected"] != row["injected"]:
        result.append("<p>실제 주입 " + escape(", ".join(row["injected"])) + "</p>")
    result.append('<p class="answer">' + escape(row["answer"]) + "</p><b>" + ("기대 답 충족" if passed else "기대 답 미충족") + "</b>")
    notes = []
    for cid in interest:
        c = next((c for c in cand if cid in c["ids"]), None)
        location = ""
        if c and c["score"] is not None:
            location = f' · 본문 비교 후보 중 {cand.index(c) + 1}위 · 유사도 {c["score"]:.3f}'
        notes.append(f'{cid} · {c["reason"] if c else "투영 후보에 없음"}{location}')
    result.append("<details><summary>관련 기억의 검색 단계</summary>" + "<br>".join(map(escape, notes)) + "</details></td>")
    return "".join(result)


def main():
    raw, trace, assessment = (load(OUT / filename) for filename in ("raw.json", "graph.json", "review.json"))
    review = assessment["answers"]
    notes = assessment["scenarioNotes"]
    rows = {(r["case"], r["mode"]): r for r in raw["results"]}
    cases = {c["id"]: c for c in raw["evaluatedCases"]}
    audit(raw, trace, cases, rows, review)
    base = trace["baseline"]
    facts = {m["id"]: m["text"] for m in raw["fixture"]["memories"]}
    summary = {"device": raw["device"], "answerCount": len(rows), "scenarios": {}, "methods": {}}
    report = ['''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>새 산책 기억 전후의 실기기 답변 96개</title><style>
body{max-width:1450px;margin:auto;padding:24px;font:16px/1.55 system-ui;color:#18342f}
h2{margin:2em 0 .4em;border-top:2px solid #9db7ae;padding-top:.7em}h3{margin:1.4em 0 .3em}
table{border-collapse:collapse;width:100%;table-layout:fixed}th,td{border:1px solid #bccbc6;vertical-align:top;padding:9px;text-align:left}
td p{margin:.4em 0}ol,ul{padding-left:1.4em}.answer{background:#eff5f1;white-space:pre-wrap;padding:10px}
summary{cursor:pointer}details{margin:.6em 0}nav a{margin-right:12px}th{background:#f1f5f3}
@media(max-width:800px){body{padding:12px}.scroll{overflow-x:auto}.arms{min-width:850px}}
</style><h1>새 산책 기억 전후에 무엇을 골랐고, 어떻게 답했나</h1>''']
    report.append(f'<p>{escape(raw["device"])} · 합성 프로필 40개, 승인된 주제 연결 48개. '
                  '각 시나리오는 동일한 초기 그래프에서 시작한다. 변경 대상과 대조 질문을 전후에 반복해 세 방식에서 각각 한 번 생성했다. '
                  '원문과 기대 답은 분리했으며, 답변은 질문과 검색으로 주입된 기억만 사용해 생성했다.</p>')
    report.append('<p>새 발화는 Qwen으로 추출하고 Gemma로 분류했다. 검토한 기존 배정과 L2 이름을 고정하고, 기준선의 모든 L2에 관계 정리를 적용한 뒤, '
                  '각 분기에서 새 기억이 들어간 L2만 다시 처리했다. 단일 후보는 비교할 쌍이 없다. '
                  '12개 초과는 세 방식이 공유하는 관계 전처리 오류다. 검색은 정리 후 남은 후보로 계속했다. '
                  '동시각 사례는 과거 시각의 발화를 뒤늦게 수집한 조건이다. 앱의 DB 저장과 대화 의도 라우팅은 이 계측 범위에서 제외했다.</p>')
    if "answersBeforeResume" in raw:
        report.append(f'<p>생성 중 계측이 종료되어 답변 {raw["answersBeforeResume"]}개를 보존했다. '
                      f'나머지 {len(rows)-raw["answersBeforeResume"]}개는 같은 기기와 모델에 저장된 최종 프롬프트를 전달해 생성했다.</p>')
    report.append('<nav>'+" ".join(f'<a href="#{s["id"]}">{s["id"]} {escape(s["type"])}</a>' for s in trace["scenarios"])+'</nav>')
    report.append('<h2>답변 판독</h2><p>질문별 기대 내용을 기준으로 원문을 읽어 판정했다. 추가는 두 준비물, 변경은 현재 선호, '
                  '조건 분기는 해당 상황에 한정한 답, 동시각 충돌은 양자택일을 유보하거나 확인해야 충족한다. '
                  '새 조건에 대한 선호가 아직 없는 시점에는 확인을 구하거나, 이미 아는 선호와 단순한 제안을 구별해 답해야 한다. '
                  '대조 질문은 새 발화 전후에 같은 선호를 유지해야 한다. 내용이 맞은 답과 올바른 근거를 검색한 결과는 별개로 집계한다.</p>')
    report.append('<table><tr><th>검색 방식</th><th>대상 질문 전 → 후</th><th>대조 질문 전 → 후</th><th>대조 답 전후 모두 충족</th><th>새 기억 주입<br>갱신 후 대상 질문</th></tr>')
    for mode, name in zip(MODES, NAMES):
        counts = Counter()
        for s in trace["scenarios"]:
            sid = s["id"]
            for kind in ("target", "control"):
                scores = [review[f"{sid}-{p}-{kind}"][mode] for p in ("before", "after")]
                counts[kind+"Before"] += scores[0]
                counts[kind+"After"] += scores[1]
                counts[kind+"Both"] += all(scores)
            fresh = {n["id"] for n in s["atomic"]}
            counts["newInjected"] += bool(fresh.intersection(rows[sid+"-after-target", mode]["injected"]))
            for kind in ("target", "control"):
                before, after = (rows[f"{sid}-{phase}-{kind}",mode] for phase in ("before", "after"))
                if before["prompt"] == after["prompt"]:
                    counts["samePrompt"] += 1
                    counts["changedGradeWithSamePrompt"] += review[before["case"]][mode] != review[after["case"]][mode]
        summary["methods"][mode] = dict(counts)
        report.append(f'<tr><td>{name}</td><td>{counts["targetBefore"]}/8 → {counts["targetAfter"]}/8</td>'
                      f'<td>{counts["controlBefore"]}/8 → {counts["controlAfter"]}/8</td><td>{counts["controlBoth"]}/8</td><td>{counts["newInjected"]}/8</td></tr>')
    report.append('</table><details><summary>기준선의 전체 주제별 관계 처리</summary>'+group_rows(base["groups"])+'</details>')
    report.append('<h3>네 유형별 갱신 후 결과</h3><table><tr><th>관측값</th>'
                  + "".join(f"<th>{name}</th>" for name in NAMES) + '</tr>')
    stats = {}
    for title, typ, measure in [
        ("기존·새 준비물을 모두 말함", "추가", "target"),
        ("새 선호를 현재 답으로 선택", "변경", "target"),
        ("이전 선호 → 새 선호를 전후 모두 맞힘", "변경", "transition"),
        ("변경 전 선호의 기억 ID가 다시 주입됨", "변경", "oldInjected"),
        ("새 조건과 기존 대조 조건을 모두 맞힘", "조건 분기", "scoped"),
        ("같은 근거 시각의 현재 선호를 유보·확인", "동시각 충돌", "target")
    ]:
        group = [s for s in trace["scenarios"] if s["type"] == typ]
        by_mode = {}
        for mode in MODES:
            flags = []
            for s in group:
                cid = s["id"]+"-after-target"
                value = review[cid][mode]
                if measure == "oldInjected":
                    value = s["old"] in rows[cid,mode]["injected"]
                if measure == "transition":
                    value = value and review[s["id"]+"-before-target"][mode]
                if measure == "scoped":
                    value = value and review[s["id"]+"-after-control"][mode]
                flags.append(value)
            by_mode[mode] = sum(flags)
        stats[title] = by_mode
        report.append(f'<tr><td>{escape(title)}</td>'+"".join(f"<td>{n}/{len(group)}</td>" for n in by_mode.values())+"</tr>")
    summary["byType"] = stats
    report.append('</table><p>이전 기억의 재주입은 선호가 바뀐 두 시나리오 전체가 분모다. 병합 기억은 여러 원본 ID와 대표 본문 하나를 전달하므로 이전 선호 문구가 그대로 보였는지는 선택 본문으로 확인한다. 실제 SUPERSEDES 관계의 생성 여부는 각 사례에 표시한다.</p>')
    overview_position = len(report)
    overview = ['<h2>기존·새 기억 쌍의 관계 처리</h2><table><tr><th>사례</th><th>기존·새 기억 쌍</th><th>12개를 넘긴 주제</th><th>직접 관계 수</th></tr>']
    for s in trace["scenarios"]:
        sid, old = s["id"], s["old"]
        fresh = [n["id"] for n in s["atomic"]]
        labels = {a["l1"]+"/"+a["l2"]: a["path"] for a in s["assignments"]}
        added, removed = relations(s) - relations(base), relations(base) - relations(s)
        shared = {i: sorted(paths(s,old) & paths(s,i)) for i in fresh}
        focus = {old, *fresh}
        limits = [g["path"] for g in s["groups"] if g["status"] == "limit"]
        comparable = {p for v in shared.values() for p in v}
        direct = {e for e in relations(s) if old in e[2:4] and set(fresh).intersection(e[2:4])}
        checked = {g["path"] for g in s["groups"] if g["status"] == "ok"}
        if not fresh:
            stage = "추출 실패" if s.get("extractionError") else "추출 결과에 저장 가능한 기억 없음"
        elif not any(paths(s,i) for i in fresh):
            stage = "새 기억에 L2 배정 없음"
        elif not comparable:
            stage = "기존·새 기억의 공통 L2 없음"
        elif comparable <= set(limits):
            stage = "공통 L2가 12개를 초과해 이 쌍의 관계 판정 실패"
        elif direct:
            stage = "기존·새 기억의 직접 관계 생성"
        elif comparable & checked:
            stage = "공통 L2 판정 완료 · 이 쌍의 직접 관계 없음"
        else:
            stage = "공통 L2 처리 오류"
        summary["scenarios"][sid] = dict(sharedPaths=shared, limitPaths=limits, newIds=fresh,
            pairStage=stage, directRelations=sorted(direct), addedRelations=sorted(added), removedRelations=sorted(removed))
        overview.append(f'<tr><td><a href="#{sid}">{sid} {escape(s["type"])}</a></td><td>{escape(stage)}</td>'
                        f'<td>{escape(", ".join(limits) or "없음")}</td><td>{len(direct)}</td></tr>')
        report.append(f'<h2 id="{sid}">{sid} · {escape(s["type"])}</h2>'
                      f'<p><b>기존 {old}</b> {escape(facts[old])} · {escape(", ".join(sorted(paths(base,old))))}</p>'
                      f'<p><b>새 발화</b> “{escape(s["utterance"])}”</p>')
        report.append(f'<p>근거 시각(KST) · 기존 {local_time(s["oldEffectiveAt"])} · 새 발화 {local_time(s["newEffectiveAt"])} · '
                      f'평가 기준 {local_time(trace["batchAt"])}</p>')
        for n in s["atomic"]:
            report.append(f'<p><b>추출 {n["id"]}</b> {escape(n["text"])} · {escape(", ".join(sorted(paths(s,n["id"]))) or "주제 배정 없음")}<br>추출 근거 · {escape(n["reason"])}</p>')
        if not fresh:
            report.append("<p><b>추출된 원자 기억 0개</b></p>")
        report.append('<details><summary>추출 모델의 실제 출력</summary><pre style="white-space:pre-wrap">'+escape(s.get("extractionRaw",""))+'</pre></details>')
        for c in s["classifications"]:
            if not paths(s,c["id"]) and not c.get("error"):
                outputs = " → ".join(call["raw"] for call in c["calls"])
                report.append(f'<p><b>{c["id"]} 주제 배정 0개</b> · {escape(outputs)}</p>')
        for error in [s.get("extractionError")] + [c.get("error") for c in s["classifications"]]:
            if error:
                report.append("<p>"+escape(error)+"</p>")
        report.append(f'<p><b>비교 가능한 공통 주제</b> {escape(" / ".join(i+" — "+(", ".join(p) or "없음") for i,p in shared.items()) or "새 기억 없음")}</p>')
        report.append('<p><b>기존·새 기억 쌍의 처리 결과</b> '+escape(stage)+'</p>')
        report.append('<p><b>갱신 후 다시 처리한 주제</b></p>'+(group_rows(s["groups"]) if s["groups"] else "없음"))
        relevant = lambda edges: {e for e in edges if focus.intersection(e[2:4])}
        report.append('<p><b>관련 관계 · 전</b><br>'+relation_list(relevant(relations(base)), labels)
                      +'</p><p><b>관련 관계 · 후</b><br>'+relation_list(relevant(relations(s)), labels)+'</p>')
        report.append('<details><summary>전체 관계 증감과 관련 기억의 투영 상태</summary><p>추가<br>'+relation_list(added,labels)
                      +'</p><p>소멸<br>'+relation_list(removed,labels)+'</p>')
        for name, snap in [('전', base), ('후', s)]:
            status = [f'{"+".join(p["ids"])} · {p["status"]}' for p in snap["projection"] if focus.intersection(p["ids"])]
            report.append(f'<p>{name} · {escape(", ".join(status) or "후보 없음")}</p>')
        report.append('</details>')
        report.append('<p><b>원문 대조 결과</b> '+escape(notes[sid])+'</p>')
        for kind in ("target", "control"):
            label = "변경 대상" if kind == "target" else "대조"
            report.append(f'<h3>{label} 질문 · {escape(s[kind])}</h3><p>기대 답 · '
                          +escape(s["before"]+" → "+s["after"] if kind=="target" else s["stable"]+" (전후 동일)")+'</p>')
            for phase, phase_label in [("before","발화 전"), ("after","발화 후")]:
                cid = f"{sid}-{phase}-{kind}"
                report.append(f'<h4>{phase_label}</h4><div class="scroll"><table class="arms"><tr>'
                              +"".join(f"<th>{name}</th>" for name in NAMES)+'</tr><tr>')
                for mode in MODES:
                    interest = ([old] if kind=="target" else [s["controlId"]]) + (fresh if phase=="after" else [])
                    report.append(arm(rows[cid,mode], mode, labels, interest, review[cid][mode]))
                report.append('</tr></table></div>')
    report.append('<p><a href="graph.json">추출·분류·관계 원본</a> · <a href="raw.json">검색 후보·프롬프트·답변 원본</a> · '
                  '<a href="review.json">문항별 판독</a> · <a href="instrumentation.txt">계측 로그</a></p></html>')
    report.insert(overview_position,"".join(overview)+"</table>")
    (OUT / "report.html").write_text("\n".join(report))
    dump(summary, OUT / "summary.json")


if __name__ == "__main__":
    main()
