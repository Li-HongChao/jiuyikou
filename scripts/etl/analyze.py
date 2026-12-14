#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""分析抓取结果：按出现次数加权覆盖率、未命中高频项、FCT ID 重复组。"""

import json
from collections import defaultdict
from pathlib import Path

OUT = Path(__file__).resolve().parent / "out"

foods = json.loads((OUT / "foods.json").read_text(encoding="utf-8"))
matched = json.loads((OUT / "fct_matched.json").read_text(encoding="utf-8"))
unmatched = json.loads((OUT / "fct_unmatched.json").read_text(encoding="utf-8"))

total_occ = sum(foods.values())
hit_names = {m["keyword"] for m in matched}
hit_occ = sum(v for k, v in foods.items() if k in hit_names)

print("=" * 58)
print(f"食材名数        : {len(foods)}  (命中 {len(hit_names)} / 未命中 {len(unmatched)})")
print(f"总出现次数      : {total_occ}")
print(f"命中覆盖次数    : {hit_occ}  ({hit_occ / total_occ:.1%})")
print("=" * 58)

print("\n【未命中 · 出现次数 >= 3】(需要补映射)")
um = sorted(
    [(u["keyword"], foods.get(u["keyword"], 0), u.get("candidates", [])[:4]) for u in unmatched],
    key=lambda x: -x[1],
)
for kw, cnt, cands in um:
    if cnt >= 3:
        print(f"  {kw:<10} x{cnt:<4} 候选: {' | '.join(cands[:4])}")

print("\n【未命中 · 出现次数分布】")
buckets = defaultdict(int)
for kw, cnt, _ in um:
    buckets[min(cnt, 6)] += 1
for k in sorted(buckets, reverse=True):
    label = f"{k}+" if k == 6 else str(k)
    print(f"  {label:<4} 次: {buckets[k]} 个")

print("\n【FCT ID 重复组】(同一 ID 被多个关键词命中，入库需合并)")
by_id = defaultdict(list)
for m in matched:
    if m.get("fct_id"):
        by_id[m["fct_id"]].append(m["keyword"])
dups = {k: v for k, v in by_id.items() if len(v) > 1}
print(f"  重复组数: {len(dups)}")
for fid, kws in sorted(dups.items(), key=lambda x: -len(x[1]))[:20]:
    occs = sum(foods.get(k, 0) for k in kws)
    print(f"  id={fid:<6} 总出现{occs:<4} -> {' / '.join(kws)}")

print("\n【命中项 · 热量异常检查】(kcal>900 或 <0)")
for m in matched:
    k = m.get("kcal_per_100g")
    if k is None:
        print(f"  空缺: {m['keyword']} -> {m.get('fct_name')}")
    elif k > 900:
        print(f"  {k} kcal: {m['keyword']} -> {m.get('fct_name')}")

print("\n【命中项 · 匹配质量分布】")
lv = defaultdict(int)
for m in matched:
    lv[m["match_level"]] += 1
for k, v in sorted(lv.items(), key=lambda x: -x[1]):
    print(f"  {k:<10} {v}")
