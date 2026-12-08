#!/usr/bin/env python3
"""OpenStreetMap'ten Turkiye'deki dinlenme tesisi, akaryakit istasyonu ve il/ilce merkezi konumlarini ceker.
Uygulama bunlarla sarj istasyonlarinin cevresini etiketler (gece issiz noktalar yerine yogun yerler tercih edilir).

Kaynak: Overpass API (OSM). Veri lisansi ODbL: (c) OpenStreetMap katkicilari. Cikti dosyasi da ODbL'dir.
Haftada bir calisir; calisma basina 3 sorgu atar (Overpass adil kullanim siniri icinde).
Cikis kodu: 0 = yazildi / degismedi / servis gecici olarak yok; 1 = yanit supheli, yayinlanmadi.
"""
from __future__ import annotations

import datetime as dt
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ENDPOINTS = [
    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
]
USER_AGENT = "Rota2Go-data/1.0 (+https://github.com/feritstar/evSarjRota)"
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "data" / "osm" / "poi_tr.json"
AREA = 'area["ISO3166-1"="TR"][admin_level=2]->.tr;'
QUERIES = {
    "services": 'nwr["highway"~"^(services|rest_area)$"](area.tr);',
    "fuel": 'nwr["amenity"="fuel"](area.tr);',
    "places": 'node["place"~"^(city|town)$"](area.tr);',
}
MIN = {"services": 100, "fuel": 5000, "cities": 50, "towns": 300}


class Unavailable(Exception):
    pass


def overpass(body: str) -> list:
    q = f"[out:json][timeout:300];{AREA}({body});out center tags qt;"
    data = urllib.parse.urlencode({"data": q}).encode()
    last = None
    for url in ENDPOINTS:
        req = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT})
        for attempt in range(2):
            try:
                with urllib.request.urlopen(req, timeout=360) as r:
                    text = r.read().decode("utf-8")
                if not text.lstrip().startswith("{"):
                    raise ValueError("JSON olmayan yanit: " + text[:80].replace("\n", " "))
                return json.loads(text)["elements"]
            except (urllib.error.URLError, TimeoutError, KeyError, ValueError) as e:
                last = f"{url}: {e}"
                time.sleep(20)
    raise Unavailable(str(last))


def point(el) -> list | None:
    if "lat" in el:
        la, lo = el["lat"], el["lon"]
    elif "center" in el:
        la, lo = el["center"]["lat"], el["center"]["lon"]
    else:
        return None
    if not (35.5 <= la <= 42.5 and 25.5 <= lo <= 45.0):
        return None
    return [round(la, 5), round(lo, 5)]


def build(services: list, fuel: list, places: list) -> dict:
    def pts(els):
        return sorted({tuple(p) for p in (point(e) for e in els) if p})
    cities = [e for e in places if e.get("tags", {}).get("place") == "city"]
    towns = [e for e in places if e.get("tags", {}).get("place") == "town"]
    return {
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "license": "ODbL 1.0 - (c) OpenStreetMap katkicilari - https://www.openstreetmap.org/copyright",
        "services": [list(p) for p in pts(services)],
        "fuel": [list(p) for p in pts(fuel)],
        "cities": [list(p) for p in pts(cities)],
        "towns": [list(p) for p in pts(towns)],
    }


def check(doc: dict) -> list[str]:
    return [f"{k}: {len(doc[k])} < {n}" for k, n in MIN.items() if len(doc[k]) < n]


def main() -> int:
    try:
        res = {k: overpass(q) for k, q in QUERIES.items()}
    except Unavailable as e:
        print(f"Overpass'a ulasilamadi ({e}); mevcut veri korunuyor.")
        return 0
    doc = build(res["services"], res["fuel"], res["places"])
    bad = check(doc)
    if bad:
        print("Supheli yanit, yayinlanmadi: " + "; ".join(bad))
        return 1
    OUT.parent.mkdir(parents=True, exist_ok=True)
    old = json.loads(OUT.read_text(encoding="utf-8")) if OUT.exists() else None
    if old and all(old.get(k) == doc[k] for k in ("services", "fuel", "cities", "towns")):
        print("Degisiklik yok.")
        return 0
    OUT.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print({k: len(doc[k]) for k in ("services", "fuel", "cities", "towns")})
    return 0


if __name__ == "__main__":
    sys.exit(main())
