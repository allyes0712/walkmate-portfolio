"""Read a local snapshot and render only stored cell membership. No DB mutations."""
import argparse
import importlib.util
import json
import math
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SOURCE = ROOT.parent / 'applied-location-aliases'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--database', type=Path, required=True)
parser.add_argument('--place', action='append', help='Place name to inspect (repeatable)')
args = parser.parse_args()
DB = args.database.resolve()
spec = importlib.util.spec_from_file_location('alias_export', SOURCE / 'build.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
data = module.extract(DB)
background = json.loads((SOURCE / 'basemap.geojson').read_text())['features']
connection = sqlite3.connect(DB.as_uri() + '?mode=ro', uri=True)
links = {i: [] for i in range(len(data['cells']))}
for history in data['histories']:
    for index, role, sequence, distance in history['cells']:
        links[index].append((history['id'], role))

places = []
for query in args.place or ['낙성대', '가산디지털단지역', '용산', '서울대입구']:
    match_alias = {i for i, a in enumerate(data['aliases']) if query in a['displayText'] or query in a['normalizedText']}
    matched = [i for i, c in enumerate(data['cells']) if any(a[0] in match_alias for a in c['aliases'])]
    selected = [data['cells'][i] for i in matched]
    if not selected:
        continue
    # ~300m padding around the full set of cells bearing this alias.
    bounds = [min(c['longitude'] for c in selected)-.0035, min(c['latitude'] for c in selected)-.0027,
              max(c['longitude'] for c in selected)+.0035, max(c['latitude'] for c in selected)+.0027]
    def inside(xy):
        return bounds[0] <= xy[0] <= bounds[2] and bounds[1] <= xy[1] <= bounds[3]
    cells = []
    for i, c in enumerate(data['cells']):
        if not inside([c['longitude'], c['latitude']]):
            continue
        eligible = {h for h, role in links[i] if role in ('SLOW', 'REPRESENTATIVE')}
        names = list(dict.fromkeys(data['aliases'][a[0]]['displayText'] for a in c['aliases'] if a[0] in match_alias))
        cells.append(dict(id=c['cellId'], xy=[c['longitude'], c['latitude']], match=i in matched,
                          eligible=bool(eligible), eligibleRecords=len(eligible),
                          roles=sorted({r for h, r in links[i]}), names=names[:2]))
    basemap = []
    for feature in background:
        geometry = feature['geometry']
        coords = [geometry['coordinates']] if geometry['type'] == 'Point' else geometry['coordinates']
        if any(inside(p) for p in coords):
            basemap.append(feature)
    rows = connection.execute('''SELECT r.id FROM history_search_records r
        WHERE instr(lower(r.location),lower(?))>0 OR EXISTS (
            SELECT 1 FROM history_location_cells h
            JOIN location_cell_aliases ca ON ca.cellId=h.cellId
            JOIN location_aliases a ON a.aliasId=ca.aliasId
            WHERE h.historyId=r.id AND h.role IN ('SLOW','REPRESENTATIVE')
            AND (instr(lower(a.displayText),lower(?))>0 OR instr(a.normalizedText,?)>0))''',
        (query, query, query)).fetchall()
    # Verify the displayed membership against the same SQL used by the app.
    alias_ids = {h for i in matched for h, role in links[i] if role in ('SLOW','REPRESENTATIVE')}
    address_ids = {r[0] for r in connection.execute('SELECT id FROM history_search_records WHERE instr(lower(location),lower(?))>0', (query,))}
    assert {r[0] for r in rows} == alias_ids | address_ids
    places.append(dict(query=query, records=len(rows), matched=len(matched),
                       eligible=sum(c['match'] and c['eligible'] for c in cells), aliases=len(match_alias),
                       bounds=bounds, cells=cells, basemap=basemap))
    print(query, len(rows), 'records;', len(matched), 'cells;', len(basemap), 'basemap features')
payload = json.dumps({'places': places}, ensure_ascii=False, separators=(',', ':')).replace('</', '<\\/')
html = (ROOT / 'template.html').read_text(encoding='utf-8').replace('__DATA__', payload)
assert len(html.encode()) < 1_000_000
assert '\\"' not in html
(ROOT / 'location-clustering.html').write_text(html, encoding='utf-8')
print('Fragment bytes:', len(html.encode()))
