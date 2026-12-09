#!/usr/bin/env python3
"""OpenStreetMap'ten Turkiye yer adlari (il, ilce, mahalle/semt, koy) ve bagli olduklari il.
Uygulama "Nereden / Nereye" aramasini once bu dosyada yapar: ag ya da arama servisi olmadan da calisir.

Kaynak: Overpass API (OSM), lisans ODbL: (c) OpenStreetMap katkicilari. Cikti dosyasi da ODbL'dir.
Cikti: data/osm/places_tr.json  {"il": [ad...], "p": [[ad, tur, enlem, boylam, il_sirasi], ...]}
tur: 0 il merkezi, 1 ilce/kasaba, 2 semt/mahalle, 3 koy
"""
from __future__ import annotations

import datetime as dt
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fetch_poi import ENDPOINTS, USER_AGENT, Unavailable  # noqa: E402
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "data" / "osm" / "places_tr.json"
KIND = {"city": 0, "town": 1, "suburb": 2, "quarter": 2, "neighbourhood": 2, "village": 3}
QUERY = """[out:json][timeout:900];
area["ISO3166-1"="TR"][admin_level=2]->.tr;
rel(area.tr)["admin_level"="4"]["boundary"="administrative"];
map_to_area->.ils;
foreach.ils->.il(
  .il out tags;
  node(area.il)["place"~"^(city|town|suburb|quarter|neighbourhood|village)$"]["name"];
  out qt;
);"""


def overpass() -> list:
    data = urllib.parse.urlencode({"data": QUERY}).encode()
    last = None
    for url in ENDPOINTS:
        req = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT})
        for _ in range(2):
            try:
                with urllib.request.urlopen(req, timeout=960) as r:
                    text = r.read().decode("utf-8")
                if not text.lstrip().startswith("{"):
                    raise ValueError("JSON olmayan yanit: " + text[:80].replace("\n", " "))
                return json.loads(text)["elements"]
            except (urllib.error.URLError, TimeoutError, KeyError, ValueError) as e:
                last = f"{url}: {e}"
                time.sleep(20)
    raise Unavailable(str(last))


def il_name(tags: dict) -> str:
    n = tags.get("name:tr") or tags.get("name") or "?"
    return n.replace(" İli", "").replace(" ili", "").strip()


def build(elements: list) -> dict:
    ils: list[str] = []
    out = []
    seen = set()
    cur = -1
    for e in elements:
        t = e.get("tags", {})
        if e.get("type") == "area":
            n = il_name(t)
            # Bolge sinirlari (ornek "Ege") il degildir: icindeki noktalar zaten kendi ilinde gelir
            if n in ("Ege",) or "bölge" in n.casefold():
                cur = -1
                continue
            ils.append(n)
            cur = len(ils) - 1
            continue
        if e.get("type") != "node" or cur < 0 or "lat" not in e:
            continue
        k = KIND.get(t.get("place"))
        name = (t.get("name:tr") or t.get("name") or "").strip()
        if k is None or not name:
            continue
        la, lo = round(e["lat"], 5), round(e["lon"], 5)
        key = (name.casefold(), k, cur, round(la, 2), round(lo, 2))
        if key in seen:
            continue
        seen.add(key)
        out.append([name, k, la, lo, cur])
    out.sort(key=lambda p: (p[1], p[0]))
    return {
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "license": "ODbL 1.0 - (c) OpenStreetMap katkicilari - https://www.openstreetmap.org/copyright",
        "il": ils,
        "p": out,
    }


def main() -> int:
    try:
        els = overpass()
    except Unavailable as e:
        print(f"Overpass'a ulasilamadi ({e}); mevcut veri korunuyor.")
        return 0
    doc = build(els)
    kinds = [sum(1 for p in doc["p"] if p[1] == k) for k in range(4)]
    print("il:", len(doc["il"]), "turlere gore:", kinds)
    if len(doc["il"]) < 75 or kinds[0] < 70 or kinds[1] < 600:
        print("Supheli yanit, yayinlanmadi.")
        return 1
    old = json.loads(OUT.read_text(encoding="utf-8")) if OUT.exists() else None
    if old and old.get("p") == doc["p"] and old.get("il") == doc["il"]:
        print("Degisiklik yok.")
        return 0
    OUT.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("yazildi:", OUT.stat().st_size, "bayt")
    return 0


if __name__ == "__main__":
    sys.exit(main())
