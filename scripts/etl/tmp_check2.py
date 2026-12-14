import json
r = json.load(open("out/rejected.json", encoding="utf-8"))
for reason in ("no_gram", "unit_tail", "no_cn_name"):
    n = [x["raw"] for x in r if x["reason"] == reason]
    print(f"===== {reason} ({len(n)}) =====")
    for s in n[:15]:
        print("  " + s[:60])
