#!/usr/bin/env python3
"""Trích điểm cảnh báo giao thông từ tệp OSM .pbf -> alerts.json cho app.

Định dạng: {"v":1,"a":[[lat,lon,loại,giá_trị,hướng,chiều,xe,tên], ...]}
  loại : cam | red | sig | max | min | urban | urban_end | sign | ban
  chiều: f (chỉ một chiều theo hướng) | b (hai chiều)
  xe   : tập chữ S (xe gắn máy), M (mô tô), C (ô tô)

LƯU Ý: dữ liệu chỉ tốt bằng những gì cộng đồng đã vẽ trên OpenStreetMap.
Độ phủ camera/biển báo ở Việt Nam chưa được kiểm chứng.
Mã biển VN (QCVN 41:2019) bên dưới cần đối chiếu lại trước khi tin dùng.
"""
import json
import math
import sys

import osmium

HIGHWAYS = {
    "motorway", "trunk", "primary", "secondary", "tertiary", "unclassified",
    "residential", "living_street", "motorway_link", "trunk_link",
    "primary_link", "secondary_link", "tertiary_link",
}

TEXT = {
    "no_entry": ("Cấm đi ngược chiều", "SMC"),
    "no_left_turn": ("Cấm rẽ trái", "SMC"),
    "no_right_turn": ("Cấm rẽ phải", "SMC"),
    "no_u_turn": ("Cấm quay đầu xe", "SMC"),
    "no_overtaking": ("Cấm vượt", "SMC"),
    "no_parking": ("Cấm đỗ xe", "SMC"),
    "no_stopping": ("Cấm dừng xe và đỗ xe", "SMC"),
    "no_horn": ("Cấm bóp còi", "SMC"),
}

# Mã biển báo Việt Nam (đã chuẩn hoá: bỏ "VN:", bỏ dấu chấm, viết hoa)
VN = {
    "P102": ("Cấm đi ngược chiều", "SMC"),
    "P103A": ("Cấm xe ô tô", "C"),
    "P104": ("Cấm xe mô tô", "SM"),
    "P123A": ("Cấm rẽ trái", "SMC"),
    "P123B": ("Cấm rẽ phải", "SMC"),
    "P124A": ("Cấm quay đầu xe", "SMC"),
    "P125": ("Cấm vượt", "SMC"),
    "P128": ("Cấm bóp còi", "SMC"),
    "P130": ("Cấm dừng xe và đỗ xe", "SMC"),
    "P131A": ("Cấm đỗ xe", "SMC"),
}


def parse_speed(v):
    if not v:
        return 0
    v = v.strip().lower()
    try:
        if v.endswith("mph"):
            return int(round(float(v[:-3].strip()) * 1.609))
        return int(float(v.split()[0]))
    except (ValueError, IndexError):
        return 0


def classify(code):
    c = code.strip()
    if c.upper().startswith("VN:"):
        c = c[3:]
    k = c.replace(".", "").replace(" ", "").upper()
    if k in ("MAXSPEED", "P127"):
        return ("max", "", "SMC")
    if k in ("MINSPEED", "R306"):
        return ("min", "", "SMC")
    if k in ("CITY_LIMIT", "R420"):
        return ("urban", "", "SMC")
    if k == "R421":
        return ("urban_end", "", "SMC")
    t = VN.get(k) or TEXT.get(c.lower())
    if t:
        return ("sign", t[0], t[1])
    return None


def bearing(lat1, lon1, lat2, lon2):
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dl = math.radians(lon2 - lon1)
    y = math.sin(dl) * math.cos(p2)
    x = math.cos(p1) * math.sin(p2) - math.sin(p1) * math.cos(p2) * math.cos(dl)
    return (math.degrees(math.atan2(y, x)) + 360.0) % 360.0


class Handler(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.out = []
        self.seen = set()

    def add(self, lat, lon, typ, value=0, brg=-1, d="b", veh="SMC", name=""):
        key = (round(lat, 5), round(lon, 5), typ, value, name)
        if key in self.seen:
            return
        self.seen.add(key)
        self.out.append([round(lat, 6), round(lon, 6), typ, int(value), int(brg), d, veh, name])

    def node(self, n):
        t = n.tags
        if len(t) == 0 or not n.location.valid():
            return
        lat, lon = n.location.lat, n.location.lon
        hw = t.get("highway")
        if hw == "speed_camera":
            self.add(lat, lon, "cam", parse_speed(t.get("maxspeed")))
        elif hw == "traffic_signals":
            self.add(lat, lon, "sig")
        if (t.get("enforcement") in ("traffic_signals", "red_light")
                or t.get("surveillance:type") == "red_light_camera"
                or t.get("camera:type") == "red_light"):
            self.add(lat, lon, "red")
        ts = t.get("traffic_sign")
        if ts:
            for part in ts.split(";"):
                r = classify(part)
                if not r:
                    continue
                typ, name, veh = r
                if typ == "max":
                    v = parse_speed(t.get("maxspeed"))
                    if v > 0:
                        self.add(lat, lon, "max", v)
                elif typ == "min":
                    v = parse_speed(t.get("minspeed"))
                    if v > 0:
                        self.add(lat, lon, "min", v)
                else:
                    self.add(lat, lon, typ, 0, -1, "b", veh, name)

    def way(self, w):
        t = w.tags
        if t.get("highway") not in HIGHWAYS or len(w.nodes) < 2:
            return
        try:
            a, b = w.nodes[0], w.nodes[1]
            lat1, lon1, lat2, lon2 = a.lat, a.lon, b.lat, b.lon
        except osmium.InvalidLocationError:
            return
        brg = bearing(lat1, lon1, lat2, lon2)
        d = "f" if t.get("oneway") in ("yes", "1", "true") else "b"

        mx = parse_speed(t.get("maxspeed"))
        if mx > 0:
            self.add(lat1, lon1, "max", mx, brg, d)
        mn = parse_speed(t.get("minspeed"))
        if mn > 0:
            self.add(lat1, lon1, "min", mn, brg, d)

        if t.get("motorcycle") == "no":
            self.add(lat1, lon1, "ban", 0, brg, d, "SM", "Đường cấm xe mô tô và xe máy")
        elif t.get("moped") == "no":
            self.add(lat1, lon1, "ban", 0, brg, d, "S", "Đường cấm xe gắn máy")
        if t.get("motor_vehicle") == "no":
            self.add(lat1, lon1, "ban", 0, brg, d, "SMC", "Đường cấm xe cơ giới")
        elif t.get("motorcar") == "no":
            self.add(lat1, lon1, "ban", 0, brg, d, "C", "Đường cấm ô tô")


def main():
    if len(sys.argv) != 3:
        sys.exit("Cách dùng: build_alerts.py vietnam.osm.pbf alerts.json")
    h = Handler()
    h.apply_file(sys.argv[1], locations=True, idx="flex_mem")
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        json.dump({"v": 1, "a": h.out}, f, ensure_ascii=False, separators=(",", ":"))
    print(len(h.out), "điểm cảnh báo")


if __name__ == "__main__":
    main()
