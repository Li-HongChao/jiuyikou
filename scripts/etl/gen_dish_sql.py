#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
根据 HowToCook v3 解析结果生成 t_dish / t_dish_item 导入 SQL（V1.6）。

相比 V1.5 的变化:
  1. 热量来源从 foods_db.tsv 改为 fct_matched.json（别名归一化后的全量命中集），
     未入库的命中项也能算上热量，不再出现「生鸡肝 800g = 0 kcal」。
  2. 完全无数据的食材走「类别兜底估算」，写 est_kcal + kcal_status='est'，
     热量仍由后端算，前端只展示「估算」标记。
  3. 明细带 unit_desc（如「1 个」）与 weight_source（recipe/unit_conv），
     让前端能解释「1 个 ≈ 50g」是怎么来的。
  4. food_id 用子查询按名称取，避免依赖自增 id，重导顺序无关。

口径:
  - weight_g 视为「毛重」，可食部热量 = 毛重 × 食部比例 × 每100g可食部热量 ÷ 100
  - 油炸类「食用油 1000g」按吸附率 15% 折算（超过 150g 才触发）
  - 至少 1 项真实命中且总热量 > 30 kcal 才导入

输入: out/dishes.json, out/fct_matched.json, out/existing_dishes.txt
输出: out/import_dish.sql
"""

import json
import sys
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from fetch_fct import CANONICAL  # noqa: E402

OUT = HERE / "out"

CAT_MAP = {"breakfast": "breakfast", "drink": "snack", "dessert": "snack"}

OIL_NAMES = {"食用油", "植物油", "花生油", "菜籽油", "橄榄油", "猪油",
             "黄油", "香油", "辣椒油", "玉米油", "大豆油", "色拉油", "葵花籽油"}
OIL_ABSORB = 0.15
OIL_TRIGGER = 150

MAX_DISH_KCAL = 4000
MIN_DISH_KCAL = 30

# 兜底估算：按名称关键词给每 100g 参考热量，先命中先生效
EST_RULES = [
    ("五花", 350), ("排骨", 300), ("猪蹄", 260), ("猪", 240),
    ("牛肉", 190), ("牛", 190), ("羊肉", 200), ("羊", 200), ("牛腩", 330),
    ("鸡翅", 194), ("鸡", 170), ("鸭", 240), ("鹅", 250), ("鸽", 200),
    ("肝", 130), ("肚", 110), ("肠", 200), ("血", 60), ("蹄筋", 150),
    ("鱼", 120), ("虾", 100), ("蟹", 100), ("螺", 60), ("蛙", 85), ("贝", 80),
    ("奶酪", 350), ("芝士", 350), ("黄油", 720), ("奶油", 340), ("炼乳", 330),
    ("酱", 150), ("高汤", 15), ("汤", 20),
    ("油", 880),
    ("豆腐", 90), ("腐竹", 460), ("豆", 120),
    ("蛋", 145),
    ("菌", 25), ("菇", 25), ("菜", 25), ("笋", 25), ("瓜", 25),
    ("果", 60), ("莓", 45),
    ("面", 280), ("皮", 280), ("粉", 300), ("米", 120),
    ("水", 0),
]
EST_DEFAULT = 100


def est_kcal(name: str) -> int:
    for kw, v in EST_RULES:
        if kw in name:
            return v
    return EST_DEFAULT


def esc(s: str) -> str:
    return s.replace("\\", "\\\\").replace("'", "''")


def load_foods():
    """canonical -> 最优匹配记录。"""
    rank = {"whitelist": 0, "exact": 1, "prefix": 2, "hardcode": 3}
    best = {}
    for m in json.loads((OUT / "fct_matched.json").read_text(encoding="utf-8")):
        if m.get("kcal_per_100g") is None:
            continue
        cur = best.get(m["canonical"])
        if cur is None or rank.get(m["match_level"], 9) < rank.get(cur["match_level"], 9):
            best[m["canonical"]] = m
    return best


def main():
    foods = load_foods()

    existing_path = OUT / "existing_dishes.txt"
    existing = set()
    if existing_path.exists():
        existing = {
            ln.strip()
            for ln in existing_path.read_text(encoding="utf-8").splitlines()
            if ln.strip()
        }

    dishes = json.loads((OUT / "dishes.json").read_text(encoding="utf-8"))

    stats = {"total": len(dishes), "skip_exist": 0, "skip_weak": 0, "skip_huge": 0,
             "imported": 0, "items": 0, "db": 0, "est": 0, "nofood": 0}
    weak, huge = [], []
    seen = set(existing)
    blocks = []

    for d in dishes:
        name = d["dish"]
        if name in seen:
            stats["skip_exist"] += 1
            continue

        rows, db_cnt, total_k = [], 0, 0.0
        total_p = total_f = total_c = 0.0

        for idx, it in enumerate(d["items"]):
            raw = it["name"]
            canon = CANONICAL.get(raw, raw)
            g = float(it["grams"])
            g_calc = g * OIL_ABSORB if (canon in OIL_NAMES and g > OIL_TRIGGER) else g
            unit_desc = it.get("unit_desc")
            if unit_desc:
                # 只留「1 个 ≈ 50g」，括号里的来源说明不进前端小字
                unit_desc = unit_desc.split("（")[0].strip()[:64] or None
            wsrc = it.get("weight_source") or "recipe"

            fo = foods.get(canon)
            if fo:
                ratio = fo.get("edible_ratio") or 1.0
                k = g_calc * fo["kcal_per_100g"] * ratio / 100.0
                total_p += g_calc * (fo.get("protein") or 0) * ratio / 100.0
                total_f += g_calc * (fo.get("fat") or 0) * ratio / 100.0
                total_c += g_calc * (fo.get("carb") or 0) * ratio / 100.0
                fid = ("(SELECT id FROM t_food WHERE food_name = '%s' "
                       "AND is_enable = 1 AND is_personal = 0 LIMIT 1)" % esc(canon))
                if fo.get("data_source") == "MANUAL_EST":
                    status, est = "est", int(round(k))
                    stats["est"] += 1
                else:
                    status, est = "db", None
                    db_cnt += 1
                    stats["db"] += 1
            else:
                k = g_calc * est_kcal(raw) / 100.0
                fid = "NULL"
                status, est = "est", int(round(k))
                stats["est"] += 1
                stats["nofood"] += 1

            total_k += k
            ud = f"'{esc(unit_desc)}'" if unit_desc else "NULL"
            # 0.5g 这类调料四舍五入会变 0，后端 weightG 最小 1，这里兜到 1g
            wg_final = max(1, int(round(g_calc)))
            rows.append((fid, raw, wg_final, int(round(k)), idx,
                         ud, wsrc, "NULL" if est is None else str(est), status))

        if db_cnt < 1 or total_k < MIN_DISH_KCAL:
            stats["skip_weak"] += 1
            weak.append((name, db_cnt, len(rows), round(total_k)))
            continue
        if total_k > MAX_DISH_KCAL:
            stats["skip_huge"] += 1
            huge.append((name, len(rows), round(total_k)))
            continue

        seen.add(name)
        stats["imported"] += 1
        stats["items"] += len(rows)

        cat = CAT_MAP.get(d["category"])
        cat_sql = f"'{cat}'" if cat else "NULL"

        blocks.append(
            "\n".join([
                f"-- {name} ({d['category']}) 明细 {len(rows)} 项 / 真实 {db_cnt} 项",
                "INSERT INTO t_dish (dish_name, category, total_calorie, protein, carb, fat, "
                "source_type, is_enable) VALUES "
                f"('{esc(name)}', {cat_sql}, {int(round(total_k))}, "
                f"{round(total_p, 1)}, {round(total_c, 1)}, {round(total_f, 1)}, 'system', 1);",
                "SET @did = LAST_INSERT_ID();",
                "INSERT INTO t_dish_item (dish_id, food_id, food_name, weight_g, kcal, "
                "sort_order, unit_desc, weight_source, est_kcal, kcal_status) VALUES "
                + ", ".join(
                    f"(@did, {fid}, '{esc(rname)}', {wg}, {kc}, {so}, "
                    f"{ud}, '{ws}', {ek}, '{st}')"
                    for fid, rname, wg, kc, so, ud, ws, ek, st in rows
                ) + ";",
            ])
        )

    header = [
        "-- ============================================================",
        "-- t_dish / t_dish_item 菜品库导入脚本 (V1.6)",
        "-- 数据来源: HowToCook (Unlicense 公有领域) + 中国食物成分表 + 少量估算",
        f"-- 生成时间: {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}",
        f"-- 导入菜品: {stats['imported']} 道, 明细 {stats['items']} 条",
        "-- 执行前请确认 t_dish / t_dish_item 已清空（或已备份）",
        "-- ============================================================",
        "",
        "START TRANSACTION;",
        "",
    ]

    (OUT / "import_dish.sql").write_text(
        "\n".join(header + blocks + ["", "COMMIT;", ""]), encoding="utf-8"
    )

    tot = max(1, stats["items"])
    print("=" * 54)
    print(f"菜谱总数      : {stats['total']}")
    print(f"已存在跳过    : {stats['skip_exist']}")
    print(f"数据太弱跳过  : {stats['skip_weak']}")
    print(f"热量异常跳过  : {stats['skip_huge']}")
    print(f"实际导入      : {stats['imported']} 道")
    print(f"明细条目      : {stats['items']}")
    print(f"  真实数据    : {stats['db']} ({stats['db'] / tot:.1%})")
    print(f"  估算数据    : {stats['est']} ({stats['est'] / tot:.1%})"
          f" 其中无食材条目 {stats['nofood']}")
    print("=" * 54)

    if huge:
        print("\n热量超上限跳过:")
        for n, c, k in huge[:10]:
            print(f"  {n:<14} {c} 项  {k} kcal")

    print("\n被跳过(缺少真实数据)前 12 例:")
    for n, m, t, k in weak[:12]:
        print(f"  {n:<14} 真实 {m}/{t} 项, 热量 {k}")


if __name__ == "__main__":
    main()
