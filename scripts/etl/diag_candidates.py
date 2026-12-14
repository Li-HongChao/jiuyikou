#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""诊断: 翻页打印关键词在 FCT 的全部候选条目, 用于确定基础调料白名单。"""

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fetch_fct import fetch, RAW, to_float  # noqa: E402


def query(word: str, page: int):
    cache = RAW / f"{word}__p{page}.json"
    if cache.exists():
        return json.loads(cache.read_text(encoding="utf-8"))
    import urllib.parse
    import urllib.request
    from fetch_fct import BASE, HEADERS

    body = urllib.parse.urlencode(
        {
            "categoryOne": "0",
            "categoryTwo": "0",
            "foodName": word,
            "pageNum": str(page),
            "field": "0",
            "flag": "0",
        }
    ).encode("utf-8")
    req = urllib.request.Request(BASE, data=body, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=25) as r:
        data = json.loads(r.read().decode("utf-8"))
    cache.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    return data


WORDS = ["山药", "油麦菜", "鳝鱼", "芋头", "鸡翅", "羊肉", "鸡",
         "炼乳", "鳕鱼", "豆腐", "辣椒", "蘑菇", "河粉", "面粉"]


def main():
    RAW.mkdir(parents=True, exist_ok=True)
    for w in WORDS:
        try:
            first = query(w, 1)
        except Exception as e:  # noqa: BLE001
            print(f"\n### {w}  FAILED: {e}")
            continue
        total = first.get("totalPages") or 0
        print(f"\n### {w}  (共 {total} 页)")
        if total == 0:
            print("   <无结果>")
            continue
        for pg in range(1, min(total, 2) + 1):
            data = first if pg == 1 else query(w, pg)
            for r in (data.get("list") or []):
                kj = to_float(r[7])
                kcal = round(kj / 4.184) if kj is not None else None
                print(f"   p{pg} id={r[0]:<6} {r[2]:<26} 食部={r[5]:<6} {r[7]:<9} {kcal} kcal")


if __name__ == "__main__":
    main()
