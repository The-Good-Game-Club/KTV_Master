"""Compare excerpt alignment to golden (line level)."""
import json, re, statistics, os

OUT = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0"
d = json.load(open(os.path.join(OUT, "iu_align_excerpt.json"), encoding="utf-8"))
items, golden, off = d["items"], d["golden"], d["offset"]


def norm(s):
    return re.sub(r"\s+", "", s)


groups, i = [], 0
for gs, ge, gtext in golden:
    target = norm(gtext)
    acc, grp = "", []
    while i < len(items) and len(acc) < len(target):
        t, s, e = items[i]
        acc += norm(t)
        grp.append((t, s + off, e + off))
        i += 1
    groups.append((gs, ge, gtext, grp, acc))

print("consumed", i, "/", len(items))
ds, de, bad, missing = [], [], [], []
for gs, ge, gtext, grp, acc in groups:
    if not grp:
        missing.append(gtext)
        continue
    a_s = grp[0][1]
    a_e = max(x[2] for x in grp)
    ds.append(a_s - gs)
    de.append(a_e - ge)
    if abs(a_s - gs) > 0.5 or abs(a_e - ge) > 0.5:
        bad.append((gtext[:22], f"{gs:.2f}-{ge:.2f} -> {a_s:.2f}-{a_e:.2f}"))

print("lines", len(golden), "matched", len(ds))
print("median |dStart| %.2fs  median |dEnd| %.2fs" % (statistics.median(map(abs, ds)), statistics.median(map(abs, de))))
print("max |dStart| %.2f  max |dEnd| %.2f" % (max(map(abs, ds)), max(map(abs, de))))
print(">0.5s lines:", len(bad))
for b in bad:
    print("   ", b)
