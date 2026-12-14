import json
d = json.load(open("out/dishes.json", encoding="utf-8"))
for x in d:
    if x["dish"] in ("番茄牛肉蛋花汤", "水煮肉片", "炸洋葱花"):
        print(f"--- {x['dish']} ---")
        for it in x["items"]:
            print(f"  {it['name']:<10} {it['grams']:>7}g  {it['weight_source']:<10} {it['unit_desc'] or ''}")
