#!/usr/bin/env python3
"""fetch_epdk.py icin testler (ag kullanmaz). Calistirma: python3 tools/epdk/test_fetch_epdk.py"""
import datetime as dt
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fetch_epdk as f  # noqa: E402


def rec(no, lat=39.9, lon=32.8, hizmet="Halka Açık", sockets=None, name="Test Tesisi", marka="ZES", **extra):
    r = {
        "sarjIstasyonuNo": no, "sarjIstasyonuAdi": name, "marka": marka,
        "sarjAgiIsletmecisiUnvan": "Ornek A.Ş.", "adres": "X Mah. / ANKARA",
        "enlem": lat, "boylam": lon, "hizmetSekli": hizmet,
        "sarjIstasyonuIsletmecisi": "Ahmet Yılmaz",  # kisi adi: ciktiya ASLA girmemeli
        "soketler": sockets if sockets is not None else [
            {"soketTuru": "CCS2", "soketTipi": "DC", "soketGucu": "180"},
            {"soketTuru": "CCS2", "soketTipi": "DC", "soketGucu": 120},
            {"soketTuru": "Type 2", "soketTipi": "AC", "soketGucu": 22},
        ],
    }
    r.update(extra)
    return r


def feed(recs):
    return {"statusCode": 200, "numRows": len(recs), "data": recs}


class Tests(unittest.TestCase):
    def test_dc_summary_and_privacy(self):
        st, stats = f.build(feed([rec("ŞRJ/1")]), "2026-12-07")
        self.assertEqual(1, len(st))
        s = st[0]
        self.assertEqual("epdk-ŞRJ/1", s["id"])
        self.assertEqual(180, s["kw"])
        self.assertEqual(2, s["sockets"])        # AC soket sayilmaz
        self.assertEqual("CCS", s["connectors"])
        self.assertEqual("ZES", s["operator"])
        self.assertNotIn("Ahmet", json.dumps(st, ensure_ascii=False))

    def test_ac_and_dc_power_detail(self):
        s = f.build(feed([rec("ŞRJ/9")]), "2026-12-17")[0][0]
        self.assertEqual([180, 120], s["dcKws"])  # farkli gucler, buyukten kucuge
        self.assertEqual(1, s["ac"])
        self.assertEqual(22, s["acKw"])
        same = f.build(feed([rec("ŞRJ/10", sockets=[
            {"soketTuru": "CCS2", "soketTipi": "DC", "soketGucu": 60},
            {"soketTuru": "CCS2", "soketTipi": "DC", "soketGucu": 60}])]), "2026-12-17")[0][0]
        self.assertNotIn("dcKws", same)            # ayni guc: tekrar yazilmaz
        self.assertNotIn("ac", same)

    def test_filters(self):
        recs = [
            rec("1"),
            rec("2", hizmet="Özel"),                                                   # ozel
            rec("3", lat=None),                                                        # konumsuz
            rec("4", lat=48.0, lon=2.0),                                               # Turkiye disi
            rec("5", sockets=[{"soketTuru": "Type 2", "soketTipi": "AC", "soketGucu": 22}]),  # yalniz AC
            rec("6", sockets=[{"soketTuru": "CCS2", "soketTipi": "DC", "soketGucu": "7"}]),   # supheli DC
            rec("1"),                                                                  # tekrar
        ]
        st, stats = f.build(feed(recs), "d")
        self.assertEqual(["epdk-1"], [s["id"] for s in st])
        self.assertEqual(6, stats["public"])

    def test_chademo_and_comma_decimal(self):
        st, _ = f.build(feed([rec("1", lat="39,5", lon="32,1", sockets=[
            {"soketTuru": "CHAdeMO", "soketTipi": "DC", "soketGucu": "50,0"}])]), "d")
        self.assertEqual("CHAdeMO", st[0]["connectors"])
        self.assertEqual(50, st[0]["kw"])
        self.assertAlmostEqual(39.5, st[0]["lat"])

    def test_flags(self):
        st, _ = f.build(feed([rec("1", name="Kuzey Dinlenme Tesisleri"), rec("2", name="Grand Hotel Ankara")]), "d")
        self.assertTrue(st[0].get("restArea"))
        self.assertTrue(st[1].get("hotel"))

    def test_bad_feed(self):
        with self.assertRaises(ValueError):
            f.records_of({"statusCode": 500, "statusDescription": "x"})
        with self.assertRaises(ValueError):
            f.records_of({"statusCode": 200, "numRows": 3, "data": [rec("1")]})
        self.assertEqual(1, len(f.records_of([rec("1")])))
        self.assertEqual(1, len(f.records_of({"statusCode": 200, "numRows": 1, "result": [rec("1")]})))

    def test_main_guards_and_idempotence(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            raw = out / "raw.json"
            raw.write_text(json.dumps(feed([rec(str(i)) for i in range(10)])), encoding="utf-8")
            # az istasyon: yayinlanmaz
            self.assertEqual(1, f.main(["--from-raw", str(raw), "--out-dir", str(out)]))
            self.assertFalse((out / f.STATIONS_FILE).exists())
            # esik dusurulunce yazilir
            self.assertEqual(0, f.main(["--from-raw", str(raw), "--out-dir", str(out), "--min-stations", "5"]))
            first = (out / f.STATIONS_FILE).read_text(encoding="utf-8")
            meta = json.loads((out / f.META_FILE).read_text(encoding="utf-8"))
            self.assertEqual(10, meta["count"])
            # ayni veri: dokunulmaz
            self.assertEqual(0, f.main(["--from-raw", str(raw), "--out-dir", str(out), "--min-stations", "5"]))
            self.assertEqual(first, (out / f.STATIONS_FILE).read_text(encoding="utf-8"))
            # ani dusus (%50): yayinlanmaz
            raw.write_text(json.dumps(feed([rec(str(i)) for i in range(5)])), encoding="utf-8")
            self.assertEqual(1, f.main(["--from-raw", str(raw), "--out-dir", str(out), "--min-stations", "1"]))
            self.assertEqual(first, (out / f.STATIONS_FILE).read_text(encoding="utf-8"))

    def test_output_readable_by_app_schema(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            st, stats = f.build(feed([rec("1")]), "2026-12-07")
            f.write_outputs(st, stats, out, dt.datetime(2026, 12, 7, tzinfo=dt.timezone.utc))
            body = json.loads((out / f.STATIONS_FILE).read_text(encoding="utf-8"))
            for k in ("id", "name", "operator", "kw", "sockets", "connectors", "lat", "lon"):
                self.assertIn(k, body["stations"][0])


if __name__ == "__main__":
    unittest.main(verbosity=2)
