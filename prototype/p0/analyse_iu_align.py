"""Analyse Qwen3-ForcedAligner result vs golden line timings."""
import json, re, statistics, os

OUT = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0"
d = json.load(open(os.path.join(OUT, "iu_align_result.json"), encoding="utf-8"))
items, golden = d["items"], d["golden"]

print("items", len(items), "golden lines", len(golden))

# group items into lines by matching golden text (strip spaces)
def norm(s): return re.sub(r"\s+", "", s)

groups = []
i = 0
for gs, ge, gtext in golden:
    target = norm(gtext)
    acc = ""
    grp = []
    while i < len(items) and len(acc) < len(target):
        t, s, e = items[i]
        acc += norm(t)
        grp.append((t, s, e))
        i += 1
    groups.append((gs, ge, gtext, grp, acc))
print("consumed items:", i, "of", len(items))

# zero-duration count
zero = sum(1 for t, s, e in items if abs(e - s) < 1e-6)
print(f"zero-duration tokens: {zero}/{len(items)} ({100*zero/len(items):.1f}%)")

# line-level comparison
ds, de = [], []
bad = []
for gs, ge, gtext, grp, acc in groups:
    if not grp:
        bad.append((gtext, "NO TOKENS"))
        continue
    a_s = grp[0][1]
    a_e = max(x[2] for x in grp)
    ds.append(a_s - gs)
    de.append(a_e - ge)
    if abs(a_s - gs) > 0.5 or abs(a_e - ge) > 0.5:
        bad.append((gtext[:26], f"gold {gs:.2f}-{ge:.2f} -> align {a_s:.2f}-{a_e:.2f}"))

print("\nline count matched:", sum(1 for g in groups if g[3]), "/", len(golden))
print("median |Δstart|: %.2fs  median |Δend|: %.2fs" % (statistics.median([abs(x) for x in ds]), statistics.median([abs(x) for x in de])))
print("P90 |Δstart|: %.2fs  P90 |Δend|: %.2fs" % (sorted(abs(x) for x in ds)[int(0.9 * len(ds))], sorted(abs(x) for x in de)[int(0.9 * len(de))]))
print("lines with >0.5s error:", len(bad), "/", len(golden))
for b in bad[:15]:
    print("  ", b)
