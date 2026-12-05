"""Dev-only threshold selection and one-shot held-out comparison."""
import argparse
import hashlib
import json
from pathlib import Path
from threshold_sweep import evaluate


def select(rows):
    selected = {}
    for mode in sorted({r['mode'] for r in rows}):
        candidates = [r for r in rows if r['mode'] == mode]
        baseline = next(r for r in candidates if r['threshold'] == .4)
        eligible = [r for r in candidates if r['positiveMacroRecallAtK'] >= baseline['positiveMacroRecallAtK'] - .02 - 1e-12]
        chosen = min(eligible, key=lambda r: (r['negativeFalseRetrievalRate'],
            -(r['allQueryMicroReturnedPrecision'] if r['allQueryMicroReturnedPrecision'] is not None else -1), r['threshold']))
        selected[mode] = chosen['threshold']
    return selected


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['freeze','test'])
    parser.add_argument('input',type=Path)
    parser.add_argument('--frozen',required=True,type=Path)
    parser.add_argument('--out',type=Path)
    args=parser.parse_args()
    data=args.input.read_bytes(); raw=json.loads(data)
    if args.action=='freeze':
        if raw['fixture'].get('split')!='dev': raise ValueError('Selection requires dev split')
        rows,_=evaluate(raw,[i/100 for i in range(30,81,5)])
        result=dict(devRawSha256=hashlib.sha256(data).hexdigest(),thresholds=select(rows),
            rule='Recall loss <= .02 vs .4; minimize negative FPR; maximize returned precision; lower threshold tie-break')
        # Never silently overwrite a previously frozen decision.
        with args.frozen.open('x') as f: json.dump(result,f,indent=2)
        print(json.dumps(result,indent=2))
    else:
        if raw['fixture'].get('split')!='test': raise ValueError('Held-out evaluation requires test split')
        if args.out is None: raise ValueError('--out is required')
        frozen=json.loads(args.frozen.read_text())
        rows,_=evaluate(raw,sorted({.4,*frozen['thresholds'].values()}))
        rows=[r for r in rows if r['threshold'] in [.4,frozen['thresholds'][r['mode']]]]
        result=dict(testRawSha256=hashlib.sha256(data).hexdigest(),frozen=frozen,results=rows,
                    caveat='Small synthetic, author-labeled set; no human label review, no latency remeasurement.')
        args.out.write_text(json.dumps(result,indent=2))
        print(json.dumps(result,indent=2))


if __name__=='__main__':main()
