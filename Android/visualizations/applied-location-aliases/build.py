#!/usr/bin/env python3
"""Export the actual Room Cell–Alias joins into a self-contained, offline map."""
from __future__ import annotations

import argparse
import datetime as dt
import json
import math
import sqlite3
from pathlib import Path
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parent
KST = ZoneInfo("Asia/Seoul")


def stamp(timestamp: float) -> str:
    return dt.datetime.fromtimestamp(timestamp, KST).isoformat(timespec="seconds")


def extract(database: Path) -> dict:
    # Use a consistent SQLite read transaction, including the snapshot's WAL if present.
    connection = sqlite3.connect(database.resolve().as_uri() + "?mode=ro", uri=True)
    connection.row_factory = sqlite3.Row
    with connection:
        connection.execute("BEGIN")
        version = connection.execute("PRAGMA user_version").fetchone()[0]
        aliases = [dict(row) for row in connection.execute("SELECT * FROM location_aliases ORDER BY aliasId")]
        cells = [dict(row) for row in connection.execute("SELECT * FROM location_cells ORDER BY cellId")]
        alias_index = {row["aliasId"]: index for index, row in enumerate(aliases)}
        cell_index = {row["cellId"]: index for index, row in enumerate(cells)}
        for cell in cells:
            cell["aliases"] = []
        cell_alias_count = 0
        for row in connection.execute("SELECT * FROM location_cell_aliases ORDER BY cellId,rank,aliasId"):
            cells[cell_index[row["cellId"]]]["aliases"].append([alias_index[row["aliasId"]], row["rank"], row["source"]])
            cell_alias_count += 1
        histories = [dict(row) for row in connection.execute("""
            SELECT id,timestamp,locationAddress,latitude,longitude,walkDistanceMeters,walkDurationSeconds,isWalkRecord
            FROM history_records ORDER BY timestamp DESC,id
        """)]
        history_by_id = {row["id"]: row for row in histories}
        for row in histories:
            row["route"] = []
            row["cells"] = []
            row["dateText"] = stamp(row["timestamp"] / 1000).replace("T", " ").replace("+09:00", "")
        for row in connection.execute("SELECT historyId,longitude,latitude FROM history_route_points ORDER BY historyId,position"):
            history_by_id[row["historyId"]]["route"].append([round(row["longitude"], 7), round(row["latitude"], 7)])
        history_cell_count = 0
        for row in connection.execute("SELECT * FROM history_location_cells ORDER BY historyId,sequence,cellId,role"):
            history_by_id[row["historyId"]]["cells"].append([
                cell_index[row["cellId"]], row["role"], row["sequence"], round(row["distanceMeters"], 3)
            ])
            history_cell_count += 1
    connection.close()
    files = [path for path in (database, Path(str(database) + "-wal")) if path.exists()]
    return {
        "meta": {
            "snapshotAt": stamp(max(path.stat().st_mtime for path in files)),
            "exportedAt": stamp(dt.datetime.now().timestamp()),
            "databaseVersion": version,
            "source": "실기기 app.db 스냅샷",
            "gridMeters": 50,
            "gridReferenceLatitude": 37,
            "earthRadiusMeters": 6371008.8,
            "historyCount": len(histories),
            "cellCount": len(cells),
            "aliasCount": len(aliases),
            "cellAliasCount": cell_alias_count,
            "historyCellCount": history_cell_count,
        },
        "histories": histories,
        "cells": cells,
        "aliases": aliases,
    }


def simplify(points: list, tolerance: float) -> list:
    """Douglas–Peucker in local metric space; only simplify background roads, never History."""
    if len(points) <= 2:
        return points
    scale = math.cos(math.radians(sum(point[1] for point in points) / len(points)))
    xy = [(point[0] * 111195 * scale, point[1] * 111195) for point in points]
    keep, stack = {0, len(points) - 1}, [(0, len(points) - 1)]
    while stack:
        first, last = stack.pop()
        ax, ay = xy[first]
        bx, by = xy[last]
        dx, dy = bx - ax, by - ay
        length = dx * dx + dy * dy
        farthest, max_distance = None, tolerance * tolerance
        for index in range(first + 1, last):
            x, y = xy[index]
            t = max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / length)) if length else 0
            distance = (x - ax - t * dx) ** 2 + (y - ay - t * dy) ** 2
            if distance > max_distance:
                farthest, max_distance = index, distance
        if farthest is not None:
            keep.add(farthest)
            stack.extend([(first, farthest), (farthest, last)])
    return [points[index] for index in sorted(keep)]


def bounds(points: list, padding: float) -> tuple:
    west = min(point[0] for point in points) - padding
    east = max(point[0] for point in points) + padding
    south = min(point[1] for point in points) - padding
    north = max(point[1] for point in points) + padding
    return west, south, east, north


def build_basemap(data: dict, pbf: Path, cache: Path) -> dict:
    """Filter a public national OSM extract locally. Never send private bounds to a server."""
    import osmium

    groups: dict[int, list] = {}
    for history in data["histories"]:
        for point in history["route"]:
            groups.setdefault(math.floor(point[1]), []).append(point)
    for cell in data["cells"]:
        groups.setdefault(math.floor(cell["latitude"]), []).append([cell["longitude"], cell["latitude"]])
    broad_boxes, local_boxes = [], []
    for points in groups.values():
        broad_boxes.append(bounds(points, 0.02))
        local_tiles: dict[tuple[int, int], list] = {}
        latitude_band = math.floor(points[0][1])
        for cell in data["cells"]:
            if math.floor(cell["latitude"]) == latitude_band:
                key = (math.floor(cell["longitude"] / 0.025), math.floor(cell["latitude"] / 0.025))
                local_tiles.setdefault(key, []).append([cell["longitude"], cell["latitude"]])
        for local_points in local_tiles.values():
            local_boxes.append(bounds(local_points, 0.004))

    def intersects(box, areas):
        west, south, east, north = box
        return any(west <= area[2] and east >= area[0] and south <= area[3] and north >= area[1] for area in areas)

    major = {"motorway", "trunk", "primary", "secondary", "tertiary"}
    minor = {"residential", "unclassified", "living_street", "pedestrian", "footway", "path", "steps"}

    class Background(osmium.SimpleHandler):
        def __init__(self):
            super().__init__()
            self.features = []

        def node(self, node):
            kind = node.tags.get("place")
            name = node.tags.get("name:ko", node.tags.get("name", ""))
            if kind not in {"city", "town", "suburb", "quarter", "neighbourhood", "island"} or not name or not node.location.valid():
                return
            x, y = node.location.lon, node.location.lat
            if intersects((x, y, x, y), broad_boxes):
                self.features.append({
                    "type": "Feature", "geometry": {"type": "Point", "coordinates": [x, y]},
                    "properties": {"kind": kind, "name": name},
                })

        def way(self, way):
            kind = way.tags.get("highway", "")
            if way.tags.get("natural") == "coastline":
                kind = "coastline"
            elif way.tags.get("waterway") in {"river", "stream"}:
                kind = "waterway"
            if kind not in major | minor | {"coastline", "waterway"}:
                return
            points = [[node.lon, node.lat] for node in way.nodes if node.location.valid()]
            if len(points) < 2 or not intersects(bounds(points, 0), local_boxes if kind in minor else broad_boxes):
                return
            coordinates = simplify(points, 4 if kind in minor else 12)
            self.features.append({
                "type": "Feature",
                "geometry": {"type": "LineString", "coordinates": [[round(x, 6), round(y, 6)] for x, y in coordinates]},
                "properties": {"kind": kind, "name": way.tags.get("name:ko", way.tags.get("name", ""))},
            })

    background = Background()
    print("Reading national OSM file locally (no network requests)", flush=True)
    background.apply_file(str(pbf), locations=True, idx="flex_mem")
    result = {
        "type": "FeatureCollection",
        "source": "https://www.openstreetmap.org/copyright",
        "extractSource": "https://download.geofabrik.de/asia/south-korea.html",
        "extractedAt": stamp(dt.datetime.now().timestamp()),
        "features": background.features,
    }
    if not result["features"]:
        raise RuntimeError("No basemap geometry found in this national extract")
    cache.write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"Saved {len(result['features']):,} background features", flush=True)
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True, type=Path)
    parser.add_argument("--refresh-basemap", action="store_true")
    parser.add_argument("--basemap-pbf", type=Path, help="Local public South Korea .osm.pbf file; never downloaded by this script")
    parser.add_argument("--data-only", action="store_true")
    parser.add_argument("--basemap-only", action="store_true")
    args = parser.parse_args()
    data = extract(args.database)
    (ROOT / "alias-data.json").write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(json.dumps(data["meta"], ensure_ascii=False, indent=2), flush=True)
    if args.data_only:
        return
    cache = ROOT / "basemap.geojson"
    if args.refresh_basemap or not cache.exists():
        if not args.basemap_pbf:
            parser.error("A local --basemap-pbf is needed to build/refresh the offline basemap")
        basemap = build_basemap(data, args.basemap_pbf, cache)
    else:
        basemap = json.loads(cache.read_text())
    if args.basemap_only:
        return
    template = (ROOT / "template.html").read_text(encoding="utf-8")
    for marker, filename in (("__STYLE__", "style.css"), ("__D3_LICENSE__", "vendor/D3-LICENSE"), ("__D3__", "vendor/d3.min.js"), ("__SCRIPT__", "viewer.js")):
        template = template.replace(marker, (ROOT / filename).read_text(encoding="utf-8"))
    for marker, value in (("__DATA__", data), ("__BASEMAP__", basemap)):
        # Escape embedded data so a stored address can never terminate its JSON script element.
        template = template.replace(marker, json.dumps(value, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c"))
    (ROOT / "index.html").write_text(template, encoding="utf-8")
    print(f"Built {ROOT / 'index.html'} ({len(template.encode('utf-8')):,} bytes)")


if __name__ == "__main__":
    main()
