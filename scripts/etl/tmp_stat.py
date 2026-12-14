import json, re
from collections import Counter
rej = json.load(open("out/rejected.json", encoding="utf-8"))
pat = re.compile(r"^\s*([\u4e00-\u9fa5]{1,10})\s*(\d+(?:\.\d+)?)\s*(个|只|根|块|片|瓣|颗|条|把|勺|汤匙|茶匙|碗|杯|斤|两|张|朵|头|节)")
cnt = Counter()
units = Counter()
for r in rej:
    if r["reason"] != "no_gram":
        continue
    m = pat.match(r["raw"])
    if m:
        cnt[(m.group(1), m.group(3))] += 1
        units[m.group(3)] += 1
print("=== 单位分布 ===")
for u, c in units.most_common():
    print(f"  {u}: {c}")
print("\n=== 名称+单位 TOP 60 ===")
for (n, u), c in cnt.most_common(60):
    print(f"  {n:<8} {u}  x{c}")
print(f"\n可识别条目总数: {sum(cnt.values())} / no_gram总数: {units.total()}")
