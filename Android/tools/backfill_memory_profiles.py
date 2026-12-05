#!/usr/bin/env python3
"""Classify existing atomic memories into a new DB copy; never edit the source DB."""
import argparse
from collections import Counter
import json
from pathlib import Path
import sqlite3
from urllib.request import Request, urlopen

TYPES = ('current', 'preference', 'none')
RULES = """기존 atomic memory의 profile_type만 판단하세요. memory를 재추출하거나 내용을 바꾸지 마세요.
current: 현재 또는 최근의 상태, 상황, 관심사, 진행 중인 일.
preference: 좋아함, 싫어함, 원하는 방식 등 비교적 지속적인 선호.
none: 단순 경험이나 사실로, 현재 상태나 선호라고 보기 어려움.
'요즘', '현재', '최근', '하고 있다' 등 현재성이 있으면 current를 우선하세요.
'좋아한다', '싫어한다', '선호한다', '~하는 편이다' 등 취향이 명확하면 preference를 사용하세요.
한 번 행동했거나 당시 좋았다는 이유만으로 preference로 판단하지 마세요.
특정 과거 시점('그때', '저날', '이날', '당시')의 경험이나 당시의 욕구만 있으면 none입니다.
맛있었다, 저렴했다, 잘 어울렸다 등의 단순 평가만으로 지속적인 취향을 추론하지 마세요.
과거의 일회성 상태를 현재 상태 current로 바꾸지 마세요.
현재성과 선호가 동시에 있으면 발화의 핵심 의미를 기준으로 하나만 선택하세요.
reason은 사용자가 직접 말한 원문 근거입니다. 사용자 성향이나 선호를 추측하지 마세요.
예시:
- '그 식당이 저렴하고 맛있었다' → none
- '그날 빵이 끌려서 먹어봤다' → none
- '요즘 회사 사람들을 만나는 것이 피곤하다' → current
- '비 오는 날 걷는 것을 좋아한다' → preference
설명 없이 {"profile_type":"current|preference|none"} 형태의 JSON 객체 하나만 출력하세요.
"""


def classify(row, model, port):
    schema = {'type': 'object', 'additionalProperties': False,
              'required': ['profile_type'], 'properties': {'profile_type': {'type': 'string', 'enum': list(TYPES)}}}
    payload = {'model': model, 'stream': False, 'think': False, 'format': schema,
               'options': {'temperature': 0, 'num_predict': 128, 'num_ctx': 4096},
               'messages': [{'role': 'user', 'content': RULES + '\n입력:\n' + json.dumps(
                   {'expression': row['expression'], 'reason': row['reason']}, ensure_ascii=False)}]}
    request = Request(f'http://127.0.0.1:{port}/api/chat', json.dumps(payload).encode(),
                      {'Content-Type': 'application/json'})
    with urlopen(request, timeout=180) as response:
        result = json.load(response)
    parsed = json.loads(result['message']['content'])
    value = parsed.get('profile_type')
    if value not in TYPES:
        raise ValueError('Invalid profile_type returned by model')
    return value


def backfill(source, output, report, predictor):
    source, output, report = map(lambda p: Path(p).resolve(), (source, output, report))
    if len({source, output, report}) != 3 or output.exists() or report.exists():
        raise ValueError('Use distinct source/output/report paths; outputs must not already exist')
    original = sqlite3.connect(source.as_uri() + '?mode=ro', uri=True)
    original.row_factory = sqlite3.Row
    try:
        columns = [r[1] for r in original.execute('PRAGMA table_info(atomic_claims)')]
        if 'profile_type' not in columns:
            raise ValueError('The DB needs the app profile_type migration first')
        rows = list(original.execute('SELECT * FROM atomic_claims ORDER BY createdAt,id'))
        audit = []
        for row in rows:
            if row['profile_type'] != 'none':
                continue
            value = predictor(row)
            if value not in TYPES:
                raise ValueError('Invalid profile_type')
            audit.append({'id': row['id'], 'expression': row['expression'], 'reason': row['reason'],
                          'before': row['profile_type'], 'after': value})
            print(f'Classified {len(audit)} / {sum(r["profile_type"] == "none" for r in rows)}', flush=True)
        candidate = sqlite3.connect(output)
        try:
            original.backup(candidate)
            with candidate:
                for item in audit:
                    cursor = candidate.execute(
                        'UPDATE atomic_claims SET profile_type=? WHERE id=? AND expression=? AND reason=? AND profile_type=?',
                        (item['after'], item['id'], item['expression'], item['reason'], item['before']))
                    if cursor.rowcount != 1:
                        raise ValueError('Source row mismatch; update aborted')
            candidate.row_factory = sqlite3.Row
            actual = list(candidate.execute('SELECT * FROM atomic_claims ORDER BY createdAt,id'))
            if len(actual) != len(rows) or any(
                any(a[c] != b[c] for c in columns if c != 'profile_type') for a, b in zip(rows, actual)
            ):
                raise ValueError('Memory source data changed unexpectedly')
            if candidate.execute('PRAGMA integrity_check').fetchone()[0] != 'ok':
                raise ValueError('DB integrity check failed')
            if list(candidate.execute('PRAGMA foreign_key_check')):
                raise ValueError('DB foreign key check failed')
            summary = {'total': len(rows), 'classified': len(audit),
                       'changed': sum(a['before'] != a['after'] for a in audit),
                       'counts': dict(Counter(r['profile_type'] for r in actual))}
            report.write_text(json.dumps({'summary': summary, 'classifications': audit}, ensure_ascii=False, indent=2))
            return summary
        except BaseException:
            candidate.close()
            output.unlink(missing_ok=True)
            raise
        finally:
            candidate.close()
    finally:
        original.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('database')
    parser.add_argument('--output', required=True)
    parser.add_argument('--report', required=True)
    parser.add_argument('--model', default='gemma4:e2b')
    parser.add_argument('--port', type=int, default=11434)
    args = parser.parse_args()
    print(json.dumps(backfill(args.database, args.output, args.report,
                             lambda row: classify(row, args.model, args.port)), ensure_ascii=False))
