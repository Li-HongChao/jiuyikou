#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
解析 HowToCook（程序员做饭指南）菜谱，抽取「食材名 -> 克重」清单。v3

数据源: https://gitee.com/gitsharp/HowToCook
许可:   Unlicense（公有领域），可自由使用

v3 相对 v2 的修复:
  1. 无克重项不再整条丢弃 —— 走 portion_table 把「1 个 / 2 根 / 3 瓣」折算成克重
     （v2 里「番茄 1 个/人」直接丢，导致「番茄牛肉蛋花汤」只剩牛肉）
  2. 折算结果带 unit_desc（"1 个 ≈ 150g（估算）"）与 weight_source（unit_conv），
     前端才能把「为什么是 150g」讲清楚
  3. 新增短语残留过滤：v2 把「作为主食 400g」「一碗容量是 500g」「带脚 1250g」
     当成食材名，v3 按黑名单剔除
  4. 有克重的项标 weight_source=recipe，与折算项区分

输出（scripts/etl/out/）:
  foods.json     { 食材名: 出现次数 }
  dishes.json    [ {dish, category, items:[{name, grams, unit, unit_desc, weight_source}]} ]
  foods.csv      食材名,出现次数
  rejected.json  [ {raw, reason} ]
"""

import json
import re
from collections import defaultdict
from pathlib import Path

import portion_table

ROOT = Path(r"E:\Project\_datasource\HowToCook\dishes")
OUT = Path(__file__).resolve().parent / "out"
SKIP_DIRS = {"template"}

NUM = r"\d+(?:\.\d+)?"
UNIT = r"(?:g|克|ml|毫升|G|ML|Ml|mL)"
UNIT_WORD = r"(个|只|根|块|片|瓣|颗|条|把|勺|汤匙|茶匙|碗|杯|斤|两|张|朵|头|节|棵|升|L|小块|大块)"

BULLET = re.compile(r"^(\s*)[-*+]\s+(.+?)\s*$")
H2 = re.compile(r"^##\s*")

CN_START = re.compile(r"^\s*([\u4e00-\u9fa5]{1,12}(?:\s*[\u4e00-\u9fa5]{1,12})*)")
EMOJI = re.compile(
    "[\U0001F000-\U0001FAFF\U00002600-\U000027BF\U0001F1E6-\U0001F1FF]"
)
# v3: 只拒绝「名称本身就是量词」的情况（如「1 汤匙」被抽成「汤匙」）。
# v2 用 endswith 判断，会把「荔浦芋头」「冰块」「咖喱块」这类合法食材名误杀。
UNIT_ONLY = {"个", "只", "根", "块", "片", "瓣", "颗", "条", "把", "勺",
             "汤匙", "茶匙", "碗", "杯", "斤", "两", "份", "人份", "张",
             "朵", "头", "节", "盒", "包", "罐", "瓶", "袋", "粒"}
GENERIC = {"肉", "菜", "鱼", "肉类", "食材", "调料", "配料", "原材料", "蔬菜"}

# v3: 句子碎片被误当食材名（按「包含」判断，不是精确匹配）
BAD_WORDS = {"作为", "容量", "共需", "需要", "材料", "左右", "大概", "大约",
             "适量", "若干", "多个", "数个", "带脚", "以上", "以下", "建议",
             "推荐", "标准", "正常", "足够", "随便", "任意", "的数", "一盒",
             "一袋", "一瓶", "一把", "约"}
BAD_SUFFIX = ("是", "为", "共需", "如下", "需要")

# v3: 「名称 + 数量 + 单位」，没有克重但可折算。
# 兼容「小龙虾 = 2 斤」的等号写法、「2-3 只」区间、「1/4 个」分数，
# 以及 v3.1 新增的中文数字写法「鸡蛋两只」「姜三片」。
CN_NUM_CHARS = "一两二三四五六七八九十"
NO_GRAM = re.compile(
    rf"^\s*([\u4e00-\u9fa5]{{1,12}}?)\s*[=＝:：]?\s*约?\s*"
    rf"(\d+/\d+|\d+(?:\.\d+)?(?:\s*[-~—～]\s*\d+(?:\.\d+)?)?"
    rf"|[{CN_NUM_CHARS}]+)\s*{UNIT_WORD}"
)

CN_NUM = {"一": 1, "二": 2, "两": 2, "三": 3, "四": 4, "五": 5,
          "六": 6, "七": 7, "八": 8, "九": 9, "十": 10,
          "十一": 11, "十二": 12}


def cn2num(s: str):
    """中文数字转阿拉伯数字，'两'/'二'都按 2。"""
    if s in CN_NUM:
        return CN_NUM[s]
    if s.startswith("十") and len(s) == 2:
        return 10 + CN_NUM.get(s[1], 0)
    return None


def parse_qty(text: str) -> float:
    """解析数量：'1/4' 按分数，'2-3' 取上限（与克重区间口径一致），'两'→2。"""
    text = text.strip()
    if "/" in text and not re.search(r"[\u4e00-\u9fa5]", text):
        a, b = text.split("/", 1)
        return float(a) / float(b)
    m = re.match(r"(\d+(?:\.\d+)?)\s*[-~—～]\s*(\d+(?:\.\d+)?)", text)
    if m:
        return float(m.group(2))
    if re.fullmatch(rf"[{CN_NUM_CHARS}]+", text):
        # 「两三只」「三四片」这类中文区间，取上限
        for i in range(len(text) - 1, -1, -1):
            v = cn2num(text[i:])
            if v is not None:
                return float(v)
    return float(text)


def strip_paren(s: str) -> str:
    s = re.sub(r"（[^（）]*）", "", s)
    s = re.sub(r"\([^()]*\)", "", s)
    return s


def parse_grams(text: str):
    """从用量串里抽克重。返回 (grams, unit) 或 (None, None)。"""
    m = re.search(rf"[（(]\s*约?\s*({NUM})\s*({UNIT})\s*[)）]", text)
    if m:
        return float(m.group(1)), ("ml" if m.group(2).lower() in ("ml", "毫升") else "g")
    m = re.search(rf"({NUM})\s*[-~—～]\s*({NUM})\s*({UNIT})(?![\d.])", text)
    if m:
        return float(m.group(2)), ("ml" if m.group(3).lower() in ("ml", "毫升") else "g")
    m = re.search(rf"({NUM})\s*({UNIT})(?![\d.])", text)
    if m:
        return float(m.group(1)), ("ml" if m.group(2).lower() in ("ml", "毫升") else "g")
    return None, None


def extract_calc_section(md: str):
    lines = md.splitlines()
    start = None
    for i, line in enumerate(lines):
        if re.match(r"^##\s*计算\s*$", line.strip()):
            start = i + 1
            break
    if start is None:
        return None
    end = len(lines)
    for j in range(start, len(lines)):
        if H2.match(lines[j]) or lines[j].startswith("# "):
            end = j
            break
    return lines[start:end]


def normalize_name(raw_name: str):
    """清洗并校验食材名。返回 (name, None) 或 (None, reason)。"""
    s = EMOJI.sub("", raw_name)
    s = strip_paren(s)
    s = s.strip(" `*~_:：=＝")

    s = re.split(r"[或/、]", s)[0].strip()

    s = re.sub(r"(的)?(数量|用量|重量|分量|份量|用量)(为|是|等于)?$", "", s).strip()
    s = re.sub(r"量$", "", s).strip()
    s = re.sub(r"\s+", "", s)

    if not s:
        return None, "empty"
    if len(s) > 10:
        return None, "too_long"
    if not re.fullmatch(r"[\u4e00-\u9fa5]+", s):
        return None, "non_chinese_or_symbol"
    if s in UNIT_ONLY:
        return None, "unit_tail"
    if s in GENERIC:
        return None, "generic"
    if s in BAD_WORDS or s.endswith(BAD_SUFFIX):
        return None, "phrase_fragment"
    if any(w in s for w in BAD_WORDS):
        return None, "phrase_fragment"
    return s, None


def infer_meat(dish_name: str) -> str:
    """「肉量 = 份数 * 200g」里的「肉」是泛称，按菜名判断肉种。"""
    for kw, meat in (("牛", "牛肉"), ("羊", "羊肉"), ("鸭", "鸭"),
                     ("鹅", "鹅"), ("鸡", "鸡")):
        if kw in dish_name:
            return meat
    return "猪肉"


def parse_items(section_lines, rejected, stats, dish_name: str = ""):
    items = []
    optional_indent = None

    for raw in section_lines:
        m = BULLET.match(raw)
        if not m:
            continue
        indent = len(m.group(1))
        body = m.group(2).strip()
        if not body:
            continue

        # v3.1: HowToCook「计算」段大量使用公式写法
        # 「青椒的数量 = 份数 * 3 个」「肉量 = 份数 * 200g」
        # 统一按 1 份折算，把乘数去掉再走正常解析
        body = re.sub(r"份数\s*[×xX*]\s*", "", body)
        body = re.sub(r"\s*[×xX*]\s*份数", "", body)

        grams, unit = parse_grams(body)

        # ---- v3: 没有克重，尝试按「n 个单位」折算 ----
        if grams is None:
            ng = NO_GRAM.match(body)
            if ng:
                name, reason = normalize_name(ng.group(1))
                if name:
                    qty = parse_qty(ng.group(2))
                    u = ng.group(3)
                    g, src = portion_table.convert(name, qty, u)
                    if g:
                        items.append({
                            "name": name,
                            "grams": g,
                            "unit": "g",
                            "unit_desc": portion_table.describe(qty, u, g, src),
                            "weight_source": "unit_conv",
                        })
                        stats["unit_conv"] += 1
                        continue
                rejected.append({"raw": body, "reason": "unit_unconvertible"})
                continue

            if re.search(r"\d", body):
                rejected.append({"raw": body, "reason": "no_gram"})
                continue
            title = EMOJI.sub("", strip_paren(body)).strip(" `*~")
            if optional_indent is not None and indent <= optional_indent:
                optional_indent = None
            if "可选" in title:
                optional_indent = indent
            continue

        if optional_indent is not None:
            if indent > optional_indent:
                rejected.append({"raw": body, "reason": "optional_group"})
                continue
            optional_indent = None

        parts = re.split(r"\s*[=＝]\s*|\s*[:：]\s*", body, maxsplit=1)
        name_raw = parts[0] if len(parts) == 2 else body
        mm = CN_START.match(name_raw)
        if not mm:
            rejected.append({"raw": body, "reason": "no_cn_name"})
            continue

        name, reason = normalize_name(mm.group(1))
        if not name:
            # v3.1: 「肉量 = 200g」归一后只剩「肉」，按菜名补成具体肉种，
            # 否则辣椒炒肉这类公式菜会丢掉唯一的主料
            if reason == "generic" and "肉" in mm.group(1):
                name = infer_meat(dish_name)
            else:
                rejected.append({"raw": body, "reason": reason})
                continue

        items.append({
            "name": name,
            "grams": grams,
            "unit": unit,
            "unit_desc": None,
            "weight_source": "recipe",
        })
        stats["recipe"] += 1

    return items


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    dishes = []
    counter = defaultdict(int)
    rejected = []
    stats = {"total_md": 0, "no_calc": 0, "too_few": 0, "ok": 0,
             "recipe": 0, "unit_conv": 0}

    for p in sorted(ROOT.rglob("*.md")):
        rel = p.relative_to(ROOT)
        if not rel.parts or rel.parts[0] in SKIP_DIRS:
            continue
        stats["total_md"] += 1
        category = rel.parts[0]

        try:
            md = p.read_text(encoding="utf-8", errors="ignore")
        except Exception:
            continue

        section = extract_calc_section(md)
        if not section:
            stats["no_calc"] += 1
            continue

        items = parse_items(section, rejected, stats, p.stem)
        if len(items) < 2:
            stats["too_few"] += 1
            continue

        dishes.append({"dish": p.stem, "category": category, "items": items})
        for it in items:
            counter[it["name"]] += 1
        stats["ok"] += 1

    (OUT / "dishes.json").write_text(
        json.dumps(dishes, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    (OUT / "foods.json").write_text(
        json.dumps(dict(sorted(counter.items(), key=lambda x: -x[1])),
                   ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    (OUT / "rejected.json").write_text(
        json.dumps(rejected, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    with (OUT / "foods.csv").open("w", encoding="utf-8-sig", newline="") as f:
        f.write("food_name,occurrences\n")
        for name, cnt in sorted(counter.items(), key=lambda x: -x[1]):
            f.write(f"{name},{cnt}\n")

    total_items = sum(len(d["items"]) for d in dishes)
    print("=" * 52)
    print(f"扫描 md 文件      : {stats['total_md']}")
    print(f"可解析菜谱        : {stats['ok']}")
    print(f"食材项不足 2 个   : {stats['too_few']}")
    print(f"菜谱覆盖率        : {stats['ok'] / max(1, stats['total_md']):.1%}")
    print(f"食材项总数        : {total_items}")
    print(f"  - 原文给克重    : {stats['recipe']}")
    print(f"  - 单位折算得到  : {stats['unit_conv']}")
    print(f"平均每道          : {total_items / max(1, stats['ok']):.1f}")
    print(f"去重食材名        : {len(counter)}")
    print(f"丢弃项            : {len(rejected)}")
    print("=" * 52)

    reasons = defaultdict(int)
    for r in rejected:
        reasons[r["reason"]] += 1
    print("丢弃原因:")
    for k, v in sorted(reasons.items(), key=lambda x: -x[1]):
        print(f"  {k:<20} {v}")

    print("\nTop 25 高频食材:")
    for name, cnt in sorted(counter.items(), key=lambda x: -x[1])[:25]:
        print(f"  {name:<10} {cnt}")


if __name__ == "__main__":
    main()
