# -*- coding: utf-8 -*-
import json, os
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), "align_inputs", "tok")
d = json.load(open(os.path.join(D, "tokenizer_cases.json"), encoding="utf-8"))
BS = chr(92)
with open(os.path.join(D, "tok_cases.txt"), "w", encoding="utf-8") as f:
    for k, v in d.items():
        f.write(k + "|" + v["lang"] + "|" + v["text"].replace("\n", BS + "n") + "\n")
with open(os.path.join(D, "tok_n.txt"), "w") as f:
    f.write(str(d["zh"]["N"]) + "\n")
with open(os.path.join(D, "tok_expected.txt"), "w", encoding="utf-8") as f:
    for k, v in d.items():
        f.write(k + "|" + " ".join(map(str, v["expected"])) + "\n")
print("ok", [l[:40] for l in open(os.path.join(D, "tok_cases.txt"), encoding="utf-8").read().splitlines()])
