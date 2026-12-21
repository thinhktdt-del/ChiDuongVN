#!/usr/bin/env python3
"""Tạo places.db (tìm kiếm điểm đến offline) từ tệp OSM .pbf.

Bảng place(id, name, sub, kind, rank, lat, lon) + bảng tìm kiếm toàn văn fts (FTS4, không dấu).
kind: 1 thành phố/tỉnh, 2 thị xã/thị trấn/huyện, 3 khu vực/phường, 4 làng/xóm, 5 đường, 6 địa điểm (POI)

Giới hạn: chưa có tìm theo số nhà. Chất lượng phụ thuộc dữ liệu OSM.
"""
import re
import sqlite3
import sys
import unicodedata
from collections import defaultdict

import osmium

# loại địa danh -> (kind, rank)
PLACE = {
    "city": (1, 100), "state": (1, 95), "province": (1, 95), "region": (1, 92),
    "town": (2, 90), "municipality": (2, 85), "district": (2, 85), "county": (2, 85),
    "suburb": (3, 70), "quarter": (3, 60), "neighbourhood": (3, 50), "island": (3, 45),
    "village": (4, 55), "hamlet": (4, 40),
}
STREETS = {
    "motorway", "trunk", "primary", "secondary", "tertiary", "unclassified",
    "residential", "living_street", "pedestrian", "motorway_link", "trunk_link",
    "primary_link", "secondary_link", "tertiary_link",
}
POI_KEYS = ("amenity", "shop", "tourism", "leisure", "office", "healthcare", "historic", "craft")
AMENITY_SKIP = {
    "bench", "parking", "parking_space", "waste_basket", "bicycle_parking", "motorcycle_parking",
    "shelter", "vending_machine", "post_box", "recycling", "drinking_water", "fountain", "clock",
    "toilets", "parking_entrance", "waste_disposal", "bbq", "table",
}
CELL = 0.05  # độ (~5,5 km)


def norm(s):
    """Bỏ dấu, hạ chữ thường, chỉ giữ a-z 0-9. PHẢI giống hàm ViNorm.norm trong app."""
    s = s.replace("đ", "d").replace("Đ", "D")
    s = unicodedata.normalize("NFD", s)
    s = "".join(c for c in s if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", s.lower()).strip()


def is_poi(t):
    for k in POI_KEYS:
        v = t.get(k)
        if v and not (k == "amenity" and v in AMENITY_SKIP):
            return True
    return (t.get("railway") == "station" or t.get("aeroway") in ("aerodrome", "terminal")
            or t.get("public_transport") == "station")


class Collector(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.places = []    # (name, kind, rank, lat, lon)
        self.streets = {}   # (norm, ô lưới) -> (name, lat, lon)
        self.pois = []      # (name, lat, lon)

    def node(self, n):
        t = n.tags
        nm = t.get("name") or t.get("name:vi")
        if not nm or not n.location.valid():
            return
        lat, lon = n.location.lat, n.location.lon
        p = t.get("place")
        if p in PLACE:
            kind, rank = PLACE[p]
            self.places.append((nm, kind, rank, lat, lon))
        elif is_poi(t):
            self.pois.append((nm, lat, lon))

    def way(self, w):
        t = w.tags
        nm = t.get("name") or t.get("name:vi")
        if not nm:
            return
        hw = t.get("highway")
        street = hw in STREETS
        poi = (not hw) and is_poi(t)
        if not (street or poi) or len(w.nodes) == 0:
            return
        try:
            mid = w.nodes[len(w.nodes) // 2]
            lat, lon = mid.lat, mid.lon
        except osmium.InvalidLocationError:
            return
        if street:
            key = (norm(nm), int(lat / CELL), int(lon / CELL))
            if key not in self.streets:
                self.streets[key] = (nm, lat, lon)
        else:
            self.pois.append((nm, lat, lon))


def make_nearest(places):
    grid = defaultdict(list)
    for nm, kind, rank, lat, lon in places:
        if rank >= 50:
            grid[(int(lat / CELL), int(lon / CELL))].append((lat, lon, nm))

    def nearest(lat, lon):
        cy, cx = int(lat / CELL), int(lon / CELL)
        best, bd = "", 1e18
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                for plat, plon, nm in grid.get((cy + dy, cx + dx), ()):
                    d = (plat - lat) ** 2 + (plon - lon) ** 2
                    if d < bd:
                        best, bd = nm, d
        return best

    return nearest


def build_db(places, streets, pois, out):
    nearest = make_nearest(places)
    con = sqlite3.connect(out)
    cur = con.cursor()
    cur.execute("PRAGMA journal_mode=OFF")
    cur.execute("PRAGMA synchronous=OFF")
    cur.execute("DROP TABLE IF EXISTS place")
    cur.execute("DROP TABLE IF EXISTS fts")
    cur.execute("CREATE TABLE place(id INTEGER PRIMARY KEY, name TEXT, sub TEXT, kind INTEGER, "
                "rank INTEGER, lat REAL, lon REAL)")
    cur.execute("CREATE VIRTUAL TABLE fts USING fts4(norm, content='', prefix='2,3')")

    def rows():
        i = 0
        for nm, kind, rank, lat, lon in places:
            i += 1
            yield (i, nm, "", kind, rank, lat, lon)
        for nm, lat, lon in streets:
            i += 1
            yield (i, nm, nearest(lat, lon), 5, 20, lat, lon)
        for nm, lat, lon in pois:
            i += 1
            yield (i, nm, nearest(lat, lon), 6, 10, lat, lon)

    batch, fts_batch, total = [], [], 0
    for r in rows():
        batch.append((r[0], r[1], r[2], r[3], r[4], round(r[5], 6), round(r[6], 6)))
        fts_batch.append((r[0], norm(r[1] + " " + r[2])))
        total += 1
        if len(batch) >= 50000:
            cur.executemany("INSERT INTO place VALUES (?,?,?,?,?,?,?)", batch)
            cur.executemany("INSERT INTO fts(docid, norm) VALUES (?,?)", fts_batch)
            batch, fts_batch = [], []
    if batch:
        cur.executemany("INSERT INTO place VALUES (?,?,?,?,?,?,?)", batch)
        cur.executemany("INSERT INTO fts(docid, norm) VALUES (?,?)", fts_batch)
    cur.execute("INSERT INTO fts(fts) VALUES('optimize')")
    con.commit()
    con.execute("VACUUM")
    con.close()
    return total


def main():
    if len(sys.argv) != 3:
        sys.exit("Cách dùng: build_places.py vietnam.osm.pbf places.db")
    h = Collector()
    h.apply_file(sys.argv[1], locations=True, idx="flex_mem")
    n = build_db(h.places, list(h.streets.values()), h.pois, sys.argv[2])
    print(n, "mục tìm kiếm (", len(h.places), "địa danh,", len(h.streets), "đường,", len(h.pois), "địa điểm )")


if __name__ == "__main__":
    main()
