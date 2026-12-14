#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
统计「未入库食材」对菜品热量的影响面。

输出：
  1. 未命中食材按总重量排序 TOP 30（补映射的优先目标）
  2. 主料（重量最大项）未命中的菜品清单
  3. 未命中重量占比分布
"""

import json
import sys
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from fetch_fct import CANONICAL  # noqa: E402

OUT = HERE / "out"

foods = set()
matched_list = json.loads((OUT / "fct_matched.json").read_text(encoding="utf-8"))
for m in matched_list:
    foods.add(m["canonical"])

dishes = json.loads((OUT / "dishes.json").read_text(encoding="utf-8"))

miss_weight = defaultdict(float)
miss_count = defaultdict(int)
total_weight = 0.0
miss_total_weight = 0.0

no_staple = []          # 主料未命中的菜
weight_ratio_rows = []  # (菜名, 未命中重量占比, 总重)

NOISE = {"水", "开水", "温水", "热水", "凉白开", "饮用水", "冷水", "清水",
         "蒸锅用水", "冰水", "沸水", "白开水", "干净的水"}


def is_water(n: str) -> bool:
    return n in NOISE or n.endswith("用水") or n.endswith("水")


for d in dishes:
    w_sum = 0.0
    w_miss = 0.0
    biggest, biggest_w, biggest_hit = None, 0.0, True
    for it in d["items"]:
        raw = it["name"]
        g = float(it["grams"])
        canon = CANONICAL.get(raw, raw)
        hit = canon in foods
        if is_water(raw):
            continue
        w_sum += g
        total_weight += g
        if hit:
            if g > biggest_w:
                biggest, biggest_w, biggest_hit = raw, g, True
        else:
            w_miss += g
            miss_total_weight += g
            miss_weight[raw] += g
            miss_count[raw] += 1
            if g > biggest_w:
                biggest, biggest_w, biggest_hit = raw, g, False

    if w_sum > 0:
        weight_ratio_rows.append((d["dish"], w_miss / w_sum, w_sum))
    # 主料未命中且是「实打实的主料」（>100g）才算，避免调味料误判
    if biggest and not biggest_hit and biggest_w >= 100:
        no_staple.append((d["dish"], biggest, biggest_w, w_miss / w_sum if w_sum else 0))

print("=" * 60)
print(f"菜品总数: {len(dishes)}")
print(f"食材总重量: {total_weight / 1000:.1f} kg")
print(f"未命中重量: {miss_total_weight / 1000:.1f} kg "
      f"({miss_total_weight / max(1, total_weight):.1%})")
print("=" * 60)

print("\n【未命中食材 TOP 30（按总重量）】")
for n, w in sorted(miss_weight.items(), key=lambda x: -x[1])[:30]:
    print(f"  {n:<12} {w:>7.0f}g  出现 {miss_count[n]} 次")

print(f"\n【主料未命中且主料 >=100g 的菜品】共 {len(no_staple)} 道")
for n, st, w, r in sorted(no_staple, key=lambda x: -x[3])[:25]:
    print(f"  {n:<18} 主料={st}({w:.0f}g)  未命中占比 {r:.0%}")

buckets = {"0%": 0, "1-20%": 0, "20-50%": 0, "50-80%": 0, ">80%": 0}
for _, r, _ in weight_ratio_rows:
    if r == 0:
        buckets["0%"] += 1
    elif r <= 0.2:
        buckets["1-20%"] += 1
    elif r <= 0.5:
        buckets["20-50%"] += 1
    elif r <= 0.8:
        buckets["50-80%"] += 1
    else:
        buckets[">80%"] += 1

print("\n【未命中重量占比分布】")
for k, v in buckets.items():
    print(f"  {k:<8} {v:>4} 道")
