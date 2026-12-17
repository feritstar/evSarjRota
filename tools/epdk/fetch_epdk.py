#!/usr/bin/env python3
"""EPDK Serbest Erisim Platformu'ndan halka acik DC sarj istasyonlarini indirip uygulamanin okudugu
ozet dosyayi uretir.

Servis hakkinda (topluluk projelerinin ve denemelerin gosterdigi):
  * Adres: https://apigateway.epdk.gov.tr/sarjIstasyonlari, kimlik dogrulamasi yok.
  * GET istegiyle birlikte JSON govde bekler: {} = filtresiz, tum istasyonlar.
  * Kota cok dar; ardisik istek 429 doner. Bu betik calisma basina TEK istek atar, tekrar denemez.

Gizlilik: 'sarjIstasyonuIsletmecisi' alani kisi adi icerebildigi icin (KVKK) hic okunmaz ve yazilmaz.

Kullanim:
  fetch_epdk.py                       EPDK'dan indir, data/epdk/ altina yaz
  fetch_epdk.py --from-raw ham.json   kayitli yanittan uret (istek atmaz; test/hata ayiklama)
  fetch_epdk.py --save-raw ham.json   ham yaniti da sakla (repoya EKLEME)
Cikis kodu: 0 = yazildi / degismedi / servis gecici olarak yok; 1 = yanit supheli, yayinlanmadi.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import sys
import urllib.error
import urllib.request
from pathlib import Path

URL = "https://apigateway.epdk.gov.tr/sarjIstasyonlari"
USER_AGENT = "EVRota-data/1.0 (+https://github.com/feritstar/evSarjRota)"
ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "data" / "epdk"
STATIONS_FILE = "stations_dc.json"
META_FILE = "meta.json"

MIN_DC_STATIONS = 3000        # bugun ~8 bin DC istasyon var; cok altinda ise yanit bozuktur
MIN_SHARE_OF_PREVIOUS = 0.9   # bir gunde %10'dan fazla dusus: yayinlama, insan baksin
MIN_DC_KW = 20                # bunun altindaki "DC" kayitlari veri hatasi kabul edilir
TURKEY = (35.5, 42.5, 25.5, 45.0)  # enlem min/max, boylam min/max


class FeedUnavailable(Exception):
    """429 / 5xx / ag hatasi: rutin durum, mevcut veri korunur, yarin tekrar denenir."""


def fetch() -> object:
    req = urllib.request.Request(
        URL, data=b"{}", method="GET",
        headers={"Content-Type": "application/json", "Accept": "application/json", "User-Agent": USER_AGENT},
    )
    try:
        with urllib.request.urlopen(req, timeout=180) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 429 or e.code >= 500:
            raise FeedUnavailable(f"HTTP {e.code}") from e
        raise
    except (urllib.error.URLError, TimeoutError) as e:
        raise FeedUnavailable(str(e)) from e


# ---------------------------------------------------------------- donusum

def num(v) -> float | None:
    if isinstance(v, bool):
        return None
    if isinstance(v, str):
        v = v.replace(",", ".").strip()
    try:
        x = float(v)
    except (TypeError, ValueError):
        return None
    return x if x == x else None  # NaN eleme


def clean(s) -> str:
    return " ".join(str(s or "").split())


def records_of(feed) -> list:
    """Yanit {statusCode, numRows, data|result: [...]} ya da dogrudan liste olabilir."""
    if isinstance(feed, list):
        return feed
    if not isinstance(feed, dict):
        raise ValueError("Beklenmeyen yanit tipi")
    if feed.get("statusCode") not in (None, 200):
        raise ValueError(f"EPDK statusCode {feed.get('statusCode')}: {feed.get('statusDescription')}")
    recs = feed.get("data") if isinstance(feed.get("data"), list) else feed.get("result")
    if not isinstance(recs, list):
        raise ValueError("Yanitta istasyon listesi yok")
    if isinstance(feed.get("numRows"), int) and feed["numRows"] != len(recs):
        raise ValueError(f"numRows {feed['numRows']} != {len(recs)}")
    return recs


def is_public(rec: dict) -> bool:
    return clean(rec.get("hizmetSekli")).casefold().startswith("halka")


def socket_kind(s: dict) -> tuple[str, str]:
    """(AC|DC, standart)"""
    tur = clean(s.get("soketTuru")).upper()
    tip = clean(s.get("soketTipi")).upper()
    if "CHADEMO" in tur:
        return "DC", "CHAdeMO"
    if tip == "DC" or tur.startswith("DC") or "CCS" in tur or "COMBO" in tur:
        return "DC", "CCS"
    return "AC", "Type 2"


_REST = ("dinlenme", "mola", "tesis", "petrol", "akaryakıt", "akaryakit", "opet", "shell", "bp ", "total", "aytemiz", "po ")
_HOTEL = ("otel", "hotel", "resort", "spa", "termal", "thermal")


def flags(name: str) -> tuple[bool, bool]:
    n = f" {name.casefold()} "
    rest = any(k in n for k in _REST)
    hotel = any(k in n for k in _HOTEL)
    return rest, hotel


def station(rec: dict, retrieved: str) -> dict | None:
    code = clean(rec.get("sarjIstasyonuNo"))
    lat, lon = num(rec.get("enlem")), num(rec.get("boylam"))
    if not code or lat is None or lon is None:
        return None
    if not (TURKEY[0] <= lat <= TURKEY[1] and TURKEY[2] <= lon <= TURKEY[3]):
        return None
    dc, ac = [], []
    for s in rec.get("soketler") or []:
        if not isinstance(s, dict):
            continue
        kind, std = socket_kind(s)
        kw = num(s.get("soketGucu"))
        if kind == "DC" and kw is not None and kw >= MIN_DC_KW:
            dc.append((std, kw))
        elif kind == "AC":
            ac.append(kw)
    if not dc:
        return None
    name = clean(rec.get("sarjIstasyonuAdi"))
    brand = clean(rec.get("marka")) or clean(rec.get("sarjAgiIsletmecisiUnvan")) or "?"
    rest, hotel = flags(name)
    out = {
        "id": "epdk-" + code,
        "name": name or f"{brand} şarj noktası",
        "operator": brand,
        "kw": round(max(k for _, k in dc)),
        "sockets": len(dc),
        "connectors": ",".join(sorted({s for s, _ in dc})),
        "lat": round(lat, 6),
        "lon": round(lon, 6),
        "src": "EPDK",
        "retrieved": retrieved,
    }
    # Gosterim ayrintisi (planlama kullanmaz): farkli guclu DC soketler ve AC soketleri
    kws = sorted((round(k) for _, k in dc), reverse=True)
    if len(set(kws)) > 1:
        out["dcKws"] = kws
    if ac:
        out["ac"] = len(ac)
        ack = [k for k in ac if k is not None and 0 < k <= 50]
        if ack:
            out["acKw"] = round(max(ack))
    if rest:
        out["restArea"] = True
    if hotel:
        out["hotel"] = True
    return out


def build(feed, retrieved: str) -> tuple[list[dict], dict]:
    recs = records_of(feed)
    public = [r for r in recs if isinstance(r, dict) and is_public(r)]
    stations = [s for s in (station(r, retrieved) for r in public) if s]
    # ayni istasyon no iki kez gelirse ilkini tut
    seen, uniq = set(), []
    for s in sorted(stations, key=lambda x: x["id"]):
        if s["id"] not in seen:
            seen.add(s["id"])
            uniq.append(s)
    return uniq, {"records": len(recs), "public": len(public), "dc": len(uniq)}


def write_outputs(stations: list[dict], stats: dict, out_dir: Path, now: dt.datetime) -> bool:
    """Degisiklik varsa yazar ve True doner."""
    out_dir.mkdir(parents=True, exist_ok=True)
    body = {
        "schema": 1,
        "source": "EPDK Serbest Erişim Platformu (" + URL + ")",
        "note": "Halka açık, en az bir DC soketi olan istasyonlar. kw = en yüksek DC soket gücü, sockets = DC soket sayısı, dcKws = farklı güçteyse DC soket güçleri, ac/acKw = aynı istasyondaki AC soket sayısı ve en yüksek AC gücü. Anlık doluluk/arıza/fiyat içermez.",
        "generatedAt": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "count": len(stations),
        "stations": stations,
    }
    sf = out_dir / STATIONS_FILE
    if sf.exists():
        prev = json.loads(sf.read_text(encoding="utf-8")).get("stations", [])
        strip = lambda lst: [{k: v for k, v in s.items() if k != "retrieved"} for s in lst]
        if strip(prev) == strip(stations):
            return False
    text = json.dumps(body, ensure_ascii=False, separators=(",", ":"))
    tmp = sf.with_suffix(".tmp")
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(sf)
    meta = {
        "generatedAt": body["generatedAt"],
        "count": len(stations),
        "version": hashlib.sha256(text.encode("utf-8")).hexdigest()[:12],
        "stats": stats,
    }
    (out_dir / META_FILE).write_text(json.dumps(meta, ensure_ascii=False, indent=1), encoding="utf-8")
    return True


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--from-raw", type=Path)
    ap.add_argument("--save-raw", type=Path)
    ap.add_argument("--out-dir", type=Path, default=OUT_DIR)
    ap.add_argument("--min-stations", type=int, default=MIN_DC_STATIONS)
    a = ap.parse_args(argv)

    if a.from_raw:
        feed = json.loads(a.from_raw.read_text(encoding="utf-8"))
    else:
        try:
            feed = fetch()
        except FeedUnavailable as e:
            print(f"EPDK şu an kullanılamıyor ({e}); mevcut veri korunuyor.")
            return 0
        if a.save_raw:
            a.save_raw.write_text(json.dumps(feed, ensure_ascii=False), encoding="utf-8")

    now = dt.datetime.now(dt.timezone.utc)
    stations, stats = build(feed, now.strftime("%Y-%m-%d"))
    print(f"EPDK: {stats['records']} kayıt, {stats['public']} halka açık, {stats['dc']} DC istasyon")

    if len(stations) < a.min_stations:
        print(f"HATA: yalnızca {len(stations)} DC istasyon; yayınlanmıyor.", file=sys.stderr)
        return 1
    sf = a.out_dir / STATIONS_FILE
    if sf.exists():
        prev_n = json.loads(sf.read_text(encoding="utf-8")).get("count", 0)
        if len(stations) < prev_n * MIN_SHARE_OF_PREVIOUS:
            print(f"HATA: {len(stations)} istasyon, önceki {prev_n}; ani düşüş, yayınlanmıyor.", file=sys.stderr)
            return 1
    if write_outputs(stations, stats, a.out_dir, now):
        print(f"Yazıldı: {sf} ({len(stations)} istasyon)")
    else:
        print("Veri değişmedi; dosyalara dokunulmadı.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
