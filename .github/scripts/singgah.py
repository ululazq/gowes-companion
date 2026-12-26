"""Meringkas tempat singgah dari osmium export jadi baris "jenis,lat,lon,nama", urut dari selatan."""
import gzip
import json
import sys

DEFAULT = {"m": "Minimarket", "j": "Masjid", "s": "SPBU", "w": "Tempat makan", "h": "Penginapan"}
REPAIR = {"bicycle": "Toko sepeda", "tyres": "Tambal ban", "motorcycle_repair": "Bengkel motor"}


def kind_of(tags):
    shop, amenity = tags.get("shop"), tags.get("amenity")
    if shop in ("convenience", "supermarket"):
        return "m"
    if amenity == "place_of_worship" and tags.get("religion") == "muslim":
        return "j"
    if amenity == "fuel":
        return "s"
    if shop in REPAIR or amenity == "bicycle_repair_station":
        return "b"
    if amenity in ("restaurant", "fast_food", "food_court"):
        return "w"
    if tags.get("tourism") in ("hotel", "motel", "guest_house", "hostel"):
        return "h"
    # Hanya untuk menamai lokasi, bukan tempat berhenti
    if tags.get("place") in ("city", "town") and tags.get("name"):
        return "k"
    return None


def name_of(kind, tags):
    name = " ".join((tags.get("name") or tags.get("brand") or "").replace(",", " ").split())
    if kind == "b":
        what = REPAIR.get(tags.get("shop"), "Bengkel sepeda")
        # Nama seperti "Jaya" tidak memberi tahu isinya
        words = name.lower().split()
        known = "ban" in words or any(clue in word for word in words for clue in ("sepeda", "bike", "bengkel", "motor", "cycle"))
        name = name if known else f"{what} {name}".strip()
    return (name or DEFAULT[kind])[:40].strip()


def points(geometry):
    c = geometry["coordinates"]
    return {"Point": lambda: [c], "LineString": lambda: c, "Polygon": lambda: c[0], "MultiPolygon": lambda: c[0][0]}[geometry["type"]]()


rows = set()
with open(sys.argv[1], encoding="utf-8") as lines:
    for line in lines:
        feature = json.loads(line.strip("\x1e\n"))
        kind = kind_of(feature["properties"])
        if kind is None:
            continue
        around = points(feature["geometry"])
        lon = sum(p[0] for p in around) / len(around)
        lat = sum(p[1] for p in around) / len(around)
        rows.add((round(lat * 1e5), round(lon * 1e5), kind, name_of(kind, feature["properties"])))

# Satu tempat sering ada dua kali, sebagai titik dan sebagai bangunan
kept, near = [], {}
for lat, lon, kind, name in sorted(rows):
    cells = [(kind, lat // 40 + i, lon // 40 + j) for i in (-1, 0, 1) for j in (-1, 0, 1)]
    if any(abs(a - lat) < 40 and abs(o - lon) < 40 and n == name for cell in cells for a, o, n in near.get(cell, [])):
        continue
    near.setdefault((kind, lat // 40, lon // 40), []).append((lat, lon, name))
    kept.append(f"{kind},{lat},{lon},{name}\n")

with open(sys.argv[2], "wb") as raw, gzip.GzipFile("", "wb", 9, raw, 0) as out:
    out.write("".join(kept).encode())
count = {kind: sum(row[0] == kind for row in kept) for kind in "mjsbwhk"}
print(count)
assert count["m"] > 10_000 and count["j"] > 20_000 and count["s"] > 2_000 and count["b"] > 500 and count["w"] > 5_000 and count["h"] > 3_000 and count["k"] > 300, "datanya terlalu sedikit"
