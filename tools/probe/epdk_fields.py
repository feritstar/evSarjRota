import json, sys, collections
sys.path.insert(0, "tools/epdk")
import fetch_epdk
d = fetch_epdk.fetch()
print("columnNames", d.get("columnNames"))
data = d.get("data")
print("data tipi", type(data).__name__, "uzunluk", len(data) if hasattr(data, "__len__") else "-")
rows = data if isinstance(data, list) else []
if rows:
    print("ilk kayit:", json.dumps(rows[0], ensure_ascii=False)[:3000])
    keys = collections.Counter()
    for r in rows[:2000]:
        if isinstance(r, dict): keys.update(r.keys())
    print("anahtarlar", keys.most_common())
    s = json.dumps(rows[:3000], ensure_ascii=False).lower()
    for w in ["musait", "müsait", "durum", "status", "dolu", "arizali", "arızalı", "available", "occup"]:
        print(w, s.count(w))
