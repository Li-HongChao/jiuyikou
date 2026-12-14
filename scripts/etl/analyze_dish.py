#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""诊断菜品热量异常：找出总热量离谱、单项重量离谱的菜。"""

import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from fetch_fct import CANONICAL  # noqa: E402

OUT = HERE / "out"

foods = {}
for ln in (OUT / "foods_db.tsv").read_text(encoding="utf-8").splitlines():
    if not ln.strip():
        continue
    p = ln.split("\t")
    if len(p) < 7:
        continue
    foods[p[1]] = {"id": int(p[0]), "kcal": float(p[2]), "ratio": float(p[3])}

dishes = json.loads((OUT / "dishes.json").read_text(encoding="utf-8"))

rows = []
for d in dishes:
    total_k, total_w, top = 0.0, 0.0, None
    for it in d["items"]:
        canon = CANONICAL.get(it["name"], it["name"])
        fo = foods.get(canon)
        g = float(it["grams"])
        total_w += g
        if fo:
            k = g * fo["kcal"] * fo["ratio"] / 100
            total_k += k
            if top is None or k > top[1]:
                top = (it["name"], k, g)
    rows.append((d["dish"], round(total_k), round(total_w), top))

rows.sort(key=lambda x: -x[1])

print("=== 热量最高的 12 道 ===")
for n, k, w, top in rows[:12]:
    t = f"{top[0]} {top[2]}g={round(top[1])}kcal" if top else "-"
    print(f"  {n:<16} {k:>6} kcal  总重{w:>6}g  最大项: {t}")

print("\n=== 热量最低的 12 道 ===")
for n, k, w, top in rows[-12:]:
    print(f"  {n:<16} {k:>6} kcal  总重{w:>6}g")

print("\n=== 总重量 > 3000g 的菜 ===")
for n, k, w, top in rows:
    if w > 3000:
        print(f"  {n:<16} {k} kcal  总重 {w}g")

print("\n=== 单项重量 > 800g 的明细（前 20）===")
cnt = 0
for d in dishes:
    for it in d["items"]:
        if it["grams"] > 800:
            canon = CANONICAL.get(it["name"], it["name"])
            hit = "命中" if canon in foods else "未命中"
            print(f"  {d['dish']:<14} {it['name']:<8} {it['grams']}g ({hit})")
            cnt += 1
            if cnt >= 20:
                break
    if cnt >= 20:
        break
