import json, sys, pathlib
a, b = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
names = sorted({p.name for p in a.glob("*.json")} | {p.name for p in b.glob("*.json")})
diffs = 0
for n in names:
    pa, pb = a / n, b / n
    if not pa.exists() or not pb.exists():
        print("MISSING", n); diffs += 1; continue
    if json.loads(pa.read_text(encoding="utf-8")) != json.loads(pb.read_text(encoding="utf-8")):
        print("DIFF", n); diffs += 1
print(f"{len(names)} files compared, {diffs} differences")
sys.exit(1 if diffs else 0)
