"""Replay recorded candidate order and body-score floors; never reruns embeddings."""
import argparse
import csv
import hashlib
import json
import math
from pathlib import Path
from statistics import mean
from report import consistency_audit


def evaluate(raw, thresholds):
    if not consistency_audit(raw)['validForMethodComparison']:
        raise ValueError('Incomplete or inconsistent benchmark: cannot compare policies')
    cases = {c['id']: c for c in raw['fixture']['cases']}
    k = raw['k']
    # Replay is exact only for independent, single-claim facts and the saved pool/order.
    for result in raw['results']:
        scored = [c for c in result['candidates'] if c.get('score') is not None]
        ids = [c['ids'][0] for c in scored if len(c['ids']) == 1]
        if len(ids) != len(scored) or len(ids) != len(set(ids)):
            raise ValueError('Replay requires unique single-claim candidate IDs')
        replay = [c['ids'][0] for c in scored if c['score'] >= raw['minSimilarity']][:k]
        if replay != result['selected']:
            raise ValueError('Baseline replay differs from recorded selection')
    details = []
    for threshold in thresholds:
        if not math.isfinite(threshold) or not -1 <= threshold <= 1:
            raise ValueError('Invalid cosine threshold')
        for result in raw['results']:
            case = cases[result['case']]
            selected = [c['ids'][0] for c in result['candidates']
                        if c.get('score') is not None and c['score'] >= threshold][:k]
            gold = set(case['gold'])
            hits = len(gold.intersection(selected))
            details.append(dict(mode=result['mode'], threshold=threshold, case=case['id'],
                category=case.get('category', 'legacy'), positive=bool(gold),
                selected=selected, hits=hits, selectedCount=len(selected), goldCount=len(gold),
                precisionAtK=hits/k, recall=hits/len(gold) if gold else None,
                empty=not selected))
    summaries = []
    for mode in sorted({r['mode'] for r in details}):
        for threshold in thresholds:
            rows = [r for r in details if r['mode'] == mode and r['threshold'] == threshold]
            positive = [r for r in rows if r['positive']]
            negative = [r for r in rows if not r['positive']]
            selected = sum(r['selectedCount'] for r in rows)
            summaries.append(dict(mode=mode, threshold=threshold, cases=len(rows),
                positiveCases=len(positive), negativeCases=len(negative),
                positiveMacroPrecisionAtK=mean(r['precisionAtK'] for r in positive) if positive else None,
                positiveMacroRecallAtK=mean(r['recall'] for r in positive) if positive else None,
                allQueryMicroReturnedPrecision=sum(r['hits'] for r in rows)/selected if selected else None,
                negativeFalseRetrievalRate=mean(not r['empty'] for r in negative) if negative else None,
                positiveEmptyRate=mean(r['empty'] for r in positive) if positive else None))
    return summaries, details


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('input', type=Path)
    parser.add_argument('--out', required=True, type=Path)
    args = parser.parse_args()
    source = args.input.read_bytes()
    raw = json.loads(source)
    if raw['fixture'].get('split') == 'test':
        raise ValueError('Do not sweep the held-out test set; use a dev-frozen threshold')
    summaries, details = evaluate(raw, [i/100 for i in range(30, 81, 5)])
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out/'summary.json').write_text(json.dumps(summaries, indent=2))
    (args.out/'cases.json').write_text(json.dumps(details, ensure_ascii=False, indent=2))
    with (args.out/'summary.csv').open('w', newline='') as f:
        writer = csv.DictWriter(f, fieldnames=list(summaries[0]))
        writer.writeheader(); writer.writerows(summaries)
    (args.out/'provenance.json').write_text(json.dumps(dict(
        input=str(args.input), sha256=hashlib.sha256(source).hexdigest(),
        scope='Exploratory replay; fixed candidate pools, ranking and hierarchy triggers. No latency/answer remeasurement.',
        precisionAtK='Positive-query macro: relevant returned / k; unfilled slots count as zero.',
        returnedPrecision='All-query micro: correct returned / all returned; null if none.',
        warning='Legacy set is not held out. No production threshold is selected or changed.'), indent=2))
    print(f'{len(summaries)} aggregate rows written to {args.out}')


if __name__ == '__main__':
    main()
