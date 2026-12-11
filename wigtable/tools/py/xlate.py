#!/usr/bin/env python3
"""Translate Bitwig names from another build to Windows 6.1.7 with Patchbay's remap tables (read-only).

Use it to read other mods' code (most use Windows 6.1.4 names, some macOS 6.1.7) in our build's names.
  python xlate.py <remap .tsv.gz> Class  Class#member  com/bitwig/graphics/SYo#hbP ...
Remap tables: <Patchbay install>/maps/windows-6.1.7-map1/remap/<build>__windows-6.1.7.tsv.gz
Rows: C old new | F/M oldOwner oldName oldDesc newOwner newName newDesc.
"""
import gzip, sys
rows = [l.rstrip("\n").split("\t") for l in gzip.open(sys.argv[1], "rt", encoding="utf-8")]
cls = {r[1]: r[2] for r in rows if r[0] == "C"}
for q in sys.argv[2:]:
    owner, _, member = q.rpartition("#") if "#" in q else (q, "", "")
    hits = [k for k in cls if k == owner.replace(".", "/") or k == owner]
    for h in hits:
        if not member:
            print(f"{q:28} -> {cls[h]}")
        for r in rows:
            if r[0] in "MF" and r[1] == h and r[2] == member:
                print(f"{q:28} {r[0]} {r[3][:60]:60} -> {r[4].split('/')[-1]}.{r[5]} {r[6][:60]}")
