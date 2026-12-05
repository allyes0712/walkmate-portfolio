"""Summarize real-device benchmark JSON. Gold labels never feed retrieval or answer prompts."""
import argparse,csv,html,json,math,re,statistics
from pathlib import Path

def normalize(s): return re.sub(r'\s+','',s).lower()
def cleaned(s):
    s=re.sub(r'<think>.*?</think>','',s,flags=re.S)
    return s.strip()
def percentile(values,p):
    a=sorted(values)
    return a[max(0,math.ceil(len(a)*p)-1)] if a else None

def consistency_audit(raw):
    # Body cosine must be independent of hierarchy reranking and method execution order.
    pairs={}
    for result in raw['results']:
        if result['mode'] not in ('FLAT','CONDITIONAL_HIERARCHY'): continue
        pairs.setdefault(result['case'],{})[result['mode']]={
            tuple(c['ids']):c['score'] for c in result.get('candidates',[]) if c.get('score') is not None}
    mismatches=[]
    for case, modes in pairs.items():
        a=modes.get('FLAT',{}); b=modes.get('CONDITIONAL_HIERARCHY',{})
        delta=max((abs(a[k]-b[k]) for k in a.keys() & b.keys()),default=0)
        if delta > 1e-4: mismatches.append(dict(case=case,maxBodyCosineDelta=delta))
    probe=raw.get('embeddingConsistency')
    probe_ok=probe is not None and probe.get('repeatMaxDelta',1) <= 1e-5 and probe.get('interleavedMaxDelta',1) <= 1e-5 and probe.get('differentInputMaxDelta',0) > 1e-4
    expected={c['id'] for c in raw.get('fixture',{}).get('cases',[])}
    coverage=bool(expected) and expected == set(pairs) and all(set(m) == {'FLAT','CONDITIONAL_HIERARCHY'} and m['FLAT'] and set(m['FLAT']) == set(m['CONDITIONAL_HIERARCHY']) for m in pairs.values())
    return dict(validForMethodComparison=not mismatches and probe_ok and coverage and raw.get('complete',False), tolerance=1e-4,
                probePassed=probe_ok, coveragePassed=coverage, complete=raw.get('complete',False),
                mismatchedCases=mismatches,
                note='동일 질문·본문의 원래 유사도는 방식 간 같아야 함. 불일치 시 지표는 현재 런타임 관측값일 뿐 검색 정책의 우열을 검증하지 못함.')

def summarize(raw):
    cases={c['id']:c for c in raw['fixture']['cases']}
    indexed={m['id'] for m in raw['fixture'].get('memories',[]) if m.get('l2Key')}
    rows=[]
    for r in raw['results']:
        c=cases[r['case']]; gold=set(c['gold']); answer=cleaned(r.get('answer','')); norm=normalize(answer)
        matched=[any(normalize(v) in norm for v in options) for options in c['required']]
        forbidden=any(normalize(v) in norm for options in c['forbidden'] for v in options)
        row=dict(fullyIndexed=bool(gold) and gold.issubset(indexed),case=r['case'],mode=r['mode'],gold=','.join(c['gold']),selected=','.join(r['selected']),
            injected=','.join(r['injected']),recall1=len(gold.intersection(r['selected'][:1]))/len(gold) if gold else None,
            recall3=len(gold.intersection(r['selected'][:3]))/len(gold) if gold else None,
            contextRecall=len(gold.intersection(r['injected']))/len(gold) if gold else None,
            factCoverage=sum(matched)/len(matched) if matched else None,
            strictLexicalAccuracy=bool(answer) and all(matched) and not forbidden if gold else None,
            groundedProfileAccuracy=(bool(answer) and all(matched) and not forbidden and gold.issubset(r['injected'])) if gold else None,
            negativeEmpty=not r['selected'] if not gold else None,
            answer=answer,answerError=r.get('answerError',''),answerMs=r.get('answerMs'),
            generationCalls=r.get('generationLlmCalls',0),retrievalCalls=r.get('retrievalLlmCalls',0))
        rows.append(row)
    summary=[]
    for mode in ['FLAT','L2_INDEX','CONDITIONAL_HIERARCHY']:
        rs=[r for r in rows if r['mode']==mode];ts=[t for t in raw['timings'] if t['mode']==mode and t['round']>0]
        cold=[t for t in raw['timings'] if t['mode']==mode and t['round']==0]
        def mean(key):
            v=[r[key] for r in rs if r[key] is not None];return statistics.mean(v) if v else None
        summary.append(dict(mode=mode,cases=len(rs),positiveCases=sum(r['recall3'] is not None for r in rs),
            recall1=mean('recall1'),recall3=mean('recall3'),contextRecall=mean('contextRecall'),
            indexedOnlyRecall3=statistics.mean(r['recall3'] for r in rs if r['fullyIndexed']) if any(r['fullyIndexed'] for r in rs) else None,
            factCoverage=mean('factCoverage'),strictLexicalAccuracy=mean('strictLexicalAccuracy'),
            groundedProfileAccuracy=mean('groundedProfileAccuracy'),
            negativeEmpty=mean('negativeEmpty'),
            warmSearchMeanMs=statistics.mean(t['searchMs'] for t in ts),
            warmContextMeanMs=statistics.mean(t['contextMs'] for t in ts),
            warmTotalMeanMs=statistics.mean(t['totalMs'] for t in ts),
            warmTotalP50Ms=percentile([t['totalMs'] for t in ts],.5),
            warmTotalP95Ms=percentile([t['totalMs'] for t in ts],.95),
            coldRoundTotalMs=sum(t['totalMs'] for t in cold),
            warmEmbeddingQueries=sum(t['embeddingQueryCalls'] for t in ts),
            warmEmbeddingDocuments=sum(t['embeddingDocumentCalls'] for t in ts),
            coldEmbeddingDocuments=sum(t['embeddingDocumentCalls'] for t in cold),
            hierarchyRate=statistics.mean(t['hierarchyUsed'] for t in ts),
            retrievalLlmCalls=sum(r['retrievalCalls'] for r in rs),
            generationLlmCalls=sum(r['generationCalls'] for r in rs),
            meanAnswerMs=mean('answerMs'),generationErrors=sum(bool(r['answerError']) for r in rs)))
    return rows,summary

def main():
    parser=argparse.ArgumentParser();parser.add_argument('input',type=Path);parser.add_argument('--out',type=Path,required=True)
    args=parser.parse_args();raw=json.loads(args.input.read_text());args.out.mkdir(parents=True,exist_ok=True)
    rows,summary=summarize(raw)
    audit=consistency_audit(raw)
    (args.out/'validity.json').write_text(json.dumps(audit,ensure_ascii=False,indent=2))
    (args.out/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2))
    with (args.out/'cases.csv').open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
    with (args.out/'summary.csv').open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=list(summary[0]));w.writeheader();w.writerows(summary)
    esc=html.escape
    def table(items,keys):
        return '<table><thead><tr>'+''.join('<th>'+esc(k)+'</th>' for k in keys)+'</tr></thead><tbody>'+''.join(
            '<tr>'+''.join('<td>'+esc(f'{r[k]:.4f}' if isinstance(r[k],float) else str(r[k]))+'</td>' for k in keys)+'</tr>' for r in items)+'</tbody></table>'
    body='''<!doctype html><html lang="ko"><meta charset="utf-8"><title>메모리 검색 비교 평가</title>
<style>body{font:16px/1.6 system-ui;margin:36px;max-width:1500px;color:#17252e}table{border-collapse:collapse;font-size:14px}td,th{border:1px solid #ccd5db;padding:8px;vertical-align:top}th{background:#edf3f7}pre{white-space:pre-wrap;background:#f4f6f8;padding:14px}details{margin:18px 0}small{color:#536571}</style>
<h1>조건부 계층 보정 vs L2 인덱스 검색</h1>'''
    if not audit['validForMethodComparison']:
        body+='<p style="background:#fff0d0;padding:18px"><strong>비교 타당성 실패:</strong> 반복 임베딩 또는 방식 간 본문 점수 일관성·완료 여부 검사를 통과하지 못했습니다. 아래 수치는 현재 런타임에서 관측한 결과이며, 계층 보정의 효과 또는 방식 간 성능 우열의 근거로 사용할 수 없습니다. 반복 임베딩의 상태 의존성을 수정한 뒤 재측정해야 합니다.</p>'
    body+=f'<p>기기: {esc(raw["device"])} · 임베딩: {esc(raw["embeddingModel"])} · 답변: {esc(raw["generationModel"])}</p>'
    body+='''<p>합성 기억 24개, 질문 12개(정답 있는 10개·없는 2개). 같은 고정 다중 턴 문맥과 정답 세트 사용.
검색 입력은 앱의 최근 4개 메시지+현재 발화. 모든 방식은 원래 본문 유사도 0.4 이상 중 최대 3개.
L2_INDEX는 L2 이름만의 임베딩으로 가장 가까운 L2 한 개를 정한 뒤 그 범위에서 본문 검색.
CONDITIONAL_HIERARCHY는 최고 본문 점수&lt;0.5 또는 1·2위 차이≤0.03일 때만 L1/L2 임베딩을 사용하며,
최종 순위 점수=본문 유사도+0.15×max(0,계층 유사도). 0.4 미만은 보정 후에도 제외.</p>
<p>indexedOnlyRecall3는 정답이 모두 L2 분류된 질문만 평가하여 미분류 데이터의 영향을 분리합니다. Recall@K는 정답이 있는 질문별 |정답∩선택K|/|정답|의 평균. Context Recall은 최종 프롬프트에 실제 남은 기억 기준.
프로필 반영 정확도의 자동 지표는 정답 표현 그룹을 모두 포함하고 금지 표현이 없는 답변의 비율(10개 질문).
groundedProfileAccuracy는 위 자동 정답 조건에 더해 모든 정답 기억이 실제 프롬프트에 주입된 경우만 성공으로 셉니다. Fact Coverage는 필수 표현 그룹 충족 비율. 이 어휘 기반 자동 채점은 의미적 정답·환각 전체를 판정하지 못하므로 답변 원문과 함께 검토해야 함.</p>
<p>Warm 지연은 같은 기기에서 캐시 준비 1회 후 3회 반복(방법별 36회), 방법 순서를 순환하여 측정.
검색 시간은 query 임베딩과 검색·계층 보정, Context 시간은 기억 조립과 실제 모델 프롬프트 조립을 포함.
DB I/O, 그래프 투영 준비, QueryExtractor, Context Agent, 모델 로딩·전환 및 답변 생성은 검색 지연에서 제외.
Cold round 합계는 첫 12개 질문과 문서·계층 벡터 캐시 구축 비용을 포함하며 일회 인덱싱 지연과 동일하지 않음.</p>
<p>이 평가의 '계층 정보'는 미리 저장된 L1/L2 라벨이며, 라벨을 만드는 오프라인 분류 비용은 포함하지 않음.</p><p>세 검색 방식 모두 생성형 LLM을 호출하지 않음. 답변 생성만 사례·방식당 1회. 임베딩 호출은 별도 집계.
기존 LLM 기반 계층 탐색 구현과의 호출 절감량은 측정하지 않았음. 온디바이스 런타임 기본 sampling으로 답변 1회씩만 생성했으므로 일반화·유의성 주장은 불가.</p>'''
    body+=f'<p>임베딩 일관성 검사: {esc(str(raw.get("embeddingConsistency")))} · 비교 검증 통과: {audit["validForMethodComparison"]}</p>'
    body+=table(summary,['mode','recall1','recall3','indexedOnlyRecall3','contextRecall','factCoverage','strictLexicalAccuracy','groundedProfileAccuracy','negativeEmpty','warmTotalMeanMs','warmTotalP50Ms','warmTotalP95Ms','hierarchyRate','generationErrors'])
    body+='<h2>호출과 비용</h2>'+table(summary,['mode','retrievalLlmCalls','generationLlmCalls','coldEmbeddingDocuments','warmEmbeddingQueries','warmEmbeddingDocuments','warmSearchMeanMs','warmContextMeanMs','coldRoundTotalMs','meanAnswerMs'])
    body+=f'<p>임베딩 모델 로드: {raw.get("embeddingLoadMs")} ms · 생성 모델 로드: {raw.get("generationLoadMs")} ms</p>'
    for case in raw['fixture']['cases']:
        body+=f'<h2>{esc(case["id"])}</h2><p>{esc(case["query"])}</p><small>정답: {esc(str(case["gold"]))}</small>'
        for row in [r for r in rows if r['case']==case['id']]:
            body+=f'<details open><summary>{esc(row["mode"])} · Recall@3={row["recall3"]} · 어휘 정답={row["strictLexicalAccuracy"]}</summary><p>선택: {esc(row["selected"])}<br>실제 주입: {esc(row["injected"])}</p><pre>{esc(row["answer"] or row["answerError"])}</pre></details>'
    body+='</html>'
    (args.out/'report.html').write_text(body)
    print(json.dumps(summary,ensure_ascii=False,indent=2))
if __name__=='__main__':main()
