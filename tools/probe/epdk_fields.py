import json, urllib.request, collections
import sys; sys.path.insert(0, "tools/epdk")
import fetch_epdk
d = fetch_epdk.fetch()
items = d if isinstance(d, list) else next((v for v in d.values() if isinstance(v, list)), [])
print("ust anahtarlar", list(d.keys()) if isinstance(d, dict) else "liste", "kayit", len(items))
def walk(o, p, acc):
    if isinstance(o, dict):
        for k, v in o.items(): walk(v, p + "." + k, acc)
    elif isinstance(o, list):
        for v in o[:50]: walk(v, p + "[]", acc)
    else:
        acc[p].add(str(o)[:40])
acc = collections.defaultdict(set)
for it in items[:400]: walk(it, "", acc)
for k in sorted(acc):
    vals = list(acc[k])
    print(f"{k:60s} {len(vals):4d} ornek: {vals[:6]}")
