#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
根据 fct_matched.json 生成 t_food 导入 SQL。

- 按 canonical 去重（同一 FCT 条目只入一条）
- 跳过数据库中已存在的 food_name（现有 28 条人工核过的保留不动）
- 按关键词规则分到 staple / protein / vegetable / other 四类
- 输出纯 SQL 文件，用 mysql 客户端 source 执行，可回滚

输入: out/fct_matched.json, out/existing_names.txt
输出: out/import_food.sql
"""

import json
import re
from collections import defaultdict
from datetime import datetime
from pathlib import Path

OUT = Path(__file__).resolve().parent / "out"

# 分类关键词，按顺序匹配，先命中先生效
PROTEIN_KW = ["鸡", "鸭", "鹅", "鸽", "猪", "牛", "羊", "鱼", "虾", "蟹", "蛋",
              "肉", "排骨", "豆腐", "培根", "火腿", "香肠", "鳝", "蚝", "蚌",
              "蛏", "贝"]
STAPLE_KW = ["米饭", "大米", "面粉", "糯米", "土豆", "玉米", "红薯", "山药",
             "年糕", "米粉", "米线", "面条", "挂面", "面包", "馒头", "燕麦", "荞麦"]
CONDIMENT_KW = ["盐", "糖", "醋", "酱", "酒", "精", "椒", "粉", "香", "料",
                "水", "桂", "孜然", "芥末", "淀粉", "豆豉", "可乐", "芝麻"]
VEG_KW = ["菜", "瓜", "果", "菇", "笋", "芽", "萝卜", "茄", "葱", "蒜", "姜",
          "柠", "莓", "豆角", "番茄", "西兰花", "葫芦"]

# 显式覆盖：关键词规则会判错的
OVERRIDE = {
    # 蔬菜
    "青椒": "vegetable", "小米椒": "vegetable", "西葫芦": "vegetable",
    "蒜苔": "vegetable", "蒜苗": "vegetable",
    "香菇": "vegetable", "香菜": "vegetable",
    # 调味料
    "姜": "other", "蒜": "other", "葱": "other", "大葱": "other",
    "干辣椒": "other", "辣椒": "other",
    # 奶制品
    "牛奶": "other", "奶油": "other", "淡奶油": "other", "奶酪": "other",
    "全脂奶粉": "other", "炼乳": "other", "酸奶": "other", "酥油": "other",
    # 坚果 / 豆类 / 果干（配料，用量小）
    "花生": "other", "杏仁": "other", "腰果": "other", "栗子": "other",
    "莲子": "other", "枸杞": "other", "桂圆": "other", "葡萄干": "other",
    "红豆": "other", "绿豆": "other", "黄豆": "other", "豌豆": "other",
    "薏米": "other",
    # 主食
    "小米": "staple", "年糕": "staple", "米粉": "staple", "饼干": "staple",
    "凉粉": "staple", "面": "staple", "米": "staple",
    # 关键词没覆盖的蛋白
    "乳鸽": "protein", "蛏子": "protein",
}


def classify(name: str) -> str:
    if name in OVERRIDE:
        return OVERRIDE[name]
    # 1) 调味料/油脂后缀优先，否则「鸡精」「猪油」「蚝油」会被返到 protein
    if name.endswith(("油", "精", "酱", "盐", "糖", "醋", "酒", "汁", "膏", "露")):
        return "other"
    for kw in STAPLE_KW:
        if kw in name:
            return "staple"
    for kw in PROTEIN_KW:
        if kw in name:
            return "protein"
    for kw in CONDIMENT_KW:
        if kw in name:
            return "other"
    for kw in VEG_KW:
        if kw in name:
            return "vegetable"
    return "other"


def esc(s: str) -> str:
    return s.replace("\\", "\\\\").replace("'", "''")


def num(v, default=None):
    return "NULL" if v is None else str(v)


def main():
    matched = json.loads((OUT / "fct_matched.json").read_text(encoding="utf-8"))
    existing_path = OUT / "existing_names.txt"
    existing = set()
    if existing_path.exists():
        existing = {
            ln.strip()
            for ln in existing_path.read_text(encoding="utf-8").splitlines()
            if ln.strip()
        }

    # 按 canonical 去重：优先保留 match_level 更高的
    rank = {"whitelist": 0, "exact": 1, "prefix": 2, "hardcode": 3}
    best = {}
    for m in matched:
        key = m["canonical"]
        cur = best.get(key)
        if cur is None or rank.get(m["match_level"], 9) < rank.get(cur["match_level"], 9):
            best[key] = m

    rows, skipped_exist, skipped_bad = [], [], []
    for name, m in sorted(best.items()):
        if name in existing:
            skipped_exist.append(name)
            continue
        if m.get("kcal_per_100g") is None:
            skipped_bad.append(name)
            continue
        rows.append(m)

    cat_stat = defaultdict(int)
    for r in rows:
        cat_stat[classify(r["canonical"])] += 1

    lines = [
        "-- ============================================================",
        "-- t_food 食材库导入脚本",
        "-- 数据来源: 中国食物成分表(查询平台) + 少量人工补充值",
        "-- 生成时间: " + datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        f"-- 导入条数: {len(rows)}",
        "-- 说明: 用量幂等，重复执行会插入重复行，执行前请确认已在空表或新库上运行",
        "-- ============================================================",
        "",
        "START TRANSACTION;",
        "",
    ]

    for r in rows:
        cat = classify(r["canonical"])
        values = (
            f"('{esc(r['canonical'])}', '{cat}', {r['kcal_per_100g']}, "
            f"{num(r.get('edible_ratio'))}, "
            f"{num(r.get('protein'))}, {num(r.get('carb'))}, {num(r.get('fat'))}, "
            f"'100g', 1, 0, '{r.get('data_source', 'CN_FCT')}', "
            f"{num(r.get('fct_id'))})"
        )
        lines.append(
            "INSERT INTO t_food (food_name, category, kcal_per_100g, edible_ratio, "
            "protein_per_100g, carb_per_100g, fat_per_100g, display_unit, "
            "is_enable, is_personal, data_source, source_ref) VALUES " + values + ";"
        )

    lines += ["", "COMMIT;", ""]

    (OUT / "import_food.sql").write_text("\n".join(lines), encoding="utf-8")

    print("=" * 50)
    print(f"待导入        : {len(rows)}")
    print(f"跳过(已存在)  : {len(skipped_exist)} -> {' / '.join(skipped_exist)}")
    print(f"跳过(无热量)  : {len(skipped_bad)} -> {' / '.join(skipped_bad[:10])}")
    print(f"分类分布      : {dict(cat_stat)}")
    print(f"SQL 文件      : {OUT / 'import_food.sql'}")
    print("=" * 50)

    print("\n分类明细:")
    by_cat = defaultdict(list)
    for r in rows:
        by_cat[classify(r["canonical"])].append(r["canonical"])
    for c in ["staple", "protein", "vegetable", "other"]:
        names = by_cat.get(c, [])
        print(f"\n[{c}] {len(names)} 条")
        print("  " + "、".join(names))


if __name__ == "__main__":
    main()
