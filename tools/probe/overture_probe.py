"""Overture Places: Turkiye kapsami, ornek firmalar, boyut. CI'da calisir (duckdb, S3 anonim)."""
import duckdb, os, subprocess, gzip, csv, json, urllib.request, urllib.parse, time, sys

rel = sys.argv[1]
print("release", rel, flush=True)
con = duckdb.connect()
con.execute("INSTALL httpfs; LOAD httpfs; SET s3_region='us-west-2';")
src_path = f"s3://overturemaps-us-west-2/release/{rel}/theme=places/type=place/*"
cols = [r[0] for r in con.execute(f"DESCRIBE SELECT * FROM read_parquet('{src_path}', hive_partitioning=1)").fetchall()]
print("sutunlar", cols, flush=True)
if "basic_category" in cols: catx = "basic_category"
elif "categories" in cols: catx = "categories.primary"
elif "taxonomy" in cols: catx = "taxonomy.primary"
else: catx = "NULL"
t0 = time.time()
con.execute(f"""
CREATE TABLE tr AS SELECT id, names.primary AS name, CAST({catx} AS VARCHAR) AS cat, confidence,
  (bbox.xmin+bbox.xmax)/2 AS lon, (bbox.ymin+bbox.ymax)/2 AS lat,
  addresses[1].freeform AS addr, addresses[1].locality AS loc, addresses[1].country AS cc,
  sources[1].dataset AS src
FROM read_parquet('s3://overturemaps-us-west-2/release/{rel}/theme=places/type=place/*', hive_partitioning=1)
WHERE bbox.xmin BETWEEN 25.6 AND 44.9 AND bbox.ymin BETWEEN 35.8 AND 42.2
""")
print("indirme sn", round(time.time()-t0), flush=True)
q = lambda s: con.execute(s).fetchall()
print("bbox toplam", q("select count(*) from tr"))
print("ulke kodu dagilimi", q("select cc, count(*) from tr group by 1 order by 2 desc limit 8"))
con.execute("create table t as select * from tr where cc='TR' or cc is null")
print("TR (+ulkesiz)", q("select count(*) from t"))
print("kaynaklar", q("select src, count(*) from t group by 1 order by 2 desc"))
print("guven dagilimi", q("select round(confidence,1) c, count(*) from t group by 1 order by 1"))
print("Ankara", q("select count(*) from t where lon between 32.4 and 33.2 and lat between 39.7 and 40.1"))
print("Cayyolu (32.64-32.73, 39.86-39.91)", q("select count(*) from t where lon between 32.64 and 32.73 and lat between 39.86 and 39.91"))
for name in ["astech", "as tech", "aselsan", "havelsan", "roketsan", "tusaş", "türk havacılık", "stm savunma", "baykar", "fnss", "mkek", "otokar", "nurol"]:
    rows = q(f"select name, cat, round(confidence,2), round(lat,4), round(lon,4), loc, src from t where lower(name) like '%{name}%' order by confidence desc limit 6")
    print(f"--- '{name}':", len(q(f"select 1 from t where lower(name) like '%{name}%'")), "kayit")
    for r in rows: print("   ", r)
print("--- Cayyolu ornek 40 kayit (rastgele)")
for r in q("select name, cat, round(confidence,2), src from t where lon between 32.64 and 32.73 and lat between 39.86 and 39.91 using sample 40 rows"):
    print("   ", r)
# boyut: telefona gidecek alanlar
rows = q("select name, coalesce(cat,''), round(lat,5), round(lon,5), coalesce(loc,'') from t where confidence >= 0.5 and name is not null")
with gzip.open("/tmp/tr_places.csv.gz", "wt", encoding="utf-8") as f:
    w = csv.writer(f)
    for r in rows: w.writerow(r)
print("guven>=0.5 kayit", len(rows), "gz MB", round(os.path.getsize("/tmp/tr_places.csv.gz")/1e6, 1))
rows2 = q("select name, coalesce(cat,''), round(lat,5), round(lon,5), coalesce(loc,'') from t where name is not null")
with gzip.open("/tmp/tr_all.csv.gz", "wt", encoding="utf-8") as f:
    w = csv.writer(f)
    for r in rows2: w.writerow(r)
print("tum kayit", len(rows2), "gz MB", round(os.path.getsize("/tmp/tr_all.csv.gz")/1e6, 1))
# Karsilastirma: OSM (Photon) ayni isimler
for name in ["Astech Defense", "Aselsan", "Havelsan", "Roketsan"]:
    u = "https://photon.komoot.io/api/?" + urllib.parse.urlencode({"q": name, "limit": 5, "lat": 39.88, "lon": 32.69})
    try:
        d = json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Rota2Go-probe"}), timeout=20))
        print("Photon", name, [(f["properties"].get("name"), f["properties"].get("city"), f["properties"].get("countrycode")) for f in d["features"]])
    except Exception as e:
        print("Photon", name, "hata", e)
    time.sleep(1.5)
