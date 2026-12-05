# Applied location aliases — offline viewer

After generating the snapshot, open `index.html` directly in a browser. No server, map tile API, API key, or network connection is required.

This is a **read-only snapshot of the aliases actually stored in the phone's Room database**, not a new alias generator or the earlier offline clustering experiment. App code and database contents are not changed by this viewer.

## Inspect

- Select a History to see its full recorded route and associated 50 m address-lookup cells.
- Click a cell to list the exact aliases stored for it, including original type, rank, source, coordinates and status.
- Click an alias to highlight its linked cells. Expand “연결된 기록” below the map to inspect matching Histories.
- Choose “전체 보기” and search a place/address to inspect shared aliases across Histories. Text matching uses raw display text or the app's normalized substring form; this viewer does not run semantic search or the separate original-address SQL branch. `%` and `_` are literal characters here, not SQL wildcards.
- Red circle = route start; blue square = route end. Green cells = SLOW; amber cells = FAST departure/arrival; magenta cells = alias match. A cell with both SLOW and FAST roles uses SLOW color; its detail shows every role.
- Alias types and rank are **unmodified Android Geocoder output mappings**. For example, a ROAD label does not guarantee that its display text is a road name. A cell coordinate is the geocoding query location, **not the coordinates of the named POI**.
- Same display text under different alias types remains separate, matching the database's alias IDs.

## Rebuild from a newer snapshot

Use a consistent SQLite backup, or a stopped-app snapshot with its matching WAL/SHM files. Do not copy only a live `app.db` while omitting its pending WAL.

```sh
python3 visualizations/applied-location-aliases/build.py --database /absolute/path/to/snapshot/app.db
```

This reads the DB in a read-only transaction and reuses a locally generated `basemap.geojson`. The script itself has no network code. If future records are outside the cached map coverage, refresh the background using a separately downloaded **public national** extract, keeping all filtering local:

```sh
python3 -m venv /path/to/task-venv
/path/to/task-venv/bin/pip install osmium==4.3.1
# Public South Korea extract: https://download.geofabrik.de/asia/south-korea-latest.osm.pbf
/path/to/task-venv/bin/python visualizations/applied-location-aliases/build.py \
  --database /absolute/path/to/snapshot/app.db \
  --basemap-pbf /absolute/path/to/south-korea-latest.osm.pbf \
  --refresh-basemap
```

Private route bounds are never sent to a map service. National OSM data is filtered and simplified locally for background rendering only. **History route points and cell–alias joins are never simplified or inferred.** The viewer sets `connect-src 'none'` and embeds the data, geometry and D3.

## Source and checks

- Data: Room `history_records`, `history_route_points`, `history_location_cells`, `location_cells`, `location_cell_aliases`, `location_aliases`.
- Grid: `feature/history/data/alias/RouteAliasCellPlanner.kt` (50 m, reference latitude 37°, spherical radius 6,371,008.8 m).
- Alias matching: `LocationAliasDao.findHistoryIdsMatchingAlias`, with `LocationAliasNormalizer` normalization.
- Background: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), [Geofabrik South Korea extract](https://download.geofabrik.de/asia/south-korea.html), ODbL. Geocoder alias data and OSM background data are separate sources.
- Rendering: vendored [D3 7.9.0](https://github.com/d3/d3), ISC license.

`verify.mjs` exercises this specific snapshot offline in Chrome: counts, map paths, cell and alias drill-down, SQL-verified alias matching (낙성대 → 15 Histories, 가산디지털단지역 → 2), empty state, pagination, type filter, repaired addresses, 320/390 px layouts and dark mode. It also checks for JavaScript errors and network requests.

```sh
ALIAS_PLAYWRIGHT_PATH=/absolute/path/to/node_modules/playwright \
  node visualizations/applied-location-aliases/verify.mjs
```

To visualize after new data is exported, update the snapshot-specific verification counts if they legitimately changed.
